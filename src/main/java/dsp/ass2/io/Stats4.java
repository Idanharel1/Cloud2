package dsp.ass2.io;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import org.apache.hadoop.io.Writable;
import org.apache.hadoop.io.WritableUtils;

/** One row of the deleted-estimation tables: N_r^0, T_r^01, N_r^1, T_r^10. */
public class Stats4 implements Writable {
    public long n0, t01, n1, t10;

    public Stats4() {}

    public Stats4(long n0, long t01, long n1, long t10) { set(n0, t01, n1, t10); }

    public void set(long n0, long t01, long n1, long t10) {
        this.n0 = n0; this.t01 = t01; this.n1 = n1; this.t10 = t10;
    }

    public void add(Stats4 o) { n0 += o.n0; t01 += o.t01; n1 += o.n1; t10 += o.t10; }

    @Override public void write(DataOutput out) throws IOException {
        WritableUtils.writeVLong(out, n0);
        WritableUtils.writeVLong(out, t01);
        WritableUtils.writeVLong(out, n1);
        WritableUtils.writeVLong(out, t10);
    }

    @Override public void readFields(DataInput in) throws IOException {
        n0 = WritableUtils.readVLong(in);
        t01 = WritableUtils.readVLong(in);
        n1 = WritableUtils.readVLong(in);
        t10 = WritableUtils.readVLong(in);
    }

    /** Text form used to carry the row through the join as a Text value. */
    @Override public String toString() { return n0 + "," + t01 + "," + n1 + "," + t10; }

    public static Stats4 parse(String s) {
        String[] p = s.split(",");
        return new Stats4(Long.parseLong(p[0]), Long.parseLong(p[1]),
                          Long.parseLong(p[2]), Long.parseLong(p[3]));
    }
}
