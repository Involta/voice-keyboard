#!/usr/bin/env bash
# Involta Voice Keyboard: builds the APK from scratch on Ubuntu 26.04 (x86_64).
#
#   bash build.sh [--emu] [--no-sage] [--clean] [--offline]
#
#   --emu       x86_64 build for the Android emulator (no voice engine, debug signature)
#   --no-sage   APK without the SAGE error-correction model
#   --clean     remove build outputs first (downloaded tools and assets are kept)
#   --offline   use only what is already in .cache/ (no apt, no downloads, Gradle --offline)
#
# Environment:
#   ASSETS_URL      base URL of the GitHub release with the model, dictionaries and SAGE
#                   (overrides the assets_url line of the lock files)
#   VERSION_CODE    versionCode of the APK (default 100); VERSION_NAME (default 1.2)
#   INVOLTA_KEYSTORE, INVOLTA_KEYSTORE_PASSWORD, INVOLTA_KEY_ALIAS, INVOLTA_KEY_PASSWORD
#                   release signing key; without it the APK is signed with a debug key
#   JOBS            parallel jobs for the native build (default: by CPU count and memory)
#
# Everything is downloaded into .cache/ (tools, SDK, Gradle, assets) and checked by sha256.
# The result and the full log go to out/.
set -euo pipefail

ROOT=$(cd "$(dirname "$0")" && pwd)
CACHE=$ROOT/.cache
TOOLS=$CACHE/tools
ASSETS=$CACHE/assets
OUT=$ROOT/out
LOG=$OUT/build.log

# ---- Pinned tools (URL and sha256) ----
JDK_VERSION=17.0.21.1+2
JDK_URL=https://github.com/adoptium/temurin17-binaries/releases/download/jdk-17.0.21.1%2B2/OpenJDK17U-jdk_x64_linux_hotspot_17.0.21.1_2.tar.gz
JDK_SHA256=0b0ac5eab6db6abaec68c9913bcddb31321e5da411c45073d520d9c125e6f7b4
# cmdline-tools 21.0: the last release with the classic sdkmanager. From 22.0 on sdkmanager is a wrapper
# around the new "android" CLI, which downloads itself unpinned and no longer handles --licenses.
CMDLINE_TOOLS_URL=https://dl.google.com/android/repository/commandlinetools-linux-15641748_latest.zip
CMDLINE_TOOLS_SHA256=a66d5ef0238fc0162e9c1446602ce0dd41702d4dd7a94d2ce42d12b7f80baf7e
CMAKE_VERSION=3.31.12
CMAKE_URL=https://github.com/Kitware/CMake/releases/download/v3.31.12/cmake-3.31.12-linux-x86_64.tar.gz
CMAKE_SHA256=0dc2e9a6860f06bf10bd8fadc03e35d9eeb4df46e33763a7e480e987758f385c
NDK_URL=https://dl.google.com/android/repository/android-ndk-r27c-linux.zip
NDK_SHA256=59c2f6dc96743b5daf5d1626684640b20a6bd2b1d85b13156b90333741bad5cc
# ONNX Runtime (voice input and SAGE): the official Microsoft sources, tag v1.32.0, built here without
# telemetry (tools/build-ort.sh) with NDK r28c, the one the official AAR is built with.
ORT_VERSION=1.32.0
ORT_URL=https://github.com/microsoft/onnxruntime/archive/fab30a46491a40f5e4c968b80e8a59acbbb91b53.tar.gz
ORT_SHA256=b5e568e990dd07f9f8a48277baeded007db338156d0f2c6fc1e75de4340b0a68
ORT_NDK_URL=https://dl.google.com/android/repository/android-ndk-r28c-linux.zip
ORT_NDK_SHA256=dfb20d396df28ca02a8c708314b814a4d961dc9074f9a161932746f815aa552f
# Installed by sdkmanager (it checks their checksums itself).
SDK_PACKAGES=("platforms;android-35" "build-tools;35.0.0" "platform-tools")
BUILD_TOOLS=35.0.0

