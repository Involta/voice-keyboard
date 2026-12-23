#!/usr/bin/env python3
"""Checks third_party/ against the original archives listed in third_party/sources.lock.

For every directory: the archive is downloaded (or taken from .cache/archives), its sha256 is
verified, and every file of third_party/<name>/ is compared with the archive member.
  * a file that is missing in third_party/ (but present in the kept part of the archive) is an error;
  * a file that is not in the archive is an error, unless it is an "extra" line of sources.lock
    (checked by sha256) or one of our own documentation files;
  * files that differ from the archive must be exactly the files listed in
    third_party/sherpa-onnx/NOTICE-Involtax.md ("Changed files"), and each must contain "Involtax".

Usage: python3 tools/check-third-party.py [--offline]
Exit code 0 when everything matches.
"""
import hashlib
import io
import os
import re
import sys
import tarfile
import urllib.request
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
TP = os.path.join(ROOT, "third_party")
CACHE = os.path.join(ROOT, ".cache", "archives")
NOTICE = os.path.join(TP, "sherpa-onnx", "NOTICE-Involtax.md")
OWN_FILES = {"README.md", "sources.lock", "sherpa-onnx/NOTICE-Involtax.md"}
OFFLINE = "--offline" in sys.argv[1:]


def sha256(data):
    return hashlib.sha256(data).hexdigest()


def fetch(name, url, expected):
    ext = ".zip" if url.endswith(".zip") else ".tar.gz"
    path = os.path.join(CACHE, name + ext)
    if not os.path.isfile(path):
        if OFFLINE:
            sys.exit(f"error: {path} is missing and --offline is set")
        os.makedirs(CACHE, exist_ok=True)
        print(f"download {url}")
        req = urllib.request.Request(url, headers={"User-Agent": "involta-voice-check"})
        with urllib.request.urlopen(req) as r:
            data = r.read()
        with open(path + ".part", "wb") as f:
            f.write(data)
        os.replace(path + ".part", path)
    data = open(path, "rb").read()
    if sha256(data) != expected:
        sys.exit(f"error: sha256 of {path} is {sha256(data)}, expected {expected}")
    return path


def members(path, subset):
    """Archive files as {relative path: sha256}. A common top-level directory is stripped."""
    keep = None if subset == "all" else subset.split(",")
    if path.endswith(".zip"):
        z = zipfile.ZipFile(path)
        items = [(i.filename, lambda i=i: z.read(i)) for i in z.infolist()
                 if not i.is_dir() and (i.external_attr >> 16) & 0o170000 != 0o120000]
    else:
        t = tarfile.open(path)
        items = [(m.name, lambda m=m: t.extractfile(m).read()) for m in t.getmembers() if m.isfile()]
    tops = {n.split("/", 1)[0] for n, _ in items}
    strip = len(tops) == 1 and all("/" in n for n, _ in items)
    out = {}
    for n, data in items:
        rel = n.split("/", 1)[1] if strip else n
        if keep and not any(rel == k or (k.endswith("/") and rel.startswith(k)) for k in keep):
            continue
        out[rel] = sha256(data())
    return out


def local_files(name):
    base = os.path.join(TP, name)
    res = {}
    for d, _, files in os.walk(base):
        for f in files:
            full = os.path.join(d, f)
            res[os.path.relpath(full, base).replace(os.sep, "/")] = full
    return res


def notice_list():
    text = open(NOTICE, encoding="utf-8").read()
    part = text.split("## Changed files", 1)[1].split("\n## ", 1)[0]
    return set(re.findall(r"^- `third_party/([^`]+)`", part, re.M))


def main():
    lock = [l.split() for l in open(os.path.join(TP, "sources.lock"), encoding="utf-8")
            if l.strip() and not l.startswith("#")]
    extras = {l[2]: l[1] for l in lock if l[0] == "extra"}
    dirs = [l for l in lock if l[0] != "extra"]
    errors, changed = [], set()
    for name, sha, url, subset in dirs:
        arc = members(fetch(name, url, sha), subset)
        loc = local_files(name)
        for rel in sorted(set(arc) - set(loc)):
            errors.append(f"missing: third_party/{name}/{rel}")
        for rel, full in sorted(loc.items()):
            key = f"{name}/{rel}"
            if rel not in arc:
                if key in OWN_FILES:
                    continue
                if key in extras:
                    if sha256(open(full, "rb").read()) != extras[key]:
                        errors.append(f"extra file changed: third_party/{key}")
                    continue
                errors.append(f"not in the archive: third_party/{key}")
            elif sha256(open(full, "rb").read()) != arc[rel]:
                changed.add(key)
        print(f"{name}: {len(loc)} files, {sum(1 for c in changed if c.startswith(name + '/'))} changed")
    for d in sorted(os.listdir(TP)):
        if os.path.isdir(os.path.join(TP, d)) and d not in {l[0] for l in dirs}:
            errors.append(f"directory not in sources.lock: third_party/{d}")
    listed = notice_list()
    for key in sorted(changed - listed):
        errors.append(f"changed but not listed in NOTICE-Involtax.md: third_party/{key}")
    for key in sorted(listed - changed):
        errors.append(f"listed in NOTICE-Involtax.md but identical to the archive: third_party/{key}")
    for key in sorted(changed):
        if "Involtax" not in open(os.path.join(TP, key), encoding="utf-8", errors="replace").read():
            errors.append(f"changed file without the Involtax mark: third_party/{key}")
    for e in errors:
        print("ERROR: " + e)
    print(f"changed files: {', '.join(sorted(changed)) or 'none'}")
    print("third_party check: " + ("FAILED" if errors else "OK"))
    return 1 if errors else 0


if __name__ == "__main__":
    sys.exit(main())
