"""Словоформы OpenCorpora в main_ru.dict: новые формы добавляются, слова словаря не меняются.

python oc_merge.py IN.dict PYMORPHY_WHL REMOVED.txt OUT.dict [VERSION] [REPORT.md]

- Не берутся разборы с пометками Abbr (аббревиатура), Erro (опечатка), Arch (устаревшее),
  Dist (искажённое); форма — только русские буквы и дефис, не короче 2 букв.
- Форма, которая уже есть в словаре (без учёта регистра), не трогается: частота, флаги, связи.
- Удалённые при чистке v19 слова (REMOVED.txt) не возвращаются ни в каком регистре.
- Частота новой формы: самая частая форма той же лексемы в словаре минус 30, не ниже 5;
  ни одной формы лексемы в словаре нет — 10. У омонимов — лучшая из лексем.
  Частота формы словаря засчитывается лексеме, только если у этой формы в OpenCorpora одна
  лексема: иначе «для» (предлог, 191) подняло бы все формы «длить» (деепричастие «для»),
  «из» — имя «Иза», «части» — глагол «частить». Однозначность — с точностью до «е»/«ё»
  («нее» в словаре — это и «неё», а не только имя «Нея»).
- Имена, фамилии, отчества, топонимы, организации, марки (Name, Surn, Patr, Geox, Orgn, Trad)
  пишутся с большой буквы (части через дефис длиннее 2 букв тоже), если у формы нет
  нарицательного разбора.
- Имена, фамилии, отчества, топонимы, организации, у лексемы которых нет форм в словаре
  (частота 10), помечаются «не слово» (0x02): клавиатура их знает и не исправляет, но не
  предлагает и не ставит автозаменой.
- Если какая-то форма лексемы в словаре помечена как грубая (флаг 0x01), новая форма тоже.
- Пометки источника нет. Словарь больше 16 МБ, поэтому пишется с флагом широких адресов
  (см. aosp_dict.py: код размера 3 = 4 байта).
"""
from __future__ import annotations

import re
import sys
import time
from collections import Counter
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
from aosp_dict import Dict, Word, read_dict, write_dict  # noqa: E402
from opencorpora import entries  # noqa: E402

SKIP = {"Abbr", "Erro", "Arch", "Dist"}
PROPER = {"Name", "Surn", "Patr", "Geox", "Orgn", "Trad"}
FORM = re.compile(r"[а-яё]+(?:-[а-яё]+)*")
LOWER = 30
MIN_FREQ = 5
NO_LEMMA = 10


def capitalize(form: str) -> str:
    parts = form.split("-")
    return "-".join(p[:1].upper() + p[1:] if i == 0 or len(p) > 2 else p for i, p in enumerate(parts))


def merge(d: Dict, whl: str, removed: set[str]) -> tuple[Dict, dict]:
    v20: dict[str, int] = {}       # нижний регистр → лучшая частота (не служебные)
    present: set[str] = set()      # нижний регистр, все записи
    offensive: set[str] = set()
    for w in d.words:
        k = w.word.lower()
        present.add(k)
        if w.offensive:
            offensive.add(k)
        if not w.not_a_word and w.freq > v20.get(k, -1):
            v20[k] = w.freq
    lex_best: dict[str, int] = {}  # лексема → лучшая частота однозначной формы в словаре
    lexes_of: dict[str, set[str]] = {}  # форма словаря («ё» → «е») → лексемы
    v20e: dict[str, int] = {}
    for k, f in v20.items():
        e = k.replace("ё", "е")
        if f > v20e.get(e, -1):
            v20e[e] = f
    lex_off: set[str] = set()
    cand: dict[str, list] = {}     # форма → [лексемы], нарицательный разбор есть
    stats = Counter()
    for form, para, stem, idx, tag in entries(whl):
        stats["records"] += 1
        lex = f"{para}:{stem}"
        fe = form.replace("ё", "е")
        if fe in v20e:
            lexes_of.setdefault(fe, set()).add(lex)
        if form in offensive:
            lex_off.add(lex)
        gr = set(tag.replace(" ", ",").split(","))
        if gr & SKIP:
            stats["skip_tag"] += 1
            continue
        if len(form) < 2 or not FORM.fullmatch(form):
            stats["skip_form"] += 1
            continue
        if form in present:
            continue
        if form in removed:
            stats["skip_removed"] += 1
            continue
        c = cand.get(form)
        if c is None:
            c = cand[form] = [[], False]
        c[0].append(lex)
        if not gr & PROPER:
            c[1] = True
    for form, ls in lexes_of.items():
        if len(ls) == 1:
            (lex,) = ls
            if v20e[form] > lex_best.get(lex, -1):
                lex_best[lex] = v20e[form]
        else:
            stats["ambiguous_v20_forms"] += 1
    words = list(d.words)
    for form, (lexes, common) in cand.items():
        freq = max(max(lex_best[x] - LOWER, MIN_FREQ) if x in lex_best else NO_LEMMA for x in lexes)
        off = any(x in lex_off for x in lexes)
        rare_name = not common and all(x not in lex_best for x in lexes)
        words.append(Word(form if common else capitalize(form), freq, rare_name, off))
        stats["added_rare_names"] += rare_name
        stats["added"] += 1
        stats["added_proper"] += not common
        stats["added_offensive"] += off
        stats["added_no_lemma"] += all(x not in lex_best for x in lexes)
    stats["words"] = len(words)
    return Dict(d.header, words).with_wide(), dict(stats)


def main(argv: list[str]) -> int:
    if len(argv) < 4:
        print(__doc__)
        return 2
    src, whl, rm, dst = argv[:4]
    d = read_dict(src)
    removed = {line.split("#", 1)[0].strip().lower() for line in open(rm, encoding="utf-8")} - {""}
    nd, stats = merge(d, whl, removed)
    if len(argv) > 4:
        nd = nd.with_header_attrs(version=argv[4], date=str(int(time.time())))
    n = write_dict(nd, dst)
    print(stats, "байт:", n)
    if len(argv) > 5:
        added = [w for w in nd.words[len(d.words):]]
        hist = Counter(min(w.freq // 10 * 10, 120) for w in added)
        with open(argv[5], "w", encoding="utf-8") as out:
            out.write(f"# OpenCorpora → main_ru.dict\n\n{stats}\n\nбайт: {n}\n\n## Частоты новых форм\n\n")
            for k in sorted(hist):
                out.write(f"- {k}–{k + 9}: {hist[k]}\n")
            out.write("\n## Самые частые новые формы\n\n")
            for w in sorted(added, key=lambda w: -w.freq)[:300]:
                out.write(f"- {w.word} {w.freq}{' O' if w.offensive else ''}\n")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
