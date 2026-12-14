package dsp.ass2.launcher;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.emr.EmrClient;
import software.amazon.awssdk.services.emr.model.ActionOnFailure;
import software.amazon.awssdk.services.emr.model.Application;
import software.amazon.awssdk.services.emr.model.HadoopJarStepConfig;
import software.amazon.awssdk.services.emr.model.JobFlowInstancesConfig;
import software.amazon.awssdk.services.emr.model.RunJobFlowRequest;
import software.amazon.awssdk.services.emr.model.RunJobFlowResponse;
import software.amazon.awssdk.services.emr.model.StepConfig;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

/**
 * Runs on your computer: uploads the job jar (and an optional stop-word list) to S3, then creates an
 * EMR cluster whose steps are the pipeline runs. The cluster terminates by itself after the last step
 * (or after a failed step), so it does not keep costing money.
 *
 * Credentials come from the default AWS chain, e.g. ~/.aws/credentials pasted from Learner Lab's
 * "AWS Details" (they include a session token and expire when the lab session ends).
 *
 * Arguments (key=value):
 *   bucket=NAME            your S3 bucket (required)
 *   jar=PATH               local path of the job jar (default ../target/ass2-1.0.jar)
 *   stopwords=PATH         local stop-word file to upload (optional; else the bundled list is used)
 *   runs=SPEC              ';'-separated mode:agg:jobs (default: the four statistics runs)
 *   input=S3PATH           raw 3-gram input (default: eng-us-all 3gram)
 *   reducers=N             reduce tasks per job (default 8)
 *   jobConf=K=V,K=V        Hadoop settings passed to every job (e.g. mapreduce.map.memory.mb=1024)
 *   maxSplits=K            job 0 reads only the first K input splits (cheap test run)
 *   instances=N|auto       total nodes incl. master (default auto: 1 master + core nodes sized
 *                          by the input size, ceil(GB / gbPerCore), clamped to [minCores, maxCores])
 *   gbPerCore=G            input GB per core node for auto sizing (default 10)
 *   minCores=, maxCores=   bounds for auto sizing (default 2 and 8; Learner Lab allows 9 instances)
 *   type=TYPE              instance type (default m4.large)
 *   release=LABEL          EMR release (default emr-6.15.0)
 *   region=REGION          default us-east-1
 *   serviceRole=, jobFlowRole=   default EMR_DefaultRole / EMR_EC2_DefaultRole
 */
public class EmrLauncher {

    static final String DEFAULT_RUNS = "pairs:true:0,1,2,3,4;stripes:true:1,2,3,4;pairs:false:1,2;stripes:false:1,2";
    static final String DEFAULT_INPUT = "s3://datasets.elasticmapreduce/ngrams/books/20090715/eng-us-all/3gram/data";

