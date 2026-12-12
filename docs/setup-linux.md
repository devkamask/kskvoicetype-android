# Подготовка Linux-машины к сборке

Проверено 12 декабря 2026 на Ubuntu 24.04.5 LTS (x86_64, Lubuntu в VMware, 4 потока, 7,7 ГиБ памяти). Эмулятор и системные образы не ставились: проверка идёт на телефоне по USB.

## Что установлено

| Компонент | Версия | Где |
| --- | --- | --- |
| BellSoft Liberica JDK | `25.0.2+12-LTS` (другую `app/build.gradle` не примет) | `~/.local/opt/jdk-25.0.2` |
| Android SDK Command-line Tools | 22.0 | `~/Android/Sdk/cmdline-tools/latest` |
| Platform-Tools (ADB) | 37.0.3 | `~/Android/Sdk/platform-tools` |
| Platform, Build-Tools | `android-36`, `36.0.0` | `~/Android/Sdk` |
| NDK | `28.2.13676358` (r28c) | `~/Android/Sdk/ndk/28.2.13676358` |
| rustup | 1.29.3 | `~/.cargo`, `~/.rustup` |
| Rust | 1.100.1 с целями `x86_64-linux-android`, `aarch64-linux-android` | из `rust-toolchain.toml` |
| PowerShell | 7.6.11 | `~/.local/opt/pwsh-7.6.11`, ссылка `~/.local/bin/pwsh` |
| Gradle | 9.2.0 | через wrapper, `~/.gradle` |

Из стандартной системы нужны `git`, `curl`, `unzip`, `tar` и `libc6-dev`.

## Шаги с sudo

Выполняются в своём терминале. `build-essential` нужен только для `cargo test` (линковщик хоста), сборке APK он не требуется.

```bash
sudo apt install -y build-essential
```

Доступ adb к телефонам Xiaomi/Poco (USB vendor `2717`):

```bash
echo 'SUBSYSTEM=="usb", ATTR{idVendor}=="2717", MODE="0660", GROUP="plugdev", TAG+="uaccess"' | sudo tee /etc/udev/rules.d/51-android.rules && sudo udevadm control --reload-rules && sudo udevadm trigger
```

Пользователь должен быть в группе `plugdev` (проверка: `id`). Если его там нет: `sudo usermod -aG plugdev "$USER"` и войти в систему заново.

## Установка без sudo

Большие загрузки на этой машине обрывались (`Premature EOF`), поэтому все архивы качаются `curl` с докачкой и сверяются по контрольной сумме. Если команда оборвалась, запусти её ещё раз. Выполнять в пустом временном каталоге.

```bash
curl -fL --retry 5 -C - -o jdk.tar.gz 'https://github.com/bell-sw/Liberica/releases/download/25.0.2+12/bellsoft-jdk25.0.2+12-linux-amd64.tar.gz'
curl -fL --retry 5 -C - -o clt.zip https://dl.google.com/android/repository/commandlinetools-linux-15859902_latest.zip
curl -fL --retry 5 -C - -o pwsh.tar.gz https://github.com/PowerShell/PowerShell/releases/download/v7.6.11/powershell-7.6.11-linux-x64.tar.gz
curl -fL --retry 5 -C - -o ndk.zip https://dl.google.com/android/repository/android-ndk-r28c-linux.zip
curl -fL --retry 5 -C - -o rustup-init https://static.rust-lang.org/rustup/dist/x86_64-unknown-linux-gnu/rustup-init
```

```bash
sha1sum -c <<'EOF'
3d75b4fc50c6c70a9dffa63b035d9e2049913131  jdk.tar.gz
040d3996a65543d22ec4bf73e4c37aa37a8d4af4  clt.zip
a7b54a5de87fecd125a17d54f73c446199e72a64  ndk.zip
EOF
sha256sum -c <<'EOF'
8c0150127a24e1d2058b725d205fde9c64217934f9ff7bb1b5e14ccc68a2d798  pwsh.tar.gz
b1c8cb14e30889e7e2999e6b69e62d9e9b9ffc0f4df8180564d306d9680e6c55  rustup-init
EOF
```

Сумма `rustup-init` относится к версии 1.29.3. Для более новой возьми сумму из файла `rustup-init.sha256` рядом с ним.

Распаковка:

```bash
mkdir -p ~/.local/opt/pwsh-7.6.11 ~/.local/bin ~/Android/Sdk/cmdline-tools ~/Android/Sdk/ndk
tar -xzf jdk.tar.gz -C ~/.local/opt
tar -xzf pwsh.tar.gz -C ~/.local/opt/pwsh-7.6.11
chmod +x ~/.local/opt/pwsh-7.6.11/pwsh
ln -sfn ~/.local/opt/pwsh-7.6.11/pwsh ~/.local/bin/pwsh
unzip -q clt.zip && mv cmdline-tools ~/Android/Sdk/cmdline-tools/latest
unzip -q ndk.zip && mv android-ndk-r28c ~/Android/Sdk/ndk/28.2.13676358
chmod +x rustup-init && ./rustup-init -y --default-toolchain none --profile minimal
```

Переменные окружения, в конец `~/.profile` (строку для Cargo rustup добавляет сам):

```sh
# KskVoiceType-Android build tools
export JAVA_HOME="$HOME/.local/opt/jdk-25.0.2"
export ANDROID_HOME="$HOME/Android/Sdk"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH"
```

`~/.profile` читается при входе в систему. До повторного входа в открытом терминале выполни `. ~/.profile`.

Пакеты SDK (NDK уже распакован вручную):

```bash
yes | sdkmanager --licenses
sdkmanager --install 'platform-tools' 'platforms;android-36' 'build-tools;36.0.0'
```

