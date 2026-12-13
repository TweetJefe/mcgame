# Доставка ресурсов и удалённая конфигурация клиента

Статус: предложение для обсуждения, без изменений рабочего клиента и инфраструктуры. Дата: 11 декабря 2026 года.

Связанный документ: [обновление приложения и план релизов](CLIENT_UPDATE_ROADMAP.md).

## Предлагаемое решение

Вынести тяжёлую графику и аудио из пакета приложения в S3-совместимое объектное хранилище с доставкой через CDN. Клиент получает небольшой каталог ресурсов, скачивает недостающие файлы и хранит их на диске. Игровой интерфейс обращается к стабильным идентификаторам, например `hero.zeus.portrait`; загрузчик разрешает их в конкретные неизменяемые файлы.

Разделить три независимых типа изменений:

| Что меняется | Способ доставки | Нужен выпуск приложения |
| --- | --- | --- |
| Совместимые портреты, фоны, звуки | Каталог ресурсов и CDN | Нет |
| Публичные адреса сервисов, объявления, разрешённые настройки UI | Типизированная удалённая конфигурация | Нет, если клиент понимает схему и поле |
| Новая механика, экран, алгоритм, библиотека | Пакет приложения и updater | Да, с автоматической установкой и перезапуском |

Это уменьшает стартовый пакет и позволяет выпускать графику независимо. Загружать ресурсы всё равно придётся: общий трафик первого запуска зависит от обязательного набора, а не только от размера установщика.

## От чего отталкиваемся в этом репозитории

Рабочий клиент — Kotlin/JVM 21 и LibGDX, Windows x64, macOS arm64/x64; `composeApp` — прежний клиент. Источники: [README](../README.md), [текущая публикация](RELEASING.md).

При чтении рабочего дерева получены следующие значения:

| Наблюдение | Значение и ограничение |
| --- | --- |
| Файлы `art`, подходящие под маски упаковки | 310 файлов, 287 855 455 байт, около 274,5 МиБ до упаковки |
| Ресурсы `client-libgdx/src/jvmMain/resources` | Около 1,1 МиБ по `du`; это отдельный каталог |
| Размер готового релизного ZIP | В этой задаче не измерялся; оценка пользователя около 300 МБ остаётся ориентиром |

В [Gradle-конфигурации](../client-libgdx/build.gradle.kts) задача `jvmProcessResources` копирует из `art` все `*.png`, `*.jpg`, `*.ogg`, `*.mp3`, без списка реально используемых файлов. В выборку попадают, например, `art/ui/main_menu/Main_menu_4k.png` и PNG из `art/source`. Сначала нужен явный список ресурсов для игры: переносить в CDN весь каталог разработки необязательно.

[GameAssets](../client-libgdx/src/jvmMain/kotlin/org/mobachess/assets/GameAssets.kt) загружает локальные пути через `AssetManager` и `Gdx.files.internal`; обрезка спрайтов также повторно читает локальный `Pixmap`. Поэтому замены строкового пути на HTTPS URL недостаточно. Потребуется общий источник файлов для текстур, обрезки, звуков и остальных потребителей.

[ClientLaunchConfig](../client-libgdx/src/jvmMain/kotlin/org/mobachess/settings/ClientLaunchConfig.kt) уже читает небольшой локальный `.properties` с тремя публичными параметрами. Это хорошая отправная точка для начальных настроек. Удалённая конфигурация пока является предложением. Старый [art/README](../art/README.md) описывает состояние до подключения LibGDX; выводы о текущей загрузке здесь опираются на код.

## Компоненты и границы

