"""Builds the statistics report (markdown) from results/<run>/stats.tsv files.
Per job and run: records sent from mappers to reducers, their size in bytes, and the number of distinct keys."""
import os, sys

RUNS = [("pairs-agg", "pairs", "with"), ("pairs-noagg", "pairs", "without"),
        ("stripes-agg", "stripes", "with"), ("stripes-noagg", "stripes", "without")]
JOBS = ["job1", "job2", "job3", "job4"]
base = sys.argv[1] if len(sys.argv) > 1 else "results"

def load(run):
    p = os.path.join(base, run, "stats.tsv")
    if not os.path.exists(p):
        return None
    d = {}
    for line in open(p):
        parts = line.rstrip("\n").split("\t")
        if len(parts) == 3 and parts[0] != "job":
            d[(parts[0], parts[1])] = int(parts[2])
    return d

def fmt(n):
    return f"{n:,}" if n is not None else "–"

data = {r: load(r) for r, _, _ in RUNS}
print("# Statistics report\n")
print("Records sent = records the reducers received (`REDUCE_INPUT_RECORDS`, after any combiner); "
      "size = `REDUCE_SHUFFLE_BYTES` (bytes moved in the shuffle); keys = `REDUCE_INPUT_GROUPS`. "
      "Map output = `MAP_OUTPUT_RECORDS` (after in-mapper combining, before the combiner).\n")
for job in JOBS:
    rows = [(r, impl, agg, data[r]) for r, impl, agg in RUNS if data[r] and (job, "MAP_OUTPUT_RECORDS") in data[r]]
    if not rows:
        continue
    print(f"## {job}\n")
    print("| Implementation | Local aggregation | Map output records | Records sent to reducers | Size (bytes) | Distinct keys |")
    print("| --- | --- | --- | --- | --- | --- |")
    for r, impl, agg, d in rows:
        print(f"| {impl} | {agg} | {fmt(d.get((job,'MAP_OUTPUT_RECORDS')))} | {fmt(d.get((job,'REDUCE_INPUT_RECORDS')))} "
              f"| {fmt(d.get((job,'REDUCE_SHUFFLE_BYTES')))} | {fmt(d.get((job,'REDUCE_INPUT_GROUPS')))} |")
    print()
d0 = data.get("pairs-agg") or {}
if ("job0", "N") in d0:
    print("## Job 0 (map-only, no shuffle)\n")
    for k in ["MAP_INPUT_RECORDS", "ROWS_KEPT", "ROWS_DROPPED_STOPWORD", "ROWS_DROPPED_TOKEN", "ROWS_MALFORMED_WORDS", "N"]:
        if ("job0", k) in d0:
            print(f"- {k}: {fmt(d0[('job0', k)])}")
