#!/usr/bin/env bash
# Builds sherpa-onnx (third_party/sherpa-onnx, our modified sources) for Android arm64-v8a
# without network access: every CMake dependency is taken from third_party/<name>/ and
# FetchContent is fully disconnected. The sources are copied into the build directory first,
# because the sherpa-onnx CMake scripts rewrite some dependency files at configure time
# (simple-sentencepiece: threading removed for Android); third_party/ itself stays untouched.
# Called by build.sh; can be run on its own.
#
# Required environment:
#   ANDROID_NDK   Android NDK r27c root
#   ORT_DIR       ONNX Runtime unpacked from the official onnxruntime-android AAR (1.32.0, Maven Central):
#                 headers/ and jni/arm64-v8a/libonnxruntime.so (build.sh downloads and unpacks it)
# Optional environment:
#   CMAKE         cmake binary (default: cmake from PATH)
#   MAKE_PROGRAM  make binary (default: make from PATH)
#   BUILD_DIR     build directory (default: <repo>/.cache/build/sherpa-onnx)
#   OUT_DIR       result directory (default: <repo>/.cache/sherpa-onnx)
#   JOBS          parallel jobs (default: nproc)
#
# Result: $OUT_DIR/jniLibs/arm64-v8a/libsherpa-onnx-jni.so and $OUT_DIR/kotlin-api/*.kt (used by
# the gigaam-stream module). libonnxruntime.so is not copied: the APK takes it from the same official AAR
# (Gradle dependency), so there is one ONNX Runtime for voice input and SAGE. $OUT_DIR/onnxruntime.sha256
# is the sha256 of the libonnxruntime.so it was linked against (build.sh rebuilds when it changes). The CMake flags are the ones of the fork's
# build-android-arm64-v8a.sh with TTS, speaker diarization and the C API turned off.
set -euo pipefail

ROOT=$(cd "$(dirname "$0")/.." && pwd)
TP=$ROOT/third_party
: "${ANDROID_NDK:?ANDROID_NDK is not set}"
: "${ORT_DIR:?ORT_DIR is not set (ONNX Runtime AAR unpacked: headers/, jni/arm64-v8a/libonnxruntime.so)}"
CMAKE=${CMAKE:-cmake}
MAKE_PROGRAM=${MAKE_PROGRAM:-$(command -v make || true)}
BUILD_DIR=${BUILD_DIR:-$ROOT/.cache/build/sherpa-onnx}
OUT_DIR=${OUT_DIR:-$ROOT/.cache/sherpa-onnx}
JOBS=${JOBS:-$(nproc)}

[ -n "$MAKE_PROGRAM" ] || { echo "error: make not found" >&2; exit 1; }
[ -f "$ANDROID_NDK/build/cmake/android.toolchain.cmake" ] || { echo "error: no NDK at $ANDROID_NDK" >&2; exit 1; }

