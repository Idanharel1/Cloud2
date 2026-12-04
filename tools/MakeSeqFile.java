import java.io.BufferedReader;
import java.io.FileReader;
import org.apache.hadoop.conf.Configuration;
import org.apache.hadoop.fs.Path;
import org.apache.hadoop.io.LongWritable;
import org.apache.hadoop.io.SequenceFile;
import org.apache.hadoop.io.Text;

/** Test helper: converts a text file of rows into a SequenceFile<LongWritable, Text>, like the EMR dataset. */
public class MakeSeqFile {
    public static void main(String[] args) throws Exception {
        Configuration conf = new Configuration();
        try (BufferedReader r = new BufferedReader(new FileReader(args[0]));
             SequenceFile.Writer w = SequenceFile.createWriter(conf,
                 SequenceFile.Writer.file(new Path(args[1])),
                 SequenceFile.Writer.keyClass(LongWritable.class),
                 SequenceFile.Writer.valueClass(Text.class))) {
            String line; long i = 0;
            while ((line = r.readLine()) != null) w.append(new LongWritable(i++), new Text(line));
        }
    }
}