    public static void main(String[] argv) {
        Map<String, String> a = new HashMap<>();
        for (String s : argv) {
            int i = s.indexOf('=');
            if (i < 0) throw new IllegalArgumentException("expected key=value, got " + s);
            a.put(s.substring(0, i), s.substring(i + 1));
        }
        String bucket = a.get("bucket");
        if (bucket == null) throw new IllegalArgumentException("missing bucket=...");
        Region region = Region.of(a.getOrDefault("region", "us-east-1"));
        String base = "s3://" + bucket;
        String work = base + "/work";

        try (S3Client s3 = S3Client.builder().region(region).build();
             EmrClient emr = EmrClient.builder().region(region).build()) {

            Path jar = Paths.get(a.getOrDefault("jar", "../target/ass2-1.0.jar"));
            upload(s3, bucket, "jars/ass2.jar", jar);
            String stopArg = null;
            if (a.containsKey("stopwords")) {
                upload(s3, bucket, "jars/stopwords.txt", Paths.get(a.get("stopwords")));
                stopArg = "stopwords=" + base + "/jars/stopwords.txt";
            }

            List<StepConfig> steps = new ArrayList<>();
            for (String run : a.getOrDefault("runs", DEFAULT_RUNS).split(";")) {
                String[] p = run.split(":");
                List<String> args = new ArrayList<>();
                args.add("input=" + a.getOrDefault("input", DEFAULT_INPUT));
                args.add("work=" + work);
                args.add("mode=" + p[0]);
                args.add("agg=" + p[1]);
                args.add("jobs=" + p[2]);
                args.add("reducers=" + a.getOrDefault("reducers", "8"));
                if (stopArg != null) args.add(stopArg);
                if (a.containsKey("maxSplits")) args.add("maxSplits=" + a.get("maxSplits"));
                if (a.containsKey("jobConf"))
                    for (String kv : a.get("jobConf").split(",")) if (!kv.trim().isEmpty()) args.add("conf:" + kv.trim());
                steps.add(StepConfig.builder()
                    .name(p[0] + "-agg_" + p[1] + "-jobs_" + p[2].replace(',', '_'))
                    .actionOnFailure(ActionOnFailure.TERMINATE_CLUSTER)
                    .hadoopJarStep(HadoopJarStepConfig.builder()
                        .jar(base + "/jars/ass2.jar") // main class comes from the jar's manifest
                        .args(args)
                        .build())
                    .build());
            }

            String type = a.getOrDefault("type", "m4.large");
            RunJobFlowRequest req = RunJobFlowRequest.builder()
                .name("dsp-ass2")
                .releaseLabel(a.getOrDefault("release", "emr-6.15.0"))
                .applications(Application.builder().name("Hadoop").build())
                .instances(JobFlowInstancesConfig.builder()
                    .instanceCount(instanceCount(s3, a))
                    .masterInstanceType(type)
                    .slaveInstanceType(type)
                    .keepJobFlowAliveWhenNoSteps(false)
                    .build())
                .steps(steps)
                .logUri(base + "/logs/")
                .serviceRole(a.getOrDefault("serviceRole", "EMR_DefaultRole"))
                .jobFlowRole(a.getOrDefault("jobFlowRole", "EMR_EC2_DefaultRole"))
                .visibleToAllUsers(true)
                .build();

            RunJobFlowResponse res = emr.runJobFlow(req);
            System.out.println("Cluster started: " + res.jobFlowId());
            System.out.println("Steps: " + steps.size() + ". Outputs and stats.tsv files under " + work);
        }
    }

    /** Explicit count, or 1 master + core nodes sized by the input object's size (with a cap). Always prints the size. */
    static int instanceCount(S3Client s3, Map<String, String> a) {
        int minCores = Integer.parseInt(a.getOrDefault("minCores", "2"));
        int maxCores = Integer.parseInt(a.getOrDefault("maxCores", "8"));
        double gbPerCore = Double.parseDouble(a.getOrDefault("gbPerCore", "10"));
        String in = a.getOrDefault("input", DEFAULT_INPUT).replaceFirst("^s3a?n?://", "");
        int slash = in.indexOf('/');
        double gb = -1;
        try {
            long bytes = s3.headObject(HeadObjectRequest.builder()
                .bucket(in.substring(0, slash)).key(in.substring(slash + 1)).build()).contentLength();
            gb = bytes / 1e9;
            System.out.printf("Input size: %.2f GB (%d bytes)%n", gb, bytes);
        } catch (RuntimeException e) {
            System.out.println("Could not read the input size: " + e.getMessage());
        }
        String v = a.getOrDefault("instances", "auto");
        if (!"auto".equals(v)) return Integer.parseInt(v);
        int cores = gb < 0 ? minCores : (int) Math.max(minCores, Math.min(maxCores, Math.ceil(gb / gbPerCore)));
        System.out.println("Auto sizing: " + cores + " core nodes + 1 master");
        return cores + 1;
    }

    private static void upload(S3Client s3, String bucket, String key, Path file) {
        s3.putObject(PutObjectRequest.builder().bucket(bucket).key(key).build(), RequestBody.fromFile(file));
        System.out.println("Uploaded " + file + " -> s3://" + bucket + "/" + key);
    }
}
