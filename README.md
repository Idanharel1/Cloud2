# DSP Assignment 2 – Knowledge base for word prediction

Computes P(w1w2w3) for every trigram in the Google Books English 3-gram corpus with
**deleted estimation**, on Hadoop MapReduce / Amazon EMR, in both **pairs** and **stripes** style.

Students: _names, usernames, ids – to fill in_

## Formula and decisions

P(w1w2w3) = (T_r^01 + T_r^10) / (N · (N_r^0 + N_r^1)), where r = c0 + c1 (the trigram's total count).

| Decision | Choice |
|---|---|
| Corpus split | per input row, by year parity: even year → part 0, odd → part 1 |
| r | c0 + c1 (confirmed by the lecturer); the tables are built from per-part counts |
| N | total kept trigram instances in both parts (after filtering) |
| Empty rows (0/0) | trigram left out of the output, counted in `TRIGRAMS_SKIPPED_EMPTY_R` (default). Optional variant `dsp.fallback=mle`: P = r/N, written to `<run>/mle/` |
| Case | everything lowercased |
| Tokens | a trigram is kept only if every token matches `^[a-z0-9]+$` (numbers kept) |
| Stop words | trigram dropped if any of its 3 words is a stop word |
| Local aggregation | O(1) in-mapper combining of consecutive keys + Combiner (switch: `agg=`) |

## Jobs

| Job | Map | Combiner | Partition / sort | Reduce |
|---|---|---|---|---|
| 0 Filter (map-only) | raw row → lowercase, filter, part by year → `trigram → (c0,c1)`; counter N | – | – | – |
| 1 Count, pairs | `trigram → (c0,c1)` (in-mapper: previous trigram only) | sum | default | sum → `trigram → c0,c1` |
| 1 Count, stripes | `w1w2 → {w3:(c0,c1)}` (in-mapper: current w1w2 stripe) | merge stripes | default | Hsum → `trigram → c0,c1` |
| 2 Tables | `c0 → (1,c1,0,0)`, `c1 → (0,0,1,c0)` | sum | default | `r → N0,T01,N1,T10` |
| 3 Join | stats `(r,0) → row`, trigrams `(c0+c1,1) → trigram` | – | partition on r, sort (r,tag) | pairs: `(w1w2,P,w3)`; stripes: `w1w2 → {w3:P}` |
| 4 Sort | identity | – | TotalOrderPartitioner | pairs: identity; stripes: sort Hsum by P |

Job 3 is a reducer-side join with secondary sort: the stats row for r arrives before the
trigrams with total count r, so a reducer holds only 4 numbers.

### Memory assumptions
- **Pairs:** no memory assumption. In-mapper state is one trigram and two counts (O(1)).
  The job 3 reducer keeps one stats row (4 numbers).
- **Stripes:** the reducer holds Hsum for one w1w2. It has one entry per distinct w3, so its
  size is bounded by the vocabulary |V|, which by Heaps' law (V = kT^b, b ≈ 0.5) grows only
  about √T. A single w1w2 has far fewer followers than |V|. The stripes mapper keeps only the
  current w1w2's stripe, with the same bound.
- No job holds the list of trigrams of one r in memory (forbidden by the assignment).

## Arguments

```
hadoop jar ass2.jar input=<raw 3gram path> work=<base path> mode=pairs|stripes agg=true|false \
       jobs=0,1,2,3,4 reducers=<n> [stopwords=<path>] [inputFormat=seq|text]
```

Output layout under `work`:
- `job0/` and `job0-N.txt` – filtered rows and N, shared by every run
- `<mode>-<agg|noagg>/job1..job3/` – intermediate outputs
- `<mode>-<agg|noagg>/output/part-r-*` – the knowledge base, `w1 w2 w3 \t P`, globally sorted across files
- `<mode>-<agg|noagg>/stats.tsv` – Hadoop counters per job (for the statistics report)

### Runs for the statistics report

| Run | `jobs=` |
|---|---|
| pairs, agg=true | 0,1,2,3,4 (produces the output) |
| stripes, agg=true | 1,2,3,4 |
| pairs, agg=false | 1,2 |
| stripes, agg=false | 1,2 |

Jobs 3 and 4 have no local aggregation, so their statistics are the same with or without it.
Statistics to report per run: `MAP_OUTPUT_RECORDS` / `REDUCE_INPUT_RECORDS` (records sent),
`REDUCE_SHUFFLE_BYTES` / `MAP_OUTPUT_MATERIALIZED_BYTES` (size), `REDUCE_INPUT_GROUPS` (distinct keys).

## Build and test

- With Maven: `mvn package` → `target/ass2-1.0.jar` (Hadoop 3.3.6 is `provided`).
- Without Maven: put Hadoop client jars in a folder and run `HADOOP_JARS=<folder> ./build-local.sh`.
- Local end-to-end test: `HADOOP_JARS=<folder> ./run-tests.sh`. It generates a synthetic corpus,
  runs all four configurations in Hadoop local mode with 3 reducers, and compares every line
  and probability with `tools/reference.py`, a plain-Python version of the same pipeline.

Latest local result (synthetic corpus, 36,628 rows, 2,850 trigrams after filtering): all four
configurations match the reference exactly (2,705 lines, 145 trigrams skipped as 0/0).

| Job 1 (local test) | records sent | shuffle bytes | distinct keys |
|---|---|---|---|
| pairs, agg | 2,856 | 60,959 | 2,850 |
| pairs, no agg | 28,263 | 599,746 | 2,850 |
| stripes, agg | 751 | 41,852 | 725 |
| stripes, no agg | 28,263 | 712,798 | 725 |

## VS Code dev container

Open the folder in VS Code → `Ctrl+Shift+P` → **Dev Containers: Reopen in Container**. The first time,
the container installs Python and runs `./docker/entrypoint.sh build`. Then, in the VS Code terminal:

```
./docker/entrypoint.sh test      # local end-to-end test
./docker/entrypoint.sh launch    # EMR, reads .env (copy .env.example and fill it in)
./docker/entrypoint.sh download  # stats.tsv of the 4 runs and both outputs from S3 into results/
./docker/entrypoint.sh report    # results/statistics.md and a pairs-vs-stripes output check
```

## Docker (recommended: same setup on any computer)

Only Docker is needed; the image builds the jar, the launcher and the Hadoop jars for local runs.

```
docker build -t dsp-ass2 .
docker run --rm dsp-ass2 test                      # local end-to-end test, no AWS
cp .env.example .env                               # fill in credentials, bucket and run settings
docker run --rm --env-file .env dsp-ass2 launch    # starts the EMR cluster
```

`.env` holds the Learner Lab credentials (they change every session) and the run settings
(`RUNS`, `MAX_SPLITS`, `INSTANCES`, ...). It is in `.gitignore` and `.dockerignore`: never commit it
and never bake it into the image. After editing code, run `docker build` again.

## Running on EMR (AWS Learner Lab)

1. Start the lab, open "AWS Details" and paste the credentials (including the session token) into
   `~/.aws/credentials`. They expire when the lab session ends.
2. Build the job jar: `mvn package` (in the project root).
3. Create an S3 bucket in us-east-1.
4. Launch: `cd launcher && mvn -q compile exec:java -Dexec.args="bucket=<your-bucket> stopwords=<path>"`.
   The launcher uploads the jar, creates the cluster with one step per run, and the cluster
   terminates itself after the last step or after a failure.
5. Cheap first run: add `maxSplits=5 instances=3 runs=pairs:true:0,1,2,3,4` to read only a small
   slice of the input and check the format, order and cost.
6. Results: `s3://<bucket>/work/<mode>-<agg|noagg>/output/` and `stats.tsv`; logs in `s3://<bucket>/logs/`.

Learner Lab notes: the default EMR roles (`EMR_DefaultRole`, `EMR_EC2_DefaultRole`) must exist in the
lab account; if they do not, pass `serviceRole=` / `jobFlowRole=` with the roles the lab provides.
Running instances may be stopped when the lab session ends, so a run must finish within one session.

The launcher was written against AWS SDK for Java v2 but has not been compiled or run yet.

## Still to do
- [ ] Compile and try the launcher with a cheap first run (`maxSplits=`)
- [ ] Replace `src/main/resources/stopwords.txt` with the list from the assignment archive
      (or pass `stopwords=s3://...`)
- [ ] Check one input file: row format, adjacency of a trigram's rows, contraction tokens
- [ ] Analysis report: 10 word pairs with their top-5 next words
- [ ] Fill in names / ids above
