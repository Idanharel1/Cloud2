#!/bin/bash
# Project commands, used by the Docker image and inside the VS Code dev container.
#   build  - build the job jar, the Hadoop jars for local runs (lib/) and the launcher
#   test   - local end-to-end test (no AWS)
#   launch - start an EMR cluster; settings and AWS credentials come from the environment or .env
set -e
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
# Load .env if present (dev container); with `docker run --env-file .env` the variables are already set.
# Read line by line (not with `source`) so values like RUNS=a;b;c are taken literally, as with --env-file.
if [ -f .env ]; then
  while IFS= read -r line || [ -n "$line" ]; do
    line="${line%$'\r'}"
    case "$line" in ''|'#'*) continue ;; esac
    key="${line%%=*}"; val="${line#*=}"
    # Trim spaces/tabs around key and value (a pasted trailing space breaks the AWS signature).
    key="$(printf '%s' "$key" | tr -d ' \t')"
    val="$(printf '%s' "$val" | sed -e 's/^[[:space:]]*//' -e 's/[[:space:]]*$//')"
    val="${val%\"}"; val="${val#\"}"
    export "$key=$val"
  done < .env
fi

case "${1:-help}" in
  build)
    mvn -q -B package
    cp target/ass2-1.0.jar target/ass2.jar
    rm -rf lib
    mvn -q -B dependency:copy-dependencies -DincludeScope=provided -DoutputDirectory=lib
    (cd launcher && mvn -q -B compile dependency:copy-dependencies -DoutputDirectory=target/deps)
    echo "BUILD-OK"
    ;;

  test)
    HADOOP_JARS="$ROOT/lib" ./run-tests.sh
    ;;

  launch)
    : "${BUCKET:?set BUCKET (your S3 bucket) in .env}"
    : "${AWS_ACCESS_KEY_ID:?set the AWS credentials in .env (from Learner Lab > AWS Details)}"
    args=("bucket=$BUCKET" "jar=$ROOT/target/ass2-1.0.jar")
    # Optional settings: each one is passed only if it is set.
    [ -n "$RUNS" ]          && args+=("runs=$RUNS")
    [ -n "$MAX_SPLITS" ]    && args+=("maxSplits=$MAX_SPLITS")
    [ -n "$INSTANCES" ]     && args+=("instances=$INSTANCES")
    [ -n "$REDUCERS" ]      && args+=("reducers=$REDUCERS")
    [ -n "$INPUT" ]         && args+=("input=$INPUT")
    [ -n "$INSTANCE_TYPE" ] && args+=("type=$INSTANCE_TYPE")
    [ -n "$RELEASE" ]       && args+=("release=$RELEASE")
    [ -n "$REGION" ]        && args+=("region=$REGION")
    [ -n "$SERVICE_ROLE" ]  && args+=("serviceRole=$SERVICE_ROLE")
    [ -n "$JOB_FLOW_ROLE" ] && args+=("jobFlowRole=$JOB_FLOW_ROLE")
    [ -n "$GB_PER_CORE" ]   && args+=("gbPerCore=$GB_PER_CORE")
    [ -n "$MIN_CORES" ]     && args+=("minCores=$MIN_CORES")
    [ -n "$MAX_CORES" ]     && args+=("maxCores=$MAX_CORES")
    [ -n "$JOB_CONF" ]      && args+=("jobConf=$JOB_CONF")
    echo "Launcher arguments: ${args[*]}"
    exec java -cp "launcher/target/classes:launcher/target/deps/*" dsp.ass2.launcher.EmrLauncher "${args[@]}"
    ;;

  download)
    # Copies the 4 stats.tsv files and both outputs from S3 into results/ (needs the .env credentials).
    : "${BUCKET:?set BUCKET in .env}"
    if ! command -v aws >/dev/null; then
      echo "Installing AWS CLI..."
      apt-get update -qq && apt-get install -y -qq unzip curl >/dev/null
      curl -sS -o /tmp/awscliv2.zip https://awscli.amazonaws.com/awscli-exe-linux-x86_64.zip
      (cd /tmp && unzip -q -o awscliv2.zip && ./aws/install --update >/dev/null)
    fi
    export AWS_DEFAULT_REGION="${REGION:-us-east-1}"
    for run in pairs-agg stripes-agg pairs-noagg stripes-noagg; do
      mkdir -p "results/$run"
      aws s3 cp "s3://$BUCKET/work/$run/stats.tsv" "results/$run/stats.tsv" --only-show-errors || echo "no stats for $run"
    done
    for run in pairs-agg stripes-agg; do
      aws s3 sync "s3://$BUCKET/work/$run/output" "results/$run/output" --only-show-errors || echo "no output for $run"
      # Optional MLE-fallback variant (jobs 3-4 with dsp.fallback=mle), kept separately.
      if aws s3 ls "s3://$BUCKET/work/$run/mle/output/" >/dev/null 2>&1; then
        mkdir -p "results/$run/mle"
        aws s3 cp "s3://$BUCKET/work/$run/mle/stats.tsv" "results/$run/mle/stats.tsv" --only-show-errors || true
        aws s3 sync "s3://$BUCKET/work/$run/mle/output" "results/$run/mle/output" --only-show-errors
      fi
    done
    echo "DOWNLOAD-OK: see results/"
    ;;

  report)
    # Statistics report (markdown, the submitted file) from the downloaded stats.tsv files, and pairs vs stripes check.
    python3 tools/stats_report.py results > reports/statistics.md && echo "wrote reports/statistics.md"
    python3 tools/compare_outputs.py results/pairs-agg/output results/stripes-agg/output
    if [ -d results/pairs-agg/mle/output ] && [ -d results/stripes-agg/mle/output ]; then
      echo "MLE-fallback variant:"
      python3 tools/compare_outputs.py results/pairs-agg/mle/output results/stripes-agg/mle/output
    fi
    ;;

  *)
    echo "commands: build | test | launch | download | report"
    ;;
esac
