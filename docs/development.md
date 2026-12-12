# Руководство разработчика

Для первого запуска подготовь окружение по [инструкции для Linux](setup-linux.md); прежняя настройка на Windows описана в [архивном отчёте](history/01-environment.md). Открой корень с [settings.gradle](../settings.gradle). Android-код находится в модуле приложения, нативный движок подключён через JNI. Состояние приёмки и результаты этапов смотри в [плане](roadmap.md).

## Выбор устройства для проверки

Основное устройство для проверок — Poco X7 Pro по USB. Перед проверкой выполни `adb devices -l`. Если телефон доступен в состоянии `device`, используй его. В командах установки, запуска и чтения журнала указывай `adb -s <serial>` с текущим серийным номером телефона из вывода. Для проверки одного подключённого USB-устройства можно использовать `adb -d get-state`.

Если телефон отсутствует, имеет состояние `offline` или `unauthorized`, сообщи, что показал ADB. Для живой диктовки попроси подключить телефон или подтвердить USB-отладку на его экране. Как запасной вариант для воспроизводимых проверок можно предложить AVD (эмулятор); на Linux-машине в VMware он не используется. Если сама команда ADB завершилась ошибкой, сначала проверь доступ к серверу ADB. В отчёте указывай устройство и источник звука: на этапе 4 живую речь проверили через встроенный микрофон Poco, а в виртуальный микрофон эмулятора подавали тестовое аудио.

## Как пройти по коду от WAV до текста

| Где начать | За что отвечает этот код |
| --- | --- |
| [MainActivity.java](../app/src/main/java/io/kskvoicetype/android/MainActivity.java) | Показывает историю, меняет лимит и копирует выбранную фразу. Здесь же находятся переключатель режима, настройки службы и, только в отладочной сборке, WAV-стенд. |
| [BrandViews.java](../app/src/main/java/io/kskvoicetype/android/BrandViews.java) | Собирает карточки и три вида кнопок. Здесь заданы обводка, обратная связь при нажатии, фокус и выключенное состояние. |
| [brand_colors.xml](../app/src/main/res/values/brand_colors.xml), [brand_dimensions.xml](../app/src/main/res/values/brand_dimensions.xml) и [brand_styles.xml](../app/src/main/res/values/brand_styles.xml) | Нативные ресурсы для цветов, отступов, скруглений и типографики. Значения перенесены из дизайн-системы kamask.ru v0.2. Для Android используются системные шрифты. |
| [PcmWav.java](../app/src/main/java/io/kskvoicetype/android/PcmWav.java) | Читает блоки RIFF/WAVE, проверяет PCM16, моно и 16 кГц, переводит знаковые отсчёты в float. Вход для повторяемого опыта — [ru.wav](../app/src/debug/assets/ru.wav), он входит только в отладочную сборку. |
| [LocalRecognition.java](../app/src/main/java/io/kskvoicetype/android/LocalRecognition.java) и [jni.c](../native/jni.c) | Распаковывают и загружают модели один раз на процесс. JNI передаёт блоки моно `f32` и возвращает снимки текста в UTF-16. Java владеет дескриптором отдельной сессии и закрывает его при финализации или ошибке. |
| [lib.rs](../native/src/lib.rs) | Загружает модели, создаёт сессию tinyasr и собирает события в текст. Здесь искать причину, если звук верен, но при исправлении гипотезы дублируются слова. |
| [prepare-tinyasr.ps1](../scripts/prepare-tinyasr.ps1) и [app/build.gradle](../app/build.gradle) | Подготовка проверенных весов, сборка библиотек по ABI и включение ресурсов в APK. Версия Rust задана в [rust-toolchain.toml](../rust-toolchain.toml), зависимости — в [Cargo.lock](../native/Cargo.lock). |

## Как пройти по коду от фокуса до плашки

