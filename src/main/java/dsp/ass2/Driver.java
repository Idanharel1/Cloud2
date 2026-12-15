package dsp.ass2;

import dsp.ass2.io.CountStripe;
import dsp.ass2.io.ProbStripe;
import dsp.ass2.io.RTagKey;
import dsp.ass2.io.Stats4;
import dsp.ass2.io.TrigramProbKey;
import dsp.ass2.io.TwoLongs;
import dsp.ass2.jobs.Job0Filter;
import dsp.ass2.jobs.Job1Count;
import dsp.ass2.jobs.Job2Tables;
import dsp.ass2.jobs.Job3Join;
import dsp.ass2.jobs.Job4Sort;
import dsp.ass2.jobs.LimitedSequenceFileInputFormat;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.apache.hadoop.conf.Configuration;
import org.apache.hadoop.fs.FileSystem;
import org.apache.hadoop.fs.Path;
import org.apache.hadoop.io.LongWritable;
import org.apache.hadoop.io.NullWritable;
import org.apache.hadoop.io.Text;
import org.apache.hadoop.mapreduce.Counters;
import org.apache.hadoop.mapreduce.Job;
import org.apache.hadoop.mapreduce.Mapper;
import org.apache.hadoop.mapreduce.Reducer;
import org.apache.hadoop.mapreduce.TaskCounter;
import org.apache.hadoop.mapreduce.lib.input.MultipleInputs;
import org.apache.hadoop.mapreduce.lib.input.SequenceFileInputFormat;
import org.apache.hadoop.mapreduce.lib.input.TextInputFormat;
import org.apache.hadoop.mapreduce.lib.input.FileInputFormat;
import org.apache.hadoop.mapreduce.lib.output.FileOutputFormat;
import org.apache.hadoop.mapreduce.lib.output.SequenceFileOutputFormat;
import org.apache.hadoop.mapreduce.lib.output.TextOutputFormat;
import org.apache.hadoop.mapreduce.lib.partition.InputSampler;
import org.apache.hadoop.mapreduce.lib.partition.TotalOrderPartitioner;

/**
 * Runs the pipeline. Arguments are key=value:
 *   input=PATH        raw 3-gram data (job 0 only)
 *   work=PATH         base directory for all intermediate and final outputs
 *   mode=pairs|stripes
 *   agg=true|false    local aggregation (in-mapper O(1) + combiner) in jobs 1-2
 *   jobs=0,1,2,3,4    which jobs to run
 *   reducers=N        reduce tasks per job (default 1)
 *   inputFormat=seq|text   seq for the EMR dataset (default), text for plain local files
 *   stopwords=PATH    optional stop-word list (default: bundled list)
 *   conf:KEY=VALUE    a Hadoop setting applied to every job (repeatable)
 *   maxSplits=K       job 0 reads only the first K input splits (cheap test run; default all)
 *   sampleFreq, sampleMax, sampleSplits   job 4 TotalOrderPartitioner sampling (defaults 0.01, 10000, 20)
 *
 * Layout: work/job0 (+ work/job0-N.txt) is shared; each run writes work/<mode>-<agg|noagg>/job1..job3,
 * work/<mode>-<agg|noagg>/output and stats.tsv (the shuffle counters for the report).
 */
public class Driver {

    private static final TaskCounter[] REPORTED = {
        TaskCounter.MAP_INPUT_RECORDS, TaskCounter.MAP_OUTPUT_RECORDS, TaskCounter.MAP_OUTPUT_BYTES,
        TaskCounter.MAP_OUTPUT_MATERIALIZED_BYTES, TaskCounter.COMBINE_INPUT_RECORDS,
        TaskCounter.COMBINE_OUTPUT_RECORDS, TaskCounter.REDUCE_INPUT_GROUPS,
        TaskCounter.REDUCE_INPUT_RECORDS, TaskCounter.REDUCE_SHUFFLE_BYTES, TaskCounter.REDUCE_OUTPUT_RECORDS
    };

    private final Configuration base;
    private final Map<String, String> a;
    private final StringBuilder stats = new StringBuilder("job\tcounter\tvalue\n");

    Driver(Configuration base, Map<String, String> a) { this.base = base; this.a = a; }

    public static void main(String[] args) throws Exception {
        Map<String, String> a = new HashMap<>();
        Configuration conf = new Configuration();
        for (String s : args) {
            if (s.equals(Driver.class.getName())) continue; // tolerate "hadoop jar x.jar dsp.ass2.Driver ..."
            if (s.startsWith("conf:")) { // Hadoop setting for every job, e.g. conf:mapreduce.map.memory.mb=1024
                int j = s.indexOf('=');
                conf.set(s.substring(5, j), s.substring(j + 1));
                continue;
            }
            int i = s.indexOf('=');
            if (i < 0) throw new IllegalArgumentException("expected key=value, got " + s);
            a.put(s.substring(0, i), s.substring(i + 1));
        }
        System.exit(new Driver(conf, a).run() ? 0 : 1);
    }

