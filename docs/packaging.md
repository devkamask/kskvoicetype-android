# Сборка APK и передача версии

## Отладочный стенд

Состав APK задаёт [Gradle-конфигурация приложения](../app/build.gradle). Версию Gradle определяет [Wrapper](../gradle/wrapper/gradle-wrapper.properties). После [подготовки](setup-linux.md) SDK, NDK, закреплённого Rust и целей для обеих архитектур выполни из корня.

Linux (нужен PowerShell — `pwsh`):

```sh
pwsh ./scripts/prepare-tinyasr.ps1
cargo fetch --locked --manifest-path native/Cargo.toml
./gradlew :app:assembleDebug
```

Windows (PowerShell):

```powershell
./scripts/prepare-tinyasr.ps1
cargo fetch --locked --manifest-path native/Cargo.toml
./gradlew.bat :app:assembleDebug
```

Для сборки нужен JDK 17 или новее, любого поставщика. Скрипт получает исходники tinyasr и сверяет SHA-256 архивов моделей. Cargo заполняет кэш, из которого сборка нативной части затем работает в режиме offline. При первом запуске Gradle также может потребоваться сеть. Отладочный пакет модуля ожидается в `app/build/outputs/apk/debug/app-debug.apk`. Фактическую приёмку стенда отмечаем в [плане](roadmap.md).

Содержимое можно посмотреть инструментом `jar` из JDK. Установка идёт на Poco по USB: серийный номер возьми из `adb devices -l` ([порядок выбора устройства](development.md#выбор-устройства-для-проверки)). Если используешь AVD, подставь его номер, например `emulator-5554`.

```sh
jar tf app/build/outputs/apk/debug/app-debug.apk
adb -s <serial> install -r app/build/outputs/apk/debug/app-debug.apk
```

Проверь оба архива весов, файл лицензии tinyasr и `libkskasr.so` в каталогах `lib/x86_64/` и `lib/arm64-v8a/`. WAV-стенд есть только в отладочной сборке: в debug APK должен быть `assets/ru.wav` (лежит в `app/src/debug/assets/`), в release APK его нет и карточка стенда не показывается. Затем открой приложение на Poco и проверь распознавание с отключённой сетью. Наличие библиотеки в APK подтверждает только состав пакета, работу показывает прогон на устройстве.

## Подписанный release

Android устанавливает только подписанные APK. Release имеет application ID `ru.kamask.kskvoicetype`, отладочная сборка — `ru.kamask.kskvoicetype.debug`. Старое приложение `io.kskvoicetype.android` (предрелиз `v0.1.0-alpha.1`) — для Android другая программа: обновить его release не может, удали его на телефоне вручную. Вместе с ним пропадёт история диктовок.

Ключ создаётся **один раз**. Без него и паролей нельзя выпустить обновление: Android не установит APK с другой подписью поверх прежнего, придётся удалять приложение.

1. Создай каталог вне репозитория и ключ. `keytool` входит в JDK. Пароль он спросит сам (в команде его не пиши, чтобы он не остался в истории терминала), затем спросит имя и организацию — их видно в сертификате APK.

   ```bash
   mkdir -p -m 700 ~/.config/kskvoicetype
   ```

   ```bash
   keytool -genkeypair -keystore ~/.config/kskvoicetype/release.jks -alias kskvoicetype -keyalg RSA -keysize 4096 -validity 10000
   ```

2. Создай в текстовом редакторе файл `~/.config/kskvoicetype/signing.properties`. `keytool` создаёт хранилище PKCS12, где пароль ключа совпадает с паролем хранилища. Возьми пароль из латинских букв и цифр: `\` и не латинские символы в `.properties` читаются не так, как набраны. Путь указывай полный, `~` Gradle не раскрывает.

   ```properties
   storeFile=/home/<пользователь>/.config/kskvoicetype/release.jks
   storePassword=<пароль>
   keyAlias=kskvoicetype
   keyPassword=<тот же пароль>
   ```

3. Закрой файлы от других пользователей:

   ```bash
   chmod 600 ~/.config/kskvoicetype/release.jks ~/.config/kskvoicetype/signing.properties
   ```

4. Сделай резервную копию `release.jks` и пароля в надёжном месте не на этом компьютере (например, в менеджере паролей).
5. Добавь в `~/.gradle/gradle.properties` (файла может не быть — создай) строку с полным путём:

   ```properties
   kskvoicetype.signing=/home/<пользователь>/.config/kskvoicetype/signing.properties
   ```

6. Из корня репозитория собери release:

   ```bash
   ./gradlew assembleRelease
   ```

   Подписанный файл — `app/build/outputs/apk/release/app-release.apk`. Если получился `app-release-unsigned.apk`, свойство `kskvoicetype.signing` не найдено: проверь шаг 5.

7. Проверь подпись и запиши SHA-256 файла:

   ```bash
   ~/Android/Sdk/build-tools/36.0.0/apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
   ```

   ```bash
   sha256sum app/build/outputs/apk/release/app-release.apk
   ```

   `apksigner` показывает сертификат; строка `certificate SHA-256 digest` должна быть одинаковой у всех релизов.

## Когда MVP будет готов к передаче

1. Укажи версию, ревизию исходников, поддерживаемые API и ABI, способ подготовки весов и сведения о сторонних компонентах. Приложи инструкции по установке, первому включению разрешений и запуску диктовки.
2. Собери [подписанный release APK](#подписанный-release). Храни ключ и пароли вне репозитория. Запиши имя, размер и SHA-256 готового файла, чтобы получатель мог проверить конкретную сборку.
3. Проверь чистую установку на Poco (или на AVD как запасном варианте). Удаление приложения перед чистой установкой стирает историю диктовок. Для проверки обновления создай запись в предыдущей версии, установи новую поверх неё с тем же application ID и ключом и проверь историю, лимит и новую диктовку.
4. Рядом с версией запиши, какие проверки прошли на эмуляторе и какие на телефоне. При изменении состава ресурсов, имён библиотек или команд упаковки обновляй эту страницу вместе со сборкой.