| Где начать | За что отвечает этот код |
| --- | --- |
| [dictation_accessibility.xml](../app/src/main/res/xml/dictation_accessibility.xml) и [DictationOverlayService.java](../app/src/main/java/io/kskvoicetype/android/DictationOverlayService.java) | Следит за фокусом ввода, перемещает кнопку и показывает черновик в отдельном окне. Связывает обновления плашки с текущей сессией и останавливает захват при потере поля. |
| `MicButton` в [DictationOverlayService.java](../app/src/main/java/io/kskvoicetype/android/DictationOverlayService.java) и [ic_brand_microphone.xml](../app/src/main/res/drawable/ic_brand_microphone.xml) | Рисует полупрозрачный фон кнопки, тень и кольцо (при записи меняет цвет) вокруг фирменного микрофона. За цвет и геометрию отвечают брендовые ресурсы. При изменении радиуса и смещения тени проверь `mic_shadow_padding` и виджет у края экрана. |
| [DraftPlacement.java](../app/src/main/java/io/kskvoicetype/android/DraftPlacement.java) | Выбирает сторону с большим свободным местом и ограничивает положение плашки рабочей областью над клавиатурой. |
| [InputField.java](../app/src/main/java/io/kskvoicetype/android/InputField.java) и [PressGesture.java](../app/src/main/java/io/kskvoicetype/android/PressGesture.java) | Отсекают парольные, скрытые и заблокированные поля и различают короткое касание, перетаскивание и удержание. |
| [MicrophoneService.java](../app/src/main/java/io/kskvoicetype/android/MicrophoneService.java) и [AudioCapture.java](../app/src/main/java/io/kskvoicetype/android/AudioCapture.java) | Держат режим через foreground service и заранее готовят модель. Один поток читает `AudioRecord` и измеряет уровень, второй распознаёт блоки из FIFO-очереди. После освобождения микрофона декодер дочитывает принятый звук и завершает сессию. |
| [DictationFinal.java](../app/src/main/java/io/kskvoicetype/android/DictationFinal.java) | Принимает один финал на удержание. Сохраняет непустой распознанный текст, затем проверяет, можно ли отправить его в редактор. |
| [EditorTarget.java](../app/src/main/java/io/kskvoicetype/android/EditorTarget.java) | Запоминает исходный узел, его соединение ввода и выделение с соседним текстом. Перед `commitText` повторно проверяет цель и выделение. |
| [DictationHistory.java](../app/src/main/java/io/kskvoicetype/android/DictationHistory.java) | Хранит фразы, время, ID сессии и лимит в SQLite. Добавление итога или изменение лимита и удаление старых записей выполняются в одной транзакции. |

