#!/bin/bash
# Deletes everything in the bucket that the submission does not need. Dry run by default:
#   ./tools/s3-cleanup.sh            # shows what would be deleted
#   ./tools/s3-cleanup.sh --delete   # deletes it (cannot be undone)
# Kept: the submitted output (work/pairs-agg/mle/output), the variant without the fallback
# (work/pairs-agg/output), every stats.tsv and work/job0-N.txt.
set -e
cd "$(dirname "$0")/.."
if [ -f .env ]; then
  while IFS= read -r line || [ -n "$line" ]; do
    line="${line%$'\r'}"; case "$line" in ''|'#'*) continue ;; esac
    key="$(printf '%s' "${line%%=*}" | tr -d ' \t')"
    val="$(printf '%s' "${line#*=}" | sed -e 's/^[[:space:]]*//' -e 's/[[:space:]]*$//')"
    export "$key=$val"
  done < .env
fi
: "${BUCKET:?set BUCKET in .env}"
export AWS_DEFAULT_REGION="${REGION:-us-east-1}"
DRY="--dryrun"; [ "$1" = "--delete" ] && DRY=""
B="s3://$BUCKET"
rm_prefix() { aws s3 rm "$B/$1" --recursive $DRY --only-show-errors && echo "${DRY:+(dry run) }removed $B/$1"; }

rm_prefix work/job0/                      # 8.8 GB of filtered rows
for run in pairs-agg stripes-agg pairs-noagg stripes-noagg; do
  for d in job1 job2 job3 mle/job3; do rm_prefix "work/$run/$d/"; done
  aws s3 rm "$B/work/$run/job4-partitions" $DRY --only-show-errors || true
  aws s3 rm "$B/work/$run/mle/job4-partitions" $DRY --only-show-errors || true
done
rm_prefix work/stripes-agg/output/        # identical to the pairs output (checked line by line)
rm_prefix work/stripes-agg/mle/output/
rm_prefix logs/
rm_prefix jars/
echo "Remaining in the bucket:"
aws s3 ls "$B" --recursive --summarize | tail -3
