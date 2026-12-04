package dsp.ass2.jobs;

import dsp.ass2.io.Stats4;
import dsp.ass2.io.TwoLongs;
import java.io.IOException;
import org.apache.hadoop.io.LongWritable;
import org.apache.hadoop.io.Text;
import org.apache.hadoop.mapreduce.Mapper;
import org.apache.hadoop.mapreduce.Reducer;

/**
 * Job 2: build the tables. A trigram with counts (c0, c1) adds (N0=1, T01=c1) to row c0 and
 * (N1=1, T10=c0) to row c1. Output: r -> (N_r^0, T_r^01, N_r^1, T_r^10). Same for pairs and stripes.
 */
public class Job2Tables {

    public static class TablesMapper extends Mapper<Text, TwoLongs, LongWritable, Stats4> {
        private final LongWritable r = new LongWritable();
        private final Stats4 s = new Stats4();

        @Override protected void map(Text trigram, TwoLongs c, Context ctx) throws IOException, InterruptedException {
            if (c.c0 > 0) { r.set(c.c0); s.set(1, c.c1, 0, 0); ctx.write(r, s); }
            if (c.c1 > 0) { r.set(c.c1); s.set(0, 0, 1, c.c0); ctx.write(r, s); }
        }
    }

    /** Used as combiner and as reducer. */
    public static class SumStatsReducer extends Reducer<LongWritable, Stats4, LongWritable, Stats4> {
        private final Stats4 out = new Stats4();

        @Override protected void reduce(LongWritable r, Iterable<Stats4> vals, Context ctx)
                throws IOException, InterruptedException {
            out.set(0, 0, 0, 0);
            for (Stats4 v : vals) out.add(v);
            ctx.write(r, out);
        }
    }
}