APT_PACKAGES=(ca-certificates curl unzip tar gzip make ninja-build patch python3 coreutils findutils)
MIN_DISK_GB=25
MIN_MEM_GB=6

EMU=false SAGE=true CLEAN=false OFFLINE=false
for a in "$@"; do
  case $a in
    --emu) EMU=true ;;
    --no-sage) SAGE=false ;;
    --clean) CLEAN=true ;;
    --offline) OFFLINE=true ;;
    -h|--help) sed -n '2,20p' "$0" | sed 's/^# \{0,1\}//'; exit 0 ;;
    *) echo "Unknown option: $a (see bash build.sh --help)" >&2; exit 2 ;;
  esac
done

mkdir -p "$OUT"
: > "$LOG"
# Progress bars only when the output is a terminal (they would fill the log with "#").
CURL_PROGRESS=(-sS)
[ -t 1 ] && CURL_PROGRESS=(--progress-bar)
exec > >(tee -a "$LOG") 2>&1
START=$(date +%s)
step() { echo; echo "==> [$(date +%H:%M:%S)] $*"; }
info() { echo "    $*"; }
warn() { echo "WARNING: $*"; }
die() { echo; echo "ERROR: $*"; echo "Full log: $LOG"; exit 1; }
trap 'die "command failed (line $LINENO): $BASH_COMMAND"' ERR

step "Involta Voice Keyboard build ($(date -u +%Y-%m-%dT%H:%M:%SZ))"
info "options: emu=$EMU sage=$SAGE clean=$CLEAN offline=$OFFLINE"
info "repository: $ROOT"

# ---- System ----
step "Checking the system"
[ "$(uname -s)" = Linux ] || die "Linux is required (found $(uname -s))."
[ "$(uname -m)" = x86_64 ] || die "x86_64 is required (found $(uname -m)): the NDK, JDK and CMake are x86_64 builds."
[ -r /etc/os-release ] || die "/etc/os-release not found: cannot detect the OS."
. /etc/os-release
if [ "${ID:-}" != ubuntu ] || [ "${VERSION_ID:-}" != "26.04" ]; then
  die "This script supports Ubuntu 26.04 only (found: ${PRETTY_NAME:-unknown})."
fi
info "OS: $PRETTY_NAME"
avail_gb=$(df -Pk "$ROOT" | awk 'NR==2 {print int($4 / 1048576)}')
info "free disk space: ${avail_gb} GB (needed: about ${MIN_DISK_GB} GB)"
[ "$avail_gb" -ge "$MIN_DISK_GB" ] || die "Not enough free disk space in $ROOT: ${avail_gb} GB, need ${MIN_DISK_GB} GB."
mem_gb=$(awk '/MemTotal/ {print int($2 / 1048576)}' /proc/meminfo)
info "memory: ${mem_gb} GB (needed: ${MIN_MEM_GB} GB, 8 GB or more recommended)"
[ "$mem_gb" -ge "$MIN_MEM_GB" ] || die "Not enough memory: ${mem_gb} GB, need ${MIN_MEM_GB} GB."
[ "$mem_gb" -ge 8 ] || warn "less than 8 GB of memory: the build may be slow."
cpus=$(nproc)
JOBS=${JOBS:-$(( cpus < mem_gb / 2 ? cpus : mem_gb / 2 ))}
[ "$JOBS" -ge 1 ] || JOBS=1
info "CPUs: $cpus, native build jobs: $JOBS"

missing=()
for p in "${APT_PACKAGES[@]}"; do
  dpkg-query -W -f='${Status}' "$p" 2>/dev/null | grep -q "install ok installed" || missing+=("$p")
