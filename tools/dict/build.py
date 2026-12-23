"""Сборка нового main_ru.dict: удалить отмеченные слова (вместе со связями на них) и добавить сленг.

python build.py IN.dict REMOVE.txt SLANG_FINAL.tsv OUT.dict [VERSION]
- REMOVE.txt — по слову на строку, точное написание из словаря («КПК»); # — комментарий;
- SLANG_FINAL.tsv — слово<TAB>частота (итог slang.py): слово добавляется или получает эту
  частоту; служебная запись («щас») становится обычным словом;
- VERSION — новое значение атрибута version в заголовке (дата ставится текущая).
"""
from __future__ import annotations

import sys
import time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
from aosp_dict import Dict, Word, read_dict, write_dict  # noqa: E402


def read_list(path: str) -> list[str]:
    out = []
    for line in open(path, encoding="utf-8"):
        line = line.split("#", 1)[0].strip()
        if line:
            out.append(line)
    return out


def apply(d: Dict, remove: list[str], add: list[tuple[str, int]]) -> tuple[Dict, dict]:
    by_word = {w.word: w for w in d.words}
    missing = [r for r in remove if r not in by_word]
    if missing:
        raise ValueError("нет в словаре: " + ", ".join(missing[:20]))
    gone = set(remove)
    words = [w for w in d.words if w.word not in gone]
    links_dropped = 0
    for w in words:
        if w.bigrams:
            kept = [(t, f) for t, f in w.bigrams if t not in gone]
            links_dropped += len(w.bigrams) - len(kept)
            w.bigrams = kept
    links_dropped += sum(len(by_word[r].bigrams) for r in gone)
    present = {w.word: w for w in words}
    added = changed = 0
    for s, f in add:
        w = present.get(s)
        if w is None:
            w = Word(s, f)
            words.append(w)
            present[s] = w
            added += 1
        else:
            w.freq = f
            w.not_a_word = False
            changed += 1
    stats = {"removed": len(gone), "links_dropped": links_dropped, "added": added, "changed": changed,
             "words": len(words)}
    return Dict(d.header, words), stats


def main(argv: list[str]) -> int:
    src, rm, sl, dst = argv[:4]
    d = read_dict(src)
    add = [(a, int(b)) for a, b in (line.split("\t") for line in read_list(sl))]
    nd, stats = apply(d, read_list(rm), add)
    if len(argv) > 4:
        nd = nd.with_header_attrs(version=argv[4], date=str(int(time.time())))
    n = write_dict(nd, dst)
    back = read_dict(dst)
    assert len(back.words) == stats["words"], "после записи другое число слов"
    print(stats, "байт:", n)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