    boolean run() throws Exception {
        String mode = a.getOrDefault("mode", "pairs");
        boolean agg = Boolean.parseBoolean(a.getOrDefault("agg", "true"));
        Set<String> jobs = new HashSet<>(Arrays.asList(a.getOrDefault("jobs", "0,1,2,3,4").split(",")));
        String work = req("work");
        Path job0 = new Path(work, "job0");
        Path nFile = new Path(work, "job0-N.txt");
        Path run = new Path(work, mode + "-" + (agg ? "agg" : "noagg"));
        Path job1 = new Path(run, "job1"), job2 = new Path(run, "job2");
        // With the MLE fallback, jobs 3-4 read the same job1/job2 but write under <run>/mle/.
        Path late = "mle".equalsIgnoreCase(base.get(Conf.FALLBACK, "none")) ? new Path(run, "mle") : run;
        Path job3 = new Path(late, "job3");
        Path out = new Path(late, "output");

        base.set(Conf.MODE, mode);
        base.setBoolean(Conf.AGG, agg);
        if (a.containsKey("stopwords")) base.set(Conf.STOPWORDS, a.get("stopwords"));
        boolean stripes = Conf.isStripes(base);

        if (jobs.contains("0") && !runJob0(new Path(req("input")), job0, nFile)) return false;
        if (jobs.contains("1") && !runJob1(stripes, job0, job1)) return false;
        if (jobs.contains("2") && !runJob2(job1, job2)) return false;
        if (jobs.contains("3") && !runJob3(stripes, job1, job2, job3, readN(nFile))) return false;
        if (jobs.contains("4") && !runJob4(stripes, job3, out, new Path(late, "job4-partitions"))) return false;

        writeText(new Path(late, "stats.tsv"), stats.toString());
        System.out.println(stats);
        return true;
    }

    // ---------------- jobs ----------------

    private boolean runJob0(Path in, Path out, Path nFile) throws Exception {
        Job j = newJob("job0-filter", out);
        j.setMapperClass(Job0Filter.FilterMapper.class);
        j.setNumReduceTasks(0);
        j.setInputFormatClass("text".equals(a.get("inputFormat")) ? TextInputFormat.class : Job0Filter.SeqInput.class);
        if (a.containsKey("maxSplits")) j.getConfiguration().setInt(LimitedSequenceFileInputFormat.MAX_SPLITS, Integer.parseInt(a.get("maxSplits")));
        FileInputFormat.addInputPath(j, in);
        j.setOutputKeyClass(Text.class);
        j.setOutputValueClass(TwoLongs.class);
        j.setOutputFormatClass(SequenceFileOutputFormat.class);
        if (!finish(j, "job0")) return false;
        long n = j.getCounters().findCounter(Conf.Counter.N).getValue();
        writeText(nFile, Long.toString(n));
        return true;
    }

    private boolean runJob1(boolean stripes, Path in, Path out) throws Exception {
        Job j = newJob("job1-count-" + (stripes ? "stripes" : "pairs"), out);
        seqIn(j, in);
        boolean agg = Conf.aggOn(j.getConfiguration());
        if (stripes) {
            j.setMapperClass(Job1Count.StripesMapper.class);
            j.setMapOutputKeyClass(Text.class);
            j.setMapOutputValueClass(CountStripe.class);
            if (agg) j.setCombinerClass(Job1Count.StripesCombiner.class);
            j.setReducerClass(Job1Count.StripesReducer.class);
        } else {
            j.setMapperClass(Job1Count.PairsMapper.class);
            j.setMapOutputKeyClass(Text.class);
            j.setMapOutputValueClass(TwoLongs.class);
            if (agg) j.setCombinerClass(Job1Count.SumReducer.class);
            j.setReducerClass(Job1Count.SumReducer.class);
        }
        j.setOutputKeyClass(Text.class);
        j.setOutputValueClass(TwoLongs.class);
        j.setOutputFormatClass(SequenceFileOutputFormat.class);
        return finish(j, "job1");
    }

    private boolean runJob2(Path in, Path out) throws Exception {
        Job j = newJob("job2-tables", out);
        seqIn(j, in);
        j.setMapperClass(Job2Tables.TablesMapper.class);
        if (Conf.aggOn(j.getConfiguration())) j.setCombinerClass(Job2Tables.SumStatsReducer.class);
        j.setReducerClass(Job2Tables.SumStatsReducer.class);
        j.setOutputKeyClass(LongWritable.class);
        j.setOutputValueClass(Stats4.class);
        j.setOutputFormatClass(SequenceFileOutputFormat.class);
        return finish(j, "job2");
    }

