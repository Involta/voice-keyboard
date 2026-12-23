# Инструменты словаря подсказок (main_ru.dict)

Словарь — AOSP binary dict v2 (Leipzig Corpora Collection, CC BY 4.0), лежит вне репозитория
(каталог словарей, см. `dictionaries.lock`). Читает его `keymodel/.../words/WordDict.kt`.
Скриптам нужен только Python 3.10+ без пакетов.

- `aosp_dict.py` — чтение и запись формата целиком: слова, частоты, флаги, сокращения, связи
  «следующее слово». `python aosp_dict.py roundtrip IN OUT` — прочитать и записать заново;
  на исходном словаре даёт файл байт в байт (sha256 тот же). `dump IN OUT.tsv` — выгрузка.
- `candidates.py DICT PYMORPHY_WHL OUT_DIR [N]` — кандидаты на удаление: редкие слова на одну
  опечатку от частых (мешают автозамене, как «КПК» для «кпк» → «как») и мусор. Таблица `.md` и `.csv`.
- `slang_ru.tsv` — сленг и новые слова с частотой по популярности.
- `slang.py DICT slang_ru.tsv PYMORPHY_WHL OUT.md [OUT_FINAL.tsv]` — что из сленга уже есть,
  и итоговые частоты: снижаются, если новое слово перебивало бы опечатки частых обычных слов.
- `build.py IN.dict REMOVE.txt SLANG_FINAL.tsv OUT.dict [VERSION]` — новый словарь: удаление
  слов вместе со связями на них, добавление сленга, версия и дата в заголовке.
- `opencorpora.py PYMORPHY_WHL OUT.tsv` — все словоформы OpenCorpora из words.dawg pymorphy3
  (перебор ключей по «guide» dawgdic): форма, лексема (парадигма:основа), номер формы, граммемы.
- `oc_merge.py IN.dict PYMORPHY_WHL REMOVED.txt OUT.dict [VERSION] [REPORT.md]` — словарь v21:
  формы OpenCorpora добавляются, слова словаря не меняются (правила — в начале файла).

Словарь больше 16 МБ не помещается в 3-байтные адреса AOSP, поэтому с v21 — флаг заголовка
«широкие адреса» (0x4000): код размера 3 у адреса детей и у смещения связи значит 4 байта.
`aosp_dict.py` и `WordDict.kt` читают оба варианта; `Dict.with_wide()` включает флаг.