В корне репозитория создай `local.properties` (он в `.gitignore`):

```bash
echo "sdk.dir=$ANDROID_HOME" > local.properties
```

### Если обрывается загрузка Gradle

`./gradlew` не умеет докачивать дистрибутив. Запусти `./gradlew --version` один раз, чтобы появился каталог wrapper, прерви его и положи туда архив сам:

```bash
curl -fL --retry 5 -C - -o gradle-9.2.0-bin.zip https://services.gradle.org/distributions/gradle-9.2.0-bin.zip
echo 'df67a32e86e3276d011735facb1535f64d0d88df84fa87521e90becc2d735444  gradle-9.2.0-bin.zip' | sha256sum -c
rm -f ~/.gradle/wrapper/dists/gradle-9.2.0-bin/*/*.part
cp gradle-9.2.0-bin.zip ~/.gradle/wrapper/dists/gradle-9.2.0-bin/*/
```

## Сборка

Из корня репозитория:

```bash
pwsh ./scripts/prepare-tinyasr.ps1
cargo fetch --locked --manifest-path native/Cargo.toml
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
```

APK: `app/build/outputs/apk/debug/app-debug.apk`. Проверка состава — должны быть `libwav_stand.so` для `arm64-v8a` и `x86_64` и файлы `assets/*.gzip`:

```bash
unzip -l app/build/outputs/apk/debug/app-debug.apk | grep -E 'lib/|assets/'
```

## Быстрые тесты

```bash
cargo test --offline --locked --manifest-path native/Cargo.toml
```

JVM-тесты:

```sh
M=app/src/main/java/io/kskvoicetype/android
P=io.kskvoicetype.android
javac -encoding UTF-8 -d build/jvm-tests $M/PcmWav.java tests/jvm/PcmWavTest.java && java -cp build/jvm-tests $P.PcmWavTest
javac -encoding UTF-8 -cp $ANDROID_HOME/platforms/android-36/android.jar -d build/jvm-tests $M/PressGesture.java $M/InputField.java tests/jvm/DictationControlsTest.java && java -cp build/jvm-tests $P.DictationControlsTest
javac -encoding UTF-8 -d build/jvm-tests $M/DraftPlacement.java tests/jvm/DraftPlacementTest.java && java -cp build/jvm-tests $P.DraftPlacementTest
javac -encoding UTF-8 -d build/jvm-tests $M/DictationFinal.java tests/jvm/DictationFinalTest.java && java -cp build/jvm-tests $P.DictationFinalTest
```

12 декабря 2026: сборка прошла, Rust-тесты (2 из 2) и все четыре JVM-теста прошли.

## Подключение телефона

Проверено с Poco X7 Pro (модель `2412DPC0AG`, `rodin`), Android 17 (API 37), HyperOS 4, `arm64-v8a`. Правило udev из раздела про sudo должно быть уже применено.

### Настройки на телефоне (HyperOS)

Названия пунктов зависят от языка и версии прошивки.

1. **Настройки → О телефоне**, семь раз нажми на версию ОС. Появятся настройки для разработчиков.
2. **Настройки → Расширенные настройки → Для разработчиков**, включи:
   - **Отладка по USB**;
   - **Установка через USB** — без неё `adb install` отвечает `INSTALL_FAILED_USER_RESTRICTED`;
   - **Отладка по USB (настройки безопасности)** — разрешает через adb выдавать разрешения и имитировать нажатия.

Для двух последних пунктов HyperOS может потребовать вход в Mi-аккаунт, SIM-карту и интернет.

### Проброс в VMware

1. Подключи кабель, разблокируй телефон.
2. В VMware: **VM → Removable Devices →** устройство Xiaomi **→ Connect (Disconnect from Host)**.
3. В гостевой системе `lsusb` должен показать устройство с vendor `2717`. Подпись модели в этом списке может быть чужой (например, `Redmi Note 3`).
4. На телефоне в окне «Разрешить отладку по USB?» сверь отпечаток RSA, отметь «всегда с этого компьютера» и нажми **Разрешить**.

После переподключения кабеля или смены режима USB проброс иногда нужно повторить.

### Проверка

```bash
adb devices -l
```

| Что показано | Что делать |
| --- | --- |
| `device` | Всё готово, бери серийный номер из первой колонки. |
| `unauthorized` | Подтверди запрос на экране телефона. Если окна нет, выключи и включи отладку по USB и переподключи кабель. |
| `offline` | Переподключи кабель, затем `adb kill-server` и `adb devices -l`. |
| `no permissions` | Проверь правило udev и группу `plugdev`, переподключи телефон. |
| Список пуст | Повтори проброс в VMware, проверь `lsusb` и отладку по USB. |

### Установка и запуск

Подставь свой серийный номер вместо `<serial>`. Во время установки держи телефон разблокированным: в окне подтверждения нажми **Установить**, пока не вышел таймер.

```bash
adb -s <serial> install -r app/build/outputs/apk/debug/app-debug.apk
adb -s <serial> shell am start -n io.kskvoicetype.android/.MainActivity
```

### Журнал

```bash
adb -s <serial> logcat -d -s KskMicOverlay KskMicCapture KskMicAsr KskEditorTarget KskWavStand | tail -50
```

Если приложение падает при запуске:

```bash
adb -s <serial> logcat -d -b crash | tail -50
```

### Инструментальный тест истории

```bash
adb -s <serial> install -t -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s <serial> shell am instrument -w io.kskvoicetype.android.test/io.kskvoicetype.android.HistoryChecks
```

Ожидаемая строка — `HistoryChecks passed`.
