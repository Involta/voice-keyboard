"""Чтение и запись словаря AOSP в двоичном формате версии 2 («v202»), как его читает WordDict.kt.

Словарь читается целиком в список слов: написание, частота (0–255), флаги «не слово» и «грубое»,
сокращения (сырые байты блока) и список следующих слов (слово-цель и 4-битная частота связи).
Запись строит заново сжатое префиксное дерево (узел с одним ребёнком и без конца слова
сливается с ребёнком), раскладывает массивы узлов в порядке обхода в глубину, как AOSP
(BinaryDictEncoderUtils.flattenTree), и подбирает размеры адресов (1–3 байта) повторными
проходами, пока раскладка не перестанет меняться.

Широкие адреса (наше расширение, словарь v21): в заголовке флаг H_WIDE_ADDRESSES (0x4000 в поле
флагов); тогда код размера 3 у адреса детей и у смещения связи значит 4 байта, а не 3
(смещения больше 16 МБ). Без флага всё как в AOSP.

Использование как модуля:
    d = read_dict(path)        # Dict(header=bytes, words=[Word, ...])
    write_dict(d, path)
Командная строка:
    python aosp_dict.py roundtrip IN OUT   — прочитать и записать заново, сравнить
    python aosp_dict.py dump IN OUT.tsv    — слова, частоты, флаги, следующие слова
"""
from __future__ import annotations

import struct
import sys
from dataclasses import dataclass, field

MAGIC = 0x9BC13AFE
CHAR_END = 0x1F
F_CHILDREN_MASK = 0xC0
F_MULTIPLE_CHARS = 0x20
F_TERMINAL = 0x10
F_SHORTCUTS = 0x08
F_BIGRAMS = 0x04
F_NOT_A_WORD = 0x02
F_OFFENSIVE = 0x01
H_WIDE_ADDRESSES = 0x4000  # флаг заголовка: код размера 3 = 4 байта


@dataclass
class Word:
    word: str
    freq: int
    not_a_word: bool = False
    offensive: bool = False
    shortcuts: bytes | None = None  # блок сокращений целиком, вместе с 2 байтами длины
    bigrams: list[tuple[str, int]] = field(default_factory=list)  # (следующее слово, частота 0–15)


@dataclass
class Dict:
    header: bytes  # заголовок целиком: магия, версия, флаги, размер, пары ключ/значение
    words: list[Word]

    def header_attrs(self) -> dict[str, str]:
        size = struct.unpack(">I", self.header[8:12])[0]
        parts = self.header[12:size].split(b"\x1f")
        return {parts[i].decode("latin-1"): parts[i + 1].decode("latin-1") for i in range(0, len(parts) - 1, 2)}

    @property
    def wide(self) -> bool:
        return bool(struct.unpack(">H", self.header[6:8])[0] & H_WIDE_ADDRESSES)

    def with_wide(self, on: bool = True) -> "Dict":
        f = struct.unpack(">H", self.header[6:8])[0]
        f = f | H_WIDE_ADDRESSES if on else f & ~H_WIDE_ADDRESSES
        return Dict(self.header[:6] + struct.pack(">H", f) + self.header[8:], self.words)

    def with_header_attrs(self, **changes: str) -> "Dict":
        attrs = self.header_attrs()
        attrs.update(changes)
        body = b"".join(k.encode("latin-1") + b"\x1f" + v.encode("latin-1") + b"\x1f" for k, v in attrs.items())
        head = self.header[:8] + struct.pack(">I", 12 + len(body)) + body
        return Dict(head, self.words)


# ---------------------------------------------------------------- чтение

