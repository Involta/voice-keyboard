# Сторонние компоненты Involta Voice Keyboard

Всё, что не написано для Involta Voice Keyboard: откуда взято, под какой лицензией и что изменено.
Исходники нативного движка лежат в `third_party/` (подробно — [third_party/README.md](third_party/README.md)),
большие файлы (модели, словари, шрифты) — в релизе GitHub, их sha256 — в lock-файлах.

## Исходники в репозитории (`third_party/`)

| Компонент | Источник | Версия | Лицензия | Изменения |
|---|---|---|---|---|
| sherpa-onnx | [ai-babai/sherpa-onnx](https://github.com/ai-babai/sherpa-onnx) (форк [k2-fsa/sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx)) | `411c7c3ed6232348add92537fdfd61f7f5b6588d` | Apache-2.0 | Involtax: `online-recognizer-gigaam-v4-impl.cc` — modified_beam_search, hotwords, вероятности токенов; см. [NOTICE-Involtax.md](third_party/sherpa-onnx/NOTICE-Involtax.md). Взята только часть для Android |
| kaldi-native-fbank | [csukuangfj/kaldi-native-fbank](https://github.com/csukuangfj/kaldi-native-fbank) | v1.23.3 | Apache-2.0 | нет |
| kaldi-native-io | [csukuangfj/kaldi_native_io](https://github.com/csukuangfj/kaldi_native_io) | v1.23.2 | Apache-2.0 | нет |
| kissfft | [mborgerding/kissfft](https://github.com/mborgerding/kissfft) | `febd4caeed32` | BSD-3-Clause | нет |
| OpenFst | [csukuangfj/openfst](https://github.com/csukuangfj/openfst) | v1.8.5-2026-11-21 | Apache-2.0 | нет |
| utf8proc | [JuliaStrings/utf8proc](https://github.com/JuliaStrings/utf8proc) | v2.12.0 | MIT + Unicode | нет |
| kaldifst | [k2-fsa/kaldifst](https://github.com/k2-fsa/kaldifst) | v1.9.2 | Apache-2.0 | нет |
| kaldi-decoder | [k2-fsa/kaldi-decoder](https://github.com/k2-fsa/kaldi-decoder) | v0.5.0 | Apache-2.0 | нет |
| kaldi-hmm-gmm | [csukuangfj/kaldi-hmm-gmm](https://github.com/csukuangfj/kaldi-hmm-gmm) | v1.3.5 | Apache-2.0 | нет |
| simple-sentencepiece | [pkufool/simple-sentencepiece](https://github.com/pkufool/simple-sentencepiece) | v0.7 | Apache-2.0 | нет |
| nlohmann/json | [nlohmann/json](https://github.com/nlohmann/json) | v3.12.0 | MIT | нет |
| websocketpp | [zaphoyd/websocketpp](https://github.com/zaphoyd/websocketpp) | `b9aeec6eaf3d` | BSD-3-Clause | нет |
| asio | [chriskohlhoff/asio](https://github.com/chriskohlhoff/asio) | asio-1-24-0 | BSL-1.0 | нет |
| Eigen | [libeigen/eigen](https://gitlab.com/libeigen/eigen) | 5.0.1 | MPL-2.0 | нет |

Проверка, что изменён только файл из NOTICE: `python3 tools/check-third-party.py`.

## Файлы, которые скачиваются при сборке (в APK)

| Файл | Источник | Лицензия | Изменения |
|---|---|---|---|
| Модель GigaAM-v4 RNNT, потоковая 640 мс (`gigaam-models.lock`) | [salute-developers/GigaAM](https://github.com/salute-developers/GigaAM), ONNX-экспорт [ai-babai/gigaam-v4-onnx](https://huggingface.co/ai-babai/gigaam-v4-onnx), ревизия `00936113c4cc` | MIT | нет; `bpe.vocab` получен из `v4_rnnt_640ms_e2e_tokenizer.model` |
| `main_ru-v26.dict` (`dictionaries.lock`) | `main_ru__experimental.dict` из [Helium314/aosp-dictionaries](https://codeberg.org/Helium314/aosp-dictionaries); данные — [Leipzig Corpora Collection](https://wortschatz.uni-leipzig.de/en/download/) | CC BY 4.0 (списки слов, по README репозитория) | наши: удалены и добавлены слова, добавлены словоформы OpenCorpora (CC BY-SA 3.0), скрипты — `tools/dict` |
| `main_en_us-v6.dict` (`dictionaries.lock`) | `main_en_us__experimental.dict` из [Helium314/aosp-dictionaries](https://codeberg.org/Helium314/aosp-dictionaries); данные — Leipzig Corpora Collection | CC BY 4.0 (списки слов, по README репозитория) | наши: удалены строки из `tools/dict/main_en_us-v2…v6-removed.txt` |
| `pymorphy3_dicts_ru-2.4.417150.4580142` (`dictionaries.lock`) | [pymorphy3-dicts](https://github.com/no-plagiarism/pymorphy3-dicts), данные [OpenCorpora](https://opencorpora.org) | пакет — MIT, данные OpenCorpora — CC BY-SA 3.0 | нет; в APK — только файлы данных |
| SAGE `sage-fredt5-distilled-95m` (`sage-model.lock`) | [ai-forever/sage-fredt5-distilled-95m](https://huggingface.co/ai-forever/sage-fredt5-distilled-95m), ревизия `ed51b4a46603` | MIT | конвертирована в ONNX int8 (encoder + decoder с KV-кэшем) |
| Involta Volki, Regular/Medium/SemiBold/Bold (скачивается при сборке, `tools/fetch-volki.sh`) | [Involta/volki](https://github.com/Involta/volki), ветка `main`, сверка с их `SHA256SUMS` | SIL OFL 1.1 | нет |
| `Inter-Regular.ttf` (в репозитории, `tools/font/`, `fonts.lock`) | [Inter](https://github.com/rsms/inter) 4.1, официальный релиз [v4.1](https://github.com/rsms/inter/releases/tag/v4.1), `Inter-4.1.zip` → `extras/ttf/Inter-Regular.ttf` | SIL OFL 1.1 (`OFL-Inter.txt`) | нет |

О лицензии Helium314/aosp-dictionaries: файл `LICENSE` в корне репозитория — GPL-3.0 (код и скрипты
репозитория). Лицензия каждого словаря указана отдельно в таблице его README; у `main_ru__experimental`
и `main_en_us__experimental` это «source lists under CC BY 4.0» (Leipzig Corpora Collection).
Атрибуция Leipzig Corpora Collection и OpenCorpora показывается в приложении.

## Библиотеки Gradle (скачиваются при сборке с Google Maven и Maven Central)

| Компонент | Лицензия |
|---|---|
| AndroidX: core, activity, lifecycle, Compose, Material 3 | Apache-2.0 |
| Kotlin stdlib, kotlinx.coroutines | Apache-2.0 |
| ONNX Runtime 1.32.0 (Microsoft), официальные исходники (коммит `fab30a46491a40f5e4c968b80e8a59acbbb91b53`, тег v1.32.0) без изменений, собраны нами без телеметрии (`--no_telemetry`, `tools/build-ort.sh`) — голосовой ввод (sherpa-onnx собран на его заголовках и `libonnxruntime.so`) и SAGE; в APK один `libonnxruntime.so` | MIT |
| JUnit 4 (только тесты) | EPL-1.0 |
| Gradle Wrapper 8.14.3 (`gradlew`, `gradle/wrapper/`) | Apache-2.0 |

## Прочее в репозитории

| Компонент | Где | Лицензия |
|---|---|---|
| Unicode `emoji-test.txt` v18.0 | `app/src/main/assets/emoji-test.txt`, без изменений | Unicode License v3 |
| Контуры значков Material Icons | `res/drawable/vk_*.xml`, `ime/Glyphs.kt`, `ime/ToolbarView.kt` | Apache-2.0 |

## Инструменты сборки (`build.sh`, не попадают в APK)

| Инструмент | Версия | Лицензия |
|---|---|---|
| Eclipse Temurin JDK | 17.0.21.1+2 | GPL-2.0 with Classpath Exception |
| CMake | 3.31.12 | BSD-3-Clause |
| Android NDK | r27c | Android Software Development Kit License |
| Android SDK cmdline-tools, platform 35, build-tools 35.0.0 | 21.0 (15641748) | Android Software Development Kit License (принимает человек) |
