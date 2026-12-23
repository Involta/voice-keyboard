"""Выгрузка всех словоформ OpenCorpora из словаря pymorphy3 (формат 2.4), без пакетов.

python opencorpora.py PYMORPHY_WHL OUT.tsv
Строка: форма<TAB>лексема<TAB>граммемы. Лексема — «номер_парадигмы:основа» (одна строка на
каждый разбор формы; у омонимов несколько строк). Первая форма парадигмы — начальная (лемма).

words.dawg — dawgdic: uint32 число ячеек, ячейки uint32 LE, затем «guide»: uint32 число,
по 2 байта на узел (метка первого ребёнка, метка следующего брата) — по нему ключи
перебираются по порядку без перебора алфавита (как dawgdic::Completer).
Ключ: «форма \\x01 base64(парадигма uint16 BE, номер формы uint16 BE) \\n».
"""
from __future__ import annotations

import array
import base64
import json
import sys
import zipfile

DATA = "pymorphy3_dicts_ru/data/"


class Completer:
    def __init__(self, data: bytes):
        n = int.from_bytes(data[:4], "little")
        self.u = array.array("I")
        self.u.frombytes(data[4:4 + 4 * n])
        p = 4 + 4 * n
        g = int.from_bytes(data[p:p + 4], "little")
        self.g = data[p + 4:p + 4 + 2 * g]
        self.n = n

    def follow(self, i: int, b: int) -> int:
        u = self.u[i]
        j = i ^ ((u >> 10) << ((u & 512) >> 6)) ^ b
        if j < 0 or j >= self.n:
            return -1
        return j if (self.u[j] & 0x800000FF) == b else -1

    def keys(self):
        """Все ключи (bytes) по порядку."""
        u, g, follow = self.u, self.g, self.follow
        key = bytearray()
        stack = [0]
        index = 0
        # Первый терминал.
        while not (u[index] & 256):
            c = g[2 * index]
            index = follow(index, c)
            key.append(c)
            stack.append(index)
        yield bytes(key)
        while True:
            index = stack[-1]
            c = g[2 * index]
            if c:
                index = follow(index, c)
                key.append(c)
                stack.append(index)
            else:
                while True:
                    s = g[2 * index + 1]
                    if key:
                        key.pop()
                    stack.pop()
                    if not stack:
                        return
                    index = stack[-1]
                    if s:
                        index = follow(index, s)
                        key.append(s)
                        stack.append(index)
                        break
            while not (u[index] & 256):
                c = g[2 * index]
                index = follow(index, c)
                key.append(c)
                stack.append(index)
            yield bytes(key)


def load(whl: str):
    z = zipfile.ZipFile(whl)
    words = z.read(DATA + "words.dawg")
    pb = z.read(DATA + "paradigms.array")
    a = array.array("H")
    a.frombytes(pb)
    count = a[0]
    paradigms, p = [], 1
    for _ in range(count):
        n = a[p]
        paradigms.append(a[p + 1:p + 1 + n])
        p += 1 + n
    suffixes = json.loads(z.read(DATA + "suffixes.json"))
    tags = json.loads(z.read(DATA + "gramtab-opencorpora-int.json"))
    meta = dict(json.loads(z.read(DATA + "meta.json")))
    prefixes = meta["compile_options"]["paradigm_prefixes"]
    return Completer(words), paradigms, suffixes, tags, prefixes, meta


def entries(whl: str):
    """(форма, парадигма, основа, номер формы, граммемы) для каждого ключа words.dawg."""
    comp, paradigms, suffixes, tags, prefixes, _ = load(whl)
    for k in comp.keys():
        sep = k.index(1)
        form = k[:sep].decode("utf-8")
        v = base64.b64decode(k[sep + 1:].rstrip(b"\n"))
        para, idx = int.from_bytes(v[:2], "big"), int.from_bytes(v[2:4], "big")
        pa = paradigms[para]
        n = len(pa) // 3
        pre, suf = prefixes[pa[2 * n + idx]], suffixes[pa[idx]]
        stem = form[len(pre):len(form) - len(suf)] if suf else form[len(pre):]
        yield form, para, stem, idx, tags[pa[n + idx]]


def main(argv: list[str]) -> int:
    if len(argv) != 3:
        print(__doc__)
        return 2
    n = 0
    with open(argv[2], "w", encoding="utf-8", newline="\n") as out:
        for form, para, stem, idx, tag in entries(argv[1]):
            out.write(f"{form}\t{para}:{stem}\t{idx}\t{tag}\n")
            n += 1
    print(f"записей: {n}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
