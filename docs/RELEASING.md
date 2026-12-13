# Релизы клиента и Discord

## Независимая публикация платформ

При публикации GitHub Release запускаются три отдельных workflow.

- [Windows x64](../.github/workflows/client-release-windows-x64.yml)
- [macOS Apple Silicon](../.github/workflows/client-release-macos-arm64.yml)
- [macOS Intel](../.github/workflows/client-release-macos-x64.yml)

Каждый вызывает [общий workflow](../.github/workflows/client-release.yml) для одной платформы.
Сам merge `dev → main` сборку релиза не запускает. Перед сборкой каждый workflow
проверяет, что коммит тега входит в историю `main`.

В каждый архив входит готовое приложение Cursed Grid со встроенной Java 21.
Упаковка и уведомления Discord используют общее имя архива из `scripts/package_client.py`.
Для нативного значка `jpackage` берёт `CursedGrid.ico` или `CursedGrid.icns` из
[`packaging/icons`](../packaging/icons). PNG для окна лежат в
[`resources/icons`](../client-libgdx/src/jvmMain/resources/icons).

| Файл | Платформа | Запуск после распаковки |
| --- | --- | --- |
| `CursedGrid-windows-x64.zip` | Windows x64 | `Cursed Grid/Cursed Grid.exe` |
| `CursedGrid-macos-arm64.zip` | Mac с Apple Silicon | `Cursed Grid.app` |
| `CursedGrid-macos-x64.zip` | Intel Mac | `Cursed Grid.app` |

Рядом публикуется SHA256 каждого архива. Gradle, JDK и исходники игрокам не нужны.
Для плейтеста по умолчанию задан `https://api.cursedgrid.com`. Локальные ключи, настройки backend, пароли,
truststore и пользовательские сессии не входят в пакет. Для публичного HTTPS
используется стандартное доверие встроенной Java. На macOS launcher сам передаёт
`-XstartOnFirstThread`; ручная правка файлов приложения не требуется.

Для обеих архитектур macOS упаковщик включает `cursedgrid.properties` во входные
файлы до запуска `jpackage`. Изменение содержимого подписанного приложения нарушает
подпись. Перед публикацией упаковщик распаковывает ZIP, выполняет
`codesign --verify --deep --strict`, сверяет публичные настройки и запускает
проверки на распакованном приложении. Подпись ad hoc проверяет целостность пакета.
Для подтверждения разработчика и нотарификации нужен Developer ID.

Каждый пакет проходит проверку состава и запуск настоящего launcher без графического
окна (`--runtime-smoke`). Проверяются Java 21, загрузка JNI LibGDX/FreeType/GLFW,
декодирование PNG и кириллического шрифта, TLS и наличие ресурсов внутри JAR.
Стандартные hosted runner могут не предоставлять OpenGL: попытка открыть окно
завершается ошибками WGL/NSGL, даже если пакет собран правильно.
Графический запуск (`--smoke`) остаётся отдельной локальной проверкой на машине
с рабочим OpenGL. Успех runtime smoke не подтверждает отрисовку интерфейса;
перед выпуском нужно проверить готовый клиент на реальных Windows/macOS.

Как только сборка платформы проходит проверки, её workflow прикрепляет ZIP и SHA256
к тому же GitHub Release, сверяет контрольные суммы обоих файлов с ответом GitHub
и отправляет в Discord отдельное сообщение с платформой и прямой ссылкой на ZIP.
Остальные сборки могут ещё выполняться или завершиться с ошибкой. Например,
Windows будет доступна сразу после своей публикации, даже если macOS стоит в очереди.

## Один раз: создать вебхук Discord

1. Создайте на Discord-сервере приватный **текстовый** канал, например `сборки-игры`.
   Дайте доступ нужным ролям плейтестеров. Приватность задаётся правами канала.
2. Откройте **Настройки сервера → Интеграции → Вебхуки → Создать вебхук**.
   Нужны права управления вебхуками.