def read_dict(path: str) -> Dict:
    buf = open(path, "rb").read()
    magic, version, hflags, hsize = struct.unpack(">IHHI", buf[:12])
    big = 4 if hflags & H_WIDE_ADDRESSES else 3
    if magic != MAGIC:
        raise ValueError("не словарь AOSP")
    if version not in (2, 202):
        raise ValueError(f"версия {version} не поддерживается")

    words: list[Word] = []
    by_addr: dict[int, Word] = {}
    pending: list[tuple[Word, list[tuple[int, int]]]] = []
    problems: list[str] = []

    def read_char(p: int) -> tuple[str, int]:
        b = buf[p]
        if b < 0x20:
            return chr((b << 16) | (buf[p + 1] << 8) | buf[p + 2]), p + 3
        return chr(b), p + 1

    def walk(p: int, prefix: str) -> None:
        count = buf[p]; p += 1
        if count & 0x80:
            count = ((count & 0x7F) << 8) | buf[p]; p += 1
        prev_first = None
        for _ in range(count):
            start = p
            flags = buf[p]; p += 1
            c, p = read_char(p)
            text = c
            if flags & F_MULTIPLE_CHARS:
                while buf[p] != CHAR_END:
                    c, p = read_char(p)
                    text += c
                p += 1
            if prev_first is not None and ord(text[0]) <= prev_first:
                problems.append(f"порядок узлов: {prefix + text!r}")
            prev_first = ord(text[0])
            freq = -1
            if flags & F_TERMINAL:
                freq = buf[p]; p += 1
            size = {0x40: 1, 0x80: 2, 0xC0: big}.get(flags & F_CHILDREN_MASK, 0)
            children = -1
            if size:
                children = p + int.from_bytes(buf[p:p + size], "big")
                p += size
            shortcuts = None
            if flags & F_SHORTCUTS:
                n = int.from_bytes(buf[p:p + 2], "big")
                shortcuts = bytes(buf[p:p + n]); p += n
            bigrams: list[tuple[int, int]] = []
            if flags & F_BIGRAMS:
                while True:
                    bf = buf[p]; p += 1
                    bs = (bf & 0x30) >> 4
                    if bs == 3:
                        bs = big
                    off = int.from_bytes(buf[p:p + bs], "big")
                    target = p - off if bf & 0x40 else p + off
                    p += bs
                    bigrams.append((target, bf & 0x0F))
                    if not bf & 0x80:
                        break
            if not flags & F_TERMINAL:
                if flags & (F_NOT_A_WORD | F_OFFENSIVE | F_SHORTCUTS | F_BIGRAMS):
                    problems.append(f"флаги у не-слова: {prefix + text!r} {flags:#x}")
                if children < 0:
                    problems.append(f"лист без слова: {prefix + text!r}")
            # Слово записывается до детей: порядок списка = порядок обхода в глубину.
            if flags & F_TERMINAL:
                w = Word(prefix + text, freq, bool(flags & F_NOT_A_WORD), bool(flags & F_OFFENSIVE), shortcuts)
                words.append(w)
                by_addr[start] = w
                if bigrams:
                    pending.append((w, bigrams))
            if children >= 0:
                walk_children.append((children, prefix + text))
        return None

    # Обход в глубину без глубокой рекурсии по массивам: массив детей узла читается сразу после
    # массива, где лежит узел, — но слова должны идти в порядке дерева, поэтому читаем рекурсивно.
    def walk_rec(p: int, prefix: str) -> None:
        nonlocal walk_children
        saved = walk_children
        walk_children = []
        walk(p, prefix)
        kids = walk_children
        walk_children = saved
        for cp, pref in kids:
            walk_rec(cp, pref)

    walk_children: list[tuple[int, str]] = []
    root = hsize
    walk_rec(root, "")
    # Порядок слов: рекурсивное чтение даёт сначала слова массива, потом поддеревья. Для записи
    # порядок не важен (дерево строится заново), для сравнения — тоже.
    for w, bg in pending:
        for addr, f in bg:
            t = by_addr.get(addr)
            if t is None:
                problems.append(f"связь в никуда: {w.word!r} → {addr}")
                continue
            w.bigrams.append((t.word, f))
    if problems:
        raise ValueError("словарь не разобран:\n" + "\n".join(problems[:20]))
    return Dict(bytes(buf[:hsize]), words)


# ---------------------------------------------------------------- запись

class _Node:
    __slots__ = ("text", "word", "kids", "addr", "kaddr", "size")

    def __init__(self, text: str):
        self.text = text
        self.word: Word | None = None
        self.kids: list[_Node] = []


def _char_bytes(text: str) -> bytes:
    out = bytearray()
    for c in text:
        o = ord(c)
        if 0x20 <= o <= 0xFF:
            out.append(o)
        else:
            out += bytes(((o >> 16) & 0xFF, (o >> 8) & 0xFF, o & 0xFF))
    return bytes(out)


def _build_trie(words: list[Word]) -> _Node:
    root = _Node("")
    # Обычное дерево по буквам, затем сжатие цепочек.
    tree: dict = {}
    END = None
    for w in words:
        t = tree
        for c in w.word:
            t = t.setdefault(c, {})
        if END in t:
            raise ValueError(f"слово дважды: {w.word!r}")
        t[END] = w

    def make(text: str, t: dict) -> _Node:
        # Сливаем, пока у узла нет слова и ровно один ребёнок.
        while END not in t and len(t) == 1:
            (c, t), = t.items()
            text += c
        n = _Node(text)
        n.word = t.get(END)
        for c in sorted(k for k in t if k is not END):
            n.kids.append(make(c, t[c]))
        return n

    for c in sorted(k for k in tree if k is not END):
        root.kids.append(make(c, tree[c]))
    return root


