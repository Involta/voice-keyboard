"""Сленг для main_ru.dict: что уже есть в словаре и не станет ли новое слово ложной целью автозамены.

Перехват: опечатка T обычного слова R (одна правка: соседняя клавиша, пропуск, лишняя буква,
перестановка) сейчас исправляется на R. Если новое слово S тоже на одну правку от T и чаще R,
автозамена уйдёт на S. Для каждого S считаем такие пары (R частотой ≥ 50 — цели автозамены).
Порядок в Suggester — по частоте за вычетом цены правки, поэтому сравниваем частоты.

python slang.py DICT slang_ru.tsv PYMORPHY_WHL OUT.md [OUT_FINAL.tsv]
"""
from __future__ import annotations

import sys
from collections import defaultdict
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
from aosp_dict import read_dict  # noqa: E402
import zipfile  # noqa: E402

from candidates import ALPHABET, Dawg, neighbors  # noqa: E402

TARGET_MIN = 50


def load_slang(path: str) -> list[tuple[str, int]]:
    out = []
    for line in open(path, encoding="utf-8"):
        line = line.strip()
        if not line or line.startswith("#"):
            continue
        w, f = line.split("\t")
        out.append((w, int(f)))
    return out


SUB = 40   # соседняя клавиша: в Suggester цена по точке касания, в среднем меньше одной правки
EDIT = 60  # пропуск, лишняя буква, перестановка (TypingModel.EDIT)
PROTECT = 90  # обычные слова с такой частотой и выше новое слово не перебивает


def one_edit(w: str, nb: dict[str, set[str]]) -> dict[str, int]:
    """Опечатки слова с ценой: соседняя клавиша, пропуск, лишняя буква, перестановка."""
    out: dict[str, int] = {}

    def put(t: str, c: int) -> None:
        if t != w and c < out.get(t, 1 << 30):
            out[t] = c
    n = len(w)
    for i, c in enumerate(w):
        for x in nb.get(c, ()):
            put(w[:i] + x + w[i + 1:], SUB)
    for i in range(n):
        put(w[:i] + w[i + 1:], EDIT)
    for i in range(n + 1):
        for x in ALPHABET:
            put(w[:i] + x + w[i:], EDIT)
    for i in range(n - 1):
        if w[i] != w[i + 1]:
            put(w[:i] + w[i + 1] + w[i] + w[i + 2:], EDIT)
    return out


def steals(s: str, fs: int, nb, exists: set[str], target: dict[str, int], skip: set[str]) -> list[tuple[int, int, str, str]]:
    """Опечатки T, которые уйдут с обычного слова R на s: (порог частоты s, частота R, T, R).
    Порог — частота s, при которой s уже не перебивает R."""
    out = []
    for t, cs in one_edit(s, nb).items():
        if len(t) < 3 or t in exists or t in skip:
            continue
        best = None
        for r, cr in one_edit(t, nb).items():
            fr = target.get(r)
            if fr is None or r == s or r in skip:
                continue
            if best is None or fr - cr > best[0] - best[1]:
                best = (fr, cr, r)
        if best is None:
            continue
        fr, cr, r = best
        limit = fr - cr + cs  # s выигрывает, если fs > limit
        if fs > limit:
            out.append((limit, fr, t, r))
    out.sort(key=lambda x: (x[0], -x[1]))
    return out


