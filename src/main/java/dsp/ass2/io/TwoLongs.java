package dsp.ass2.io;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import org.apache.hadoop.io.Writable;
import org.apache.hadoop.io.WritableUtils;

/** Counts of one trigram in the two halves of the corpus: (c0, c1). */
public class TwoLongs implements Writable {
    public long c0;
    public long c1;

    public TwoLongs() {}

    public TwoLongs(long c0, long c1) { this.c0 = c0; this.c1 = c1; }

    public void set(long c0, long c1) { this.c0 = c0; this.c1 = c1; }

    public void add(TwoLongs o) { c0 += o.c0; c1 += o.c1; }

    public long total() { return c0 + c1; }

    @Override public void write(DataOutput out) throws IOException {
        WritableUtils.writeVLong(out, c0);
        WritableUtils.writeVLong(out, c1);
    }

    @Override public void readFields(DataInput in) throws IOException {
        c0 = WritableUtils.readVLong(in);
        c1 = WritableUtils.readVLong(in);
    }

    @Override public String toString() { return c0 + "\t" + c1; }
}