Срывы вставки пишутся в logcat под тегами `KskMicOverlay` и `KskEditorTarget` без текста диктовки и поля. Как читать эти строки — в [разделе о диагностике](research/insertion-and-language.md#как-диагностировать-на-телефоне).

## Куда добавлять следующие функции

WAV и микрофон подают блоки одного формата через `LocalRecognition`. Используй WAV, чтобы повторить ошибку декодирования без микрофона и службы специальных возможностей.

Поведение жеста, выбор позиции плашки и решение о вставке проверяй отдельно от Android-окон. Например, если фокус изменился между отпусканием и готовностью текста, контроллер сохраняет итог в истории, а адаптер редактора не получает команду вставки. Android API нужны для получения фокуса и самой вставки. Это позволяет воспроизвести гонку обычным тестом с двумя событиями.

При добавлении функции обнови строку карты с фактическим путём и добавь проверку поведения. Если изменился контракт между компонентами, поправь [архитектуру](architecture.md). Результат сквозной проверки и оставшиеся ограничения запиши в [план](roadmap.md) с указанием устройства, версии Android и источника звука.

## JVM-тесты

Из корня проекта (на Windows — `.\gradlew.bat`):

```bash
./gradlew :app:testDebugUnitTest
```

Тесты на JUnit 4 лежат в `app/src/test`, телефон для них не нужен. Gradle сначала собирает нативную часть, поэтому нужна та же [подготовка](setup-linux.md), что и для сборки APK. HTML-отчёт — `app/build/reports/tests/testDebugUnitTest/index.html`.

- [PcmWavTest.java](../app/src/test/java/io/kskvoicetype/android/PcmWavTest.java) проверяет нормализацию амплитуды, пропуск блока метаданных с выравниванием и отказ при обрезанном файле или неподдерживаемом числе каналов. При замене декодера этот тест должен по-прежнему вызывать тот же путь, который использует приложение.
- [DictationControlsTest.java](../app/src/test/java/io/kskvoicetype/android/DictationControlsTest.java) покрывает порог сдвига, отпускание до таймера, повторное удержание, отмену жеста и исключение парольных полей, включая поля веб-форм и числовой PIN.
- [DraftPlacementTest.java](../app/src/test/java/io/kskvoicetype/android/DraftPlacementTest.java) проверяет оба края экрана, ограничение плашки клавиатурой и сужение в тесной области.
- [EditorSelectionTest.java](../app/src/test/java/io/kskvoicetype/android/EditorSelectionTest.java) проверяет сверку выделения: известное смещение, смещение `-1` с пустым полем и из узла, несовпадающее выделение узла, а без смещения — тот же и изменённый текст, сдвиг курсора.
- [DictationFinalTest.java](../app/src/test/java/io/kskvoicetype/android/DictationFinalTest.java) проверяет порядок сохранения и вставки, повторную финализацию, потерю цели, звонок, ошибку захвата и тишину.

## Rust-тесты

Тесты подают события tinyasr напрямую и проверяют замену гипотезы и подтверждённых слов, сохранение латиницы, пунктуации и пустое состояние следующего текста.

```bash
cargo test --offline --locked --manifest-path native/Cargo.toml
```

## Инструментальные тесты на телефоне

Они проверяют реальную SQLite и используют AndroidX Test. Сборка:

```bash
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
```

Не запускай `./gradlew connectedAndroidTest`: после тестов Gradle удаляет приложение с устройства, а вместе с ним пропадают история и включённая служба специальных возможностей. Установи оба APK сам и запусти тест через `adb`. Отладочная сборка устанавливается как `ru.kamask.kskvoicetype.debug` (release — `ru.kamask.kskvoicetype`), поэтому может стоять рядом с release, а тестовый пакет называется `ru.kamask.kskvoicetype.debug.test`. Имена классов остаются в Java-пакете `io.kskvoicetype.android`:

```bash
adb -s <serial> install -r app/build/outputs/apk/debug/app-debug.apk
```

```bash
adb -s <serial> install -t -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
```

```bash
adb -s <serial> shell am instrument -w -e class io.kskvoicetype.android.HistoryChecks ru.kamask.kskvoicetype.debug.test/androidx.test.runner.AndroidJUnitRunner
```

[HistoryChecks.java](../app/src/androidTest/java/io/kskvoicetype/android/HistoryChecks.java) использует отдельный файл базы. Ожидаемая строка — `OK (1 test)`; при ошибке будет `FAILURES!!!`. Android перезапускает процесс приложения для инструментального теста. Если после теста кнопка отсутствует, выключи и снова включи службу в специальных возможностях.

Подача WAV на эмуляторе ([FixtureAudioRun.java](../app/src/androidTest/java/io/kskvoicetype/android/FixtureAudioRun.java)) без аргумента `fixture_sessions` пропускается:

```bash
adb -s <serial> shell am instrument -w -e class io.kskvoicetype.android.FixtureAudioRun -e fixture_sessions 5 ru.kamask.kskvoicetype.debug.test/androidx.test.runner.AndroidJUnitRunner
```

## Проверки по мере реализации

При проверке русской диктовки с английским термином оценивай, верно ли распознано произнесённое слово. Например, для фразы «проверь pull request» написание `pull request` латиницей допустимо в режиме `ru`. Само наличие латиницы не считается ошибкой. Если термин вошёл в финальный текст, проверь, что история и вставка сохранили его написание.

| Изменение | Быстрая регрессия | Проверка интеграции |
| --- | --- | --- |
| Сборка текста | [Тесты событий tinyasr](../native/src/lib.rs) | Русский WAV без сети, две сессии из виртуального микрофона и тишина по [отчёту задачи 4](history/04-streaming-dictation.md) |
| Жест и плашка | [DictationControlsTest.java](../app/src/test/java/io/kskvoicetype/android/DictationControlsTest.java) и [DraftPlacementTest.java](../app/src/test/java/io/kskvoicetype/android/DraftPlacementTest.java) | [Проверка фокуса, обоих краёв экрана и клавиатуры](history/04-streaming-dictation.md) |
| История и ввод | [Финализация](#jvm-тесты) и [SQLite](#инструментальные-тесты-на-телефоне) | [Отчёт о проверках на Poco и AVD](history/05-history-and-insertion.md) |
| Доставка приложения | Проверка ресурсов и ABI внутри APK | Чистая установка и обновление по [памятке упаковки](packaging.md) |

Для каждого прогона отметь источник звука, Android/API, ABI, команду или последовательность действий и наблюдаемый результат. Прогон файла на эмуляторе, захват живого звука и сборка ARM-библиотеки отвечают на разные вопросы. По мере появления тестов добавляй ссылки на них рядом с покрываемым сценарием.
