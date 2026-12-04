"""Compare Hadoop output with the reference: same lines, same order, P equal to 1e-12 relative."""
import sys
a = [l.rstrip("\n").split("\t") for l in open(sys.argv[1])]
b = [l.rstrip("\n").split("\t") for l in open(sys.argv[2])]
assert len(a) == len(b), (len(a), len(b))
for i, ((ta, pa), (tb, pb)) in enumerate(zip(a, b)):
    assert ta == tb, (i, ta, tb)
    assert abs(float(pa) - float(pb)) <= 1e-12 * max(1e-300, abs(float(pa))), (i, pa, pb)
print("MATCH", len(a), "lines")