<!-- mermaid:id=content_topology -->
```mermaid
flowchart LR
  App["Клиент LibGDX"]
  Config["Конфигурация и выбор каталога"]
  Repo["AssetRepository"]
  Cache["Кеш по SHA-256"]
  Cdn["CDN"]
  S3["Приватный S3 origin"]
  Backend["Игровой backend"]
  App -->|Проверить метаданные| Config
  App -->|Получить ресурс по ID| Repo
  Repo -->|Прочитать проверенный файл| Cache
  Repo -->|Загрузить недостающий файл| Cdn
  Cdn -->|Получить объект при промахе кеша| S3
  App -->|Вход и допуск к игре| Backend
%% portable-canonical-v2:eyJhY2Nlc3NpYmlsaXR5IjpudWxsLCJkYXRhIjp7ImRpcmVjdGlvbiI6IkxSIiwiZWRnZXMiOlt7ImZyb20iOiJBcHAiLCJsYWJlbCI6ItCf0YDQvtCy0LXRgNC40YLRjCDQvNC10YLQsNC00LDQvdC90YvQtSIsInRvIjoiQ29uZmlnIn0seyJmcm9tIjoiQXBwIiwibGFiZWwiOiLQn9C-0LvRg9GH0LjRgtGMINGA0LXRgdGD0YDRgSDQv9C-IElEIiwidG8iOiJSZXBvIn0seyJmcm9tIjoiUmVwbyIsImxhYmVsIjoi0J_RgNC-0YfQuNGC0LDRgtGMINC_0YDQvtCy0LXRgNC10L3QvdGL0Lkg0YTQsNC50LsiLCJ0byI6IkNhY2hlIn0seyJmcm9tIjoiUmVwbyIsImxhYmVsIjoi0JfQsNCz0YDRg9C30LjRgtGMINC90LXQtNC-0YHRgtCw0Y7RidC40Lkg0YTQsNC50LsiLCJ0byI6IkNkbiJ9LHsiZnJvbSI6IkNkbiIsImxhYmVsIjoi0J_QvtC70YPRh9C40YLRjCDQvtCx0YrQtdC60YIg0L_RgNC4INC_0YDQvtC80LDRhdC1INC60LXRiNCwIiwidG8iOiJTMyJ9LHsiZnJvbSI6IkFwcCIsImxhYmVsIjoi0JLRhdC-0LQg0Lgg0LTQvtC_0YPRgdC6INC6INC40LPRgNC1IiwidG8iOiJCYWNrZW5kIn1dLCJub2RlcyI6W3siaWQiOiJBcHAiLCJsYWJlbCI6ItCa0LvQuNC10L3RgiBMaWJHRFgifSx7ImlkIjoiQ29uZmlnIiwibGFiZWwiOiLQmtC-0L3RhNC40LPRg9GA0LDRhtC40Y8g0Lgg0LLRi9Cx0L7RgCDQutCw0YLQsNC70L7Qs9CwIn0seyJpZCI6IlJlcG8iLCJsYWJlbCI6IkFzc2V0UmVwb3NpdG9yeSJ9LHsiaWQiOiJDYWNoZSIsImxhYmVsIjoi0JrQtdGIINC_0L4gU0hBLTI1NiJ9LHsiaWQiOiJDZG4iLCJsYWJlbCI6IkNETiJ9LHsiaWQiOiJTMyIsImxhYmVsIjoi0J_RgNC40LLQsNGC0L3Ri9C5IFMzIG9yaWdpbiJ9LHsiaWQiOiJCYWNrZW5kIiwibGFiZWwiOiLQmNCz0YDQvtCy0L7QuSBiYWNrZW5kIn1dfSwiZGVzY3JpcHRpb24iOm51bGwsImlkIjoiY29udGVudF90b3BvbG9neSIsImtpbmQiOiJmbG93Y2hhcnQiLCJzb3VyY2VTaGEyNTYiOiIwOGM5OWU4NzZlNTMzMjhjZjMyM2YwMTgwZjJlNDAwNjJhZDk4NjBiNTc1MjZmOWFkZDAwZjdjZTczZjAxNmQxIiwic3R5bGVzIjpbXSwidGl0bGUiOiLQmtC-0LzQv9C-0L3QtdC90YLRiyDQtNC-0YHRgtCw0LLQutC4INGA0LXRgdGD0YDRgdC-0LIiLCJ2ZXJzaW9uIjoxfQ
```

Стрелки показывают запросы; CI публикует данные отдельно. Игровой backend выдаёт правила доступа и совместимости, но не пересылает байты каждой картинки.

