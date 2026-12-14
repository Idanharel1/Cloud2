package dsp.ass2.jobs;

import dsp.ass2.Conf;
import dsp.ass2.io.ProbStripe;
import dsp.ass2.io.RTagKey;
import dsp.ass2.io.Stats4;
import dsp.ass2.io.TrigramProbKey;
import dsp.ass2.io.TwoLongs;
import java.io.IOException;
import org.apache.hadoop.io.LongWritable;
import org.apache.hadoop.io.NullWritable;
import org.apache.hadoop.io.Text;
import org.apache.hadoop.mapreduce.Mapper;
import org.apache.hadoop.mapreduce.Partitioner;
import org.apache.hadoop.mapreduce.Reducer;

/**
 * Job 3: reducer-side join with secondary sort. Stats rows arrive as (r, 0), trigrams as (c0+c1, 1);
 * partitioning on r alone and sorting by (r, tag) makes each reducer see a row's stats before its
 * trigrams, so it holds only 4 numbers in memory. P = (T01 + T10) / (N * (N0 + N1)).
 */
public class Job3Join {

    public static class StatsMapper extends Mapper<LongWritable, Stats4, RTagKey, Text> {
        private final RTagKey k = new RTagKey();
        private final Text v = new Text();

        @Override protected void map(LongWritable r, Stats4 s, Context ctx) throws IOException, InterruptedException {
            k.set(r.get(), RTagKey.STATS);
            v.set(s.toString());
            ctx.write(k, v);
        }
    }

    public static class TrigramMapper extends Mapper<Text, TwoLongs, RTagKey, Text> {
        private final RTagKey k = new RTagKey();

        @Override protected void map(Text trigram, TwoLongs c, Context ctx) throws IOException, InterruptedException {
            k.set(c.total(), RTagKey.TRIGRAM);
            ctx.write(k, trigram);
        }
    }

    public static class RPartitioner extends Partitioner<RTagKey, Text> {
        @Override public int getPartition(RTagKey key, Text value, int n) {
            return (Long.hashCode(key.r) & Integer.MAX_VALUE) % n;
        }
    }

    /** Shared logic: remember the current row's stats; compute P or skip (0/0) for each trigram. */
    abstract static class JoinReducer<KO, VO> extends Reducer<RTagKey, Text, KO, VO> {
        private long n;
        private boolean mle;
        private long curR = -1;
        private Stats4 cur;

        @Override protected void setup(Context ctx) {
            n = ctx.getConfiguration().getLong(Conf.N, -1);
            if (n <= 0) throw new IllegalStateException("N was not passed to job 3");
            mle = "mle".equalsIgnoreCase(ctx.getConfiguration().get(Conf.FALLBACK, "none"));
        }

        @Override protected void reduce(RTagKey key, Iterable<Text> vals, Context ctx)
                throws IOException, InterruptedException {
            if (key.tag == RTagKey.STATS) {
                for (Text v : vals) cur = Stats4.parse(v.toString()); // exactly one row per r
                curR = key.r;
                return;
            }
            boolean haveRow = curR == key.r && cur != null && (cur.n0 + cur.n1) > 0;
            for (Text v : vals) {
                double p;
                if (haveRow) {
                    p = (double) (cur.t01 + cur.t10) / ((double) n * (double) (cur.n0 + cur.n1));
                } else if (mle) {
                    p = (double) key.r / (double) n; // empty row: maximum-likelihood estimate
                    ctx.getCounter(Conf.Counter.TRIGRAMS_FALLBACK_MLE).increment(1);
                } else {
                    ctx.getCounter(Conf.Counter.TRIGRAMS_SKIPPED_EMPTY_R).increment(1);
                    continue;
                }
                String t = v.toString();
                int cut = t.lastIndexOf(' ');
                emit(t.substring(0, cut), t.substring(cut + 1), p, ctx);
                ctx.getCounter(Conf.Counter.TRIGRAMS_WITH_P).increment(1);
            }
        }

        abstract void emit(String w1w2, String w3, double p, Context ctx) throws IOException, InterruptedException;
    }

    /** Pairs: writes the final sort key (w1w2, P, w3) so job 4 can sample and sort it directly. */
    public static class PairsJoinReducer extends JoinReducer<TrigramProbKey, NullWritable> {
        private final TrigramProbKey out = new TrigramProbKey();

        @Override void emit(String w1w2, String w3, double p, Context ctx) throws IOException, InterruptedException {
            out.set(w1w2, w3, p);
            ctx.write(out, NullWritable.get());
        }
    }

    /** Stripes: writes w1w2 -> {w3: P}; job 4 merges the stripes per w1w2. */
    public static class StripesJoinReducer extends JoinReducer<Text, ProbStripe> {
        private final Text k = new Text();
        private final ProbStripe s = new ProbStripe();

        @Override void emit(String w1w2, String w3, double p, Context ctx) throws IOException, InterruptedException {
            k.set(w1w2);
            s.clear();
            s.put(w3, p);
            ctx.write(k, s);
        }
    }
}
