"""Generate a synthetic Google-3gram-style corpus (rows sorted by ngram, then year)."""
import random, sys
random.seed(int(sys.argv[2]) if len(sys.argv) > 2 else 7)
words = ("coffee tea milk juice hot cold strong black sweet bitter cup morning drink fresh green "
         "brewed iced warm dark roasted beans 1998 2000 3rd water sugar cream").split()
noise = ["The", "of", "is", "a", "Coffee", "TEA", "!", "--", "don't", "U.S.", "and"]
rows = []
seen = set()
for _ in range(int(sys.argv[1])):
    t = [random.choice(words) for _ in range(3)]
    if random.random() < 0.25:
        t[random.randrange(3)] = random.choice(noise)
    ng = " ".join(t)
    if ng in seen:
        continue
    seen.add(ng)
    base = max(1, int(random.paretovariate(1.2)))  # heavy tail
    start = random.randint(1950, 2007)
    for y in range(start, min(2008, start + random.randint(1, 30)) + 1):
        c = max(0, int(random.gauss(base, base * 0.4)))
        if c:
            rows.append((ng, y, c))
rows.append(("bad row without tabs", 0, 0))
rows.sort(key=lambda r: (r[0], r[1]))
for ng, y, c in rows:
    if ng.startswith("bad row"):
        print(ng)
    else:
        print(f"{ng}\t{y}\t{c}\t{c}\t1")