| Компонент | Ответственность |
| --- | --- |
| Начальные настройки в приложении | Постоянный адрес получения метаданных, доверенные публичные ключи, поддерживаемые схемы, безопасные значения по умолчанию |
| Удалённая конфигурация | Публичные параметры, ссылки на совместимые каталоги и метаданные релизов |
| Каталог ресурсов, manifest | Соответствие `assetId → путь, SHA-256, размер, формат, группа, параметры отображения` |
| `AssetRepository`, предлагаемая клиентская служба | Проверка каталога, загрузки, кеш, обязательные группы, выдача локального `FileHandle` |
| CDN и объектное хранилище | Доставка неизменяемых файлов; AWS S3 — один из вариантов origin |
| Backend | Авторизация, доступ к матчам, проверка версии протокола и совместимости |
| CI и инструменты художника | Подготовка ресурсов, проверка, загрузка, публикация каталога и откат |

Для начала достаточно статических JSON и файлов в хранилище. Отдельная база метаданных, панель управления и запрос к backend на каждый ресурс не нужны.

## Как устроить версии изображений

Использовать два уровня идентичности:

1. Стабильный ID: `hero.zeus.portrait` или первоначально существующий путь `art/...` через адаптер.
2. Физический объект: `assets/sha256/<полный-sha256>.png`. При изменении содержимого появляется новый объект; старый не перезаписывается.

Новый каталог связывает тот же ID с новым хешем. UI не считает версии; общая служба загрузки обязательно знает каталог и хеш. Полностью скрыть эту информацию от клиентского загрузчика нельзя, иначе он не сможет отличить старый кеш от нового.

