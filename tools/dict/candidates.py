"""Кандидаты на удаление из main_ru.dict: редкие слова на одну опечатку от частых и мусор.

Автозамена (Suggester) не трогает набранное, если оно есть в словаре в любом регистре: поэтому
редкое «КПК» не даёт исправить «кпк» на «как». Скрипт ищет такие слова:
- одна правка от частого слова (частота ≥ 50 — порог цели автозамены): соседняя клавиша ЙЦУКЕН,
  пропуск буквы, лишняя буква, перестановка соседних;
- частое слово намного чаще: разница частот ≥ GAP (шкала 0–255 логарифмическая, по словарю
  около 30–40 единиц на 10×, так что 40 ≈ 20×);
- само слово редкое (частота < 90) и не короче трёх букв (короче автозамена не трогает).
Риск выше, если слова нет в OpenCorpora (не словоформа), оно в верхнем регистре (аббревиатура),
короткое, а частое слово очень частое. Отдельно — мусор: обрывки с дефисом, странные символы,
строчные слова без гласных, которых нет в OpenCorpora.

python candidates.py DICT PYMORPHY_WHL OUT_DIR [N]
"""
from __future__ import annotations

import array
import csv
import re
import sys
import zipfile
from collections import defaultdict
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
from aosp_dict import read_dict  # noqa: E402

GAP = 40
TARGET_MIN = 50
RARE_MAX = 90

ROWS = ["йцукенгшщзхъ", "фывапролджэ", "ячсмитьбю"]
SHIFT = [0.0, 0.5, 1.5]
ALPHABET = "абвгдеёжзийклмнопрстуфхцчшщъыьэюя"
VOWELS = set("аеёиоуыэюя")


def neighbors() -> dict[str, set[str]]:
    pos = {c: (r, i + SHIFT[r]) for r, row in enumerate(ROWS) for i, c in enumerate(row)}
    out: dict[str, set[str]] = defaultdict(set)
    for a, (ra, xa) in pos.items():
        for b, (rb, xb) in pos.items():
            if a != b and abs(ra - rb) <= 1 and abs(xa - xb) <= 1.0:
                out[a].add(b)
    # «ё» на телефоне — долгое нажатие на «е».
    out["ё"] |= out["е"] | {"е"}
    return out


class Dawg:
    """Проверка слова по words.dawg pymorphy (как morph/Dawg.kt: двойной массив dawgdic)."""

    def __init__(self, data: bytes):
        n = int.from_bytes(data[:4], "little")
        self.u = array.array("I")
        self.u.frombytes(data[4:4 + 4 * n])
        self.n = n

    def follow(self, i: int, b: int) -> int:
        u = self.u[i]
        off = (u >> 10) << ((u & (1 << 9)) >> 6)
        j = i ^ off ^ b
        if j < 0 or j >= self.n:
            return -1
        return j if (self.u[j] & ((1 << 31) | 0xFF)) == b else -1

    def has(self, word: str) -> bool:
        """Есть словоформа; любая «е» может быть «ё» в словаре."""
        def go(i: int, rest: str) -> bool:
            if not rest:
                return self.follow(i, 1) >= 0
            for c in ("е", "ё") if rest[0] == "е" else (rest[0],):
                j = i
                for b in c.encode("utf-8"):
                    j = self.follow(j, b)
                    if j < 0:
                        break
                if j >= 0 and go(j, rest[1:]):
                    return True
            return False
        return go(0, word)


def variants(f: str, nb: dict[str, set[str]]):
    """Опечатки частого слова f: (что набрано, причина, вес правдоподобия опечатки)."""
    n = len(f)
    for i, c in enumerate(f):
        for x in nb.get(c, ()):
            yield f[:i] + x + f[i + 1:], f"соседняя клавиша: «{c}»→«{x}»", 20
    for i in range(n):
        yield f[:i] + f[i + 1:], f"пропуск «{f[i]}»", 0
    for i in range(n + 1):
        around = {f[i - 1]} if i > 0 else set()
        if i < n:
            around.add(f[i])
        for x in ALPHABET:
            # Лишняя буква рядом с соседней по клавиатуре (или повтор) — частый промах, далёкая — редкий.
            near = x in around or any(x in nb.get(a, ()) for a in around)
            yield f[:i] + x + f[i:], f"лишняя «{x}»", 10 if near else -15
    for i in range(n - 1):
        if f[i] != f[i + 1]:
            yield f[:i] + f[i + 1] + f[i] + f[i + 2:], f"перестановка «{f[i]}{f[i + 1]}»", 20