def main(argv: list[str]) -> int:
    d = read_dict(argv[0])
    slang = load_slang(argv[1])
    with zipfile.ZipFile(argv[2]) as z:
        morph = Dawg(z.read("pymorphy3_dicts_ru/data/words.dawg"))
    argv = argv[:2] + argv[3:]
    groups: dict[str, list] = defaultdict(list)
    for w in d.words:
        groups[w.word.lower()].append(w)
    # Цель автозамены: подсказываемое слово (не «не слово», не грубое) с частотой ≥ 50.
    target = {}
    exists = set()
    for k, ws in groups.items():
        ok = [w.freq for w in ws if not w.not_a_word]
        if ok:
            exists.add(k)
        good = [w.freq for w in ws if not w.not_a_word and not w.offensive]
        if good and max(good) >= TARGET_MIN:
            target[k] = max(good)
    nb = neighbors()
    new_freq = dict(slang)
    final: dict[str, int] = {}

    lines = [
        "# Сленг и новые слова для main_ru.dict",
        "",
        "Частоты — шкала словаря 0–255 (логарифмическая). Для ориентира: «сейчас» 143, «хорошо» 146, "
        "«телефон» 116, «интернет» 113, «нормально» 107, «спасибо» 89, «привет» 81, «окей» 77. "
        "Корпус Leipzig новостной, разговорные слова в нём занижены, поэтому самые ходовые новые слова "
        "получают 110–125, средние 85–100, редкие 65–80. Цель автозамены — слово с частотой ≥ 50.",
        "",
        "Проверка на ложную автозамену. Опечатка обычного слова (одна правка: соседняя клавиша — цена ≈40, "
        "пропуск, лишняя буква, перестановка — 60, как в Suggester) сейчас исправляется на обычное слово; "
        "после добавления она ушла бы на новое, если у нового «частота − цена» больше. Если так выходит "
        f"для слова частотой ≥ {PROTECT}, частота нового слова снижена до безопасной. Оставшиеся перехваты — "
        f"у слов реже {PROTECT} (в основном имена и редкие формы), примеры в примечании: «опечатка→слово (частота)».",
        "",
        "| слово | есть сейчас | частота сейчас | новая частота | примечание |",
        "|---|---|---|---|---|",
    ]
    total_steal = 0
    capped = 0
    skip = set(new_freq)
    for s, want in slang:
        ws = groups.get(s, [])
        if not ws:
            have, cur = "нет", "—"
        else:
            if all(w.word == s for w in ws):
                have = "да" + (" — служебная запись, не подсказывается" if any(w.not_a_word for w in ws) else "")
            else:
                have = "в другом регистре: " + ", ".join(w.word for w in ws)
            cur = ", ".join(str(w.freq) for w in ws)
        # Потолок: не перебивать опечатки заметных обычных слов.
        # Защищаются настоящие словоформы (OpenCorpora) частотой ≥ PROTECT. Уже имеющееся слово
        # не опускается ниже нынешней частоты — его поведение не меняется.
        now = max((w.freq for w in ws if not w.not_a_word and w.word == s), default=0)
        fs = want
        why = None
        for limit, fr, t, r in steals(s, want, nb, exists, target, skip):
            if fr >= PROTECT and len(r) >= 3 and morph.has(r) and limit < fs:
                fs, why = limit, (t, r, fr)
        fs = max(fs, min(want, now))
        left = steals(s, fs, nb, exists, target, skip)
        notes = []
        if fs < want:
            capped += 1
            t, r, fr = why
            if fs == now:
                notes.append(f"по популярности {want}, оставлена нынешняя: выше опечатка «{t}» ушла бы с «{r}» ({fr})")
            else:
                notes.append(f"по популярности {want}, снижено: иначе опечатка «{t}» ушла бы с «{r}» ({fr})")
        if left:
            ex = sorted(left, key=lambda x: -x[1])
            notes.append(f"перехват у редких ({len(left)}): " + ", ".join(f"{t}→{r} ({fr})" for _, fr, t, r in ex[:3]) + (" …" if len(left) > 3 else ""))
        total_steal += len(left)
        final[s] = fs
        lines.append(f"| {s} | {have} | {cur} | {fs} | {'; '.join(notes) or '—'} |")
    lines += ["", f"Слов: {len(slang)}, новых: {sum(1 for s, _ in slang if s not in exists)}; "
              f"снижено из-за опечаток частых слов: {capped}; перехватов у редких слов: {total_steal}."]
    if len(argv) > 3:
        with open(argv[3], "w", encoding="utf-8", newline="\n") as fh:
            for s, f in final.items():
                fh.write(f"{s}\t{f}\n")
    Path(argv[2]).write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f"слов {len(slang)}, перехватов {total_steal}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
