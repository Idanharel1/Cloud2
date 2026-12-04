#!/bin/bash
# Builds target/ass2.jar with plain javac (no Maven needed). Hadoop client jars in $HADOOP_JARS.
set -e
cd "$(dirname "$0")"
CP=$(ls ${HADOOP_JARS:-$HOME/hjars}/*.jar | tr '\n' ':')
rm -rf target/classes && mkdir -p target/classes
javac -proc:none --release 8 -Xlint:-options -cp "$CP" -d target/classes $(find src/main/java -name '*.java')
cp src/main/resources/* target/classes/
(cd target/classes && jar cfe ../ass2.jar dsp.ass2.Driver .)
echo "built target/ass2.jar"
