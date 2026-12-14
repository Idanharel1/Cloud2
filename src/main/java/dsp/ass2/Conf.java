package dsp.ass2;

/** Configuration keys and custom counters shared by all jobs. */
public final class Conf {
    private Conf() {}

    /** "pairs" or "stripes". */
    public static final String MODE = "dsp.mode";
    /** "true" = local aggregation on (in-mapper O(1) + combiner); "false" = off. */
    public static final String AGG = "dsp.agg";
    /** Total number of kept trigram instances in both parts. */
    public static final String N = "dsp.N";
    /** What job 3 does with a trigram whose r has no table row (0/0): "none" = leave it out (default),
     *  "mle" = P = r / N. With "mle", jobs 3-4 write under <run>/mle/ so the default output is kept. */
    public static final String FALLBACK = "dsp.fallback";
    /** Optional path (local/HDFS/S3) of a stop-word list, one word per line. Default: bundled list. */
    public static final String STOPWORDS = "dsp.stopwords";

    public static boolean isStripes(org.apache.hadoop.conf.Configuration c) {
        return "stripes".equalsIgnoreCase(c.get(MODE, "pairs"));
    }

    public static boolean aggOn(org.apache.hadoop.conf.Configuration c) {
        return c.getBoolean(AGG, true);
    }

    public enum Counter {
        /** Sum of match_count over kept rows (= N). */
        N,
        ROWS_KEPT,
        ROWS_DROPPED_TOKEN,
        ROWS_DROPPED_STOPWORD,
        /** Row has fewer than 3 tab-separated fields. */
        ROWS_MALFORMED_FIELDS,
        /** Year or match_count is not a number. */
        ROWS_MALFORMED_NUMBER,
        /** The n-gram field does not split into exactly 3 words. */
        ROWS_MALFORMED_WORDS,
        /** Trigrams whose r has no table row (0/0 case) - left out of the output. */
        TRIGRAMS_SKIPPED_EMPTY_R,
        /** Trigrams whose r has no table row, given P = r / N (only with dsp.fallback=mle). */
        TRIGRAMS_FALLBACK_MLE,
        TRIGRAMS_WITH_P
    }
}