3. Назовите его `CursedGrid Releases`, выберите созданный канал и сохраните изменения.
4. Нажмите **Копировать URL вебхука**. Ссылка является секретом: не коммитьте её,
   не публикуйте в чате и не добавляйте к ней `/github` — наш workflow отправляет
   собственный JSON через Discord API.
5. В репозитории клиента откройте **Settings → Secrets and variables → Actions →
   New repository secret**. Имя: `DISCORD_RELEASE_WEBHOOK`. Значение: скопированный URL.

GitHub-токен вручную создавать не требуется: publisher использует встроенный
`GITHUB_TOKEN` с `contents: write`. Секрет Discord доступен только этапу публикации,
не задачам сборки. Workflow не меняет права Discord-канала и не делает релиз приватным.
Если GitHub-репозиторий закрытый, для скачивания Release assets игрокам нужен доступ
к этому репозиторию. Приватный Discord-канал сам такого доступа не предоставляет.

## Публикация версии

1. Закоммитьте workflow, скрипты и проверенные изменения клиента в `dev`.
2. Слейте `dev` в `main` обычным PR.
3. В GitHub откройте **Releases → Draft a new release**, создайте тег, например
   `v1.0.0`, на нужном коммите `main` и нажмите **Publish release**.
4. В **Actions** откройте нужный **Client release - …** и проверьте его этапы `resolve`, `build` и `publish`.
5. Для каждой готовой платформы проверьте ZIP и SHA256 в Release assets и отдельное сообщение в Discord.

Версии имеют вид `v1.2.3`, допустимы суффиксы вроде `v1.2.3-beta.1`.
Для метаданных нативного приложения используется числовая часть; основная версия
начинается с 1. В тег релиза должны входить сами workflow и скрипты упаковки.
Если включена GitHub Release immutability, после публикации нельзя добавлять assets;
данная схема `release.published` отклоняет такие релизы с объяснением.

При временном сбое используйте **Re-run jobs** в запуске нужной платформы.
Повторная публикация заменяет только её ZIP и SHA256 и может повторно отправить
сообщение в Discord. Это позволяет восстановить уведомление, если загрузка файлов
успела завершиться, а Discord был недоступен.

## Проверка без публикации

В **Actions** выберите workflow нужной платформы, нажмите **Run workflow**
и укажите тег существующего опубликованного релиза. Ручной запуск собирает
только выбранную платформу и сохраняет файлы как Actions artifacts.
Он не прикрепляет файлы к релизу и не отправляет сообщение в Discord.

Проверки Python-скриптов не обращаются к GitHub или Discord:

```powershell
python -m unittest discover -s scripts -p test_client_release.py
```

Для локальной упаковки на Windows нужен JDK 21 и предварительный staging:

```powershell
.\gradlew.bat :client-libgdx:stagePlaytest
python scripts/package_client.py --target windows-x64 --app-version 1.0.0 --java-home "$env:JAVA_HOME" --smoke
```

Упаковка каждой платформы выполняется на её ОС; GitHub делает это за разработчика.
Приложения пока без платной подписи Windows и Apple notarization. Windows может
показать SmartScreen, macOS — запрос разрешения запуска в **System Settings →
Privacy & Security → Open Anyway** для доверенной скачанной сборки. Подписание
можно добавить позже отдельно, с сертификатами в защищённых GitHub secrets.

Официальные инструкции:
- [Discord: создание вебхука](https://support.discord.com/hc/en-us/articles/228383668-Intro-to-Webhooks)
- [GitHub: repository secrets](https://docs.github.com/en/actions/how-tos/write-workflows/choose-what-workflows-do/use-secrets)
- [GitHub: runner для Windows и macOS](https://docs.github.com/en/actions/how-tos/write-workflows/choose-where-workflows-run/choose-the-runner-for-a-job)
