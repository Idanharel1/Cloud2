"""Plain-Python reference of the same pipeline, to check the Hadoop output."""
import re, sys
from collections import defaultdict
rows_file, stop_file = sys.argv[1], sys.argv[2]
mle = len(sys.argv) > 3 and sys.argv[3] == "--mle"
stop = {w.strip().lower() for w in open(stop_file) if w.strip()}
tok = re.compile(r"^[a-z0-9]+$")
c = defaultdict(lambda: [0, 0]); N = 0
for line in open(rows_file):
    f = line.rstrip("\n").split("\t")
    if len(f) < 3: continue
    w = f[0].lower().strip().split()
    if len(w) != 3 or not all(tok.match(x) for x in w) or any(x in stop for x in w): continue
    y, cnt = int(f[1]), int(f[2])
    c[" ".join(w)][y % 2] += cnt; N += cnt
N0 = defaultdict(int); T01 = defaultdict(int); N1 = defaultdict(int); T10 = defaultdict(int)
for c0, c1 in c.values():
    if c0: N0[c0] += 1; T01[c0] += c1
    if c1: N1[c1] += 1; T10[c1] += c0
out = []; skipped = 0
for t, (c0, c1) in c.items():
    r = c0 + c1; d = N0[r] + N1[r]
    if d == 0:
        if not mle: skipped += 1; continue
        p = r / N
    else:
        p = (T01[r] + T10[r]) / (N * d)
    w1, w2, w3 = t.split()
    out.append((f"{w1} {w2}", -p, w3, p))
out.sort()
for w1w2, _, w3, p in out:
    print(f"{w1w2} {w3}\t{p!r}")
print(f"N={N} trigrams={len(c)} skipped={skipped}", file=sys.stderr)
