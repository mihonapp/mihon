<p align="center">
  <img alt="Mihon" src="./.github/assets/logo.png" width="80">
</p>

<p align="center">
  Based on <a href="https://github.com/mihonapp/mihon">Mihon</a> — a manga, webtoon, and comic reader for Android 8+.<br>
  <a href="https://mihon.app">mihon.app</a> · <a href="https://discord.gg/mihon">Discord</a> · Apache-2.0<br>
  <sub>Official builds and the full description: <a href="https://github.com/mihonapp/mihon">mihonapp/mihon</a>.</sub>
</p>

---

# Mihon fork

Unofficial build on current [upstream](https://github.com/mihonapp/mihon). The changes are in [PR #4212](https://github.com/mihonapp/mihon/pull/4212).

[![Download](https://img.shields.io/github/v/release/slava29r/mihon?label=Download&style=for-the-badge)](https://github.com/slava29r/mihon/releases/latest)
[![PR](https://img.shields.io/badge/upstream-PR%20%234212-181717?style=for-the-badge&logo=github)](https://github.com/mihonapp/mihon/pull/4212)

> Not an official Mihon release. Package `app.mihon.dev`. The version in the app starts with `0.21.3-custom`.

## What changed

| | |
|---|---|
| Library ratings | A source rating and vote count on the card, normalized to a 10-point scale, with sorts. |
| Download window | New chapters download only within a few unread chapters after the furthest one you have read or started. The default is the next 5. |
| Chapter-count search | In global search and migration, "By chapter count" asks the first 10 results of a source for their counts and re-sorts as answers arrive. |
| Update errors | A series that failed to update is marked. The mark can be shown and sorted. |
| Download queue | Attempt count and a short error. A chapter can start immediately, and its series can be opened. A paused queue can resume after 5–60 minutes. |
| Sources | Each source shows how many library series come from it and how many failed to update. A long-press opens that list or migrates all of them. |
| Extensions | Each extension shows the same library series count. |
| Continuous reading | Chapters are one strip. The chapters behind and ahead load together, a loading gap shows at the edge while they are fetched, and the page on screen stays put. Delete-after-read waits until you leave the reader. |

Download: [releases](https://github.com/slava29r/mihon/releases/latest).

---

# Mihon — форк

Неофициальная сборка поверх актуального [upstream](https://github.com/mihonapp/mihon). Изменения собраны в [PR #4212](https://github.com/mihonapp/mihon/pull/4212).

> Не официальный релиз Mihon. Сборка `app.mihon.dev`, версия в приложении начинается с `0.21.3-custom`.

## Что изменено

| | |
|---|---|
| Оценки в библиотеке | На карточке — оценка источника и число голосов, приведены к шкале 10. Есть сортировки. |
| Окно автозагрузки | Новые главы качаются только в пределах нескольких непрочитанных после самой дальней прочитанной или начатой. По умолчанию — следующие 5. |
| Поиск по числу глав | В общем поиске и при миграции сортировка «По количеству глав» запрашивает число глав у первых 10 результатов источника и пересортировывает по мере ответов. |
| Ошибки обновления | Серия, которую не удалось обновить, помечается. Пометку можно показать и отсортировать по ней. |
| Очередь загрузок | Видны попытка и короткая ошибка. Главу можно запустить сразу, открыть её серию. Паузу можно возобновлять через 5–60 минут. |
| Источники | У источника — сколько серий библиотеки с него и сколько с ошибкой обновления. Долгое нажатие открывает этот список или миграцию всех этих серий. |
| Расширения | У расширения тот же счётчик серий библиотеки. |
| Непрерывное чтение | Главы идут одной лентой. Запас сзади и впереди догружается целиком, на время загрузки на краю видна заглушка, страница на экране не сбрасывается. Удаление после прочтения ждёт выхода из читалки. |

Скачать: [релизы](https://github.com/slava29r/mihon/releases/latest).

---

## Upstream

Reader tools, trackers, backups, and the rest come from [Mihon](https://github.com/mihonapp/mihon). Description, build, and license: [upstream README](https://github.com/mihonapp/mihon/blob/main/README.md).

Калибровки читалки, трекеры, резервные копии и остальные возможности — из [Mihon](https://github.com/mihonapp/mihon). Описание, сборка и лицензия: [README upstream](https://github.com/mihonapp/mihon/blob/main/README.md).