def main(argv: list[str]) -> int:
    dict_path, whl, out_dir = argv[0], argv[1], Path(argv[2])
    top_n = int(argv[3]) if len(argv) > 3 else 300
    d = read_dict(dict_path)
    with zipfile.ZipFile(whl) as z:
        morph = Dawg(z.read("pymorphy3_dicts_ru/data/words.dawg"))

    # Группы по нижнему регистру: так ищет WordDict.find.
    groups: dict[str, list] = defaultdict(list)
    for w in d.words:
        if not w.not_a_word:
            groups[w.word.lower()].append(w)
    kf = {k: max(w.freq for w in v) for k, v in groups.items()}
    target_ok = {k: max((w.freq for w in v if not w.offensive), default=-1) for k, v in groups.items()}

    nb = neighbors()
    best: dict[str, tuple] = {}
    for f, ff in target_ok.items():
        if ff < TARGET_MIN or not re.fullmatch(r"[а-яё-]+", f):
            continue
        for v, why, weight in variants(f, nb):
            # Короче трёх букв автозамена не исправляет (Suggester.isPlainWord) — такие не мешают.
            if len(v) < 3 or v == f or v not in kf or v.replace("ё", "е") == f.replace("ё", "е"):
                continue
            fv = kf[v]
            if fv >= RARE_MAX or ff - fv < GAP:
                continue
            old = best.get(v)
            if old is None or ff + weight > old[1] + old[3]:
                best[v] = (f, ff, why, weight)

    rows = []
    for v, (f, ff, why, weight) in best.items():
        spellings = groups[v]
        fv = kf[v]
        in_morph = morph.has(v) or (("е" in v) and morph.has(v.replace("е", "ё")))
        caps = all(w.word.isupper() and len(w.word) > 1 for w in spellings)
        cap_only = all(w.word[:1].isupper() for w in spellings) and not caps
        gap = ff - fv
        risk = gap + weight + max(0, ff - 100) + (0 if in_morph else 60) + (30 if caps else 0) + (15 if len(v) <= 3 else 0) \
            - (60 if in_morph and not cap_only and not caps else 0) - (20 if cap_only and in_morph else 0)
        notes = [why]
        if not in_morph:
            notes.append("нет в OpenCorpora")
        if caps:
            notes.append("аббревиатура")
        elif cap_only:
            notes.append("только с заглавной (имя?)")
        if in_morph and not caps and not cap_only:
            notes.append("словоформа OpenCorpora")
        for w in spellings:
            rows.append((risk, w.word, w.freq, f, ff, "; ".join(notes)))
    rows.sort(key=lambda r: (-r[0], -r[4], r[1]))

    # Мусор.
    junk = []
    for k, ws in groups.items():
        why = None
        if not re.fullmatch(r"[а-яё-]+", k):
            why = "символы не из русского алфавита"
        elif k.startswith("-") or k.endswith("-") or "--" in k:
            why = "обрывок с дефисом"
        elif len(k) >= 2 and not (set(k) & VOWELS) and all(w.word.islower() for w in ws) and not morph.has(k):
            why = "строчное без гласных, нет в OpenCorpora"
        if why:
            for w in ws:
                junk.append((w.word, w.freq, why))
    junk.sort(key=lambda r: (-r[1], r[0]))

    out_dir.mkdir(parents=True, exist_ok=True)
    head = ["№", "слово", "частота", "на что похоже", "частота похожего", "причина", "удалить"]
    with open(out_dir / "dict-remove-candidates.csv", "w", encoding="utf-8-sig", newline="") as fh:
        wr = csv.writer(fh, delimiter=";")
        wr.writerow(head + ["риск", "раздел"])
        for i, r in enumerate(rows[:top_n], 1):
            wr.writerow([i, r[1], r[2], r[3], r[4], r[5], "", r[0], "опечатка"])
        for i, r in enumerate(junk, top_n + 1):
            wr.writerow([i, r[0], r[1], "", "", r[2], "", "", "мусор"])

    md = [
        "# Кандидаты на удаление из main_ru.dict",
        "",
        f"Словарь: {Path(dict_path).name}, {len(d.words):,} слов. Отметьте «x» в столбце «удалить» — "
        "или напишите номера/диапазоны (например, «1–120, 140, мусор целиком»). CSV рядом — то же самое.".replace(",", " "),
        "",
        "Как отобраны. Автозамена не исправляет набранное, если оно есть в словаре в любом регистре "
        "(«кпк» не становится «как», потому что в словаре есть «КПК», частота 37). Здесь — редкие слова "
        "на одну правку от частого (соседняя клавиша ЙЦУКЕН, пропуск, лишняя буква, перестановка): "
        f"частое ≥ {TARGET_MIN} (порог цели автозамены), разница частот ≥ {GAP} (шкала 0–255 логарифмическая, "
        f"≈20× по числу употреблений), само слово < {RARE_MAX}. Порядок — по риску: выше, если слова нет в "
        "морфословаре OpenCorpora, это аббревиатура, оно короткое, а похожее — очень частое. "
        "Удаляется слово во всех написаниях из строк, которые отмечены, вместе со связями «следующее слово».",
        "",
        f"Всего найдено похожих пар: {len(rows):,}; здесь первые {min(top_n, len(rows))}.".replace(",", " "),
        "",
        "| " + " | ".join(head) + " |",
        "|" + "---|" * len(head),
    ]
    for i, r in enumerate(rows[:top_n], 1):
        md.append(f"| {i} | {r[1]} | {r[2]} | {r[3]} | {r[4]} | {r[5]} |  |")
    md += [
        "",
        "## Мусор",
        "",
        "Латиницы, цифр и одиночных букв (кроме «а в и к о с у я») в словаре нет — их убирать не нужно. "
        f"Нашлось другое: обрывки с дефисом, слова с чужими символами, строчные слова без гласных, "
        f"которых нет в OpenCorpora. Всего {len(junk)}.",
        "",
        "| " + " | ".join(["№", "слово", "частота", "причина", "удалить"]) + " |",
        "|---|---|---|---|---|",
    ]
    for i, r in enumerate(junk, top_n + 1):
        md.append(f"| {i} | {r[0]} | {r[1]} | {r[2]} |  |")
    (out_dir / "dict-remove-candidates.md").write_text("\n".join(md) + "\n", encoding="utf-8")
    print(f"пар {len(rows)}, мусора {len(junk)}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
