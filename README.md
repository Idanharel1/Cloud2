# DSP Assignment 2 – Knowledge base for word prediction

| Name | Username | ID |
|---|---|---|
| Idan Harel | voclabs/user5705125=harelid@post.bgu.ac.il | 314938853 |
| Lotem Shafirstein | voclabs/user5800279=shafirst@post.bgu.ac.il | 322876269 |

**Output:** https://lotem-idan-dsp-2.s3.amazonaws.com/final/index.html (public page with links to every file)

**Results in S3** (everything else was removed from the bucket):

| Path | Content |
|---|---|
| `https://lotem-idan-dsp-2.s3.amazonaws.com/final/index.html` | a page with links to all the files below |
| `s3://lotem-idan-dsp-2/final/knowledge-base.tsv` | the 16 output files joined in order, one file for lookups |
| `s3://lotem-idan-dsp-2/final/output/` | the output, `part-r-00000` … `part-r-00015`: 6,661,980 lines `w1 w2 w3 <TAB> P`, sorted by w1w2 ascending, then P descending |
| `s3://lotem-idan-dsp-2/final/statistics.md` | the statistics report (same as `reports/statistics.md`) |
| `s3://lotem-idan-dsp-2/final/statistics/` | the Hadoop counters of the four runs: `pairs-agg.tsv`, `pairs-noagg.tsv`, `stripes-agg.tsv`, `stripes-noagg.tsv` |

The 16 files are the reducer outputs of Job 4 in the pairs run. The TotalOrderPartitioner gives each reducer one range
of keys, so each file is sorted and the files read in order form one sorted list. The stripes run produced an
identical output (checked line by line).

**Reports:** [`reports/statistics.md`](reports/statistics.md) (generated from the EMR counters by `./docker/entrypoint.sh report`: records, bytes and keys sent to the reducers for pairs/stripes,
with and without local aggregation, plus running times), [`reports/analysis.md`](reports/analysis.md) (10 word pairs, top-5 next words) and
[`reports/sentences.md`](reports/sentences.md) (sentences generated with the model by `tools/generate.py`).

**Diagram:** [`docs/diagrams/pipeline-flow.svg`](docs/diagrams/pipeline-flow.svg): what each job does with one trigram
followed through, and what Job 1 sends in the four configurations (pairs or stripes, with or without local aggregation).

## 1. What is computed: deleted estimation

Every trigram in the Google Books English 3-gram corpus gets the held-out / deleted-estimation probability
(Manning & Schütze 6.2.3–6.2.4):

```
P_del(w1 w2 w3) = (T_r^01 + T_r^10) / ( N · (N_r^0 + N_r^1) ),   r = C(w1 w2 w3)
```

- The corpus is split into two parts. A trigram has a count c0 in part 0 and c1 in part 1.
- **N_r^0 / N_r^1:** number of trigram types whose count in part 0 / part 1 is exactly r.
- **T_r^01:** total count in part 1 of all trigrams whose part-0 count is r; T_r^10 is the mirror.
- **N:** number of trigram instances in the whole corpus, after filtering (1,370,707,016).
- **r = c0 + c1**, the trigram's total count (confirmed by the lecturer). The four tables are built from the per-part
  counts; the lookup uses the total.

Intuition: T_r^01 / N_r^0 is how many times a trigram seen r times in one part really appears in fresh data. Rare
trigrams are discounted, and the saved probability is left for trigrams never seen (the output sums to 0.983, not 1).
All trigrams with the same r get the same P, so the system computes a table r → (N_r^0, T_r^01, N_r^1, T_r^10) and joins
it to the trigrams.

