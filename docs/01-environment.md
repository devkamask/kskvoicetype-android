# Задача 1. Подготовить Android-стенд

**Статус — выполнено 8 декабря 2026.** На этом Windows 11 виртуальный телефон прошёл две холодные загрузки и ответил на запросы ADB. Физический телефон для проверки не использовался.

## Фактическое окружение на 8 декабря 2026

- Windows 11 26H2, сборка `26300.9974`, архитектура x64. Процессор Intel Core i5-1135G7, 15,7 ГиБ оперативной памяти. До установки на диске C: было свободно около 72 ГиБ.
- SDK установлен в `C:\Users\kamask\AppData\Local\Android\Sdk`. Пользовательская переменная `ANDROID_HOME` указывает на этот каталог. В пользовательский `Path` добавлены его подкаталоги `platform-tools`, `emulator` и `cmdline-tools\latest\bin`.
- `JAVA_HOME` указывает на `C:\Program Files\BellSoft\LibericaJDK-25-Full\`. Команда `java -version` показала BellSoft Liberica JDK Full `25.0.2+12-LTS`, 64-bit. Команда `java --list-modules` показала встроенные JavaFX-модули версии `25.0.2`, в том числе `javafx.controls`, `javafx.fxml` и `javafx.graphics`.
- На этой Java проверены `sdkmanager --version` и `avdmanager list device -c`. Для запуска Gradle на Java 25 официальная поддержка начинается с Gradle `9.1.0`. Конкретную связку Gradle, AGP и JDK проверит сборка в задаче 2. [Матрица совместимости Gradle](https://docs.gradle.org/current/userguide/compatibility.html)

| Компонент | Версия |
| --- | --- |
| Android SDK Command-line Tools | 22.0 |
| Android SDK Platform-Tools | 37.0.3, ADB 1.0.41, сборка `16887417` |
| Android SDK Platform | Android 16, API 36, ревизия 2 |
| Android SDK Build-Tools | 36.0.0 |
| Android Emulator | 37.3.10.0, сборка `16970787` |
| Системный образ Google APIs | Android 16, API 36, `x86_64`, ревизия 7 |

Команда `Get-Command adb, emulator, sdkmanager` в новом PowerShell с сохранёнными переменными проверяет, откуда запускаются инструменты. Установленные пакеты показывает `sdkmanager --list_installed`.

## Аппаратное ускорение

`systeminfo.exe` обнаружил запущенный гипервизор. DISM показал `HypervisorPlatform: Disabled`. Команда `dism.exe /Online /Enable-Feature /FeatureName:HypervisorPlatform /All /NoRestart /English` вернула `Error: 50` и `The operation is complete but HypervisorPlatform feature was not enabled.` В журнале DISM записан `0x80070032`. Windows отметила ожидающую перезагрузку в `Component Based Servicing\RebootPending`.

Фактический результат проверки эмулятора `emulator -accel-check`:

```text
accel:
0
WHPX(10.0.26300) is installed and usable.
accel
```

При обеих загрузках в журнале появилось `Windows Hypervisor Platform accelerator is operational`. Проверку завершили без перезагрузки Windows.

Для будущих проверок диктовки у окна эмулятора открой **⋯ → Microphone** и включи **Virtual microphone uses host audio input**. В некоторых версиях пункт называется **Enable Host Microphone Access**. [Настройки микрофона эмулятора](https://developer.android.com/studio/run/emulator-extended-controls?hl=en)

## Команды установки

Command-line Tools взяты с Android Developers. Архив `commandlinetools-win-15859902_latest.zip` перед распаковкой сверен по SHA-256 `90ae805d20434428bffcb699c290860f19bb5f66a67e6b330067e3de801fb04a`. Каталоги `bin` и `lib` из архива размещены под `cmdline-tools\latest`. [Официальные загрузки](https://developer.android.com/studio/)

Пакеты для стенда устанавливаются из стабильного канала. При первом запуске `sdkmanager` предложит принять лицензии выбранных пакетов. [Справка по sdkmanager](https://developer.android.com/tools/sdkmanager)

```powershell
sdkmanager --channel=0 --install 'platform-tools' 'platforms;android-36' 'build-tools;36.0.0' 'emulator' 'system-images;android-36;google_apis;x86_64'
sdkmanager --list_installed
```

Эмулятор установил `sdkmanager`. Для остальных пакетов использованы официальные архивы Google со сверкой по каталогу SDK. Образ `x86_64-36_r07.zip` сверён по SHA-1 `c6bf44bdcd885bb902b4ba752d111a073ad7a817`, указанному для этого файла в каталоге Google. После установки `sdkmanager --list_installed` увидел все пакеты.

Создано устройство `KskVoiceType_API36` с профилем Pixel 8 и образом `system-images;android-36;google_apis;x86_64`. Конфигурация и данные AVD находятся в `C:\Users\kamask\.android\avd\KskVoiceType_API36.ini` и `C:\Users\kamask\.android\avd\KskVoiceType_API36.avd`. Команда создания на чистом стенде:

```powershell
avdmanager create avd --name KskVoiceType_API36 --package 'system-images;android-36;google_apis;x86_64' --device pixel_8
```

## Приёмка

В новом PowerShell проверь инструменты и запусти AVD. Ключ `-no-snapshot-load` даёт холодную загрузку Android.

```powershell
adb version
emulator -accel-check
emulator -list-avds
emulator -avd KskVoiceType_API36 -no-snapshot-load
```

Во втором PowerShell проверь устройство и свойства загруженной системы. Если номер отличается от `emulator-5554`, возьми его из первой колонки `adb devices -l`.

```powershell
adb devices -l
adb -s emulator-5554 shell getprop sys.boot_completed
adb -s emulator-5554 shell getprop ro.build.version.sdk
adb -s emulator-5554 shell getprop ro.product.cpu.abi
```

Успешная проверка даёт состояние `device`, `sys.boot_completed=1`, API `36` и ABI `x86_64`. Дождись значения `1`, потому что ADB может подключиться ещё во время загрузки Android. Для повторной проверки закрой AVD командой `adb -s emulator-5554 emu kill`, снова запусти эмулятор и повтори команды ADB.

## Фактические результаты ADB

В обоих прогонах использована команда `emulator -avd KskVoiceType_API36 -port 5554 -no-window -no-snapshot -gpu swiftshader`. Она запускает эмулятор без окна, отключает загрузку и сохранение снапшотов и использует программный рендеринг. Ускорение виртуальной машины подтверждено отдельно по журналу WHPX.

| Прогон | ADB | `sys.boot_completed` | Android / API | ABI | До загрузки |
| --- | --- | --- | --- | --- | --- |
| Первый | `emulator-5554 device` | `1` | 16 / 36 | `x86_64` | 100,8 с |
| Повторный | `emulator-5554 device` | `1` | 16 / 36 | `x86_64` | 56,3 с |

Между прогонами эмулятор остановлен через `adb -s emulator-5554 emu kill`. Перед повторным запуском ADB больше не показывал устройство, а порты `5554` и `5555` освободились. Идентификаторы из `adb -s emulator-5554 shell cat /proc/sys/kernel/random/boot_id` различались. После второго прогона AVD тоже закрыт.
