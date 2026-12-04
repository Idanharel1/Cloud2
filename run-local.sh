#!/bin/bash
# Runs the pipeline in Hadoop local mode. Usage: ./run-local.sh key=value ...
CP="target/ass2.jar:$(ls ${HADOOP_JARS:-$HOME/hjars}/*.jar | tr '\n' ':')"
exec java -Xmx2g -cp "$CP" dsp.ass2.Driver "$@"
