package dsp.ass2.io;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import org.apache.hadoop.io.Text;
import org.apache.hadoop.io.WritableComparable;

/**
 * Pairs-mode output key: (w1w2, P, w3). Sorts by w1w2 ascending, then P descending,
 * then w3 ascending (a deterministic tie-break). toString() is the final output line.
 */
public class TrigramProbKey implements WritableComparable<TrigramProbKey> {
    public final Text w1w2 = new Text();
    public final Text w3 = new Text();
    public double p;

    public TrigramProbKey() {}

    public void set(String w1w2, String w3, double p) {
        this.w1w2.set(w1w2);
        this.w3.set(w3);
        this.p = p;
    }

    @Override public void write(DataOutput out) throws IOException {
        w1w2.write(out);
        out.writeDouble(p);
        w3.write(out);
    }

    @Override public void readFields(DataInput in) throws IOException {
        w1w2.readFields(in);
        p = in.readDouble();
        w3.readFields(in);
    }

    @Override public int compareTo(TrigramProbKey o) {
        int c = w1w2.compareTo(o.w1w2);
        if (c != 0) return c;
        c = Double.compare(o.p, p); // descending
        if (c != 0) return c;
        return w3.compareTo(o.w3);
    }

    @Override public int hashCode() { return w1w2.hashCode(); }

    @Override public boolean equals(Object o) {
        return o instanceof TrigramProbKey && compareTo((TrigramProbKey) o) == 0;
    }

    @Override public String toString() { return w1w2 + " " + w3 + "\t" + p; }
}
