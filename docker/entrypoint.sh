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

  *)
    echo "commands: build | test | launch"
    ;;
esac
