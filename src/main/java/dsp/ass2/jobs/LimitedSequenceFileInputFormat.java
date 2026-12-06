package dsp.ass2.jobs;

import java.io.IOException;
import java.util.List;
import org.apache.hadoop.mapreduce.InputSplit;
import org.apache.hadoop.mapreduce.JobContext;
import org.apache.hadoop.mapreduce.lib.input.SequenceFileInputFormat;

/**
 * SequenceFileInputFormat that keeps only the first K input splits (dsp.maxSplits, 0 = all).
 * Used for a cheap first run on EMR: it reads a small slice of the dataset instead of all of it.
 * The dataset is sorted alphabetically, so the slice covers only n-grams near the start of the order.
 */
public class LimitedSequenceFileInputFormat<K, V> extends SequenceFileInputFormat<K, V> {
    public static final String MAX_SPLITS = "dsp.maxSplits";

    @Override public List<InputSplit> getSplits(JobContext job) throws IOException {
        List<InputSplit> all = super.getSplits(job);
        int k = job.getConfiguration().getInt(MAX_SPLITS, 0);
        return (k > 0 && k < all.size()) ? all.subList(0, k) : all;
    }
}
