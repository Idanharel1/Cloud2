"""Builds the statistics report (markdown) from results/<run>/stats.tsv files.
Per job and run: records sent from mappers to reducers, their size in bytes, and the number of distinct keys."""
import os, sys

RUNS = [("pairs-agg", "pairs", "with"), ("pairs-noagg", "pairs", "without"),
        ("stripes-agg", "stripes", "with"), ("stripes-noagg", "stripes", "without")]
JOBS = ["job1", "job2", "job3", "job4"]
DESCRIPTIONS = {
    "job0": "Filter (map-only): reads the raw 3-gram rows, lowercases, drops stop words and non-alphanumeric tokens, "
            "assigns each row to part 0 or 1 by year parity and sums N. No shuffle, so nothing is sent to reducers.",
    "job1": "Count: sums the per-row counts into c0 and c1 for every trigram. Pairs key = the trigram; "
            "stripes key = w1w2 with a stripe {w3: (c0, c1)}.",
    "job2": "Tables: each trigram adds (N0=1, T01=c1) to row c0 and (N1=1, T10=c0) to row c1; "
            "the reducer sums them into r -> N_r^0, T_r^01, N_r^1, T_r^10.",
    "job3": "Join: reducer-side join with secondary sort. Key (r, tag): the stats row for r arrives before the trigrams "
            "whose total count is r, so P = (T01 + T10) / (N (N0 + N1)) is computed holding only 4 numbers.",
    "job4": "Sort: orders the output by w1w2 ascending, then P descending, globally across files "
            "(TotalOrderPartitioner). Pairs key = (w1w2, P, w3); stripes key = w1w2 with {w3: P}.",
}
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
# Jobs 3-4 of the submitted output were run with the MLE fallback (<run>/mle/stats.tsv); use those rows when present.
for r, _, _ in RUNS:
    m = load(os.path.join(r, "mle"))
    if data[r] is not None and m is not None:
        data[r].update({k: v for k, v in m.items() if k[0] in ("job3", "job4")})
print("# Statistics report\n")
print("All numbers are from the EMR runs on the full corpus (122 GB, 12.37 billion rows), 1 master + 8 core m4.large. "
      "Jobs 3-4 are from the submitted run with the MLE fallback for empty r-rows (dsp.fallback=mle).\n")
print("Records sent = records the reducers received (`REDUCE_INPUT_RECORDS`, after any combiner); "
      "size = `REDUCE_SHUFFLE_BYTES` (bytes moved in the shuffle); keys = `REDUCE_INPUT_GROUPS`. "
      "Map output = `MAP_OUTPUT_RECORDS` (after in-mapper combining, before the combiner).\n")
for job in JOBS:
    rows = [(r, impl, agg, data[r]) for r, impl, agg in RUNS if data[r] and (job, "MAP_OUTPUT_RECORDS") in data[r]]
    if not rows:
        continue
    print(f"## {job}\n")
    print(DESCRIPTIONS[job] + "\n")
    print("| Implementation | Local aggregation | Map output records | Records sent to reducers | Size (bytes) | Distinct keys |")
    print("| --- | --- | --- | --- | --- | --- |")
    for r, impl, agg, d in rows:
        print(f"| {impl} | {agg} | {fmt(d.get((job,'MAP_OUTPUT_RECORDS')))} | {fmt(d.get((job,'REDUCE_INPUT_RECORDS')))} "
              f"| {fmt(d.get((job,'REDUCE_SHUFFLE_BYTES')))} | {fmt(d.get((job,'REDUCE_INPUT_GROUPS')))} |")
    print()
d0 = data.get("pairs-agg") or {}
if ("job0", "N") in d0:
    print("## Job 0 (map-only, no shuffle)\n")
    print(DESCRIPTIONS["job0"] + "\n")
    for k in ["MAP_INPUT_RECORDS", "ROWS_KEPT", "ROWS_DROPPED_STOPWORD", "ROWS_DROPPED_TOKEN", "ROWS_MALFORMED_WORDS", "N"]:
        if ("job0", k) in d0:
            print(f"- {k}: {fmt(d0[('job0', k)])}")

timings = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "reports", "timings.tsv")
if os.path.exists(timings):
    rows = [l.rstrip("\n").split("\t") for l in open(timings)][1:]
    print("\n## Running time (EMR, full corpus)\n")
    print("| Run | Jobs | Cluster | Minutes | Notes |")
    print("| --- | --- | --- | --- | --- |")
    for r in rows:
        print("| " + " | ".join(r) + " |")
    print("\nJob 0 dominates (it reads all 122 GB once). Runs that reuse its output take under an hour. "
          "Without local aggregation, jobs 1-2 took about the same time as with it (43-44 vs about 40 minutes) although "
          "they moved 39x more records: the bottleneck is reading and parsing on the 2-vCPU nodes, not the network. "
          "Aggregation still saves network, disk and sort work, which is what the counters above show.")

OBSERVATIONS = r"""

- **Local aggregation works.** In Job 1 it cuts the records sent to the reducers 39× (282.6M → 7.15M) and the shuffle bytes 7× (1.13 GB → 155 MB). In Job 2 the Combiner sends 67,710 records instead of 13.3M (99.5% less). The number of distinct keys is the same with and without aggregation, as it must be: aggregation removes redundant records, not keys.
- **In-mapper combining vs Combiner (pairs, Job 1).** The in-mapper step (previous trigram only, O(1) memory) does almost all the work because the input is sorted by n-gram and then year, so a trigram's year rows are adjacent. The Combiner after it removes only 841 more records. In Job 2 the Combiner is the effective one, because only 13,322 distinct r values repeat inside each mapper.
- **Pairs vs stripes.** Stripes has 2.9× fewer keys (2.28M w1w2 vs 6.66M trigrams) but sends about the same number of records with aggregation (6.51M vs 7.15M) and slightly more bytes. After stop-word filtering a w1w2 has on average only 2.9 next words, so a stripe merges little, unlike the word co-occurrence experiment of Lin (lecture notes 4.4), where stripes had far more neighbours per key.
- **Time.** Job 0 dominates because it reads the 122 GB once; everything after it reads 8.8 GB of filtered rows. Without aggregation Jobs 1–2 took about as long as with it, so on 2-vCPU nodes the bottleneck is reading and parsing, not the network; aggregation still saves the network, disk and sort work shown above. A tuning test (smaller map containers, more tasks per node) made Job 0 only 4.5% faster for the same reason.
"""
print("\n## Observations" + OBSERVATIONS.rstrip())
