package dsp.ass2.io;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import org.apache.hadoop.io.WritableComparable;
import org.apache.hadoop.io.WritableUtils;

/**
 * Job 3 key: (r, tag). Tag 0 = the stats row for r, tag 1 = a trigram with total count r.
 * Sorting by (r, tag) makes the stats row reach the reducer before the trigrams (order inversion).
 */
public class RTagKey implements WritableComparable<RTagKey> {
    public static final int STATS = 0;
    public static final int TRIGRAM = 1;

    public long r;
    public int tag;

    public RTagKey() {}

    public RTagKey(long r, int tag) { this.r = r; this.tag = tag; }

    public void set(long r, int tag) { this.r = r; this.tag = tag; }

    @Override public void write(DataOutput out) throws IOException {
        WritableUtils.writeVLong(out, r);
        out.writeByte(tag);
    }

    @Override public void readFields(DataInput in) throws IOException {
        r = WritableUtils.readVLong(in);
        tag = in.readByte();
    }

    @Override public int compareTo(RTagKey o) {
        int c = Long.compare(r, o.r);
        return c != 0 ? c : Integer.compare(tag, o.tag);
    }

    @Override public int hashCode() { return Long.hashCode(r) * 31 + tag; }

    @Override public boolean equals(Object o) {
        return o instanceof RTagKey && ((RTagKey) o).r == r && ((RTagKey) o).tag == tag;
    }

    @Override public String toString() { return r + ":" + tag; }
}
