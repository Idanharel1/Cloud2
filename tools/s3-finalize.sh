#!/bin/bash
# Puts the submitted results in one clear place in S3 and removes everything else from the bucket.
#   ./tools/s3-finalize.sh           # dry run: shows what would be uploaded and deleted
#   ./tools/s3-finalize.sh --apply   # makes final/ match results/final, checks it, then deletes everything outside final/
# Needs the downloaded results (./docker/entrypoint.sh download) and the AWS credentials in .env.
#
# Result in the bucket:
#   final/output/part-r-00000..15   the output, one file per reducer: "w1 w2 w3 <TAB> P", sorted by w1w2, then
#                                   P descending; the TotalOrderPartitioner gives each file a range, so in file
#                                   order they form one sorted list
#   final/knowledge-base.tsv        the same 16 files joined in order, one file for easy lookup
#   final/index.html                a page with links to all the files above (open it in a browser)
#   final/statistics.md             the statistics report
#   final/statistics/<run>.tsv      Hadoop counters of each run (pairs/stripes, with/without local aggregation)
set -e
cd "$(dirname "$0")/.."
. docker/env.sh; load_env .env
: "${BUCKET:?set BUCKET in .env}"
export AWS_DEFAULT_REGION="${REGION:-us-east-1}"
APPLY=""; [ "$1" = "--apply" ] && APPLY=1
B="s3://$BUCKET"; F="results/final"

# 1. Build the final files locally.
[ -d results/pairs-agg/mle/output ] || { echo "run ./docker/entrypoint.sh download first"; exit 1; }
rm -rf "$F"; mkdir -p "$F/statistics" "$F/output"
cp results/pairs-agg/mle/output/part-r-* "$F/output/"
cp reports/statistics.md "$F/statistics.md"
for run in pairs-agg stripes-agg; do   # jobs 0-2 from the first run, jobs 3-4 from the submitted (MLE) run
  { grep -E '^(job|job0|job1|job2)\b' "results/$run/stats.tsv"; grep -E '^(job3|job4)\b' "results/$run/mle/stats.tsv"; } > "$F/statistics/$run.tsv"
done
for run in pairs-noagg stripes-noagg; do cp -f "results/$run/stats.tsv" "$F/statistics/$run.tsv"; done
cat "$F"/output/part-r-* > "$F/knowledge-base.tsv"
# index page with relative links, so it works when opened from the bucket
{
  echo '<!DOCTYPE html><html><head><meta charset="utf-8"><title>DSP Assignment 2 - results</title>'
  echo '<style>body{font-family:sans-serif;max-width:760px;margin:40px auto;padding:0 16px}td{padding:2px 16px 2px 0}</style></head><body>'
  echo '<h1>DSP Assignment 2 - results</h1>'
  echo '<p>Deleted-estimation probability of every trigram, one line per trigram: <code>w1 w2 w3 TAB P</code>,'
  echo 'sorted by w1 w2 ascending, then P descending.</p><table>'
  (cd "$F" && find . -type f ! -name index.html -printf '%P %s\n' | sort) | while read -r f size; do
    echo "<tr><td><a href=\"$f\">$f</a></td><td>$(numfmt --to=iec "$size")B</td></tr>"
  done
  echo '</table><p><code>output/</code> holds the 16 reducer files of Job 4 (each one key range of the TotalOrderPartitioner);'
  echo '<code>knowledge-base.tsv</code> is the same files joined in order.</p></body></html>'
} > "$F/index.html"
echo "Local final files:"; ls -l "$F" "$F/statistics" "$F/output"
echo "Link to give: https://$BUCKET.s3.amazonaws.com/final/index.html"

if [ -z "$APPLY" ]; then
  echo; echo "(dry run) changes inside $B/final/:"
  aws s3 sync "$F" "$B/final/" --delete --size-only --dryrun | sed 's/^/  /'
  echo; echo "(dry run) then delete everything outside final/:"
  aws s3 ls "$B" --recursive | awk '{print $4}' | grep -v '^final/' > /tmp/s3-delete.txt || true
  echo "  objects  folder"
  awk -F/ '{n=(NF>2)?$1"/"$2"/":$1"/"; c[n]++} END {for (k in c) printf "  %7d  %s\n", c[k], k}' /tmp/s3-delete.txt | sort -k2
  echo "  $(wc -l < /tmp/s3-delete.txt) objects in total (full list: /tmp/s3-delete.txt)"
  exit 0
fi

# 2. Make final/ in S3 match results/final (also removes old files there), then check every file arrived.
aws s3 sync "$F" "$B/final/" --delete --size-only --only-show-errors
local_list=$(cd "$F" && find . -type f -printf '%P %s\n' | sort)
remote_list=$(aws s3 ls "$B/final/" --recursive | awk -v p=final/ '{sub(p, "", $4); print $4, $3}' | sort)
[ "$local_list" = "$remote_list" ] || { echo "final/ in S3 does not match results/final: nothing deleted"; diff <(echo "$local_list") <(echo "$remote_list"); exit 1; }
echo "final/ uploaded and verified ($(echo "$remote_list" | wc -l) files)"

# 3. Delete everything outside final/.
aws s3 rm "$B" --recursive --exclude "final/*" --only-show-errors
echo "Bucket now:"; aws s3 ls "$B" --recursive --human-readable --summarize
