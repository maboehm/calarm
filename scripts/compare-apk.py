#!/usr/bin/env python3
"""Checks that two APKs have the same contents, apart from the signature. Usage: compare-apk.py <released apk> <own build>"""
import sys, zipfile

def contents(path):
    apk = zipfile.ZipFile(path)
    names = apk.namelist()
    if len(names) != len(set(names)):
        sys.exit(f"{path} contains a file twice")
    return {name: apk.read(name) for name in names}

if len(sys.argv) != 3:
    sys.exit(__doc__)
a, b = map(contents, sys.argv[1:])
different = [name for name in sorted(a.keys() | b.keys()) if a.get(name) != b.get(name)]
for name in different:
    print("only in the first:" if name not in b else "only in the second:" if name not in a else "different:", name)
if different:
    sys.exit(1)
print(f"Same contents, {len(a)} files")
