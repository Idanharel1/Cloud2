"""Print the top-5 next words for given word pairs from the job output.
Usage: python3 tools/top5.py <output-dir-or-files...> --pairs "united states" "new york"
The output is sorted by w1w2 then P descending, so the first 5 lines of each pair are its top 5."""
import argparse, glob, os
ap = argparse.ArgumentParser()
ap.add_argument("paths", nargs="+")
ap.add_argument("--pairs", nargs="+", required=True)
ap.add_argument("-k", type=int, default=5)
a = ap.parse_args()
files = sorted(f for p in a.paths for f in (glob.glob(os.path.join(p, "part-r-*")) if os.path.isdir(p) else [p]))
want = {p.lower(): [] for p in a.pairs}
for f in files:
    for line in open(f, encoding="utf-8"):
        tri, p = line.rstrip("\n").split("\t")
        w1, w2, w3 = tri.split(" ")
        rows = want.get(f"{w1} {w2}")
        if rows is not None and len(rows) < a.k:
            rows.append((w3, float(p)))
for pair, rows in want.items():
    print(f"\n{pair}:")
    for i, (w3, p) in enumerate(rows, 1):
        print(f"  {i}. {w3:<20} {p:.3e}")
    if not rows:
        print("  (not in the output)")