def _size_for(offset: int, wide: bool = False) -> int:
    a = abs(offset)
    if a <= 0xFF:
        return 1
    if a <= 0xFFFF:
        return 2
    if not wide and a <= 0xFFFFFF:
        return 3
    if wide and a <= 0xFFFFFFFF:
        return 4
    raise ValueError("смещение больше 4 байт" if wide else "смещение больше 3 байт: нужен флаг широких адресов")


def write_dict(d: Dict, path: str) -> int:
    data = encode(d)
    with open(path, "wb") as f:
        f.write(data)
    return len(data)


def encode(d: Dict) -> bytes:
    sys.setrecursionlimit(10000)
    root = _build_trie(d.words)
    wide = d.wide
    big = 4 if wide else 3
    node_of: dict[str, _Node] = {}

    # Массивы в порядке AOSP: массив, затем поддеревья его узлов по порядку.
    arrays: list[_Node] = []  # «массив» = родитель, его kids — содержимое
    stack = [root]
    while stack:
        parent = stack.pop()
        arrays.append(parent)
        for k in reversed(parent.kids):
            if k.kids:
                stack.append(k)

    def collect(n: _Node, prefix: str) -> None:
        for k in n.kids:
            w = prefix + k.text
            if k.word is not None:
                node_of[w] = k
            collect(k, w)
    collect(root, "")

    base = len(d.header)
    chars = {}
    fixed = {}  # узел → размер без адресов детей и связей
    for parent in arrays:
        for k in parent.kids:
            cb = _char_bytes(k.text)
            chars[id(k)] = cb
            s = 1 + len(cb) + (1 if len(k.text) > 1 else 0)
            if k.word is not None:
                s += 1
                if k.word.shortcuts:
                    s += len(k.word.shortcuts)
            fixed[id(k)] = s
            k.kaddr = big if k.kids else 0
            k.addr = 0

    def count_bytes(n: int) -> int:
        return 1 if n < 0x80 else 2

    # Раскладка: сначала все адреса по текущим размерам, затем размеры адресов по этим адресам.
    # Начинаем с 3 байт; расстояния между узлами только сокращаются, поэтому размеры только
    # уменьшаются и сходятся к неподвижной точке, где каждого размера хватает.
    arr_addr: dict[int, int] = {}
    bsizes: dict[int, list[int]] = {}
    for parent in arrays:
        for k in parent.kids:
            if k.word is not None and k.word.bigrams:
                bsizes[id(k)] = [big] * len(k.word.bigrams)

    def place() -> None:
        pos = base
        for parent in arrays:
            arr_addr[id(parent)] = pos
            pos += count_bytes(len(parent.kids))
            for k in parent.kids:
                k.addr = pos
                s = fixed[id(k)] + k.kaddr
                bs = bsizes.get(id(k))
                if bs:
                    s += len(bs) + sum(bs)
                k.size = s
                pos += s

    def resize() -> bool:
        changed = False
        for parent in arrays:
            for k in parent.kids:
                # Адрес детей пишется до shortcuts (см. запись ниже): смещение считается от конца частоты.
                sc = len(k.word.shortcuts) if k.word is not None and k.word.shortcuts else 0
                p = k.addr + fixed[id(k)]
                if k.kids:
                    ks = _size_for(arr_addr[id(k)] - (p - sc), wide)
                    if ks != k.kaddr:
                        k.kaddr = ks
                        changed = True
                p += k.kaddr
                bs = bsizes.get(id(k))
                if bs:
                    for i, (tw, _f) in enumerate(k.word.bigrams):
                        need = _size_for(node_of[tw].addr - (p + 1), wide)
                        if need != bs[i]:
                            bs[i] = need
                            changed = True
                        p += 1 + bs[i]
        return changed

    for _ in range(50):
        place()
        if not resize():
            break
    else:
        raise RuntimeError("раскладка не сошлась")

    out = bytearray(d.header)
    for parent in arrays:
        assert len(out) == arr_addr[id(parent)]
        n = len(parent.kids)
        if n >= 0x8000:
            raise ValueError("слишком много детей у узла")
        out += bytes((n,)) if n < 0x80 else bytes((0x80 | (n >> 8), n & 0xFF))
        for k in parent.kids:
            start = len(out)
            assert start == k.addr
            w = k.word
            flags = 0
            if k.kids:
                flags |= {1: 0x40, 2: 0x80, 3: 0xC0, 4: 0xC0}[k.kaddr]
            if len(k.text) > 1:
                flags |= F_MULTIPLE_CHARS
            if w is not None:
                flags |= F_TERMINAL
                if w.shortcuts:
                    flags |= F_SHORTCUTS
                if w.bigrams:
                    flags |= F_BIGRAMS
                if w.not_a_word:
                    flags |= F_NOT_A_WORD
                if w.offensive:
                    flags |= F_OFFENSIVE
            out.append(flags)
            out += chars[id(k)]
            if len(k.text) > 1:
                out.append(CHAR_END)
            if w is not None:
                if not 0 <= w.freq <= 255:
                    raise ValueError(f"частота {w.freq} у {w.word!r}")
                out.append(w.freq)
            if k.kids:
                off = arr_addr[id(k)] - len(out)
                out += off.to_bytes(k.kaddr, "big")
            if w is not None and w.shortcuts:
                out += w.shortcuts
            if w is not None and w.bigrams:
                last = len(w.bigrams) - 1
                for i, (tw, f) in enumerate(w.bigrams):
                    t = node_of[tw]
                    p = len(out) + 1
                    off = t.addr - p
                    bs = _size_for(off, wide)
                    bf = (0x80 if i < last else 0) | (0x40 if off < 0 else 0) | (min(bs, 3) << 4) | (f & 0x0F)
                    out.append(bf)
                    out += abs(off).to_bytes(bs, "big")
            assert len(out) - start == k.size, (k.text, len(out) - start, k.size)
    return bytes(out)


