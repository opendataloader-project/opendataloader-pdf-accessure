#!/bin/zsh
# Golden runs: the output of accessure against core and against the formatted-html reference.
#
#   verification/golden.sh <accessure.jar> <core.jar> <reference.jar> <corpus> <out>
#
#   accessure.jar  the shaded jar of this project
#   core.jar       the CLI jar of the opendataloader-pdf release that pom.xml depends on
#   reference.jar  the CLI jar of the formatted-html reference (see README.md)
#   corpus         a folder of corpus folders, such as samples/, bench/, fixtures/; each holds PDFs
#   out            a folder for the outputs, the logs and the comparisons
#
# A  formatted HTML of accessure against the reference                    (F0-F3)
# B  the other outputs of accessure against core, with the same options   (M0-M4)
# C  accessure with --formatted-html and every other format: the files that are not HTML
#    against core
set -eu
ACC=${1:A} CORE=${2:A} REF=${3:A} CORPUS=${4:A} OUT=${5:A}
HERE=${0:A:h}
for j in $ACC $CORE $REF; do [[ -f $j ]] || { echo "missing $j" >&2; exit 1; }; done
rm -rf $OUT; mkdir -p $OUT/tmp
export JAVA_TOOL_OPTIONS="-Djava.io.tmpdir=$OUT/tmp -Djava.awt.headless=true"
: > $OUT/runs.txt

run() {   # run <side> <jar> <id> <corpus> <options...>
  local side=$1 jar=$2 id=$3 corpus=$4; shift 4
  [[ -d $CORPUS/$corpus ]] || return 0
  local dir=$OUT/$side/$id/$corpus
  mkdir -p $dir
  local t0=$(date +%s) rc=0
  java -jar $jar -o $dir "$@" $CORPUS/$corpus > $OUT/$side.$id.$corpus.log 2>&1 || rc=$?
  echo "$side $id $corpus rc=$rc secs=$(( $(date +%s) - t0 )) files=$(find $dir -type f | wc -l | tr -d ' ')" >> $OUT/runs.txt
}

HTMLOPTS=(--html-page-separator '<hr data-page="%page-number%">' --include-header-footer --keep-line-breaks
  --include-links --detect-strikethrough --image-output embedded)
ALL=(-f json,markdown,html,text,pdf,tagged-pdf)

formatted() {   # formatted <side> <jar>
  for c in samples bench fixtures; do run $1 $2 F0 $c --formatted-html -f html; done
  for c in samples bench; do run $1 $2 F1 $c --formatted-html -f html $HTMLOPTS; done
  run $1 $2 F2 samples --formatted-html -f html --pages 1,3
  for c in samples fixtures; do run $1 $2 F3 $c --formatted-html -f html --use-struct-tree; done
}

others() {   # others <side> <jar>
  for c in samples bench fixtures; do run $1 $2 M0 $c $ALL; done
  for c in samples bench; do run $1 $2 M1 $c -f html,markdown $HTMLOPTS --markdown-page-separator '--- %page-number% ---'; done
  for c in samples fixtures; do run $1 $2 M2 $c --use-struct-tree -f json,markdown,html,tagged-pdf; done
  run $1 $2 M3 samples --pages 1,3 -f html,json
  run $1 $2 M4 samples --markdown-with-html -f markdown
}

formatted ref $REF &
{ formatted acc $ACC; others accB $ACC; for c in samples bench fixtures; do run accC $ACC M0 $c $ALL --formatted-html; done; } &
others core $CORE &
wait

cmp() { echo "== $1"; python3 -I $HERE/compare.py "${@:2}" > $OUT/cmp-$1.txt 2>&1 || true; grep '^TOTAL' $OUT/cmp-$1.txt; }
for id in F0 F1 F2 F3; do cmp A-$id $OUT/ref/$id $OUT/acc/$id; done
for id in M0 M1 M2 M3 M4; do cmp B-$id $OUT/core/$id $OUT/accB/$id; done
cmp C-M0 $OUT/core/M0 $OUT/accC/M0 --skip-html
sort $OUT/runs.txt
