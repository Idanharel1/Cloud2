"""Checks that two output directories (part-r-* files, read in order) hold the same lines in the same order."""
import glob, os, sys

def lines(d):
    for f in sorted(glob.glob(os.path.join(d, "part-r-*"))):
        with open(f, encoding="utf-8") as h:
            for line in h:
                yield line.rstrip("\n")

a, b = sys.argv[1], sys.argv[2]
n = 0
for x, y in zip(lines(a), lines(b)):
    n += 1
    tx, px = x.split("\t"); ty, py = y.split("\t")
    if tx != ty or abs(float(px) - float(py)) > 1e-12 * max(abs(float(px)), 1e-300):
        print(f"DIFFERENT at line {n}:\n  {a}: {x}\n  {b}: {y}")
        sys.exit(1)
rest = sum(1 for _ in lines(a)) - n, sum(1 for _ in lines(b)) - n
if rest != (0, 0):
    print(f"DIFFERENT lengths after {n} lines")
    sys.exit(1)
print(f"SAME: {n:,} lines, same order and probabilities")
