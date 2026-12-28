"""Prints the centre of the n-th UI element matching a text. Input: uiautomator dump."""
import re, sys
want, nth, out = sys.argv[1], int(sys.argv[2]) if len(sys.argv) > 2 else 0, []
nodes = [(n, re.findall(r'(?:text|content-desc)="([^"]*)"', n)) for n in re.findall(r'<node [^>]*>', sys.stdin.read())]
exact = any(want in v for _, v in nodes)  # an exact match beats a partial one
for node, values in nodes:
    if want in values if exact else any(want in v for v in values):
        a, b, c, d = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node).groups())
        out.append((a + c) // 2); out.append((b + d) // 2)
if len(out) > 2 * nth: print(out[2 * nth], out[2 * nth + 1])
else: print('not found:', want, file=sys.stderr)
