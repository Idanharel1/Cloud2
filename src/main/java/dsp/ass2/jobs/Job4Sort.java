package dsp.ass2.jobs;

import dsp.ass2.io.ProbStripe;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.apache.hadoop.io.NullWritable;
import org.apache.hadoop.io.Text;
import org.apache.hadoop.mapreduce.Reducer;

/**
 * Job 4: final order (w1w2 ascending, P descending). Pairs: identity map/reduce; Hadoop's sort on
 * TrigramProbKey does the work. Stripes: the reducer merges one w1w2's stripes (Hsum) and sorts them
 * in memory. Both use a TotalOrderPartitioner (set by the driver) for a global order across files.
 */
public class Job4Sort {

    public static class StripesSortReducer extends Reducer<Text, ProbStripe, Text, NullWritable> {
        private final ProbStripe hsum = new ProbStripe();
        private final Text line = new Text();

        @Override protected void reduce(Text w1w2, Iterable<ProbStripe> stripes, Context ctx)
                throws IOException, InterruptedException {
            hsum.clear();
            for (ProbStripe s : stripes) hsum.addAll(s);
            List<Map.Entry<String, Double>> rows = new ArrayList<>(hsum.map.entrySet());
            rows.sort((a, b) -> {
                int c = Double.compare(b.getValue(), a.getValue());
                return c != 0 ? c : a.getKey().compareTo(b.getKey());
            });
            for (Map.Entry<String, Double> e : rows) {
                line.set(w1w2 + " " + e.getKey() + "\t" + e.getValue());
                ctx.write(line, NullWritable.get());
            }
        }
    }
}
