#!/bin/bash
# Entry point of the dsp-ass2 image. Commands: test | launch | help
set -e
cd /app

case "${1:-help}" in
  test)
    HADOOP_JARS=/app/lib ./run-tests.sh
    ;;

  launch)
    : "${BUCKET:?set BUCKET (your S3 bucket) in .env}"
    : "${AWS_ACCESS_KEY_ID:?set the AWS credentials in .env (from Learner Lab > AWS Details)}"
    args=("bucket=$BUCKET" "jar=/app/target/ass2-1.0.jar")
    # Optional settings: each one is passed only if it is set in .env.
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
    echo "Launcher arguments: ${args[*]}"
    exec java -cp "launcher/target/classes:launcher/target/deps/*" dsp.ass2.launcher.EmrLauncher "${args[@]}"
    ;;

  *)
    echo "usage: docker run --rm dsp-ass2 test"
    echo "       docker run --rm --env-file .env dsp-ass2 launch"
    ;;
esac
