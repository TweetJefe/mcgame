# Релизы клиента и Discord

## Что делает workflow

`.github/workflows/client-release.yml` запускается после публикации GitHub Release.
Сам merge `dev → main` сборку релиза не запускает. Тег опубликованного релиза
должен указывать на коммит из истории `main`; workflow проверяет это до сборки.

Три независимых runner собирают готовые приложения с Java 21 внутри:

| Файл | Платформа | Запуск после распаковки |
| --- | --- | --- |
| `MobaChess-windows-x64.zip` | Windows x64 | `MobaChess/MobaChess.exe` |
| `MobaChess-macos-arm64.zip` | Mac с Apple Silicon | `MobaChess.app` |
| `MobaChess-macos-x64.zip` | Intel Mac | `MobaChess.app` |

Рядом публикуется SHA256 каждого архива. Gradle, JDK и исходники игрокам не нужны.
Адрес сервера вводится в приложении. Локальные ключи, настройки backend, пароли,
truststore и пользовательские сессии не входят в пакет. Для публичного HTTPS
используется стандартное доверие встроенной Java. На macOS launcher сам передаёт
`-XstartOnFirstThread`; ручная правка файлов приложения не требуется.

Каждый пакет проходит проверку состава и запуск настоящего launcher без графического
окна (`--runtime-smoke`). Проверяются Java 21, загрузка JNI LibGDX/FreeType/GLFW,
декодирование PNG и кириллического шрифта, TLS и наличие ресурсов внутри JAR.
Стандартные hosted runner могут не предоставлять OpenGL: попытка открыть окно
завершается ошибками WGL/NSGL, даже если пакет собран правильно.
Графический запуск (`--smoke`) остаётся отдельной локальной проверкой на машине
с рабочим OpenGL. Успех runtime smoke не подтверждает отрисовку интерфейса;
перед выпуском нужно проверить готовый клиент на реальных Windows/macOS.
После успеха всех трёх платформ workflow прикрепляет архивы к тому же GitHub Release,
а затем отправляет одно сообщение со ссылками в выбранный Discord-канал. Архивы
не загружаются в Discord: готовый клиент с Java превышает обычный лимит вложений.
Неудачная сборка любой платформы останавливает этап публикации и уведомления.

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
4. В **Actions → Client release** дождитесь успешных `resolve`, трёх `build` и `publish`.
5. Проверьте три ZIP и SHA256 в Release assets и сообщение в приватном Discord-канале.

Версии имеют вид `v1.2.3`, допустимы суффиксы вроде `v1.2.3-beta.1`.
Для метаданных нативного приложения используется числовая часть; основная версия
начинается с 1. В тег релиза должны входить сами workflow и скрипты упаковки.
Если включена GitHub Release immutability, после публикации нельзя добавлять assets;
данная схема `release.published` отклоняет такие релизы с объяснением.

При временном сбое используйте **Re-run jobs**. Повторный запуск заменяет только
шесть известных файлов этой сборки и может повторно отправить Discord-сообщение.
Это позволяет восстановить уведомление, если загрузка assets успела завершиться,
а Discord был недоступен. Другие вложения релиза не удаляются.

## Проверка без публикации

**Actions → Client release → Run workflow → tag** запускает сборки существующего
опубликованного тега и сохраняет их как Actions artifacts. Такой ручной запуск
не прикрепляет файлы к релизу и не отправляет сообщение в Discord.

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
