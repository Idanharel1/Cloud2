package dsp.ass2.io;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import org.apache.hadoop.io.Writable;
import org.apache.hadoop.io.WritableUtils;

/** Stripe for one w1w2: w3 -> P. */
public class ProbStripe implements Writable {
    public final HashMap<String, Double> map = new HashMap<>();

    public void clear() { map.clear(); }

    public void put(String w3, double p) { map.put(w3, p); }

    public void addAll(ProbStripe o) { map.putAll(o.map); }

    @Override public void write(DataOutput out) throws IOException {
        WritableUtils.writeVInt(out, map.size());
        for (Map.Entry<String, Double> e : map.entrySet()) {
            WritableUtils.writeString(out, e.getKey());
            out.writeDouble(e.getValue());
        }
    }

    @Override public void readFields(DataInput in) throws IOException {
        map.clear();
        int n = WritableUtils.readVInt(in);
        for (int i = 0; i < n; i++) map.put(WritableUtils.readString(in), in.readDouble());
    }
}
