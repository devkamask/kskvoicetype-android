# Задача 2. Русский WAV на Android

**Статус — выполнено 8 декабря 2026.** Debug APK собран для двух ABI, установлен на `KskVoiceType_API36` и прошёл автономное распознавание на `x86_64`. Для Poco X7 Pro подтверждена сборка под `arm64-v8a`. Телефон в этом этапе не использовался.

## Стенд

Экран на Java и Android Views воспроизводит в движок один встроенный WAV, показывает текущий черновик и выводит итог в отдельное поле. Вход — моно WAV PCM16, 16 кГц. Java переводит отсчёты в `f32` и передаёт массив через JNI. Rust подаёт по 320 отсчётов каждые 20 мс, если распознавание успевает. Срок подачи считается от начала прогона, поэтому при отставании следующий блок идёт сразу.

tinyasr загружает веса один раз на процесс. Каждый запуск создаёт отдельную сессию с `["ru"]`, `start_lang=ru`, `beam=4` и 4 потоками. События `Partial`, `Commit` и `Replace` обновляют черновик. Стенд публикует только изменения видимого текста и один итог после `finish()`. Распознавание выполняется в рабочем потоке. Веса и WAV входят в APK. В манифесте отсутствует разрешение `INTERNET`.

| Компонент | Закреплённая версия |
| --- | --- |
| Gradle Wrapper | 9.2.0, SHA-256 дистрибутива задан в `gradle-wrapper.properties` |
| Android Gradle Plugin | 9.0.1 |
| JDK для Gradle | BellSoft Liberica 25.0.2+12-LTS, целевой байткод приложения Java 17 |
| Android SDK | compile/target API 36, min API 33, Build Tools 36.0.0 |
| Android NDK | r28c, `28.2.13676358` |
| Rust | 1.100.1, цели `x86_64-linux-android` и `aarch64-linux-android` |
| tinyasr | `e4faba513ab85def7327b09df39feb0edb06e3d6` |

