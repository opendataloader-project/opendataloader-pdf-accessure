#!/bin/zsh
# The tagging engine of this library against the tagging engine of core.
#
#   verification/engine-diff.sh <opendataloader-pdf> [<ref>]
#
#   opendataloader-pdf  a clone of opendataloader-pdf
#   ref                 a tag or commit of it; default v2.5.21, the release the engine is a copy of
#
# Prints the diff of each file, then one line for each: "same" when only the package and the
# import lines differ, "DIFFERENT" when any other line does. Exits 1 when a file is different.
set -eu
CORE=${1:A} REF=${2:-v2.5.21}
ENGINE=${0:A:h}/../src/main/java/org/opendataloader/pdf/accessure/tagging/engine
SRC=java/opendataloader-pdf-core/src/main/java/org/opendataloader/pdf
FILES=(
  AutoTagger.java           api/AutoTagger.java
  TaggingResult.java        api/TaggingResult.java
  AutoTaggingProcessor.java processors/AutoTaggingProcessor.java
  ChunksWriter.java         autotagging/ChunksWriter.java
  FormUses.java             autotagging/FormUses.java
  OperatorStreamKey.java    autotagging/OperatorStreamKey.java
)
TMP=$(mktemp -d "${TMPDIR:-/tmp}/engine-diff.XXXXXX"); trap 'rm -rf $TMP' EXIT
summary=() rc=0
for name src in $FILES; do
  git -C $CORE show $REF:$SRC/$src > $TMP/core
  diff -u --label "core $REF $src" --label "engine $name" $TMP/core $ENGINE/$name || true
  grep -v -E '^(package|import) ' $TMP/core > $TMP/core.body || true
  grep -v -E '^(package|import) ' $ENGINE/$name > $TMP/engine.body || true
  if cmp -s $TMP/core.body $TMP/engine.body; then
    summary+=("same       $name")
  else
    summary+=("DIFFERENT  $name"); rc=1
  fi
done
print -l -- "" $summary
exit $rc
