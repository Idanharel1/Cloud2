package dsp.ass2.jobs;

import dsp.ass2.Conf;
import dsp.ass2.io.CountStripe;
import dsp.ass2.io.TwoLongs;
import java.io.IOException;
import java.util.Map;
import org.apache.hadoop.io.Text;
import org.apache.hadoop.mapreduce.Mapper;
import org.apache.hadoop.mapreduce.Reducer;

/** Job 1: sum the per-row counts into trigram -> (c0, c1). Pairs and stripes variants. */
public class Job1Count {

    // ---------------- pairs ----------------

    /** Key = trigram. With aggregation on, merges consecutive rows of the same trigram (O(1) memory). */
    public static class PairsMapper extends Mapper<Text, TwoLongs, Text, TwoLongs> {
        private boolean agg;
        private final Text prev = new Text();
        private final TwoLongs sum = new TwoLongs();
        private boolean has = false;

        @Override protected void setup(Context ctx) { agg = Conf.aggOn(ctx.getConfiguration()); }

        @Override protected void map(Text trigram, TwoLongs c, Context ctx) throws IOException, InterruptedException {
            if (!agg) { ctx.write(trigram, c); return; }
            if (has && prev.equals(trigram)) { sum.add(c); return; }
            if (has) ctx.write(prev, sum);
            prev.set(trigram);
            sum.set(c.c0, c.c1);
            has = true;
        }

        @Override protected void cleanup(Context ctx) throws IOException, InterruptedException {
            if (has) ctx.write(prev, sum);
        }
    }

    /** Used as combiner and as reducer (summing is associative and commutative). */
    public static class SumReducer extends Reducer<Text, TwoLongs, Text, TwoLongs> {
        private final TwoLongs out = new TwoLongs();

        @Override protected void reduce(Text key, Iterable<TwoLongs> vals, Context ctx)
                throws IOException, InterruptedException {
            out.set(0, 0);
            for (TwoLongs v : vals) out.add(v);
            ctx.write(key, out);
        }
    }

    // ---------------- stripes ----------------

    /** Key = w1w2, value = {w3: (c0, c1)}. With aggregation on, keeps the current w1w2 stripe only. */
    public static class StripesMapper extends Mapper<Text, TwoLongs, Text, CountStripe> {
        private boolean agg;
        private final Text cur = new Text();
        private final CountStripe stripe = new CountStripe();

        @Override protected void setup(Context ctx) { agg = Conf.aggOn(ctx.getConfiguration()); }

        @Override protected void map(Text trigram, TwoLongs c, Context ctx) throws IOException, InterruptedException {
            String t = trigram.toString();
            int cut = t.lastIndexOf(' ');
            String w1w2 = t.substring(0, cut);
            String w3 = t.substring(cut + 1);
            if (!agg) {
                stripe.clear();
                stripe.add(w3, c.c0, c.c1);
                cur.set(w1w2);
                ctx.write(cur, stripe);
                return;
            }
            if (!stripe.isEmpty() && !cur.toString().equals(w1w2)) {
                ctx.write(cur, stripe);
                stripe.clear();
            }
            cur.set(w1w2);
            stripe.add(w3, c.c0, c.c1);
        }

        @Override protected void cleanup(Context ctx) throws IOException, InterruptedException {
            if (agg && !stripe.isEmpty()) ctx.write(cur, stripe);
        }
    }

    public static class StripesCombiner extends Reducer<Text, CountStripe, Text, CountStripe> {
        private final CountStripe hsum = new CountStripe();

        @Override protected void reduce(Text w1w2, Iterable<CountStripe> stripes, Context ctx)
                throws IOException, InterruptedException {
            hsum.clear();
            for (CountStripe s : stripes) hsum.addAll(s);
            ctx.write(w1w2, hsum);
        }
    }

    /** Merges all stripes of one w1w2 into Hsum (held in memory) and writes trigram -> (c0, c1). */
    public static class StripesReducer extends Reducer<Text, CountStripe, Text, TwoLongs> {
        private final CountStripe hsum = new CountStripe();
        private final Text outKey = new Text();
        private final TwoLongs outVal = new TwoLongs();

        @Override protected void reduce(Text w1w2, Iterable<CountStripe> stripes, Context ctx)
                throws IOException, InterruptedException {
            hsum.clear();
            for (CountStripe s : stripes) hsum.addAll(s);
            String prefix = w1w2.toString() + " ";
            for (Map.Entry<String, long[]> e : hsum.map.entrySet()) {
                outKey.set(prefix + e.getKey());
                outVal.set(e.getValue()[0], e.getValue()[1]);
                ctx.write(outKey, outVal);
            }
        }
    }
}
