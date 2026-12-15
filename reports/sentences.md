# Generating sentences with the knowledge base

`tools/generate.py` uses the output as a language model. It starts from given words (or a random trigram) and
repeatedly picks the next word w3 for the last two words w1 w2, with probability P(w1 w2 w3) / (sum of P in the
w1 w2 group), which is P(w3 | w1 w2). Each lookup is a binary search with file seeks in the sorted output files, so
nothing is loaded into memory.

Stop words were removed in Job 0, so many word pairs start no trigram and a pure trigram chain ends after a few words.
With `--backoff`, when that happens the chain continues from a trigram whose first word is the last word (picked with
probability proportional to its P). Each such jump is marked `|`.

All sentences below were generated from the submitted output (`final/output/` in S3).

## Same start, different seeds (sampling)

```
python3 tools/generate.py <output dir> -n 1 -len 16 --backoff --start "new york city" --seed <1..6>
```

| Seed | Sentence |
|---|---|
| 1 | new york city public service responsibility \| falls squarely \| built man dressed like priests \| came forward slowly |
| 2 | new york city undertook \| similar studies conducted using multiple variables including age groups indicated \| positive effects |
| 3 | new york city housing authority board \| shall consist solely \| dare encounter hostile indians came forward cordially |
| 4 | new york city housing authority board \| et al 1990 \| 1992 source \| strength s \| quite right mentally |
| 5 | new york city landmark \| supreme court followed suit later \| william iv street london nw1 7dx (no continuation) |
| 6 | new york city workers did little damage resulted therefrom \| shall pass laws providing punishment therefor \| shall pay |

The same start gives a different sentence for each seed: the next word is sampled, not fixed. Seeds 3 and 4 share their
first words and then split.

## Most likely next word every time

```
python3 tools/generate.py <output dir> -n 1 -len 16 --greedy --start "new york city"
```

```
new york city ballet company   (no trigram starts with "ballet company")
```

## Random starts

```
python3 tools/generate.py <output dir> -n 5 -len 16 --backoff --seed 7
```

```
petals yellowish white color pattern similar | operating conditions specified earlier | marriage age | 1 year 1 year
christian science hymnal | 1940 companion | web site address http | request contains bad news arrived yesterday morning
du 16 juillet   (no continuation)
simple task requiring little labor required | pipe size larger pipe sizes larger | school systems attempt | proved abortive
world war reflected | social reality created | unbounded enthusiasm | ran high fevers | burn away completely satisfied return
```

The pieces between the `|` marks read as plausible phrases, which shows that the probabilities rank real continuations
first. Whole sentences drift, because a trigram model only sees the last two words and stop words are missing.
