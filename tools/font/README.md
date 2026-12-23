# Шрифты Involta Voice Keyboard

Всё приложение и клавиши — **Involta Volki** (https://github.com/Involta/volki, © 2026 Involta, SIL OFL 1.1).
Знак, которого нет в Volki, — только из **Inter Regular** (© The Inter Project Authors, SIL OFL 1.1),
оригинальный файл без изменений. Системный шрифт для текста не используется. Файлы в APK — `assets/fonts/`.

## Involta Volki — скачивается при сборке

`InvoltaVolki-Regular/Medium/SemiBold/Bold.ttf` в git не лежат. `tools/fetch-volki.sh` (его вызывает
`build.sh`) при каждой сборке:

1. узнаёт текущий коммит ветки `main` репозитория Involta/volki (GitHub API);
2. скачивает по этому коммиту `SHA256SUMS` и четыре файла из `fonts/ttf/` — файлы и суммы из одного коммита;
3. сверяет каждый файл с их `SHA256SUMS` (не с нашим закреплённым хешем) и пишет коммит в лог и в `COMMIT`.

Результат — `.cache/assets/volki/` (`SHA256SUMS`, `ttf/*.ttf`, `COMMIT`). Gradle (`copyFonts`) ещё раз
сверяет файлы с `SHA256SUMS` и пишет коммит Volki в лог сборки. Другой каталог — `voicelab.volkiDir`
в `local.properties` или `VOICELAB_VOLKI_DIR`.

На Windows (Git Bash) то же самое: `bash tools/fetch-volki.sh`, затем обычная сборка Gradle.
`bash tools/fetch-volki.sh --offline` только проверяет уже скачанное.

## Inter Regular — в репозитории, без изменений

`tools/font/Inter-Regular.ttf`, sha256 `40d692fce188e4471e2b3cba937be967878f631ad3ebbbdcd587687c7ebe0c82`
(411 640 байт, в `fonts.lock`) — файл `extras/ttf/Inter-Regular.ttf` из официального релиза Inter 4.1
(«Version 4.001;git-9221beed3»):

```
curl -L -o Inter-4.1.zip https://github.com/rsms/inter/releases/download/v4.1/Inter-4.1.zip
sha256sum Inter-4.1.zip        # 9883fdd4a49d4fb66bd8177ba6625ef9a64aa45899767dde3d36aa425756b11e
unzip Inter-4.1.zip extras/ttf/Inter-Regular.ttf LICENSE.txt
```

Лицензия — `app/src/main/assets/licenses/OFL-Inter.txt` (`LICENSE.txt` того же архива).

Размер знаков Inter не подгоняется под Volki: при одном кегле «x» Inter выше на 3,7 % (0,5459 em против
0,5264 у Volki), «H» — на 3,3 % (0,7275 против 0,7046).

Новый знак в раскладке, меню долгого нажатия или `strings.xml` ловит `KeyFontCoverageTest` (keymodel): каждый
должен быть в Volki ∪ Inter, а `KeyFont.INTER_CHARS` — ровно знаки подписей клавиш, которых нет в Volki.

## Как выбирается шрифт (`Volki.kt`, `ime/KeyFont.kt`)

Каждое начертание Volki (Regular, Medium, SemiBold, Bold) — один `Typeface` с запасным Inter Regular; он же
у клавиш, подсказок, окна отладки, редактора диктовки (EditText) и Compose (`Volki.family`).

- API 29+: `Typeface.CustomFallbackBuilder(Volki).addCustomFallback(Inter)`, без `setSystemFallback`.
- API 26–28: та же цепочка через скрытый `android.graphics.FontFamily` и `Typeface.createFromFamiliesWithDefault`
  (как в androidx `TypefaceCompatApi26Impl`/`28Impl`). Если он не сработал (лог `Volki`), меню долгого нажатия
  выбирает шрифт подписи само (`KeyFont.forText`).
- Последним в цепочке Android всегда ставит системный шрифт (на 28 его имя — обязательный аргумент, на 29+
  `CustomFallbackBuilder` добавляет его сам). До него доходят только знаки вне Volki ∪ Inter — эмодзи и
  буквы других письменностей в набранном тексте, подсказках и словах из словаря пользователя.
- Эмодзи (панель эмодзи, лента эмодзи, вкладки разделов) рисуются системным шрифтом эмодзи.
- Значки клавиш (⇧ ⌫ ↵ ✱ глобус, смайлик, микрофон) — формы `IconShapes`, не знаки шрифта, и в окне отладки тоже.

Текст лицензии Volki с обеими строками копирайта — `app/src/main/assets/licenses/OFL-Volki.txt`,
лицензия Inter — `OFL-Inter.txt`.

## Размеры подписей

Кегли и базовые линии — `KeyText` (доли высоты клавиши): высоты знаков сняты со снимков iPhone
(клавиша 119,2 px при ширине 1080) и делятся на долю кегля в Involta / Volki (рисунок тот же) («H» 0,7046, «x» 0,5264).
