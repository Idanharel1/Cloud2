package dsp.ass2.jobs;

import dsp.ass2.Conf;
import dsp.ass2.io.TwoLongs;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.apache.hadoop.conf.Configuration;
import org.apache.hadoop.fs.Path;
import org.apache.hadoop.io.LongWritable;
import org.apache.hadoop.io.Text;
import org.apache.hadoop.mapreduce.Mapper;

/**
 * Job 0 (map-only): read raw Google 3-gram rows, lowercase, drop trigrams with a non [a-z0-9] token
 * or a stop word, choose the part by year parity, and write trigram -> (c0, c1) per row.
 * Sends nothing to reducers, so it does not affect the reported shuffle statistics.
 */
public class Job0Filter {

    /** Raw input format: SequenceFile<LongWritable, Text>, optionally limited to the first K splits. */
    public static class SeqInput extends LimitedSequenceFileInputFormat<LongWritable, Text> {}

    static final Pattern TOKEN = Pattern.compile("^[a-z0-9]+$");

    public static class FilterMapper extends Mapper<LongWritable, Text, Text, TwoLongs> {
        private final Set<String> stop = new HashSet<>();
        private final Text outKey = new Text();
        private final TwoLongs outVal = new TwoLongs();

        @Override protected void setup(Context ctx) throws IOException {
            Configuration conf = ctx.getConfiguration();
            String p = conf.get(Conf.STOPWORDS);
            InputStream in = (p == null || p.isEmpty())
                ? Job0Filter.class.getResourceAsStream("/stopwords.txt")
                : new Path(p).getFileSystem(conf).open(new Path(p));
            try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) {
                    line = line.trim().toLowerCase(Locale.ROOT);
                    if (!line.isEmpty()) stop.add(line);
                }
            }
        }

        private int printed = 0;

        /** Counts a malformed row and prints the first few per mapper (escaped) to the task's stderr log. */
        private void malformed(Conf.Counter c, Text value, Context ctx) {
            ctx.getCounter(c).increment(1);
            if (printed++ < 5) {
                StringBuilder b = new StringBuilder();
                for (char ch : value.toString().toCharArray()) {
                    if (ch == '\t') b.append("\\t");
                    else if (ch < 0x20 || ch > 0x7e) b.append(String.format("\\u%04x", (int) ch));
                    else b.append(ch);
                }
                System.err.println("MALFORMED " + c + ": " + b);
            }
        }

        @Override protected void map(LongWritable key, Text value, Context ctx)
                throws IOException, InterruptedException {
            // Expected row: "w1 w2 w3 \t year \t match_count \t page_count \t volume_count"
            String[] f = value.toString().split("\t");
            if (f.length < 3) { malformed(Conf.Counter.ROWS_MALFORMED_FIELDS, value, ctx); return; }
            String[] w = f[0].toLowerCase(Locale.ROOT).trim().split(" +");
            long year, count;
            try {
                year = Long.parseLong(f[1].trim());
                count = Long.parseLong(f[2].trim());
            } catch (NumberFormatException e) {
                malformed(Conf.Counter.ROWS_MALFORMED_NUMBER, value, ctx);
                return;
            }
            if (w.length != 3) { malformed(Conf.Counter.ROWS_MALFORMED_WORDS, value, ctx); return; }
            for (String t : w) {
                if (!TOKEN.matcher(t).matches()) { ctx.getCounter(Conf.Counter.ROWS_DROPPED_TOKEN).increment(1); return; }
            }
            for (String t : w) {
                if (stop.contains(t)) { ctx.getCounter(Conf.Counter.ROWS_DROPPED_STOPWORD).increment(1); return; }
            }
            outKey.set(w[0] + " " + w[1] + " " + w[2]);
            if (year % 2 == 0) outVal.set(count, 0); else outVal.set(0, count);
            ctx.write(outKey, outVal);
            ctx.getCounter(Conf.Counter.ROWS_KEPT).increment(1);
            ctx.getCounter(Conf.Counter.N).increment(count);
        }
    }
}