done
if [ ${#missing[@]} -gt 0 ]; then
  info "missing apt packages: ${missing[*]}"
  $OFFLINE && die "Packages are missing and --offline is set: install them with: sudo apt-get install ${missing[*]}"
  SUDO=""
  [ "$(id -u)" -eq 0 ] || SUDO=sudo
  info "installing: $SUDO apt-get install -y ${missing[*]}"
  $SUDO apt-get update
  $SUDO apt-get install -y --no-install-recommends "${missing[@]}"
else
  info "apt packages: all present (${APT_PACKAGES[*]})"
fi

# ---- Downloads ----
# fetch <url> <sha256> <file>: download unless the file is already there with this sha256.
fetch() {
  local url=$1 sha=$2 file=$3
  if [ -f "$file" ] && [ "$(sha256sum "$file" | cut -d' ' -f1)" = "$sha" ]; then
    info "cached: $(basename "$file")"
    return
  fi
  $OFFLINE && die "$file is missing and --offline is set (source: $url)."
  info "download: $url"
  mkdir -p "$(dirname "$file")"
  curl -fL --retry 3 --retry-delay 5 "${CURL_PROGRESS[@]}" -o "$file.part" "$url" || die "download failed: $url"
  local actual
  actual=$(sha256sum "$file.part" | cut -d' ' -f1)
  if [ "$actual" != "$sha" ]; then
    rm -f "$file.part"
    die "sha256 mismatch for $url: got $actual, expected $sha"
  fi
  mv "$file.part" "$file"
}

if $CLEAN; then
  step "Cleaning build outputs"
  rm -rf "$CACHE/build" "$CACHE/sherpa-onnx" "$CACHE/onnxruntime" "$OUT"/*.apk \
    "$ROOT"/app/build "$ROOT"/keymodel/build "$ROOT"/voicelab-variants/build "$ROOT"/gigaam-stream/build "$ROOT"/build
  info "removed .cache/build, .cache/sherpa-onnx, .cache/onnxruntime, module build directories and old APKs"
fi

step "Tools in .cache/tools"
mkdir -p "$TOOLS/dl"
fetch "$JDK_URL" "$JDK_SHA256" "$TOOLS/dl/jdk.tar.gz"
if [ ! -x "$TOOLS/jdk/bin/java" ] || [ "$(cat "$TOOLS/jdk/.sha256" 2>/dev/null)" != "$JDK_SHA256" ]; then
  rm -rf "$TOOLS/jdk" && mkdir -p "$TOOLS/jdk"
  tar xzf "$TOOLS/dl/jdk.tar.gz" -C "$TOOLS/jdk" --strip-components=1
  echo "$JDK_SHA256" > "$TOOLS/jdk/.sha256"
fi
export JAVA_HOME=$TOOLS/jdk
export PATH=$JAVA_HOME/bin:$PATH
info "JDK: Temurin $JDK_VERSION"

fetch "$CMAKE_URL" "$CMAKE_SHA256" "$TOOLS/dl/cmake.tar.gz"
if [ ! -x "$TOOLS/cmake/bin/cmake" ] || [ "$(cat "$TOOLS/cmake/.sha256" 2>/dev/null)" != "$CMAKE_SHA256" ]; then
  rm -rf "$TOOLS/cmake" && mkdir -p "$TOOLS/cmake"
  tar xzf "$TOOLS/dl/cmake.tar.gz" -C "$TOOLS/cmake" --strip-components=1
  echo "$CMAKE_SHA256" > "$TOOLS/cmake/.sha256"
fi
info "CMake: $("$TOOLS/cmake/bin/cmake" --version | head -1)"

fetch "$NDK_URL" "$NDK_SHA256" "$TOOLS/dl/ndk.zip"
NDK=$TOOLS/android-ndk-r27c
if [ ! -f "$NDK/build/cmake/android.toolchain.cmake" ] || [ "$(cat "$NDK/.sha256" 2>/dev/null)" != "$NDK_SHA256" ]; then
  rm -rf "$NDK"
  info "unpacking the NDK"
  unzip -q "$TOOLS/dl/ndk.zip" -d "$TOOLS"
  echo "$NDK_SHA256" > "$NDK/.sha256"
fi
info "NDK: r27c"

fetch "$ORT_NDK_URL" "$ORT_NDK_SHA256" "$TOOLS/dl/ndk-r28c.zip"
ORT_NDK=$TOOLS/android-ndk-r28c
if [ ! -f "$ORT_NDK/build/cmake/android.toolchain.cmake" ] || [ "$(cat "$ORT_NDK/.sha256" 2>/dev/null)" != "$ORT_NDK_SHA256" ]; then
  rm -rf "$ORT_NDK"
  info "unpacking the NDK for ONNX Runtime"
  unzip -q "$TOOLS/dl/ndk-r28c.zip" -d "$TOOLS"
  echo "$ORT_NDK_SHA256" > "$ORT_NDK/.sha256"
fi
info "NDK for ONNX Runtime: r28c"
fetch "$ORT_URL" "$ORT_SHA256" "$TOOLS/dl/onnxruntime-$ORT_VERSION.tar.gz"

SDK=$TOOLS/android-sdk
fetch "$CMDLINE_TOOLS_URL" "$CMDLINE_TOOLS_SHA256" "$TOOLS/dl/cmdline-tools.zip"
if [ ! -x "$SDK/cmdline-tools/latest/bin/sdkmanager" ] || [ "$(cat "$SDK/cmdline-tools/latest/.sha256" 2>/dev/null)" != "$CMDLINE_TOOLS_SHA256" ]; then
  rm -rf "$SDK/cmdline-tools" && mkdir -p "$SDK/cmdline-tools"
  unzip -q "$TOOLS/dl/cmdline-tools.zip" -d "$SDK/cmdline-tools"
  mv "$SDK/cmdline-tools/cmdline-tools" "$SDK/cmdline-tools/latest"
  echo "$CMDLINE_TOOLS_SHA256" > "$SDK/cmdline-tools/latest/.sha256"
fi
export ANDROID_HOME=$SDK ANDROID_SDK_ROOT=$SDK
SDKMANAGER="$SDK/cmdline-tools/latest/bin/sdkmanager --sdk_root=$SDK"

step "Android SDK licenses"
if [ ! -f "$SDK/licenses/android-sdk-license" ]; then
  if [ -t 0 ]; then
    info "Please read and accept the Android SDK licenses (answer y to each)."
    $SDKMANAGER --licenses < /dev/tty
  fi
  [ -f "$SDK/licenses/android-sdk-license" ] || die "The Android SDK licenses are not accepted. Run in a terminal:
    JAVA_HOME=$JAVA_HOME $SDKMANAGER --licenses
read and accept them, then run bash build.sh again."
fi
info "accepted (in $SDK/licenses)"

step "Android SDK packages: ${SDK_PACKAGES[*]}"
need_sdk=false
[ -d "$SDK/platforms/android-35" ] || need_sdk=true
[ -x "$SDK/build-tools/$BUILD_TOOLS/apksigner" ] || need_sdk=true
[ -d "$SDK/platform-tools" ] || need_sdk=true
if $need_sdk; then
  $OFFLINE && die "SDK packages are missing and --offline is set."
  $SDKMANAGER --install "${SDK_PACKAGES[@]}"
fi
info "installed"

# ---- Assets from the GitHub release ----
# lock_assets <lock> <dir>: download every file of the lock into <dir>/<path> and check sha256.
# The release asset name is the 4th column of the lock line if present (sage-tokens.txt), else the file name.
# A 4th column starting with https:// is the full address of a file kept in another release
# (dictionaries.lock: main_ru-v27.dict in v1.2); ASSETS_URL overrides it too (asset name = its last part).
lock_assets() {
  local lock=$1 dir=$2 base sha a b c path name url
  base=${ASSETS_URL:-$(tr -d '\r' < "$ROOT/$lock" | awk -F' *= *' '$1 == "assets_url" {print $2}')}
  base=${base%/}
  if [ -z "$base" ]; then
    $OFFLINE || die "No release URL for $lock: set ASSETS_URL or the assets_url line of the lock file."
  fi
  while read -r sha a b c; do
    [[ $sha =~ ^[0-9a-f]{64}$ ]] || continue
    if [[ $a =~ ^[0-9]+$ ]]; then path=$b; else path=$a; fi
    name=${c:-$(basename "$path")}
    url=$base/$name
    if [[ $name == https://* ]]; then
      if [ -n "${ASSETS_URL:-}" ]; then url=$base/${name##*/}; else url=$name; fi
    fi
    fetch "$url" "$sha" "$dir/$path"
  done < <(tr -d '\r' < "$ROOT/$lock")
}

