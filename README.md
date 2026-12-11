# CursedGrid / Moba Chess

Актуальный игровой клиент — `client-libgdx` (Kotlin/JVM 21, LibGDX).
Одна версия исходников поддерживает Windows и macOS (Intel и Apple Silicon).

Windows, из корня проекта:

```powershell
.\gradlew.bat :client-libgdx:run
```

macOS, из корня проекта:

```bash
bash ./gradlew :client-libgdx:run
```

Gradle сам учитывает ОС, включая обязательный для GLFW параметр macOS
`-XstartOnFirstThread`. В IDE запускайте Gradle-задачу `:client-libgdx:run`.
Адрес сервера задаётся в окне клиента и сохраняется между запусками.
Для публичного Cloudflare Tunnel локальные сертификаты и `trustStore` не нужны.

Подробнее: [подключение, аккаунты и локальный HTTPS](docs/CLIENT_BACKEND.md).

[Режим плейтеста: вход по ключу, адрес сервера и кнопка бота](docs/PLAYTEST_CLIENT.md).

Модуль `engine` содержит игровые правила; `composeApp` — прежний Compose-клиент.

[Сборки Windows/macOS, GitHub Release и настройка Discord](docs/RELEASING.md).