    private boolean runJob3(boolean stripes, Path trigrams, Path tables, Path out, long n) throws Exception {
        Job j = newJob("job3-join", out);
        j.getConfiguration().setLong(Conf.N, n);
        MultipleInputs.addInputPath(j, tables, SequenceFileInputFormat.class, Job3Join.StatsMapper.class);
        MultipleInputs.addInputPath(j, trigrams, SequenceFileInputFormat.class, Job3Join.TrigramMapper.class);
        j.setMapOutputKeyClass(RTagKey.class);
        j.setMapOutputValueClass(Text.class);
        j.setPartitionerClass(Job3Join.RPartitioner.class);
        if (stripes) {
            j.setReducerClass(Job3Join.StripesJoinReducer.class);
            j.setOutputKeyClass(Text.class);
            j.setOutputValueClass(ProbStripe.class);
        } else {
            j.setReducerClass(Job3Join.PairsJoinReducer.class);
            j.setOutputKeyClass(TrigramProbKey.class);
            j.setOutputValueClass(NullWritable.class);
        }
        j.setOutputFormatClass(SequenceFileOutputFormat.class);
        return finish(j, "job3");
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private boolean runJob4(boolean stripes, Path in, Path out, Path partitions) throws Exception {
        Job j = newJob("job4-sort", out);
        seqIn(j, in);
        j.setMapperClass(Mapper.class); // identity: job 3 already wrote the sort key
        if (stripes) {
            j.setMapOutputKeyClass(Text.class);
            j.setMapOutputValueClass(ProbStripe.class);
            j.setReducerClass(Job4Sort.StripesSortReducer.class);
            j.setOutputKeyClass(Text.class);
        } else {
            j.setMapOutputKeyClass(TrigramProbKey.class);
            j.setMapOutputValueClass(NullWritable.class);
            j.setReducerClass(Reducer.class); // identity; TextOutputFormat prints "w1 w2 w3 \t P"
            j.setOutputKeyClass(TrigramProbKey.class);
        }
        j.setOutputValueClass(NullWritable.class);
        j.setOutputFormatClass(TextOutputFormat.class);
        if (j.getNumReduceTasks() > 1) {
            // Global order across part files: sample the keys and split them into ranges.
            TotalOrderPartitioner.setPartitionFile(j.getConfiguration(), partitions);
            // Sample of job 4's input records (not all keys): each record is one trigram line, so a
            // w1w2 with many lines appears more often and the ranges come out roughly equal in lines.
            double freq = Double.parseDouble(a.getOrDefault("sampleFreq", "0.01"));
            int maxSamples = Integer.parseInt(a.getOrDefault("sampleMax", "10000"));
            int maxSplits = Integer.parseInt(a.getOrDefault("sampleSplits", "20"));
            InputSampler.writePartitionFile(j, new InputSampler.RandomSampler(freq, maxSamples, maxSplits));
            j.setPartitionerClass(TotalOrderPartitioner.class);
        }
        return finish(j, "job4");
    }

    // ---------------- helpers ----------------

    private Job newJob(String name, Path out) throws Exception {
        Job j = Job.getInstance(new Configuration(base), name);
        j.setJarByClass(Driver.class);
        j.setNumReduceTasks(Integer.parseInt(a.getOrDefault("reducers", "1")));
        FileSystem fs = out.getFileSystem(j.getConfiguration());
        if (fs.exists(out)) fs.delete(out, true);
        FileOutputFormat.setOutputPath(j, out);
        return j;
    }

    private static void seqIn(Job j, Path in) throws Exception {
        j.setInputFormatClass(SequenceFileInputFormat.class);
        FileInputFormat.addInputPath(j, in);
    }

    private boolean finish(Job j, String label) throws Exception {
        long start = System.currentTimeMillis();
        boolean ok = j.waitForCompletion(true);
        stats.append(label).append("\tELAPSED_MS\t").append(System.currentTimeMillis() - start).append('\n');
        Counters c = j.getCounters();
        for (TaskCounter t : REPORTED) stats.append(label).append('\t').append(t).append('\t')
            .append(c.findCounter(t).getValue()).append('\n');
        for (Conf.Counter t : Conf.Counter.values()) {
            long v = c.findCounter(t).getValue();
            if (v != 0) stats.append(label).append('\t').append(t).append('\t').append(v).append('\n');
        }
        return ok;
    }

    private long readN(Path nFile) throws Exception {
        FileSystem fs = nFile.getFileSystem(base);
        try (BufferedReader r = new BufferedReader(new InputStreamReader(fs.open(nFile), StandardCharsets.UTF_8))) {
            return Long.parseLong(r.readLine().trim());
        }
    }

    private void writeText(Path p, String s) throws Exception {
        FileSystem fs = p.getFileSystem(base);
        try (OutputStream o = fs.create(p, true)) { o.write(s.getBytes(StandardCharsets.UTF_8)); }
    }

    private String req(String k) {
        String v = a.get(k);
        if (v == null) throw new IllegalArgumentException("missing argument " + k + "=...");
        return v;
    }
}