step "Assets (release: ${ASSETS_URL:-assets_url of the lock files})"
lock_assets gigaam-models.lock "$ASSETS/gigaam"
lock_assets dictionaries.lock "$ASSETS/dictionaries"
if $SAGE; then
  lock_assets sage-model.lock "$ASSETS/models"
else
  info "SAGE model skipped (--no-sage)"
fi
# The unit tests read the dictionaries under their APK names (aosp/main_ru.dict and so on).
while read -r sha path name _; do
  [[ $sha =~ ^[0-9a-f]{64}$ ]] && [[ $name == *.dict ]] || continue
  cp -f "$ASSETS/dictionaries/$path" "$ASSETS/dictionaries/$(dirname "$path")/$name"
done < <(tr -d '\r' < "$ROOT/dictionaries.lock")

step "Involta Volki fonts (github.com/Involta/volki, branch main)"
if $OFFLINE; then
  bash "$ROOT/tools/fetch-volki.sh" --offline "$ASSETS/volki"
else
  bash "$ROOT/tools/fetch-volki.sh" "$ASSETS/volki"
fi

# ---- Native libraries ----
step "ONNX Runtime $ORT_VERSION without telemetry (built from the Microsoft sources)"
ORT_DIR=$CACHE/onnxruntime
ORT_ABIS=arm64-v8a
$EMU && ORT_ABIS="arm64-v8a x86_64"
ort_stamp="$ORT_SHA256 $ORT_NDK_SHA256 $(sha256sum "$ROOT/tools/build-ort.sh" | cut -d' ' -f1) $ORT_ABIS"
if [ "$(cat "$ORT_DIR/.stamp" 2>/dev/null)" = "$ort_stamp" ]; then
  info "already built in $ORT_DIR (use --clean to rebuild)"