# ---------------------------------------------------------------- проверки

def compare(a: Dict, b: Dict) -> list[str]:
    diffs = []
    if a.header != b.header:
        diffs.append("заголовок отличается")
    ma = {w.word: w for w in a.words}
    mb = {w.word: w for w in b.words}
    if len(ma) != len(a.words) or len(mb) != len(b.words):
        diffs.append("повторы слов")
    for k in ma.keys() - mb.keys():
        diffs.append(f"пропало: {k!r}")
    for k in mb.keys() - ma.keys():
        diffs.append(f"появилось: {k!r}")
    for k in ma.keys() & mb.keys():
        x, y = ma[k], mb[k]
        if (x.freq, x.not_a_word, x.offensive, x.shortcuts, x.bigrams) != (y.freq, y.not_a_word, y.offensive, y.shortcuts, y.bigrams):
            diffs.append(f"отличается: {k!r}")
    return diffs


def main(argv: list[str]) -> int:
    if len(argv) >= 3 and argv[0] == "roundtrip":
        import hashlib
        src, dst = argv[1], argv[2]
        a = read_dict(src)
        n = write_dict(a, dst)
        b = read_dict(dst)
        diffs = compare(a, b)
        raw_a, raw_b = open(src, "rb").read(), open(dst, "rb").read()
        print(f"слов: {len(a.words)}, со связями: {sum(1 for w in a.words if w.bigrams)}, "
              f"связей: {sum(len(w.bigrams) for w in a.words)}, сокращений: {sum(1 for w in a.words if w.shortcuts)}, "
              f"не-слов: {sum(1 for w in a.words if w.not_a_word)}, грубых: {sum(1 for w in a.words if w.offensive)}")
        print(f"размер: {len(raw_a)} → {n}; байт в байт: {raw_a == raw_b}")
        print("sha256:", hashlib.sha256(raw_a).hexdigest(), hashlib.sha256(raw_b).hexdigest())
        print("расхождений по словам/частотам/связям:", len(diffs))
        for x in diffs[:20]:
            print("  ", x)
        return 0 if not diffs else 1
    if len(argv) >= 3 and argv[0] == "dump":
        d = read_dict(argv[1])
        with open(argv[2], "w", encoding="utf-8", newline="\n") as f:
            for w in d.words:
                fl = ("N" if w.not_a_word else "") + ("O" if w.offensive else "") + ("S" if w.shortcuts else "")
                f.write(f"{w.word}\t{w.freq}\t{fl}\t{' '.join(f'{t}:{p}' for t, p in w.bigrams)}\n")
        print(len(d.words), "слов")
        return 0
    print(__doc__)
    return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