**Empty rows (0/0).** When no trigram has a per-part count equal to a trigram's total r, N_r^0 + N_r^1 = 0 and the
formula is undefined. On the full corpus this happens for 7,280 trigrams — exactly the most frequent ones (a very large
count is unique), 0.1% of the types but 14% of the probability mass ("new york city", "world war ii"). The submitted
output gives them the maximum-likelihood estimate **P = r / N** (lecture notes 4.2), which is reliable for large
counts; every other trigram keeps its deleted-estimation value unchanged. We also ran the version that leaves them out (the
lecturer's instruction to ignore 0/0; 6,654,700 lines) and compared both in `reports/analysis.md`; only the chosen output
is kept in S3. The code supports both with one setting (`dsp.fallback=mle`, default: leave them out).

**Joint vs conditional.** The task text and the formula define the joint P(w1w2w3), which is what is output. The
example in the assignment sums to 1 per w1w2, i.e. P(w3 | w1w2). Inside a w1w2 group both rank the next words in the
same order, since they differ only by the factor P(w1w2), so the sort order and the top-5 analysis are the same.

## 2. Decisions

| Topic | Choice |
|---|---|
| Split into two parts | per input row (trigram, year), by year parity: even year → part 0, odd → part 1. Deterministic, so every run sees the same split; a trigram's years alternate between parts. Never per trigram (then c0 or c1 would be 0 and every T would be 0). |
| Case | all tokens lowercased |
| Tokens | a trigram is kept only if every token matches `^[a-z0-9]+$` (letters and digits; punctuation dropped, numbers kept) |
| Stop words | the course list (319 words); a trigram is dropped if any of its 3 words is a stop word |
| N | counted after filtering, so it matches the data the tables are built from |
| Malformed rows | rows whose n-gram field does not split into 3 words (15.1% of rows) have an empty or space token, e.g. `"! `; they could never pass the token check, so no valid trigram is lost |

## 3. Map-reduce steps

| Job | Map | Combiner | Partition / sort | Reduce |
|---|---|---|---|---|
| 0 Filter (map-only) | raw row → lowercase, filter, part by year → `trigram → (c0,c1)`; counter N | – | – | – |
| 1 Count, pairs | `trigram → (c0,c1)` (in-mapper: previous trigram only) | sum | default | sum → `trigram → c0,c1` |
| 1 Count, stripes | `w1w2 → {w3:(c0,c1)}` (in-mapper: current w1w2 stripe) | merge stripes | default | Hsum → `trigram → c0,c1` |
| 2 Tables | `c0 → (1,c1,0,0)` if c0>0, `c1 → (0,0,1,c0)` if c1>0 | sum | default | `r → N0,T01,N1,T10` |
| 3 Join | stats `(r,0) → row`, trigrams `(c0+c1,1) → trigram` | – | partition on r, sort (r,tag) | P per trigram; pairs key `(w1w2,P,w3)`, stripes `w1w2 → {w3:P}` |
| 4 Sort | identity | – | TotalOrderPartitioner (sampled ranges) | pairs: identity; stripes: sort Hsum by P |

- **Job 3** is a reducer-side join with secondary sort (lecture notes 5.2): the stats row for r sorts before the trigrams
  with total count r, so the reducer holds only 4 numbers.
- **Job 4** gives a global order with many reducers: a sample of the input records sets R−1 split points, each reducer sorts
  one range. Splitting a w1w2 group between files is safe because Job 4 only orders finished lines (unlike computing an
  average on a partial group, lecture notes 4.3).
- **Combiners only sum**, which is associative; the single division happens in Job 3 after all totals are complete.
- **The driver** runs the jobs in order (`waitForCompletion`), passes N from Job 0's counter to Job 3, and writes the
  Hadoop counters of each job to `stats.tsv`. Job 0's output is reused by every later run.

### Memory assumptions
- **Pairs:** none. In-mapper state is one trigram and two counts (O(1)); the Job 3 reducer keeps one stats row.
- **Stripes:** the reducer holds Hsum for one w1w2: one entry per distinct w3, bounded by the vocabulary |V|, which grows
  only about √T (Heaps' law, V = kT^b, b ≈ 0.5); in practice 2.9 next words per w1w2 on average. The stripes mapper keeps
  only the current w1w2's stripe, with the same bound.
- No job holds the list of trigrams of one r in memory.

## 4. How to run

Everything runs in Docker (or the VS Code dev container in `.devcontainer/`, which gives the same environment).

```
docker build -t dsp-ass2 .
docker run --rm dsp-ass2 test                      # local end-to-end test, no AWS
cp .env.example .env                               # AWS credentials, bucket and run settings
docker run --rm --env-file .env dsp-ass2 launch    # starts the EMR cluster
```

Inside the dev container: `./docker/entrypoint.sh build | test | launch | download | report`.

- `.env` holds the Learner Lab credentials and the run settings. It is in `.gitignore` and `.dockerignore`.
- `launch` uploads the jar, creates the cluster (1 master + core nodes sized from the input size, at most 8) with one
  step per run in `RUNS`, and the cluster terminates itself after the last step or a failure.
- Runs used for the submission:
  - `RUNS=pairs:true:0,1,2,3,4` (full corpus), then `RUNS=stripes:true:1,2,3,4;pairs:false:1,2;stripes:false:1,2`
  - Jobs 3–4 again for both implementations with `JOB_CONF=mapreduce.map.speculative=false,dsp.fallback=mle`
- `download` copies the `stats.tsv` files and the outputs into `results/` (local, not submitted); `report` writes
  `reports/statistics.md` and checks that the pairs and stripes outputs are identical.
- `./tools/s3-finalize.sh --apply` puts the final files and an index page in `s3://<bucket>/final/` and deletes
  everything else in the bucket (dry run without `--apply`).
- `python3 tools/generate.py <output dir>` writes sentences with the model (start from a random trigram, then sample the
  next word from P(w3 | last two words)). `--start "new york city"` sets the first words; `--backoff` continues from a
  trigram starting with the last word when no trigram starts with the last two (marked `|`), because removing stop words
  leaves many pairs with no continuation (examples in `reports/sentences.md`). `tools/top5.py` prints the top-5 next words of given pairs.

Driver arguments (key=value): `input`, `work`, `mode=pairs|stripes`, `agg=true|false`, `jobs=0,1,2,3,4`, `reducers`,
`maxSplits` (test runs on a slice), `conf:KEY=VALUE` (any Hadoop setting). The stop-word list is bundled in the jar.

## 5. Testing

- `./run-tests.sh` builds a synthetic corpus in the dataset's format and runs all four configurations in Hadoop local
  mode with 3 reducers; every line and probability is compared with `tools/reference.py`, an independent Python
  implementation (also for the MLE fallback).
- On EMR: test runs on 5 and 20 input splits before the full corpus; the pairs and stripes outputs on the full corpus are
  identical (6,661,980 lines, same order and P).

## 6. Notes and possible improvements

- Job 1 reads Job 0's 1,823 small files (about 4.8 MB each) with one map task each; `CombineFileInputFormat` would cut
  the task overhead.
- The driver does not use `ToolRunner`, so Hadoop's generic command-line options are not parsed (settings are passed
  with `conf:KEY=VALUE` instead).
- Learner Lab accepted only m4.large for EMR (m5.large was rejected), and at most 9 instances.
