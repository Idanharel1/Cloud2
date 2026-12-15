"""Generates sentences with the trigram knowledge base.
Start from a random trigram, then repeatedly look up the group of the last two words and pick the next word
with probability P(w1w2w3) / sum of P in the group (= P(w3 | w1w2)), or the most likely one with --greedy.
The output files are sorted by w1w2 across files, so each lookup is a binary search with file seeks.
Usage: python3 tools/generate.py <output dir> [-n 5] [-len 15] [--seed 7] [--greedy] [--start "w1 w2 w3"]"""
import argparse, glob, os, random

def key_of(line):
    tri = line.split(b"\t", 1)[0]
    w = tri.split(b" ")
    return w[0] + b" " + w[1]

class KB:
    def __init__(self, d):
        self.files = sorted(glob.glob(os.path.join(d, "part-r-*")))
        self.files = [f for f in self.files if os.path.getsize(f) > 0]
        self.first = []
        for f in self.files:
            with open(f, "rb") as h:
                self.first.append(key_of(h.readline()))

    def _lower_bound(self, h, size, k):
        # smallest offset of a line start whose key >= k
        lo, hi = 0, size
        while hi - lo > 1:
            mid = (lo + hi) // 2
            h.seek(mid)
            h.readline()                      # skip to the next line start
            pos = h.tell()
            line = h.readline()
            if not line or key_of(line) >= k:
                hi = mid
            else:
                lo = pos if pos > lo else mid
        h.seek(lo)
        if lo != 0:
            h.readline()
        while True:                           # step forward to the first line with key >= k
            pos = h.tell()
            line = h.readline()
            if not line or key_of(line) >= k:
                return pos

    def group(self, w1w2):
        k = w1w2.encode()
        out = []
        # a group can start in one file and continue in the next one
        i = max(0, sum(1 for fk in self.first if fk < k) - 1)
        for f in self.files[i:]:
            size = os.path.getsize(f)
            with open(f, "rb") as h:
                h.seek(self._lower_bound(h, size, k))
                for line in h:
                    if key_of(line) != k:
                        return out
                    tri, p = line.rstrip(b"\n").split(b"\t")
                    out.append((tri.split(b" ")[2].decode(), float(p)))
        return out

    def random_trigram(self, rng):
        f = rng.choice(self.files)
        with open(f, "rb") as h:
            h.seek(rng.randrange(os.path.getsize(f)))
            h.readline()
            line = h.readline() or open(f, "rb").readline()
        return line.split(b"\t")[0].decode().split(" ")

ap = argparse.ArgumentParser()
ap.add_argument("dir")
ap.add_argument("-n", type=int, default=5)
ap.add_argument("-len", type=int, default=15)
ap.add_argument("--seed", type=int, default=7)
ap.add_argument("--greedy", action="store_true")
ap.add_argument("--start")
a = ap.parse_args()
rng = random.Random(a.seed)
kb = KB(a.dir)
for _ in range(a.n):
    words = a.start.split() if a.start else kb.random_trigram(rng)
    while len(words) < a.len:
        g = kb.group(words[-2] + " " + words[-1])
        if not g:
            words.append("<end: no trigram starts with these two words>")
            break
        if a.greedy:
            nxt = max(g, key=lambda x: x[1])[0]
        else:
            total = sum(p for _, p in g)
            x, acc, nxt = rng.random() * total, 0.0, g[-1][0]
            for w, p in g:
                acc += p
                if acc >= x:
                    nxt = w
                    break
        words.append(nxt)
    print(" ".join(words))
