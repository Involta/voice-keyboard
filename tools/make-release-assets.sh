#!/usr/bin/env bash
# Collects the files of the GitHub release (model, dictionaries, SAGE) from local
# directories into one flat folder and checks every sha256 against the lock files.
# Nothing is uploaded: attach the files of the output folder to the release by hand.
# Each lock file names its release (assets_url): the dictionaries are in v1.1, the model and SAGE in v1.0;
# a 4th column with a full https:// address is a file of another release (main_ru-v27.dict in v1.2).
# The terms dictionary (build 323) is in dictionaries.lock too: DICT_SRC/terms/terms_dictionary-v1.txt,
# a copy of tools/dict/terms_dictionary-v1.txt (LF line endings, or the sha256 differs).
# Fonts are not release assets: Volki comes from github.com/Involta/volki (tools/fetch-volki.sh),
# Inter-Regular.ttf (original file of the Inter 4.1 release) is in the repository.
#
# Usage: tools/make-release-assets.sh [output-dir]
# Source directories (environment, defaults are the ones of the original build machine):
#   DICT_SRC    dictionaries  (default E:/voicelab/dictionaries)    <- dictionaries.lock
#   MODELS_SRC  SAGE model    (default E:/voicelab/models)          <- sage-model.lock
#   GIGAAM_SRC  GigaAM model  (default ~/.gradle/voicelab-models/gigaam-v4-rnnt-stream-640ms/0.1.0)
#                                                                   <- gigaam-models.lock
# The asset name is the 4th column of the lock line if there is one (sage-model.lock: sage-tokens.txt,
# sage-merges.txt), otherwise the file name (last path component); names must be unique across the locks.
set -euo pipefail

ROOT=$(cd "$(dirname "$0")/.." && pwd)
OUT=${1:-E:/voicelab/release-assets}
DICT_SRC=${DICT_SRC:-E:/voicelab/dictionaries}
MODELS_SRC=${MODELS_SRC:-E:/voicelab/models}
GIGAAM_SRC=${GIGAAM_SRC:-$HOME/.gradle/voicelab-models/gigaam-v4-rnnt-stream-640ms/0.1.0}

mkdir -p "$OUT"
: > "$OUT/SHA256SUMS.part"
declare -A seen=()
count=0

# add <lock> <source-dir>: copy every entry of the lock; the path column is the source path
# (dictionaries/SAGE) or, in gigaam-models.lock (sha size file), the file name.
add() {
  local lock=$1 src=$2 sha a b c path name
  while read -r sha a b c; do
    [[ $sha =~ ^[0-9a-f]{64}$ ]] || continue
    if [[ $a =~ ^[0-9]+$ ]]; then path=$b; else path=$a; fi
    # Asset name: 4th column (release name) if present, otherwise the file name.
    name=${c:-$(basename "$path")}
    # Full address in the 4th column: the asset name is its last part.
    [[ $name == https://* ]] && name=${name##*/}
    if [ -n "${seen[$name]:-}" ]; then
      echo "error: asset name $name is used twice ($lock and ${seen[$name]})" >&2; exit 1
    fi
    seen[$name]=$lock
    [ -f "$src/$path" ] || { echo "error: missing $src/$path ($lock)" >&2; exit 1; }
    if [ ! -f "$OUT/$name" ] || [ "$(sha256sum "$OUT/$name" | cut -d' ' -f1)" != "$sha" ]; then
      cp "$src/$path" "$OUT/$name.part"
      mv "$OUT/$name.part" "$OUT/$name"
    fi
    local actual
    actual=$(sha256sum "$OUT/$name" | cut -d' ' -f1)
    if [ "$actual" != "$sha" ]; then
      echo "error: $name: sha256 $actual, expected $sha ($lock)" >&2; exit 1
    fi
    echo "$sha  $name" >> "$OUT/SHA256SUMS.part"
    echo "ok  $name  ($lock)"
    count=$((count + 1))
  done < <(tr -d '\r' < "$ROOT/$lock")
}

add dictionaries.lock "$DICT_SRC"
add sage-model.lock "$MODELS_SRC"
add gigaam-models.lock "$GIGAAM_SRC"
mv "$OUT/SHA256SUMS.part" "$OUT/SHA256SUMS"
echo "$count files in $OUT (sha256 checked against the lock files); attach them to the GitHub release."