AWS рекомендует версионированные имена для управления обновлениями через CloudFront. **S3 Versioning решает другую задачу**: хранит варианты объекта для восстановления после перезаписи или удаления, но не заменяет версионирование URL и управление кешем CDN. [CloudFront: версии имён файлов](https://docs.aws.amazon.com/AmazonCloudFront/latest/DeveloperGuide/UpdatingExistingObjects.html), [S3 Versioning](https://docs.aws.amazon.com/AmazonS3/latest/userguide/Versioning.html).

Для S3 Versioning отдельно задать срок хранения предыдущих вариантов: каждый вариант занимает место как полный объект. Это дополнительная защита публикаций, а не формат версии, который требуется передавать игровому UI. [Хранение вариантов в S3](https://docs.aws.amazon.com/AmazonS3/latest/userguide/Versioning.html).

### Пример каталога

Пример иллюстративный: домены, хеш и размеры нужно генерировать из реальных файлов. SHA-256 ниже — условное значение. `path` разрешается относительно доверенного `assetBaseUrl` из проверенной конфигурации.

```json
{
  "schemaVersion": 1,
  "catalogId": "art-2026-12-a",
  "presentationContract": 1,
  "assets": {
    "hero.zeus.portrait": {
      "path": "assets/sha256/aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa.png",
      "sha256": "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
      "bytes": 524288,
      "mediaType": "image/png",
      "width": 512,
      "height": 512,
      "group": "core"
    }
  }
}
```

Каталог сам неизменяемый, например `manifests/<sha256>.json`. Небольшие изменяемые метаданные канала указывают на нужный каталог и его хеш. Каталог проверяется через цепочку доверия от подписанных метаданных; хеш в имени сам по себе не подтверждает автора.

Для первой версии достаточно одного каталога со списком файлов и группами `core`, `optional`, `hd`. При росте его можно разбить на несколько каталогов, сохранив общий корневой снимок. JSON внутри установщика подходит для резервного каталога, но единственный встроенный каталог не даст обновлять соответствия без выпуска приложения.

### Совместимость важнее абсолютной свежести

«Актуальная картинка» означает актуальную **для данного клиента**, а не любой последний загруженный файл. Замена портрета в согласованном формате может быть независимой; изменение сетки кадров анимации, координат атласа, обрезки или обязательных ID требует совместимого контракта отображения либо новой версии кода.

Метаданные выбирают каталог по каналу и поддерживаемому `presentationContract`, а при необходимости — по диапазону сборок. Старые клиенты сохраняют доступ к прежнему каталогу. Клиент отклоняет несовместимую схему или контракт и использует предыдущий проверенный набор.

Для текущего клиента это существенно: часть координат и правил обрезки находится в `HeroArtCatalog`, `HeroFormArtCatalog`, `GameAssets` и коде анимаций. При первой миграции сохраняем эти договорённости; перенос метаданных отображения в каталог — отдельный этап.

## Загрузка, кеш и первый запуск

<!-- mermaid:id=asset_request -->
```mermaid
sequenceDiagram
  participant Ui as Игровой UI
  participant Repo as AssetRepository
  participant Meta as Метаданные
  participant Cache as Кеш на диске
  participant Cdn as CDN
  participant Render as Поток LibGDX
  Ui->>Repo: Получить hero.zeus.portrait
  Repo->>Meta: Разрешить ID в закреплённом каталоге
  Meta-->>Repo: Путь, SHA-256 и параметры
  Repo->>Cache: Проверить наличие файла по хешу
  Cache-->>Repo: Файл отсутствует
  Repo->>Cdn: GET неизменяемого объекта
  Cdn-->>Repo: Байты ресурса
  Repo->>Repo: Проверить размер и SHA-256
  Repo->>Cache: Атомарно сохранить проверенный файл
  Repo->>Render: Передать локальный FileHandle
  Render-->>Ui: Текстура готова
%% portable-canonical-v2:eyJhY2Nlc3NpYmlsaXR5IjpudWxsLCJkYXRhIjp7Im1lc3NhZ2VzIjpbeyJmcm9tIjoiVWkiLCJ0ZXh0Ijoi0J_QvtC70YPRh9C40YLRjCBoZXJvLnpldXMucG9ydHJhaXQiLCJ0byI6IlJlcG8ifSx7ImZyb20iOiJSZXBvIiwidGV4dCI6ItCg0LDQt9GA0LXRiNC40YLRjCBJRCDQsiDQt9Cw0LrRgNC10L_Qu9GR0L3QvdC-0Lwg0LrQsNGC0LDQu9C-0LPQtSIsInRvIjoiTWV0YSJ9LHsiZnJvbSI6Ik1ldGEiLCJraW5kIjoicmVwbHkiLCJ0ZXh0Ijoi0J_Rg9GC0YwsIFNIQS0yNTYg0Lgg0L_QsNGA0LDQvNC10YLRgNGLIiwidG8iOiJSZXBvIn0seyJmcm9tIjoiUmVwbyIsInRleHQiOiLQn9GA0L7QstC10YDQuNGC0Ywg0L3QsNC70LjRh9C40LUg0YTQsNC50LvQsCDQv9C-INGF0LXRiNGDIiwidG8iOiJDYWNoZSJ9LHsiZnJvbSI6IkNhY2hlIiwia2luZCI6InJlcGx5IiwidGV4dCI6ItCk0LDQudC7INC-0YLRgdGD0YLRgdGC0LLRg9C10YIiLCJ0byI6IlJlcG8ifSx7ImZyb20iOiJSZXBvIiwidGV4dCI6IkdFVCDQvdC10LjQt9C80LXQvdGP0LXQvNC-0LPQviDQvtCx0YrQtdC60YLQsCIsInRvIjoiQ2RuIn0seyJmcm9tIjoiQ2RuIiwia2luZCI6InJlcGx5IiwidGV4dCI6ItCR0LDQudGC0Ysg0YDQtdGB0YPRgNGB0LAiLCJ0byI6IlJlcG8ifSx7ImZyb20iOiJSZXBvIiwidGV4dCI6ItCf0YDQvtCy0LXRgNC40YLRjCDRgNCw0LfQvNC10YAg0LggU0hBLTI1NiIsInRvIjoiUmVwbyJ9LHsiZnJvbSI6IlJlcG8iLCJ0ZXh0Ijoi0JDRgtC-0LzQsNGA0L3QviDRgdC-0YXRgNCw0L3QuNGC0Ywg0L_RgNC-0LLQtdGA0LXQvdC90YvQuSDRhNCw0LnQuyIsInRvIjoiQ2FjaGUifSx7ImZyb20iOiJSZXBvIiwidGV4dCI6ItCf0LXRgNC10LTQsNGC0Ywg0LvQvtC60LDQu9GM0L3Ri9C5IEZpbGVIYW5kbGUiLCJ0byI6IlJlbmRlciJ9LHsiZnJvbSI6IlJlbmRlciIsImtpbmQiOiJyZXBseSIsInRleHQiOiLQotC10LrRgdGC0YPRgNCwINCz0L7RgtC-0LLQsCIsInRvIjoiVWkifV0sInBhcnRpY2lwYW50cyI6W3siaWQiOiJVaSIsImxhYmVsIjoi0JjQs9GA0L7QstC-0LkgVUkifSx7ImlkIjoiUmVwbyIsImxhYmVsIjoiQXNzZXRSZXBvc2l0b3J5In0seyJpZCI6Ik1ldGEiLCJsYWJlbCI6ItCc0LXRgtCw0LTQsNC90L3Ri9C1In0seyJpZCI6IkNhY2hlIiwibGFiZWwiOiLQmtC10Ygg0L3QsCDQtNC40YHQutC1In0seyJpZCI6IkNkbiIsImxhYmVsIjoiQ0ROIn0seyJpZCI6IlJlbmRlciIsImxhYmVsIjoi0J_QvtGC0L7QuiBMaWJHRFgifV19LCJkZXNjcmlwdGlvbiI6bnVsbCwiaWQiOiJhc3NldF9yZXF1ZXN0Iiwia2luZCI6InNlcXVlbmNlIiwic291cmNlU2hhMjU2IjoiNjE2YWJiYTk0MWQzNzg3NmY3NGJiYzkxZWQ2NDJiMDQ5OWQ5ZDljZDc4OGRlYmEzOWUyYWRlOWMzYjM1MjNkMiIsInN0eWxlcyI6W10sInRpdGxlIjoi0J_QtdGA0LLQvtC1INC_0L7Qu9GD0YfQtdC90LjQtSDRgNC10YHRg9GA0YHQsCIsInZlcnNpb24iOjF9
```

Диаграмма показывает успешный путь при отсутствии файла в кеше. При совпавшем проверенном хеше скачивание пропускается.

Последовательность запуска:

1. Показать небольшой встроенный экран с шрифтом, прогрессом, ошибкой и повтором.
2. Получить и проверить конфигурацию и совместимый каталог с таймаутом. Использовать условный запрос с `ETag` там, где он поддерживается; `304` сохраняет прежний документ.
3. Посчитать недостающие обязательные файлы и показать размер загрузки.
4. Скачивать в фоне ограниченным числом соединений, с повтором и продолжением после обрыва при поддержке HTTP Range. Для возобновления закреплять неизменяемый объект и проверять итоговый полный хеш.
5. Проверять размер и SHA-256, затем атомарно переносить файл из `.part` в кеш. `ETag` — валидатор HTTP, а SHA-256 берём из каталога.
6. После наличия обязательного набора атомарно активировать снимок каталога. Текстуры создавать и освобождать через штатный поток LibGDX; сеть и проверку файлов не выполнять на потоке рендера.
7. Перед входом в матч убедиться, что весь необходимый игровой набор доступен. Тяжёлые эффекты не должны впервые скачиваться при применении способности.

Хранить кеш в пользовательском каталоге ОС, вне `Cursed Grid.app`, каталога установки и JAR. Один физический файл на SHA-256 можно использовать в нескольких каталогах. Установить лимит диска, освобождать неиспользуемое по LRU, но защищать активный и предыдущий обязательные наборы. Разделить удаляемый кеш и состояние установки; удаление кеша не удаляет аккаунт или сохранения.

Встроенный минимальный UI обязателен. Полный автономный игровой набор — продуктовый выбор: при его отсутствии первый запуск игры без сети потребует отдельного offline-пакета. После полной загрузки нужного набора существующий локальный режим должен работать без CDN. Это нужно проверять отдельно.

### Поведение при сбоях

| Событие | Предлагаемое поведение |
| --- | --- |
| CDN недоступен, нужные файлы уже проверены | Запуск с последним совместимым локальным набором |
| Первый запуск, обязательных файлов нет | Прогресс, повтор, понятная ошибка; не открывать неполноценный матч |
| Ошибка хеша или формата | Удалить временный файл, повторить ограниченно, сохранить прежний активный каталог |
| Нехватка диска | Остановить загрузку до активации, предложить очистку необязательного кеша |
| Новый каталог опубликован во время партии | Зафиксировать текущий снимок до конца партии; применить новый между сессиями |
| Необязательный портрет отсутствует | Встроенная заглушка, запись ошибки, ограниченный повтор |
| Неизвестные обязательные ID или контракт | Отклонить каталог, предложить обновить приложение при необходимости |

## Кеширование и доступ

Предлагаемые настройки, которые нужно проверить на выбранном CDN:

| Путь | Политика |
| --- | --- |
| Файлы и каталоги с хешем в пути | `Cache-Control: public, max-age=31536000, immutable` |
| Изменяемая конфигурация / указатель канала | `Cache-Control: no-cache, max-age=0, must-revalidate`, revalidation через `ETag`; CDN minimum TTL = 0 |
| Политика допуска к online | Проверяется backend при подключении; кеш клиента не является разрешением на игру |

Заголовок запроса клиента не гарантирует принудительное обновление CloudFront: срок кеша определяется также настройками distribution. Для указателей нужно отдельное поведение CDN; при принятии ненулевого TTL фиксируем допустимую задержку обновления. [CloudFront: срок кеширования](https://docs.aws.amazon.com/AmazonCloudFront/latest/DeveloperGuide/Expiration.html).

Для обычных игровых изображений разумно начать с публичного чтения через CDN и приватного S3 origin с доступом CloudFront через OAC. Права записи остаются у издателя; AWS-ключей в клиенте нет. Настройка OAC защищает origin, а доступ зрителей к CDN задаётся отдельно. [CloudFront: доступ к S3 origin](https://docs.aws.amazon.com/AmazonCloudFront/latest/DeveloperGuide/private-content-restricting-access-to-s3.html).

Если нужен закрытый контент, выдавать авторизованным игрокам короткоживущий доступ к CDN или адреса через backend, сохраняя кеш по хешу. Истекающие presigned URL не подходят как постоянные ссылки в долгоживущем каталоге; нужен механизм обновления доступа. Само скачанное изображение нельзя сделать секретным для игрока, который вправе его увидеть. [S3: время жизни presigned URL](https://docs.aws.amazon.com/AmazonS3/latest/userguide/using-presigned-url.html).

## Удалённая конфигурация вместо большого встроенного JSON

В приложение встраивается небольшой набор начальных настроек; изменяемые значения приходят с постоянного адреса вроде `https://config.example.com/client/stable.json`. Это пример домена, не действующий сервис проекта. Для продакшена адрес получения конфигурации должен жить дольше временного туннеля игрового backend.

Публичная конфигурация содержит только известные поля: версию схемы, номер публикации, срок действия, адрес backend, базовый адрес CDN, совместимые каталоги, ссылку на метаданные релизов, объявления и заранее реализованные UI-флаги. Пароли, ключи облака и учётные данные игрока сюда не входят. Новое поле не создаёт новую функциональность, пока код клиента не умеет его обрабатывать.

Порядок выбора: явная локальная настройка разработчика/выбранного сервера → проверенная удалённая конфигурация → последняя допустимая конфигурация → встроенные значения. Переопределения разработки не отключают проверку подписи обновлений. Автоматическую смену сервера показывать пользователю; сохранённые токены не переносить между origin, сохранив нынешнее правило привязки входа к адресу.

«Хорошие настройки» обеспечиваются контрактом: допустимые поля, типы, диапазоны, HTTPS, доверенные источники и совместимость. Клиент проверяет ответ, а не исполняет произвольный JSON. Игровые правила и право входа остаются у backend. Каталог ресурсов и конфигурацию лучше держать отдельными: у них разный объём, срок обновления и область ответственности.

## Публикация и откат

<!-- mermaid:id=content_publish -->
```mermaid
flowchart TB
  Prepare["Подготовить ресурсы для игры"]
  Files["Загрузить новые файлы по хешам"]
  Manifest["Опубликовать неизменяемый каталог"]
  Check["Проверить зависимости через CDN"]
  Switch["Последними обновить метаданные канала"]
  Observe["Проверить работу клиентов"]
  Rollback["Новая ревизия с прежним каталогом"]
  Prepare --> Files
  Files --> Manifest
  Manifest --> Check
  Check -->|Все зависимости доступны| Switch
  Switch --> Observe
  Observe -->|Обнаружена проблема| Rollback
  Rollback -->|Прежний контент и новая ревизия| Switch
%% portable-canonical-v2:eyJhY2Nlc3NpYmlsaXR5IjpudWxsLCJkYXRhIjp7ImRpcmVjdGlvbiI6IlRCIiwiZWRnZXMiOlt7ImZyb20iOiJQcmVwYXJlIiwidG8iOiJGaWxlcyJ9LHsiZnJvbSI6IkZpbGVzIiwidG8iOiJNYW5pZmVzdCJ9LHsiZnJvbSI6Ik1hbmlmZXN0IiwidG8iOiJDaGVjayJ9LHsiZnJvbSI6IkNoZWNrIiwibGFiZWwiOiLQktGB0LUg0LfQsNCy0LjRgdC40LzQvtGB0YLQuCDQtNC-0YHRgtGD0L_QvdGLIiwidG8iOiJTd2l0Y2gifSx7ImZyb20iOiJTd2l0Y2giLCJ0byI6Ik9ic2VydmUifSx7ImZyb20iOiJPYnNlcnZlIiwibGFiZWwiOiLQntCx0L3QsNGA0YPQttC10L3QsCDQv9GA0L7QsdC70LXQvNCwIiwidG8iOiJSb2xsYmFjayJ9LHsiZnJvbSI6IlJvbGxiYWNrIiwibGFiZWwiOiLQn9GA0LXQttC90LjQuSDQutC-0L3RgtC10L3RgiDQuCDQvdC-0LLQsNGPINGA0LXQstC40LfQuNGPIiwidG8iOiJTd2l0Y2gifV0sIm5vZGVzIjpbeyJpZCI6IlByZXBhcmUiLCJsYWJlbCI6ItCf0L7QtNCz0L7RgtC-0LLQuNGC0Ywg0YDQtdGB0YPRgNGB0Ysg0LTQu9GPINC40LPRgNGLIn0seyJpZCI6IkZpbGVzIiwibGFiZWwiOiLQl9Cw0LPRgNGD0LfQuNGC0Ywg0L3QvtCy0YvQtSDRhNCw0LnQu9GLINC_0L4g0YXQtdGI0LDQvCJ9LHsiaWQiOiJNYW5pZmVzdCIsImxhYmVsIjoi0J7Qv9GD0LHQu9C40LrQvtCy0LDRgtGMINC90LXQuNC30LzQtdC90Y_QtdC80YvQuSDQutCw0YLQsNC70L7QsyJ9LHsiaWQiOiJDaGVjayIsImxhYmVsIjoi0J_RgNC-0LLQtdGA0LjRgtGMINC30LDQstC40YHQuNC80L7RgdGC0Lgg0YfQtdGA0LXQtyBDRE4ifSx7ImlkIjoiU3dpdGNoIiwibGFiZWwiOiLQn9C-0YHQu9C10LTQvdC40LzQuCDQvtCx0L3QvtCy0LjRgtGMINC80LXRgtCw0LTQsNC90L3Ri9C1INC60LDQvdCw0LvQsCJ9LHsiaWQiOiJPYnNlcnZlIiwibGFiZWwiOiLQn9GA0L7QstC10YDQuNGC0Ywg0YDQsNCx0L7RgtGDINC60LvQuNC10L3RgtC-0LIifSx7ImlkIjoiUm9sbGJhY2siLCJsYWJlbCI6ItCd0L7QstCw0Y8g0YDQtdCy0LjQt9C40Y8g0YEg0L_RgNC10LbQvdC40Lwg0LrQsNGC0LDQu9C-0LPQvtC8In1dfSwiZGVzY3JpcHRpb24iOm51bGwsImlkIjoiY29udGVudF9wdWJsaXNoIiwia2luZCI6ImZsb3djaGFydCIsInNvdXJjZVNoYTI1NiI6IjA1ZTE5MGY0NDk4NWFkZDc2ZTU1NjlhM2Q3M2Y2ZDkyMDdhNmM4NWYyZmVmMzYxMjVkYzhmMTE4ZTlmMzNiYmIiLCJzdHlsZXMiOltdLCJ0aXRsZSI6ItCf0YPQsdC70LjQutCw0YbQuNGPINC4INC-0YLQutCw0YIg0YDQtdGB0YPRgNGB0L7QsiIsInZlcnNpb24iOjF9
```

1. Художник добавляет исходник; подготовка создаёт оптимизированный ресурс для игры.
2. CI собирает явный список: проверяет обязательные ID, форматы, размеры изображений, параметры кадров и отсутствие исходников в выдаче.
3. Рассчитывает SHA-256 и загружает новые файлы под новыми именами.
4. Загружает неизменяемый каталог; проверяет его вместе с зависимостями через путь доставки CDN.
5. Последним публикует подписанные метаданные канала, указывающие на полностью готовый каталог. Конкурентные публикации сериализуются либо используют условную запись по предыдущей ревизии.
6. При проблеме выпускает новую ревизию метаданных, ссылающуюся на прежний каталог. Новые файлы не удаляются немедленно.

Атомарность здесь — переключение одной точки входа после загрузки зависимостей, а не транзакция всех объектов S3. Хранить ресурсы поддерживаемых клиентов и защищённое окно отката. Сборку мусора выполнять по ссылкам из сохранённых каталогов; универсальное «удалить старше 30 дней» может сломать ещё поддерживаемый клиент.

## Как встраивать в текущий код

Предлагаемые контракты, без создания классов в этой задаче:

| Место | Будущее изменение |
| --- | --- |
| `client-libgdx/build.gradle.kts` | Явный список ресурсов для игры; затем разделение встроенного минимума и загружаемых пакетов |
| `assets/*Catalog` | Стабильные ID и адаптер существующих путей; сохранить параметры отображения |
| `GameAssets` | Единый `AssetSource`/`FileHandleResolver` для `AssetManager` и повторных чтений `Pixmap` |
| Прямые обращения к файлам в остальных классах | Инвентаризировать и перевести на тот же источник; одного изменения `GameAssets` недостаточно |
| `LoadingScreen` и старт приложения | Загрузка и проверка обязательных групп до создания игровых текстур |
| `ClientLaunchConfig` | Совместимый переход от локальных параметров к небольшому bootstrap и проверенному remote config |
| Упаковка и runtime smoke | Проверять встроенный минимум и контракты каталогов вместо требования всех изображений внутри JAR |

Начать с совместимого слоя поверх локальных ресурсов и только затем менять источник на кеш/CDN. Движок `engine` не должен зависеть от S3, HTTP или UI-кеша.

## Критерии готовности и цена решения

Перед переносом измерить архив и распакованную сборку по частям: ресурсы, Java runtime, JAR приложения, зависимости, native-библиотеки. Фиксировать отдельно размер загрузки первого запуска, повторного запуска и замены одного портрета. До этих измерений обещать установщик конкретного размера нельзя.

Приёмка: замена одного совместимого портрета меняет каталог и скачивает только новый файл; повторный запуск с тёплым кешем не скачивает неизменившиеся ресурсы; обрыв или неверный хеш не активирует неполный набор; старый клиент получает совместимый каталог; прогретый локальный режим работает без CDN; новый файл не меняет обрезку или анимацию неожиданно.

Основные эксплуатационные расходы: хранение версий, исходящий трафик CDN, запросы и сопровождение публикаций. Для ориентира: 10 000 холодных загрузок набора в 200 МиБ — около 1,9 ТиБ передачи, до попаданий в локальный кеш. Это объём, не оценка тарифа. Конкретный провайдер и регион выбираются после замеров аудитории и трафика.

Перед реализацией остаётся выбрать: обязательный offline-набор, политику HD, лимит кеша, публичность контента и окно поддержки старых каталогов. Рекомендуемый старт: обязательный игровой набор, необязательный HD, публичное чтение CDN и сохранение последнего рабочего каталога.
