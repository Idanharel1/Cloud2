# Analysis: top-5 next words for 10 word pairs

Taken from the submitted output (full corpus, deleted estimation with the MLE fallback for empty r-rows): the
first 5 lines of each w1 w2 group, which the output already sorts by P descending. P is the joint probability P(w1 w2 w3); inside one
w1w2 group it ranks the next words exactly as P(w3 | w1 w2) would, because the two differ only by the
shared factor P(w1 w2).

| # | w1 w2 | Top-5 next words (P) | Reasonable? |
|---|---|---|---|
| 1 | new york | city (2.50e-3), times (1.53e-3), state (6.43e-4), university (2.58e-4), herald (1.59e-4) | **Yes.** The best-known continuations, in a sensible order. |
| 2 | high school | students (1.87e-4), graduates (6.76e-5), education (5.38e-5), teachers (4.67e-5), diploma (4.03e-5) | **Yes.** All natural, most frequent first. |
| 3 | supreme court | decision (6.46e-5), held (5.61e-5), decisions (4.50e-5), justice (4.31e-5), ruled (3.68e-5) | **Yes.** Typical legal language. |
| 4 | real estate | business (2.89e-5), agent (2.85e-5), investment (2.19e-5), broker (2.11e-5), agents (1.99e-5) | **Yes.** All valid; "agent" / "agents" split the same meaning between two forms (no stemming). |
| 5 | long time | ago (1.66e-4), past (1.25e-5), coming (8.38e-6), afterward (6.60e-6), period (3.88e-6) | **Yes.** "a long time ago" is clearly first, 13× above the next word. |
| 6 | world war | ii (1.84e-3), 1 (2.17e-5), n (1.93e-5), ll (1.84e-5), iii (1.74e-5) | **Partly.** "ii" is right and dominant. The rest are mostly OCR errors of the scanned books ("II" read as "ll", "n", "11"). "i" is missing because it is a stop word. |
| 7 | united states | v (4.56e-4), government (3.87e-4), army (2.15e-4), department (1.95e-4), supreme (1.76e-4) | **Mostly.** "v" comes from case names ("United States v. Smith") after the "." token was removed; the others are good. |
| 8 | red wine | vinegar (8.00e-6), 1 (1.56e-6), sauce (1.18e-6), 2 (8.20e-7), vinaigrette (3.01e-7) | **Partly.** Cooking context is right; "1" and "2" come from recipe quantities ("red wine 1 cup"), kept because numbers are kept. Natural continuations such as "and" / "with" are stop words. |
| 9 | great britain | did (4.92e-6), shall (2.69e-6), took (2.57e-6), declared (2.24e-6), agreed (2.09e-6) | **Weak.** The real top continuations ("and", "in", "was", "to") are all stop words, so only less informative verbs remain. |
| 10 | cup coffee | cream (8.10e-8), maker (5.97e-8), pot (4.33e-8), urn (2.97e-8) | **Artificial pair.** People write "cup **of** coffee"; "of" is a stop word, so "cup coffee" exists only from rare text. Only 4 next words, with tiny P. |

## Effect of the MLE fallback (deleted estimation alone vs with fallback)

Deleted estimation gives the trigrams whose total count r is shared by no trigram in either part an
empty row (N_r^0 + N_r^1 = 0, so 0/0). These are exactly the most frequent trigrams: 7,280 trigrams,
0.1% of the types but 14% of the probability mass. Leaving them out removes the strongest answers:

| w1 w2 | Deleted estimation, empty rows left out | With MLE fallback P = r/N |
|---|---|---|
| new york | 3, volunteers, telephone, bay, theatre | **city, times, state**, university, herald |
| world war | 11, h, il, began, 2 | **ii**, 1, n, ll, iii |
| united states | took, flag, catholic, marines, trade | v, **government, army**, department, supreme |
| high school | age, science, classes, biology, athletic | **students, graduates**, education, teachers, diploma |
| long time | afterward, period, periods, passed, looking | **ago**, past, coming, afterward, period |

Pairs with no very frequent trigram ("prime minister", "red wine", "artificial intelligence") are
identical in both versions: the fallback changes only trigrams with an empty row.

## Conclusions

- Where the data is clean, the system ranks continuations well (pairs 1–5).
- The errors have identifiable causes, not random ones: OCR noise in the books (6), tokenization of
  punctuation (7), and the stop-word filter, which removes the most common continuations and creates
  artificial pairs (8–10).
- Deleted estimation by itself cannot give a value to the most frequent trigrams (0/0). The MLE
  fallback, which is the estimator of lecture notes section 4.2 and reliable for large counts,
  restores them without changing any other value.
- Ties: trigrams with the same total count r get the same P, so in rare groups the order among
  them is only alphabetical (by w3).
