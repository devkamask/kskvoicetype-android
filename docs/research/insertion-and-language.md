# Вставка текста в чужие приложения и настройка языка tinyasr

Исследование от 12 декабря 2026. Код проекта не менялся. Ссылки на исходники даны с закреплённой ревизией.

Ревизии, по которым сделаны выводы:

- tinyasr — [`e4faba5`](https://github.com/dkaraush/tinyasr/tree/e4faba513ab85def7327b09df39feb0edb06e3d6), та же, что в проекте.
- Telegram для Android — [`DrKLO/Telegram@4a0740d`](https://github.com/DrKLO/Telegram/tree/4a0740dc2a41e53bbb563eee9dafdcf3999bb8d7) (версия 13.4.6, 8 декабря 2026). В нём tinyasr подключён подмодулем на коммите [`70dc778`](https://github.com/dkaraush/tinyasr/tree/70dc7786290e6481693242ab9f296b6e446576e1). Наша ревизия новее на 2 коммита. Заголовок `include/tinyasr.h` у обеих ревизий совпадает байт в байт.
- Открытые аналоги и документация Android — ветки `main` на 12 декабря 2026, хэши коммитов на страницах не показывались.

Пометки в тексте: **Факт** — прочитано в источнике. **Догадка** — вывод, который не проверяли на устройстве.

---

## Часть 1. Как вставлять текст в чужие приложения

### 1.1. Wispr Flow на Android

Что известно из официальной справки Wispr:

| Вопрос | Что известно | Источник |
|---|---|---|
| Клавиатура или нет | **Факт:** на Android Flow не является клавиатурой и работает рядом с обычной | [wisprflow.ai/android](https://wisprflow.ai/android) |
| Кнопка | **Факт:** плавающий пузырь появляется вместе с клавиатурой в текстовом поле и прячется, когда она закрывается | [Troubleshooting Flow Bubble](https://docs.wisprflow.ai/articles/5002934560-why-is-the-wispr-bar-is-not-appearing-or-disappearing) |
| Чем вставляет | **Факт:** без службы специальных возможностей вставка невозможна. Служба «только читает содержимое окна» и не выполняет жесты | [Setup Wispr Flow on Android](https://docs.wisprflow.ai/articles/8858845757-Setup-Wispr-Flow-on-Android-(Android-Settings)) |
| Разрешения | **Факт:** служба специальных возможностей, показ поверх других окон (обязательно), микрофон, исключение из экономии батареи (рекомендуют на всех телефонах), уведомления | там же |
| Версия Android | **Факт:** Android 13 и новее | там же, [wisprflow.ai/android](https://wisprflow.ai/android) |
| Если вставка не удалась | **Факт:** текст копируется в буфер, появляется кнопка Paste на пузыре и уведомление, запись остаётся в истории. Непустые и нечитаемые поля Flow не перезаписывает | Setup; [Google Play permissions](https://docs.wisprflow.ai/articles/1842649381-why-does-google-play-keep-asking-about-wispr-flow-permissions) |
| Где не работает | **Факт:** поля паролей и банковских карт, числовые и телефонные поля, банковские и платёжные приложения, менеджеры паролей. Адресная строка браузера и ответы из уведомлений поддерживаются | Troubleshooting, Setup |
| Google Play | **Факт:** Google Play периодически напоминает о приложениях с доступом к специальным возможностям, Flow не может это отключить | [Google Play permissions](https://docs.wisprflow.ai/articles/1842649381-why-does-google-play-keep-asking-about-wispr-flow-permissions) |

Чего в открытых источниках нет: каким API Flow вставляет текст (`commitText`, `ACTION_SET_TEXT` или вставка из буфера). Разборов APK я не нашёл. Страница в Google Play не прочиталась, статья «Starting Your First Dictation on Android» отдаёт 404. Статью Wispr о вставке в мессенджеры ([2354103297](https://docs.wisprflow.ai/articles/2354103297-reliable-text-insertion-in-messaging-apps-on-android-whatsapp-telegram-messenger-signal-slack)) я не читал.

**Догадка.** По совокупности признаков Flow, скорее всего, вставляет текст прямым методом через службу: `commitText` или `ACTION_SET_TEXT`. Буфер у него служит только запасным вариантом. На это указывают минимальный Android 13 (с него доступен `AccessibilityInputConnection`), отказ трогать непустые поля и отсутствие жестов. Проверить это можно только разбором APK.

Наш проект уже устроен как Flow: пузырь на службе специальных возможностей, Android 13+, нет вставки в пароли. Чего у нас нет по сравнению с Flow: запасного пути через буфер и кнопки «Вставить» на пузыре, когда прямая вставка не сработала.

### 1.2. Открытые аналоги

| Проект | Как находит поле | Чем вставляет | Флаги службы |
|---|---|---|---|
| [zackify/flo](https://github.com/zackify/flo) ([служба](https://github.com/zackify/flo/blob/main/app/src/main/java/com/flo/whisper/service/FloAccessibilityService.kt)) | `event.source`, затем ручной обход `rootInActiveWindow` по `isEditable && isFocused` | Только буфер + `ACTION_PASTE`. Результат не проверяет, буфер не восстанавливает | `flagRetrieveInteractiveWindows`, без `flagInputMethodEditor` |
| [kafkasl/phone-whisper](https://github.com/kafkasl/phone-whisper) ([служба](https://github.com/kafkasl/phone-whisper/blob/main/app/src/main/kotlin/com/kafkasl/phonewhisper/WhisperAccessibilityService.kt)) | При вставке: `findFocus(FOCUS_INPUT)` и `FOCUS_ACCESSIBILITY`, обход дерева, кандидаты с баллами | Сначала кладёт текст в буфер. Затем по очереди: своё действие «Paste» → `ACTION_PASTE` → `ACTION_SET_TEXT`. Если ничего не сработало, текст остаётся в буфере | Флагов нет. Судя по документации, `getWindows()` без `flagRetrieveInteractiveWindows` вернёт пустой список |
| [trevornk/ramblr](https://github.com/trevornk/ramblr) (есть в [F-Droid](https://f-droid.org/en/packages/com.trevornk.ramblr/)) | `rootInActiveWindow.findFocus(FOCUS_INPUT)` перед записью и перед вставкой, затем проверка, что фокус на том же узле | Основной путь — `ACTION_SET_TEXT` по курсору, затем вставка из буфера с восстановлением через 30 с. `commitText` через `AccessibilityInputConnection` ([A11yInputCommit.kt](https://github.com/trevornk/ramblr/blob/main/app/src/main/kotlin/com/trevornk/ramblr/A11yInputCommit.kt)) применяется только для Termux | `flagRetrieveInteractiveWindows\|flagReportViewIds\|flagInputMethodEditor` |

Ramblr ближе всего к нам. В его коде ([AccessibilityTextDestination.kt](https://github.com/trevornk/ramblr/blob/main/app/src/main/kotlin/com/trevornk/ramblr/AccessibilityTextDestination.kt)) много обходов частных случаев:

- поле внутри WebView (`<textarea>` Chrome) игнорирует смену выделения через службу, поэтому текст пишется в позицию курсора отдельным путём;
- у части полей на Compose нет `ACTION_PASTE`, но есть своё действие с подписью «Paste»;
- после `ACTION_SET_TEXT` в поле Compose сдвиг выделения отправляется только когда запись применилась, иначе запись откатывается;
- Termux отвергает `ACTION_PASTE`.

Ни один из трёх проектов не упоминает Telegram и Firefox.

### 1.3. Сравнение способов вставки

| Способ | Как работает | Где работает хорошо | Минусы |
|---|---|---|---|
| `AccessibilityInputConnection.commitText` (наш текущий) | Служба получает урезанное соединение клавиатуры с полем (флаг `flagInputMethodEditor`, Android 13+) и вставляет текст в позицию курсора, как клавиатура ([документация](https://developer.android.com/reference/android/accessibilityservice/InputMethod.AccessibilityInputConnection)) | Обычные `EditText`, включая Telegram. В Chrome и WebView — по поведению Chromium (**догадка**, Ramblr этим путём в браузерах не пользуется) | Подтверждения доставки нет. Соединение есть только пока поле в фокусе. Если в поле идёт набор (composing), `commitText` сначала зафиксирует его. Вызовы через IPC медленные |
| `ACTION_SET_TEXT` | Служба заменяет **весь** текст узла ([документация](https://developer.android.com/reference/android/view/accessibility/AccessibilityNodeInfo)). Для вставки в курсор нужно собрать новый текст самому и потом сдвинуть курсор | Почти все нативные поля, Compose. Возвращает `true` или `false`, есть хоть какой-то результат | Нужно прочитать весь текст поля, а он бывает обрезан или скрыт. Ломает форматирование (Telegram: жирный, спойлеры). Firefox этот вызов обрабатывает, но в списке действий узла его не объявляет ([SessionAccessibility.java](https://github.com/mozilla-firefox/firefox/blob/main/mobile/android/geckoview/src/main/java/org/mozilla/geckoview/SessionAccessibility.java)) |
| Буфер + `ACTION_PASTE` | Кладём текст в буфер, просим поле вставить | Почти везде, где есть «Вставить», включая GeckoView: там `ACTION_PASTE` объявлен у редактируемых узлов (тот же файл) | Затирает буфер пользователя. На Android 13+ система показывает всплывающее уведомление о копировании. Другие приложения и клавиатуры видят текст. Termux вставку отвергает |
| Своя клавиатура (IME) | Полноценный метод ввода | Работает везде, где вообще можно печатать | Пользователь должен переключать клавиатуру, а это противоречит модели Wispr (пузырь поверх своей клавиатуры) |

**Как выбирать запасной путь** (по опыту Ramblr и Wispr):

1. `commitText`, если редактор совпал с узлом и курсор прочитан. Сейчас у нас только этот путь.
2. Если соединения нет или курсор не читается, то `ACTION_SET_TEXT` по курсору, но только когда поле пустое или его текст удалось прочитать целиком. Иначе есть риск затереть содержимое.
3. Последний шаг — не вставлять, а положить текст в буфер (с пометкой «чувствительно», `ClipDescription.EXTRA_IS_SENSITIVE`) и показать кнопку «Вставить» на пузыре или в уведомлении, как Wispr. `ACTION_PASTE` без участия пользователя молча затирает его буфер.

Во всех случаях текст должен сохраняться в истории. У нас это уже сделано.

### 1.4. Почему текст не вставляется, хотя кнопка видна

Уточнение от 12 декабря 2026. После настройки HyperOS кнопка появляется во всех полях, включая Telegram и Firefox. В Telegram и Max вставка работает. Текст не вставляется в двух местах:

- **Firefox, открытый из виджета поиска:** курсор сразу стоит в адресной строке.
- **Чат в приложении YouDo.**

#### Как устроен путь вставки (по коду)

1. **Нажатие на кнопку** (`startHold()` в [DictationOverlayService.java](../../app/src/main/java/io/kskvoicetype/android/DictationOverlayService.java)). `captureEditor()` запоминает редактор: узел, соединение `AccessibilityInputConnection` и выделение. Если редактор не запомнился (`null`), запись всё равно идёт, но вставка заранее невозможна.
2. **Во время записи вставку отменяют четыре вещи:**
   - `onStartInput` или `onFinishInput` у встроенного метода ввода службы;
   - `onUpdateSelection`, если курсор сдвинулся или появился набор (composing);
   - событие `TYPE_VIEW_FOCUSED` от другого узла;
   - смена найденного поля в `setTarget()`.
3. **После отпускания кнопки** `insertFinal()` повторно сверяет поле и выделение и вызывает `commitText`. Android не сообщает, дошёл ли текст. Поэтому `final outcome=SENT` в логе значит «отправили», а не «текст появился в поле».

Где путь обрывается, и что видно в логах:

| № | Место в коде | Условие отказа | Строка в логе | Запасной способ |
|---|---|---|---|---|
| A | `captureEditor()` | Во время нажатия в поле идёт набор (`composing`) | `editor not captured reason=composing` | `commitText` сам фиксирует текущий набор ([документация](https://developer.android.com/reference/android/accessibilityservice/InputMethod.AccessibilityInputConnection)). Можно запоминать редактор и при наборе, а курсор сверять после него |
| B | `EditorTarget.capture()` | `getCurrentInputEditorInfo() == null`: служба не подключена к вводу этого поля | `KskEditorTarget: unavailable reason=no_editor` | `ACTION_SET_TEXT` по узлу (если текст поля читается целиком) или буфер + кнопка «Вставить» |
| C | там же | Пакет редактора ≠ пакет узла, или тип ввода — пароль | `unavailable reason=editor_mismatch` | Для чужих WebView и Custom Tabs пакеты бывают разными. Сверять по самому узлу (`isFocused`, `isEditable`), а не по пакету |
| D | `readSelection()` | Нет соединения | `unavailable reason=no_connection` | Как в B |
| E | там же | `getSurroundingText` вернул `null` | `unavailable reason=no_surrounding_text` | Как в B |
| F | там же | Смещение `offset < 0` | Отказа больше нет; было `unavailable reason=no_selection_offset` | **Исправлено, см. «Что сделано» ниже** |
| G | там же | В полученном тексте есть span с `SPAN_COMPOSING`, или позиции выделения вне текста | `unavailable reason=composing_span` / `selection_out_of_text` | Как в A |
| H | там же | Выделение из `getSurroundingText` ≠ выделение узла | `unavailable reason=selection_mismatch` | Доверять соединению: курсор берётся из него. Узел у WebView и Compose часто отдаёт `-1` или отстаёт |
| I | `onStartInput` / `onFinishInput` | Приложение перезапустило ввод в том же поле (`restarting = true`) или фокус ушёл | `KskMicOverlay: insertion canceled reason=input_started` / `input_finished` | Не отменять при `restarting == true` в том же пакете. При вставке брать **свежее** `getCurrentInputConnection()` и сверять поле |
| J | `onUpdateSelection` | Курсор сдвинулся или клавиатура начала набор | `insertion canceled reason=selection_changed` | Срабатывает и на автодополнение. Повторно читать выделение при вставке, а не отменять сразу |
| K | `onAccessibilityEvent`, `setTarget()`, `ACTION_CANCEL` | Фокус на другом узле, найдено другое поле, система отменила касание | `insertion canceled reason=view_focused` / `target_changed` / `action_cancel` | Только лог, чтобы видеть причину |
| L | `insertFinal()` | Нет редактора, есть набор, сменились режим микрофона или аудио | `insertion skipped reason=editor_or_microphone_unavailable` | Причина — выше по логу (A–H) |
| M | там же | Узел или выделение изменились с начала записи | `insertion skipped reason=editor_changed` / `focus_changed` | Повторно захватить редактор при вставке, если поле то же |
| N | `commitText` | Приложение приняло вызов, но текст не появился (старое соединение после перезапуска ввода, своя обёртка соединения) | `final outcome=SENT`, а текста нет | Прочитать `getSurroundingText` после вставки. Если текста нет — буфер + кнопка «Вставить» |

Строки лога для A, G и K добавлены 12 декабря 2026. Как их читать — в разделе «Как диагностировать на телефоне».

#### Какие поля отдают смещение `-1` (случай F)

- **Факт:** стандартная реализация `InputConnection.getSurroundingText` в Android передаёт offset `-1` ([InputConnection.java](https://github.com/aosp-mirror/platform_frameworks_base/blob/main/core/java/android/view/inputmethod/InputConnection.java)).
- **Факт:** `BaseInputConnection` (обычный `EditText`, значит и Telegram) переопределяет метод и отдаёт настоящий offset ([BaseInputConnection.java](https://github.com/aosp-mirror/platform_frameworks_base/blob/main/core/java/android/view/inputmethod/BaseInputConnection.java)).
- **Факт:** поля на страницах сайтов в Firefox (GeckoView) наследуют `BaseInputConnection` ([GeckoInputConnection.java](https://github.com/mozilla-firefox/firefox/blob/main/mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoInputConnection.java)). Chromium переопределяет метод через `TextInputState` ([ThreadedInputConnection.java](https://github.com/chromium/chromium/blob/main/content/public/android/java/src/org/chromium/content/browser/input/ThreadedInputConnection.java)), какой offset он отдаёт — не проверено.
- **Факт:** поля Jetpack Compose (`StatelessInputConnection`, `RecordingInputConnection` в [androidx](https://github.com/androidx/androidx/tree/androidx-main/compose/foundation/foundation/src/androidMain/kotlin/androidx/compose/foundation/text/input/internal)) реализуют `InputConnection` напрямую и этот метод не переопределяют.
- **Догадка, высокая вероятность:** в любом поле на Compose наш `readSelection()` всегда отказывает с `no_selection_offset`.

#### Что сделано для случая F

Прогон с логами на Poco X7 Pro (Android 17) 12 декабря 2026 подтвердил отказ `no_selection_offset` в адресной строке Firefox (`inputType=0x200011`) и в чате YouDo (`inputType=0x2c001`). В Telegram вставка работает, но узел и там отдаёт `getTextSelectionStart/End() == -1`, поэтому рассчитывать только на выделение узла нельзя.

Теперь `readSelection()` при `offset < 0` не отказывает, а определяет смещение так (поле `offsetSource` в логе):

| `offsetSource` | Когда | Что сверяется |
|---|---|---|
| `connection` | `SurroundingText` отдал смещение (обычный `EditText`, Telegram) | Как раньше: абсолютные позиции, текст вокруг курсора, выделение |
| `node` | Узел отдал выделение той же длины, и оно не раньше начала прочитанного куска | Абсолютные позиции: смещение вычислено из узла |
| `empty` | Узел не помог, окно текста пустое | Абсолютные позиции при смещении `0` |
| `unknown` | Всё остальное | Тот же узел, тот же текст вокруг курсора (по 32 символа с каждой стороны), то же относительное выделение |

Если узел отдаёт выделение другой длины или раньше начала куска, это по-прежнему отказ `selection_mismatch`.

При `unknown` `onUpdateSelection` отменяет вставку только при начале набора (composing): позиции из него сравнить не с чем. Сдвиг курсора ловит сверка перед `commitText`. **Остаточный риск:** если за время записи курсор переехал в место того же поля, где по 32 символа слева и справа совпадают дословно, сверка этого не заметит.

Проверка на Poco X7 Pro (Android 17), живой микрофон, 12 декабря 2026: пользователь подтвердил, что в адресной строке Firefox и в чате YouDo текст теперь вставляется. Какой `offsetSource` получился в этих полях, не установлено: в logcat этих строк уже не было.

#### Случай 1. Firefox из виджета поиска

Факты:

- **Факт:** виджет поиска открывает домашний экран Firefox с флагом «фокус в адресной строке» ([StartSearchIntentProcessor.kt](https://github.com/mozilla-firefox/firefox/blob/main/mobile/android/fenix/app/src/main/java/org/mozilla/fenix/home/intent/StartSearchIntentProcessor.kt), `focusOnAddressBar = true`; интент — [SearchWidgetIntents.kt](https://github.com/mozilla-firefox/firefox/blob/main/mobile/android/fenix/app/src/main/java/org/mozilla/fenix/widget/SearchWidgetIntents.kt)).
- **Факт:** в текущем Firefox поле адресной строки в режиме редактирования — поле Jetpack Compose (`BasicTextField`), а не `EditText` ([InlineAutocompleteTextField.kt](https://github.com/mozilla-firefox/firefox/blob/main/mobile/android/android-components/components/compose/browser-toolbar/src/main/java/mozilla/components/compose/browser/toolbar/ui/InlineAutocompleteTextField.kt), [BrowserEditToolbar.kt](https://github.com/mozilla-firefox/firefox/blob/main/mobile/android/android-components/components/compose/browser-toolbar/src/main/java/mozilla/components/compose/browser/toolbar/BrowserEditToolbar.kt)). Фокус ставится сразу при показе (`focusRequester.requestFocus()`).
- **Факт:** соединение ввода у этого поля обёрнуто в `AutocompleteInputConnection` (наследник `InputConnectionWrapper`). Обёртка переопределяет `getTextBeforeCursor`, `commitText`, `setComposingText` и другие методы, но не `getSurroundingText`. Вызов уходит в соединение Compose, которое этот метод тоже не переопределяет (см. выше).
- **Факт:** стандартная реализация `getSurroundingText` в Android возвращает `offset = -1` ([InputConnection.java](https://github.com/aosp-mirror/platform_frameworks_base/blob/main/core/java/android/view/inputmethod/InputConnection.java)).

Какое из полей Firefox показывает на этом экране, на телефоне не проверялось. Включён ли Compose-тулбар по умолчанию, по коду установить не удалось. Поэтому **самая вероятная причина — F** (`no_selection_offset`), это догадка с высокой вероятностью.

Другие кандидаты:

- **I.** Compose и автодополнение Firefox часто перезапускают ввод, отсюда `input_started`.
- **J.** Автодополнение сдвигает выделение, отсюда `selection_changed`.
- **B.** Поле получило фокус в момент запуска приложения, до того как служба подключилась к вводу, отсюда `no_editor`.

Запасной путь для F: при `offset == -1` взять позицию курсора из `node.getTextSelectionStart/End()` и сверить с длиной текста до курсора из того же `SurroundingText`. Если совпадает, вставлять через `commitText`. Если узел не отдаёт выделение (`-1`), вставлять только в пустое поле или предлагать буфер.

**Догадка:** обычные поля на страницах сайтов в Firefox (GeckoView) должны работать. Их соединение наследует `BaseInputConnection` и отдаёт настоящее смещение ([GeckoInputConnection.java](https://github.com/mozilla-firefox/firefox/blob/main/mobile/android/geckoview/src/main/java/org/mozilla/geckoview/GeckoInputConnection.java)). Это стоит проверить отдельно от адресной строки.

#### Случай 2. Чат в YouDo

Исходников YouDo нет, на чём сделан чат — неизвестно. Возможные варианты и чего от них ждать:

| На чём сделан чат | Ожидаемая причина | Строка в логе |
|---|---|---|
| Jetpack Compose | F: смещение `-1` | `no_selection_offset` |
| WebView (чат как веб-страница) | C или H: другой пакет редактора или выделение узла `-1` | `editor_mismatch` / `selection_mismatch` |
| Своё поле со своим `InputConnection` (React Native, Flutter) | E, F или N | `no_surrounding_text` / `no_selection_offset` / `SENT` без текста |
| Чат перезапускает ввод при каждом изменении (счётчик символов, «печатает…») | I | `input_started` |

Что это за поле, покажут `dumpsys input_method` (поле `packageName`, `inputType`) и класс узла в `uiautomator dump`. Команды — в разделе «Как диагностировать на телефоне».

#### Почему в Telegram и Max работает

**Факт:** поле Telegram — наследник `EditText` ([EditTextCaption.java](https://github.com/DrKLO/Telegram/blob/4a0740dc2a41e53bbb563eee9dafdcf3999bb8d7/TMessagesProj/src/main/java/org/telegram/ui/Components/EditTextCaption.java)), его соединение — `BaseInputConnection` с настоящим смещением. **Догадка:** у Max, скорее всего, тоже обычный `EditText`. Отсюда правило: всё, что не `EditText`, нужно проверять отдельно.

### 1.5. Появление кнопки

После настройки HyperOS (автозапуск, без ограничений питания, закрепление в недавних) кнопка появляется во всех полях. Причина прежних сбоев описана в [docs/history/poco-focus.md](../history/poco-focus.md). Небольшое улучшение на будущее: в `findTarget()` использовать `findFocus(FOCUS_INPUT)` самой службы, а не `getRootInActiveWindow().findFocus(...)`. При наших флагах поиск идёт по всем окнам, а не только по «активному» ([AccessibilityService.findFocus](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService#findFocus(int))).

### 1.6. Правила Google Play

**Факты** из [правил Google Play по AccessibilityService API](https://support.google.com/googleplay/android-developer/answer/10964491):

- `isAccessibilityTool="true"` можно ставить только приложениям, созданным в первую очередь для людей с ограниченными возможностями. Голосовой ввод для людей с нарушениями моторики в правилах прямо назван примером такого инструмента. Голосовой ассистент общего назначения — нет. У нас стоит `false`, и для диктовки общего назначения это правильно.
- Приложение без статуса инструмента доступности должно:
  - показать заметное раскрытие внутри приложения в обычном сценарии (не в настройках и не только в политике конфиденциальности): какие данные читаются и зачем;
  - получить явное согласие кнопкой;
  - заполнить декларацию в Play Console;
  - записать видео: раскрытие, согласие, отказ и основную функцию.
- Автономное планирование и выполнение действий через службу запрещено. Вставка продиктованного текста по нажатию пользователя под запрет не попадает.
- **Факт** ([AccessibilityServiceInfo](https://developer.android.com/reference/android/accessibilityservice/AccessibilityServiceInfo)): при `isAccessibilityTool=false` система через какое-то время сама напоминает пользователю о доступе. Wispr прямо пишет, что не может это отключить.

**Что это значит для проекта:** на экране включения службы в `MainActivity` нужен отдельный экран раскрытия с кнопками «Согласен» и «Не сейчас» перед переходом в системные настройки. Текст должен объяснять: служба читает только поле в фокусе и его окружение, чтобы показать кнопку и вставить текст. Лицензия tinyasr — GPL-3.0, это нужно учесть до публикации ([README tinyasr](https://github.com/dkaraush/tinyasr/blob/e4faba513ab85def7327b09df39feb0edb06e3d6/README.md)).

---

## Часть 2. Язык в tinyasr и в Telegram

### 2.1. API tinyasr на ревизии `e4faba5`

`Session::new(models, langs, Options)` ([session.rs#L90-L94](https://github.com/dkaraush/tinyasr/blob/e4faba513ab85def7327b09df39feb0edb06e3d6/src/session.rs#L90-L94)):

- `langs` — коды разрешённых языков. Один код фиксирует язык. При нескольких **каждый** проход с полным контекстом выполняется на каждом языке, и побеждает тот, где средняя лог-вероятность токенов выше. Стоимость растёт пропорционально числу языков ([lib.rs `allowed`, `full`](https://github.com/dkaraush/tinyasr/blob/e4faba513ab85def7327b09df39feb0edb06e3d6/src/lib.rs#L76-L214)). Пустой список или неизвестные коды означают все языки модели.

`Options` ([lib.rs#L217-L238](https://github.com/dkaraush/tinyasr/blob/e4faba513ab85def7327b09df39feb0edb06e3d6/src/lib.rs#L217-L238)):

| Поле | Смысл | По умолчанию |
|---|---|---|
| `start_lang` | С какого языка начинать при нескольких. Пусто или не разрешён — первый разрешённый | `""` |
| `clock` | Монотонные часы. По ним повторные декодирования разносятся так, чтобы занимать не больше ~1/3 реального времени | `None` (время оценивается как `decode_rtf` × длина аудио) |
| `decode_rtf` | Оценка скорости без часов | `0.1` |
| `beam` | Ширина beam search в проходе с полным контекстом. Потоковый текст всегда жадный | `4` (`DEFAULT_BEAM`) |
| `low_cpu` | Экономный режим: в середине фразы beam = 1, проверка конца фразы реже и по меньшему окну | `false` |

Потоки задаются не в сессии, а на моделях: `Models::set_threads(n)`. Дополнительные потоки наследуют привязку к ядрам от вызывающего потока ([lib.rs](https://github.com/dkaraush/tinyasr/blob/e4faba513ab85def7327b09df39feb0edb06e3d6/src/lib.rs), [tinyasr.h](https://github.com/dkaraush/tinyasr/blob/e4faba513ab85def7327b09df39feb0edb06e3d6/include/tinyasr.h)).

События ([lib.rs#L96-L112](https://github.com/dkaraush/tinyasr/blob/e4faba513ab85def7327b09df39feb0edb06e3d6/src/lib.rs#L96-L112)):

| Событие | Смысл |
|---|---|
| `Commit(words)` | Окончательные слова, дописываются в конец, больше не меняются |
| `Partial { open, tail }` | Неокончательные слова, **заменяют** предыдущий `Partial`. `open` — из повторного декодирования открытой фразы с полным контекстом, стабильнее. `tail` — свежий хвост из потокового прохода, наименее надёжный |
| `Replace(words)` | Только при `finish()` и только если загружена модель абзацев tinypar: заменяет все закоммиченные слова отформатированными. У нас tinypar не загружается, поэтому события не будет |
| `Language(code)` | Только при нескольких языках: распознаватель переключился, дальше слова идут на этом языке |
| `Eou { at, p }` | Диагностика: вероятность конца реплики на паузе. `p > 0.5` — фраза закончена |

Наш `Transcript::apply` в [native/src/lib.rs](../../native/src/lib.rs) обрабатывает эти события правильно.

### 2.2. Почему с `["ru"]` английские слова всё равно возможны

**Факт** ([model.rs#L993](https://github.com/dkaraush/tinyasr/blob/e4faba513ab85def7327b09df39feb0edb06e3d6/src/model.rs#L993), [model.rs#L1517-L1530](https://github.com/dkaraush/tinyasr/blob/e4faba513ab85def7327b09df39feb0edb06e3d6/src/model.rs#L1517-L1530)): у каждого языка модели свой выходной словарь: **общий блок + английский блок + собственный блок языка**. Исключение — только если в файле модели `first_block_all = 0`, как у `fr-de`. Буквы, которые «принадлежат» другому языку модели (например, украинская `ґ`), из словаря русского исключаются.

Вывод: сессия только с `ru` уже умеет писать латиницей («pull request», «Java»). Английский в списке языков для этого не нужен. Именно поэтому текущая настройка проекта — правильная основа.

### 2.3. Откуда английские первые гипотезы в режиме ru+en

**Факт** ([session.rs#L353-L361](https://github.com/dkaraush/tinyasr/blob/e4faba513ab85def7327b09df39feb0edb06e3d6/src/session.rs#L353-L361)): при нескольких языках каждое повторное декодирование выполняется на каждом языке. Если выиграл другой язык, сессия переключается на него и перезапускает потоковый проход с начала открытой фразы.

**Догадка:** на первых долях секунды и на фразах с терминами средняя уверенность английского прохода бывает выше. Сессия уходит в `en`, и хвост потока тоже идёт по-английски, пока следующее декодирование не вернёт `ru`. `start_lang` влияет только на старт, выбор на каждом декодировании он не закрепляет. В API нет «веса» или «приоритета» языка. Поэтому вариант «ru основной, en разрешён, без английских первых гипотез» средствами самого tinyasr не получить. Можно только не включать `en`: английские слова при этом всё равно пишутся, см. 2.2.

### 2.4. Как это делает Telegram (13.4.6)

| Что | Как в Telegram | Ссылка |
|---|---|---|
| Выбор языка | Отдельная модель определения языка **tinylid** (~4,4 МБ). Когда tinylid уверен, tinyasr запускается **с одним языком** | [DictationLid.java](https://github.com/DrKLO/Telegram/blob/4a0740dc2a41e53bbb563eee9dafdcf3999bb8d7/TMessagesProj/src/main/java/org/telegram/ui/Dictation/DictationLid.java), [`routeFor` в DictationAsr.java#L871-L874](https://github.com/DrKLO/Telegram/blob/4a0740dc2a41e53bbb563eee9dafdcf3999bb8d7/TMessagesProj/src/main/java/org/telegram/ui/Dictation/DictationAsr.java#L871-L874) |
| Порог уверенности tinylid | Меньше 1 с речи — не решает. До 2 с — 85 %, до 5 с — 75 %, до 10 с — 60 %, дальше — 50 %. Смена уже выбранного языка — только при 80 % | [DictationLid.java#L305-L320](https://github.com/DrKLO/Telegram/blob/4a0740dc2a41e53bbb563eee9dafdcf3999bb8d7/TMessagesProj/src/main/java/org/telegram/ui/Dictation/DictationLid.java#L305-L320) |
| Если tinylid не уверен | Несколько языков с вероятностью от 10 %, по убыванию. На слабых устройствах оставляют **только первый** | [`routeAmong` DictationAsr.java#L915-L948](https://github.com/DrKLO/Telegram/blob/4a0740dc2a41e53bbb563eee9dafdcf3999bb8d7/TMessagesProj/src/main/java/org/telegram/ui/Dictation/DictationAsr.java#L915-L948), [DictationRecognizer.java#L342-L346](https://github.com/DrKLO/Telegram/blob/4a0740dc2a41e53bbb563eee9dafdcf3999bb8d7/TMessagesProj/src/main/java/org/telegram/ui/Dictation/DictationRecognizer.java#L342-L346) |
| Английский на клавиатуре | Английский учитывается, только если это **единственный** язык клавиатуры («он есть почти в каждой клавиатуре рядом с реальным языком») | [Dictation.java#L28-L44](https://github.com/DrKLO/Telegram/blob/4a0740dc2a41e53bbb563eee9dafdcf3999bb8d7/TMessagesProj/src/main/java/org/telegram/ui/Dictation/Dictation.java#L28-L44) |
| Соседние языки модели | При клавиатуре en+ru модель en-ru-uk не включает `uk` | [`allowed` DictationAsr.java#L855-L867](https://github.com/DrKLO/Telegram/blob/4a0740dc2a41e53bbb563eee9dafdcf3999bb8d7/TMessagesProj/src/main/java/org/telegram/ui/Dictation/DictationAsr.java#L855-L867) |
| Ручной выбор | Если пользователь выбрал язык вручную, используется только он, без автоопределения | [DictationAsr.java#L436-L458](https://github.com/DrKLO/Telegram/blob/4a0740dc2a41e53bbb563eee9dafdcf3999bb8d7/TMessagesProj/src/main/java/org/telegram/ui/Dictation/DictationAsr.java#L436-L458) |
| `start_lang` | Первый язык маршрута | [DictationAsr.java#L1326-L1328](https://github.com/DrKLO/Telegram/blob/4a0740dc2a41e53bbb563eee9dafdcf3999bb8d7/TMessagesProj/src/main/java/org/telegram/ui/Dictation/DictationAsr.java#L1326-L1328) |
| `beam` | 4 на мощных устройствах, 2 на средних и слабых | [DictationAsr.java#L1881-L1890](https://github.com/DrKLO/Telegram/blob/4a0740dc2a41e53bbb563eee9dafdcf3999bb8d7/TMessagesProj/src/main/java/org/telegram/ui/Dictation/DictationAsr.java#L1881-L1890) |
| `low_cpu` | Включён везде, кроме мощных устройств | там же, строка 1328 |
| `clock` | Передаются монотонные часы | [tinyasr_jni.c#L156-L159](https://github.com/DrKLO/Telegram/blob/4a0740dc2a41e53bbb563eee9dafdcf3999bb8d7/TMessagesProj/jni/tinyasr_jni.c#L156-L159) |
| Потоки | Поток распознавания привязан к большим ядрам (`sched_setaffinity` по `cpu_capacity`). Потоков столько, сколько больших ядер, но не больше 4. Маленькие ядра не используются никогда | [tinyasr_jni.c#L40-L100](https://github.com/DrKLO/Telegram/blob/4a0740dc2a41e53bbb563eee9dafdcf3999bb8d7/TMessagesProj/jni/tinyasr_jni.c#L40-L100) |
| Показ гипотез | Текст = закоммиченные слова + `open` + `tail`. «Стабильной» частью считается committed + `open`, хвост `tail` в черновик не входит. Событие `language` меняет подпись языка на кнопке | [DictationAsr.java#L1432-L1458](https://github.com/DrKLO/Telegram/blob/4a0740dc2a41e53bbb563eee9dafdcf3999bb8d7/TMessagesProj/src/main/java/org/telegram/ui/Dictation/DictationAsr.java#L1432-L1458), [DictationRecognizer.java#L281-L291](https://github.com/DrKLO/Telegram/blob/4a0740dc2a41e53bbb563eee9dafdcf3999bb8d7/TMessagesProj/src/main/java/org/telegram/ui/Dictation/DictationRecognizer.java#L281-L291) |

Главное: Telegram сам не держит ru+en в одной сессии, когда язык известен. Режим с несколькими языками у него — временная мера, пока tinylid не уверен. Английский как язык клавиатуры он сознательно отбрасывает.

### 2.5. Сравнение с `native/src/lib.rs` и предложения

| Параметр | У нас | Telegram | Предложение | Риск |
|---|---|---|---|---|
| Языки | `&["ru"]` | Один язык после tinylid | **Оставить `["ru"]`**. Английские термины латиницей уже доступны (2.2) | Нет |
| `start_lang` | `"ru"` | Первый язык маршрута | Оставить. При одном языке ни на что не влияет | Нет |
| `beam` | `4` | 4 на мощных, 2 на остальных | Оставить 4 для Poco X7 Pro. Для слабых устройств — 2 или `low_cpu` | Низкий: на слабом телефоне beam 4 даёт задержку, а не ошибки |
| `clock` | Не задан | Монотонные часы | **Передать** `clock: Some(Box::new(...))` с `Instant`. Повторные декодирования тогда разносятся по фактическому времени, а не по оценке `decode_rtf = 0.1` | Низкий: меняется только частота перерасчётов. На медленном телефоне черновик станет обновляться реже, но без отставания |
| `low_cpu` | `false` | `true` на не-мощных | Включать по классу устройства, если появятся жалобы на нагрев или задержку | Низкий, качество в середине фразы чуть ниже (жадный поиск) |
| Потоки | `THREADS = 4` без привязки | Большие ядра, не больше 4, с привязкой | Привязать поток распознавания к большим ядрам и брать их число, по образцу tinyasr.h | Средний: нужен код на C или Rust с `sched_setaffinity`. Выигрыш до ~4× на телефонах, где планировщик держит поток на маленьком ядре |
| Черновик | committed + `open` + `tail` | То же, но `tail` помечен как нестабильный | Можно показывать `tail` бледнее. Вставляется в поле всё равно только финал | Нет |
| tinypar (абзацы) | Не загружается | Загружается для голосовых сообщений | Не нужно для коротких диктовок | — |

Если позже понадобится автоопределение языка, правильный путь — как в Telegram: отдельный **tinylid** ([models/tinylid.bin.gz](https://github.com/dkaraush/tinyasr/tree/e4faba513ab85def7327b09df39feb0edb06e3d6/models)) выбирает один язык. Вариант `["ru","en"]` не подходит. Для задачи «только русский» это не нужно.

---

## Как диагностировать на телефоне

Нужен компьютер с `adb` и телефон по USB с включённой отладкой.

1. Очистить журнал и начать запись только наших тегов:

```bash
adb logcat -c
```

```bash
adb logcat -v time -s KskMicOverlay:V KskEditorTarget:V KskMicCapture:V KskMicAsr:I AndroidRuntime:E | tee ksk-insert.log
```

2. Воспроизвести один случай: открыть Firefox из виджета, нажать и удерживать кнопку, сказать фразу, отпустить. Затем отдельно — чат YouDo. Между случаями в журнале оставить заметку:

```bash
adb shell log -t KskMicOverlay "=== case firefox-widget ==="
```

3. Пока поле в фокусе, записать, какой редактор видит система: пакет, `inputType`, `fieldId`, перезапуски ввода.

```bash
adb shell dumpsys input_method | grep -E "packageName|inputType|fieldId|mCurEditorInfo|restart" | head -20
```

4. Если нужно знать класс поля (EditText, Compose, WebView), снять дерево экрана. Для поля Compose класс обычно `android.widget.EditText` без id, для WebView — узлы внутри `android.webkit.WebView`.

```bash
adb shell uiautomator dump /sdcard/ui.xml && adb pull /sdcard/ui.xml
```

5. Как читать журнал. Продиктованный текст и текст поля в эти строки не пишутся: только длины, позиции, пакеты, типы полей и причины. Запись `captured=[offset=0 sel=5..5 len=5]` значит: смещение прочитанного куска, выделение внутри него и его длина.

Ход одной диктовки: `input started` (поле получило фокус) → удержание → `released` (кнопку отпустили) → `recognized length=…` → `recheck …` → `commit length=…` → `final outcome=…` → через 300 мс `after commit …`.

| Что в журнале (`KskMicOverlay`) | Когда пишется | Причина (буква из таблицы в 1.4) |
|---|---|---|
| `input started restarting=… package=… fieldId=… inputType=…` | Система начала ввод в поле | Справка; во время диктовки — I |
| `input finished package=… fieldId=… inputType=…` (или `info=none`) | Ввод в поле закончен | То же |
| `hold ignored reason=no_target` | Удержание есть, а подходящего поля нет | Запись не началась |
| `blocked reason=record_audio` / `mode_disabled` / `audio_mode` | Запись не началась | Нет разрешения, выключен режим диктовки, идёт звонок |
| `editor not captured reason=composing` | В поле набор в момент нажатия | A |
| `insertion canceled reason=<причина>` | Вставка запрещена во время записи. Причины: `input_started`, `input_finished`, `view_focused package=… class=…`, `target_changed next …`, `action_cancel`, `pointer_down`, `audio_mode mode=…`, `screen_off`, `config_changed`, `service_interrupt`, `destroy`, `new_hold` | I, K |
| `insertion canceled reason=selection_changed captured=[…] old=… new=… composing=… candidates=…` | Курсор сдвинулся или начался набор | J |
| `draft hidden reason=…` | Плашку убрала отмена (причины те же) или для неё нет места (`no_space`) | — |
| `press canceled reason=…` | Нажатие отменено до начала записи | K |
| `focus unavailable root=… package=… class=… editable=… …` (или `node=none`) | Во время диктовки подходящее поле пропало из фокуса | K, M |
| `recognized length=… failed=… draftShown=…` | Распознавание закончилось. `length=0` — текста нет, плашка убирается сразу. Иначе при `draftShown=true` она гаснет через 1,8 с сама | `failed=true` — ошибка записи или распознавания |
| `insertion skipped reason=editor_or_microphone_unavailable editor=… composing=… serviceActive=… permission=… audioMode=…` | Отказ перед вставкой | L; при `editor=false` причина выше по журналу (A–H) |
| `insertion skipped reason=editor_changed` / `focus_changed …` | Поле или курсор изменились за время записи | M |

| Что в журнале (`KskEditorTarget`) | Когда пишется | Причина |
|---|---|---|
| `unavailable reason=no_editor` / `no_connection` / `no_surrounding_text` | Служба не подключена к вводу поля | B, D, E |
| `unavailable reason=editor_mismatch editorPackage=… nodePackage=… inputType=…` | Другой пакет редактора (WebView, Custom Tabs) или тип ввода | C |
| `unavailable reason=composing_span span=… len=…` / `selection_out_of_text sel=… len=…` | В тексте идёт набор или выделение вне куска | G |
| `unavailable reason=selection_mismatch connection=[…] nodeSelection=…` | Узел отдаёт другое выделение | H |
| `offsetSource=connection\|node\|empty\|unknown` внутри `captured=[…]`, `current=[…]`, `after commit` | Откуда взято смещение; при `unknown` `offset=-1` и `expectedCursor=unknown` | F |
| `recheck sameNode=… captured=[…] current=[…] sameText=… nodeSelection=…` | Сверка перед вставкой | M, если что-то отличается |
| `after commit inserted=true …` | Текст стоит перед курсором | Вставка дошла |
| `after commit inserted=false committedLength=… offset=… sel=… len=… expectedCursor=…` | Текста перед курсором нет | N, если курсор (`offset` + начало `sel`) и `len` не выросли. Приложение могло и само изменить текст: проверь на глаз |
| `after commit reason=no_surrounding_text` или `after commit check failed` | Старое соединение уже не отвечает | N под вопросом: проверь поле на глаз |

`final outcome=HISTORY_ONLY` значит: текст сохранён, но не отправлен. Причина — в строках `insertion canceled` или `insertion skipped`, в `failed=true` или в отсутствии строки `released` перед `recognized`. `final outcome=SENT` значит только «отправили»: дошёл ли текст, показывает `after commit`.

---

## Что предлагаю сделать в проекте

1. **Снять логи на телефоне** по разделу «Как диагностировать на телефоне»: Firefox из виджета, чат YouDo и для сравнения Telegram. Сначала добавить строки лога в тихие места (A, G, K в таблице 1.4) и в `onStartInput` (`restarting`, `info.packageName`). Риск нулевой, без этого причины не различить.
2. **Сверка курсора при `offset == -1`** (случай F, самая вероятная причина для Firefox и полей на Compose). В `readSelection()` брать позицию из `node.getTextSelectionStart/End()` и сверять с длиной текста до курсора. Если узел выделение не отдаёт, вставлять только в пустое поле. Риск низкий: вставка идёт тем же `commitText` в то же соединение. **Сделано**, см. «Что сделано для случая F».
3. **Не отменять вставку при перезапуске ввода в том же поле** (случай I). В `onStartInput` учитывать `restarting` и пакет. В `insertFinal()` брать свежее `getCurrentInputConnection()` и проверять, что поле то же. Риск средний: нужно не вставить текст в другое поле. Проверки узла и выделения остаются.
4. **Запасной путь, как у Wispr** (случаи B–E, N). Если прямая вставка невозможна, положить текст в буфер с `EXTRA_IS_SENSITIVE` и показать на пузыре кнопку «Вставить» или уведомление. История уже есть. Риск низкий: буфер меняется только по видимому действию.
5. **Проверка после вставки** (случай N): прочитать `getSurroundingText` и убедиться, что текст появился. Иначе — запасной путь из п. 4. Риск низкий.
6. **`findFocus(FOCUS_INPUT)` самой службы** вместо `getRootInActiveWindow().findFocus(...)`. Риск низкий.
7. **Передать `clock` в `Options`** в `native/src/lib.rs`. Риск низкий.
8. **Привязать поток распознавания к большим ядрам**, как Telegram. Риск средний, нужен замер на Poco до и после.
9. **Экран раскрытия и согласия** для службы специальных возможностей — до публикации в Google Play.
10. **Язык не менять:** `["ru"]`, `start_lang: "ru"`, `beam: 4`. Режим ru+en не возвращать. Автоопределение, если понадобится, — через tinylid, как в Telegram.
