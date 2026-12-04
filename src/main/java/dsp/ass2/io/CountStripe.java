package dsp.ass2.io;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import org.apache.hadoop.io.Writable;
import org.apache.hadoop.io.WritableUtils;

/** Stripe for one w1w2: w3 -> (c0, c1). Hand-written serialization (no per-entry class names). */
public class CountStripe implements Writable {
    public final HashMap<String, long[]> map = new HashMap<>();

    public void clear() { map.clear(); }

    public boolean isEmpty() { return map.isEmpty(); }

    public void add(String w3, long c0, long c1) {
        long[] v = map.get(w3);
        if (v == null) map.put(w3, new long[] {c0, c1});
        else { v[0] += c0; v[1] += c1; }
    }

    public void addAll(CountStripe o) {
        for (Map.Entry<String, long[]> e : o.map.entrySet()) add(e.getKey(), e.getValue()[0], e.getValue()[1]);
    }

    @Override public void write(DataOutput out) throws IOException {
        WritableUtils.writeVInt(out, map.size());
        for (Map.Entry<String, long[]> e : map.entrySet()) {
            WritableUtils.writeString(out, e.getKey());
            WritableUtils.writeVLong(out, e.getValue()[0]);
            WritableUtils.writeVLong(out, e.getValue()[1]);
        }
    }

    @Override public void readFields(DataInput in) throws IOException {
        map.clear();
        int n = WritableUtils.readVInt(in);
        for (int i = 0; i < n; i++) {
            String w3 = WritableUtils.readString(in);
            map.put(w3, new long[] {WritableUtils.readVLong(in), WritableUtils.readVLong(in)});
        }
    }
}