Связку версий выбирали по [матрице Gradle](https://docs.gradle.org/current/userguide/compatibility.html), [примечаниям к AGP 9.0](https://developer.android.com/build/releases/agp-9-0-0-release-notes) и [официальным контрольным суммам Gradle](https://gradle.org/release-checksums/).

## Подготовка и сборка

Команды выполняются в PowerShell 7.4+ из корня репозитория. Нужны Git, rustup, JDK указанной версии в `JAVA_HOME` и Android SDK в `ANDROID_HOME`. Скрипт подготовки берёт Cargo-манифест, исходники и веса из закреплённого Git-коммита и проверяет SHA-256 обоих gzip-файлов перед сборкой APK.

```powershell
sdkmanager --install 'platforms;android-36' 'build-tools;36.0.0' 'ndk;28.2.13676358'
rustup toolchain install 1.100.1 --profile minimal --target x86_64-linux-android,aarch64-linux-android
./scripts/prepare-tinyasr.ps1
./gradlew.bat :app:assembleDebug
```

Если точный коммит и его объекты уже есть в соседнем Windows-репозитории, можно использовать `./scripts/prepare-tinyasr.ps1 -SourceRepo ../kskvoicetype/.local/tinyasr`. Gradle вызывает Cargo в режиме `--locked --offline` и связывает Rust с JNI через NDK Clang для каждого ABI. APK лежит в `app/build/outputs/apk/debug/app-debug.apk`.

На стенде загрузка NDK через `sdkmanager` завершилась ошибкой `Premature EOF`. Использован официальный `android-ndk-r28c-windows.zip` с SHA-1 `086bba43ff2f5eb0e387b15c8278bb4e0d89ba1d`. После распаковки в `$ANDROID_HOME/ndk/28.2.13676358` файл `source.properties` подтвердил версию. [Архивы NDK r28c](https://github.com/android/ndk/releases/tag/r28c)

## Воспроизведение

В отдельном терминале запусти AVD. Параметр `-no-snapshot` отключает загрузку и сохранение снапшотов, `-gpu swiftshader` использует программный рендеринг.

```powershell
emulator -avd KskVoiceType_API36 -port 5554 -no-snapshot -gpu swiftshader
```

Дождись `sys.boot_completed=1`, затем выполни команды в другом терминале. Ключ `run_wav` запускает встроенный пример сразу. Через экран то же действие выполняет кнопка «Распознать ru.wav».

```powershell
adb -s emulator-5554 shell getprop sys.boot_completed
adb -s emulator-5554 shell getprop ro.product.cpu.abi
adb -s emulator-5554 install -r app/build/outputs/apk/debug/app-debug.apk
adb -s emulator-5554 shell cmd connectivity airplane-mode enable
adb -s emulator-5554 shell svc wifi disable
adb -s emulator-5554 shell svc data disable
adb -s emulator-5554 shell dumpsys connectivity | Select-String 'Active default network'
adb -s emulator-5554 shell am force-stop io.kskvoicetype.android
adb -s emulator-5554 shell am start -n io.kskvoicetype.android/.MainActivity --ez run_wav true
$standPid = adb -s emulator-5554 shell pidof io.kskvoicetype.android
adb -s emulator-5554 logcat --pid=$standPid -s 'KskWavStand:I'
```

Для просмотра содержимого APK используй `jar tf app/build/outputs/apk/debug/app-debug.apk`. ABI установленного приложения покажет `adb -s emulator-5554 shell dumpsys package io.kskvoicetype.android | Select-String 'primaryCpuAbi'`.

Встроенный синтетический образец взят из `samples/ru.wav` соседнего Windows-проекта. SHA-256 файла — `a88038e4965fbdaa69c427c9cc270cf6902f55b5a95c8d4671bf5fda6bdcb402`. Ожидаемый текст — «Открой список заказов и покажи последний заказ.»

В журнале `first_draft_ms` измеряется от начала подачи WAV до первой непустой гипотезы. Подготовка модели исключена. `finish_ms` — длительность единственного вызова `finish()` после подачи всего аудио. `t_ms` на строке `final` — время от начала подачи до готового текста.

## Автономный прогон

Эмулятор `KskVoiceType_API36`, серийный номер `emulator-5554`, Android 16 / API 36. Включён авиарежим, Wi‑Fi и мобильные данные выключены. До старта и после итога `dumpsys connectivity` показывал `Active default network: none`.

| Что измерили | Результат |
| --- | --- |
| WAV | 71 760 отсчётов, 4 485 мс аудио |
| Ожидаемый текст | Открой список заказов и покажи последний заказ. |
| Фактический текст | Открой список заказов и покажи последний заказ. |
| Первая непустая гипотеза | 692 мс |
| Финализация | 111 мс |
| Готовый итог от начала подачи WAV | 4 596 мс |
| События журнала | 9 обновлений черновика, 1 итог |

Фрагмент `logcat` из этого прогона. Первые две строки показывают, как гипотеза заменяет уже выведенные слова.

```text
draft t_ms=692 text=Открой ставки.
draft t_ms=1022 text=Открой список.
draft t_ms=1340 text=Открой список заказов.
draft t_ms=2317 text=Открой список заказов и покажу.
draft t_ms=3297 text=Открой список заказов и покажи последний заказов.
draft t_ms=3612 text=Открой список заказов и покажи последний заказ.
final t_ms=4596 first_draft_ms=692 finish_ms=111 text=Открой список заказов и покажи последний заказ.
```

SHA-256 файлов, распакованных приложением, сверены на самом AVD через `run-as io.kskvoicetype.android sha256sum`. Обе суммы совпали с [референсами](../architecture.md#модель-и-референсы). Три проверки WAV-декодера на JVM прошли.

Второй прогон запущен кнопкой «Распознать ru.wav» в том же процессе без сети. Он добавил ровно один итог с той же фразой. Первая гипотеза появилась через 1 004 мс, финализация заняла 100 мс, полный прогон — 4 586 мс.

## Сборка по ABI

| ABI | Результат сборки | Установка и запуск |
| --- | --- | --- |
| `x86_64` | `lib/x86_64/libwav_stand.so` в APK, ELF64 x86-64 | ADB вернул `Success`, у установленного пакета `primaryCpuAbi=x86_64`. WAV прошёл на AVD без сети. |
| `arm64-v8a` | `lib/arm64-v8a/libwav_stand.so` в том же APK, ELF64 AArch64 | На Poco X7 Pro не запускали. |

Итоговый `./gradlew.bat --offline :app:assembleDebug` прошёл успешно после подготовки зависимостей. APK размером 40 322 286 байт, SHA-256 `1300c29fc2e5e3b6d31983996c91f82835577e9b2f819829b2870f264eb646ae`. Проверка `zipalign -c -P 16 4` прошла. Упаковщик Android автоматически раскрывает ресурсы с суффиксом `.gz`, поэтому для сохранения архивов моделей в APK используется суффикс `.gzip`.

## Лицензии

В исходной ревизии tinyasr движок и файлы в `models/` указаны под GPL-3.0-or-later. В APK вложен исходный `LICENSE`. Авторы указывают YODAS v3 (ESPnet, CC BY 3.0) как основной обучающий корпус и ссылаются на карточку датасета для атрибуции. Silero VAD указан под MIT, текст лицензии включён в APK. У tinyasr этой ревизии нет Cargo-зависимостей. [tinyasr](https://github.com/dkaraush/tinyasr/tree/e4faba513ab85def7327b09df39feb0edb06e3d6) · [YODAS v3](https://huggingface.co/datasets/espnet/yodas3) · [Silero VAD](https://github.com/snakers4/silero-vad/blob/master/LICENSE)
