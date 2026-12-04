#!/bin/bash
# End-to-end local test: synthetic corpus -> all 4 configurations -> compare with the Python reference.
# Needs: target/ass2.jar, Hadoop client jars in $HADOOP_JARS, python3.
set -e
cd "$(dirname "$0")"
export HADOOP_JARS=${HADOOP_JARS:-$HOME/hjars}
CP=$(ls $HADOOP_JARS/*.jar | tr '\n' ':')
mkdir -p target/tools test/input
if command -v javac >/dev/null; then javac -proc:none --release 8 -Xlint:-options -cp "$CP" -d target/tools tools/MakeSeqFile.java; else echo "javac not found: using prebuilt target/tools"; fi
python3 tools/make_corpus.py 4000 > test/rows.txt
rm -rf test/input/* test/work && split -n l/3 -d test/rows.txt test/part-
for f in test/part-0*; do java -cp "target/tools:$CP" MakeSeqFile $f test/input/$(basename $f).seq; rm $f; done
python3 tools/reference.py test/rows.txt src/main/resources/stopwords.txt > test/expected.txt
./run-local.sh input=test/input work=test/work mode=pairs agg=true jobs=0,1,2,3,4 reducers=3 > test/log-pairs-true.txt 2>&1
for cfg in "pairs true" "stripes true" "pairs false" "stripes false"; do
  set -- $cfg
  [ "$1 $2" = "pairs true" ] || ./run-local.sh input=test/input work=test/work mode=$1 agg=$2 jobs=1,2,3,4 reducers=3 > test/log-$1-$2.txt 2>&1
  d=test/work/$1-$([ $2 = true ] && echo agg || echo noagg)
  cat $d/output/part-r-* > test/got-$1-$2.txt
  echo -n "$1 agg=$2: "; python3 tools/compare.py test/expected.txt test/got-$1-$2.txt
done
