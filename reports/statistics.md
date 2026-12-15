# Statistics report

All numbers are from the EMR runs on the full corpus (122 GB, 12.37 billion rows), 1 master + 8 core m4.large. Jobs 3-4 are from the submitted run with the MLE fallback for empty r-rows (dsp.fallback=mle).

Records sent = records the reducers received (`REDUCE_INPUT_RECORDS`, after any combiner); size = `REDUCE_SHUFFLE_BYTES` (bytes moved in the shuffle); keys = `REDUCE_INPUT_GROUPS`. Map output = `MAP_OUTPUT_RECORDS` (after in-mapper combining, before the combiner).

## job1

Count: sums the per-row counts into c0 and c1 for every trigram. Pairs key = the trigram; stripes key = w1w2 with a stripe {w3: (c0, c1)}.

| Implementation | Local aggregation | Map output records | Records sent to reducers | Size (bytes) | Distinct keys |
| --- | --- | --- | --- | --- | --- |
| pairs | with | 7,154,436 | 7,153,595 | 154,755,822 | 6,661,980 |
| pairs | without | 282,576,979 | 282,576,979 | 1,127,386,098 | 6,661,980 |
| stripes | with | 6,532,481 | 6,512,844 | 165,079,400 | 2,284,086 |
| stripes | without | 282,576,979 | 282,576,979 | 1,134,534,505 | 2,284,086 |

## job2

Tables: each trigram adds (N0=1, T01=c1) to row c0 and (N1=1, T10=c0) to row c1; the reducer sums them into r -> N_r^0, T_r^01, N_r^1, T_r^10.

| Implementation | Local aggregation | Map output records | Records sent to reducers | Size (bytes) | Distinct keys |
| --- | --- | --- | --- | --- | --- |
| pairs | with | 13,320,348 | 67,710 | 722,592 | 13,322 |
| pairs | without | 13,320,348 | 13,320,348 | 45,386,096 | 13,322 |
| stripes | with | 13,320,348 | 67,714 | 721,674 | 13,322 |
| stripes | without | 13,320,348 | 13,320,348 | 45,380,970 | 13,322 |

## job3

Join: reducer-side join with secondary sort. Key (r, tag): the stats row for r arrives before the trigrams whose total count is r, so P = (T01 + T10) / (N (N0 + N1)) is computed holding only 4 numbers.

| Implementation | Local aggregation | Map output records | Records sent to reducers | Size (bytes) | Distinct keys |
| --- | --- | --- | --- | --- | --- |
| pairs | with | 6,675,302 | 6,675,302 | 115,765,739 | 28,392 |
| stripes | with | 6,675,302 | 6,675,302 | 113,104,430 | 28,392 |

## job4

Sort: orders the output by w1w2 ascending, then P descending, globally across files (TotalOrderPartitioner). Pairs key = (w1w2, P, w3); stripes key = w1w2 with {w3: P}.

| Implementation | Local aggregation | Map output records | Records sent to reducers | Size (bytes) | Distinct keys |
| --- | --- | --- | --- | --- | --- |
| pairs | with | 6,661,980 | 6,661,980 | 106,729,777 | 6,661,980 |
| stripes | with | 6,661,980 | 6,661,980 | 111,729,051 | 2,284,086 |

## Job 0 (map-only, no shuffle)

Filter (map-only): reads the raw 3-gram rows, lowercases, drops stop words and non-alphanumeric tokens, assigns each row to part 0 or 1 by year parity and sums N. No shuffle, so nothing is sent to reducers.

- MAP_INPUT_RECORDS: 12,368,376,963
- ROWS_KEPT: 282,576,979
- ROWS_DROPPED_STOPWORD: 7,498,186,648
- ROWS_DROPPED_TOKEN: 2,719,418,209
- ROWS_MALFORMED_WORDS: 1,868,195,127
- N: 1,370,707,016

## Running time (EMR, full corpus)

| Run | Jobs | Cluster | Minutes | Notes |
| --- | --- | --- | --- | --- |
| pairs-agg | 0 | 1 master + 8 core m4.large | 93 | Job 0 alone (full corpus, 122 GB, 1,823 map tasks) |
| pairs-agg | 1 | 1 master + 8 core m4.large | 39 | from the step log |
| pairs-agg | 2 | 1 master + 8 core m4.large | 1.0 | from the step log |
| pairs-agg | 3 | 1 master + 8 core m4.large | 1.3 | from the step log |
| pairs-agg | 4 | 1 master + 8 core m4.large | 1.3 | from the step log |
| pairs-agg | 0-4 | 1 master + 8 core m4.large | 136 | whole step, about 2 h 16 min including job submission |
| stripes-agg | 1-4 | 1 master + 8 core m4.large | 49.9 | whole step (reads Job 0's output) |
| pairs-noagg | 1-2 | 1 master + 8 core m4.large | 43.5 | whole step |
| stripes-noagg | 1-2 | 1 master + 8 core m4.large | 44.3 | whole step |

Job 0 dominates (it reads all 122 GB once). Runs that reuse its output take under an hour. Without local aggregation, jobs 1-2 took about the same time as with it (43-44 vs about 40 minutes) although they moved 39x more records: the bottleneck is reading and parsing on the 2-vCPU nodes, not the network. Aggregation still saves network, disk and sort work, which is what the counters above show.

## Observations

- **Local aggregation works.** In Job 1 it cuts the records sent to the reducers 39× (282.6M → 7.15M) and the shuffle bytes 7× (1.13 GB → 155 MB). In Job 2 the Combiner sends 67,710 records instead of 13.3M (99.5% less). The number of distinct keys is the same with and without aggregation, as it must be: aggregation removes redundant records, not keys.
- **In-mapper combining vs Combiner (pairs, Job 1).** The in-mapper step (previous trigram only, O(1) memory) does almost all the work because the input is sorted by n-gram and then year, so a trigram's year rows are adjacent. The Combiner after it removes only 841 more records. In Job 2 the Combiner is the effective one, because only 13,322 distinct r values repeat inside each mapper.
- **Pairs vs stripes.** Stripes has 2.9× fewer keys (2.28M w1w2 vs 6.66M trigrams) but sends about the same number of records with aggregation (6.51M vs 7.15M) and slightly more bytes. After stop-word filtering a w1w2 has on average only 2.9 next words, so a stripe merges little, unlike the word co-occurrence experiment of Lin (lecture notes 4.4), where stripes had far more neighbours per key.
- **Time.** Job 0 dominates because it reads the 122 GB once; everything after it reads 8.8 GB of filtered rows. Without aggregation Jobs 1–2 took about as long as with it, so on 2-vCPU nodes the bottleneck is reading and parsing, not the network; aggregation still saves the network, disk and sort work shown above. A tuning test (smaller map containers, more tasks per node) made Job 0 only 4.5% faster for the same reason.