else
  # Its CMake scripts download the dependencies (GitHub, checked by the hashes in cmake/deps.txt).
  $OFFLINE && die "ONNX Runtime is not built yet and --offline is set: run build.sh once without it."
  rm -rf "$CACHE/build/onnxruntime"
  mkdir -p "$CACHE/build/onnxruntime/src"
  tar xzf "$TOOLS/dl/onnxruntime-$ORT_VERSION.tar.gz" -C "$CACHE/build/onnxruntime/src" --strip-components=1
  ORT_SRC=$CACHE/build/onnxruntime/src ANDROID_NDK=$ORT_NDK CMAKE=$TOOLS/cmake/bin/cmake ABIS=$ORT_ABIS \
    BUILD_DIR=$CACHE/build/onnxruntime/out OUT_DIR=$ORT_DIR JOBS=$JOBS \
    bash "$ROOT/tools/build-ort.sh"
  echo "$ort_stamp" > "$ORT_DIR/.stamp"
  rm -rf "$CACHE/build/onnxruntime"
fi
for f in "$ORT_DIR"/jni/*/*.so; do info "$(sha256sum "$f" | cut -c1-16)  ${f#"$ORT_DIR/jni/"}"; done

step "sherpa-onnx (third_party, arm64-v8a, ONNX Runtime $ORT_VERSION, no network)"
SHERPA_OUT=$CACHE/sherpa-onnx
# Rebuilt when it was built against another ONNX Runtime (onnxruntime.sha256 written by build-sherpa.sh).
if [ -f "$SHERPA_OUT/jniLibs/arm64-v8a/libsherpa-onnx-jni.so" ] &&
   [ "$(cat "$SHERPA_OUT/onnxruntime.sha256" 2>/dev/null)" = "$(sha256sum "$ORT_DIR/jni/arm64-v8a/libonnxruntime.so" 2>/dev/null | cut -d' ' -f1)" ]; then
  info "already built in $SHERPA_OUT (use --clean to rebuild)"
else
  ANDROID_NDK=$NDK ORT_DIR=$ORT_DIR CMAKE=$TOOLS/cmake/bin/cmake MAKE_PROGRAM=$(command -v make) \
    BUILD_DIR=$CACHE/build/sherpa-onnx OUT_DIR=$SHERPA_OUT JOBS=$JOBS \
    bash "$ROOT/tools/build-sherpa.sh"
fi
for f in "$SHERPA_OUT"/jniLibs/arm64-v8a/*.so; do info "$(sha256sum "$f" | cut -c1-16)  $(basename "$f")"; done

# ---- Gradle: tests and APK ----
export GRADLE_USER_HOME=$CACHE/gradle
export VOICELAB_GIGAAM_DIR=$ASSETS/gigaam
export VOICELAB_DICT_DIR=$ASSETS/dictionaries
export VOICELAB_VOLKI_DIR=$ASSETS/volki
export VOICELAB_MODELS_DIR=$ASSETS/models
export GIGAAM_SHERPA_DIR=$SHERPA_OUT
export VOICELAB_ORT_DIR=$ORT_DIR
export VOICELAB_SAGE=$SAGE
export VOICELAB_EMU=$EMU
export VERSION_CODE=${VERSION_CODE:-100}
export VERSION_NAME=${VERSION_NAME:-1.2}
# gradlew is run through bash: the file is not executable in git.
GRADLE=(bash "$ROOT/gradlew" --no-daemon --console=plain)
$OFFLINE && GRADLE+=(--offline)

if $EMU; then
  info "signing: debug key (emulator build)"
elif [ -n "${INVOLTA_KEYSTORE:-}" ]; then
  [ -f "$INVOLTA_KEYSTORE" ] || die "INVOLTA_KEYSTORE does not exist: $INVOLTA_KEYSTORE"
  info "signing: $INVOLTA_KEYSTORE"
else
  warn "INVOLTA_KEYSTORE is not set: the APK is signed with a debug key (not for publishing)."
fi

step "Unit tests (keymodel, voicelab-variants, gigaam-stream)"
(cd "$ROOT" && "${GRADLE[@]}" :keymodel:test :voicelab-variants:test :gigaam-stream:testReleaseUnitTest)

step "APK (versionCode $VERSION_CODE, versionName $VERSION_NAME)"
(cd "$ROOT" && "${GRADLE[@]}" :app:assembleRelease)

suffix=""
$EMU && suffix="-emu"
APK=$OUT/involta-voice-$VERSION_NAME-$VERSION_CODE$suffix.apk
cp "$ROOT/app/build/outputs/apk/release/app-release.apk" "$APK"

step "Result"
info "APK:    $APK"
info "size:   $(du -h "$APK" | cut -f1)"
info "sha256: $(sha256sum "$APK" | cut -d' ' -f1)"
"$SDK/build-tools/$BUILD_TOOLS/apksigner" verify --print-certs "$APK" | grep -E "Signer #1 certificate (DN|SHA-256)" | sed 's/^/    /'
elapsed=$(( $(date +%s) - START ))
info "time:   $((elapsed / 60)) min $((elapsed % 60)) s"
info "log:    $LOG"