# FetchContent name -> third_party directory (cmake/<name>.cmake of sherpa-onnx).
deps=(
  KALDI_NATIVE_FBANK=kaldi-native-fbank
  KALDI_NATIVE_IO=kaldi-native-io
  KISSFFT=kissfft
  OPENFST=openfst
  UTF8PROC=utf8proc
  KALDIFST=kaldifst
  KALDI_DECODER=kaldi-decoder
  KALDI_HMM_GMM=kaldi-hmm-gmm
  SIMPLE-SENTENCEPIECE=simple-sentencepiece
  JSON=json
  WEBSOCKETPP=websocketpp
  ASIO=asio
  EIGEN=eigen
)
echo "sherpa-onnx: copy sources into $BUILD_DIR/src"
rm -rf "$BUILD_DIR"
mkdir -p "$BUILD_DIR/src"
cp -a "$TP/sherpa-onnx" "$BUILD_DIR/src/sherpa-onnx"
fetch_args=(-DFETCHCONTENT_FULLY_DISCONNECTED=ON -DFETCHCONTENT_QUIET=OFF)
for d in "${deps[@]}"; do
  name=${d#*=}
  [ -d "$TP/$name" ] || { echo "error: missing $TP/$name" >&2; exit 1; }
  cp -a "$TP/$name" "$BUILD_DIR/src/$name"
  fetch_args+=("-DFETCHCONTENT_SOURCE_DIR_${d%%=*}=$BUILD_DIR/src/$name")
done

# Prebuilt ONNX Runtime: the official Microsoft onnxruntime-android AAR, arm64-v8a only.
[ -f "$ORT_DIR/jni/arm64-v8a/libonnxruntime.so" ] && [ -f "$ORT_DIR/headers/onnxruntime_cxx_api.h" ] ||
  { echo "error: no ONNX Runtime in $ORT_DIR" >&2; exit 1; }
export SHERPA_ONNXRUNTIME_LIB_DIR=$ORT_DIR/jni/arm64-v8a
export SHERPA_ONNXRUNTIME_INCLUDE_DIR=$ORT_DIR/headers

echo "sherpa-onnx: configure ($BUILD_DIR)"
"$CMAKE" -S "$BUILD_DIR/src/sherpa-onnx" -B "$BUILD_DIR/out" -G "Unix Makefiles" \
  -DCMAKE_MAKE_PROGRAM="$MAKE_PROGRAM" \
  -DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK/build/cmake/android.toolchain.cmake" \
  -DSHERPA_ONNX_ENABLE_TTS=OFF \
  -DSHERPA_ONNX_ENABLE_SPEAKER_DIARIZATION=OFF \
  -DSHERPA_ONNX_ENABLE_BINARY=OFF \
  -DCMAKE_BUILD_TYPE=Release \
  -DBUILD_SHARED_LIBS=ON \
  -DSHERPA_ONNX_ENABLE_PYTHON=OFF \
  -DSHERPA_ONNX_ENABLE_TESTS=OFF \
  -DSHERPA_ONNX_ENABLE_CHECK=OFF \
  -DSHERPA_ONNX_ENABLE_PORTAUDIO=OFF \
  -DSHERPA_ONNX_ENABLE_JNI=ON \
  -DSHERPA_ONNX_LINK_LIBSTDCPP_STATICALLY=OFF \
  -DSHERPA_ONNX_ENABLE_C_API=OFF \
  -DCMAKE_INSTALL_PREFIX="$BUILD_DIR/install" \
  -DSHERPA_ONNX_ENABLE_RKNN=OFF \
  -DSHERPA_ONNX_ENABLE_QNN=OFF \
  -DANDROID_ABI=arm64-v8a \
  -DANDROID_PLATFORM=android-26 \
  "${fetch_args[@]}"

echo "sherpa-onnx: build with $JOBS jobs"
"$CMAKE" --build "$BUILD_DIR/out" -j "$JOBS"
"$CMAKE" --build "$BUILD_DIR/out" --target install/strip

rm -rf "$OUT_DIR"
mkdir -p "$OUT_DIR/jniLibs/arm64-v8a" "$OUT_DIR/kotlin-api"
cp "$BUILD_DIR"/install/lib/*.so "$OUT_DIR/jniLibs/arm64-v8a/"
# install/ also gets a copy of libonnxruntime.so: not shipped here (one ONNX Runtime from the AAR).
rm -f "$OUT_DIR/jniLibs/arm64-v8a/libonnxruntime.so"
sha256sum "$SHERPA_ONNXRUNTIME_LIB_DIR/libonnxruntime.so" | cut -d' ' -f1 > "$OUT_DIR/onnxruntime.sha256"
cp "$TP"/sherpa-onnx/sherpa-onnx/kotlin-api/*.kt "$OUT_DIR/kotlin-api/"
echo "sherpa-onnx: done"
ls -l "$OUT_DIR/jniLibs/arm64-v8a"
