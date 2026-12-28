#!/usr/bin/env bash
# Builds ONNX Runtime for Android from the official Microsoft sources WITHOUT telemetry (--no_telemetry:
# the 1DS uploader is not compiled in, there is no TelemetryInitializer and no network permission) and
# packs it as an AAR into a local Maven repository. build.sh does it; by hand:
#
#   ORT_SRC       unpacked sources of onnxruntime (tag v1.32.0)
#   ANDROID_NDK   NDK r28c, the one Microsoft builds the official AAR with
#   CMAKE, NINJA  programs (default: from PATH); JAVA_HOME: JDK 17
#   BUILD_DIR     build directory; OUT_DIR: result directory
#   ABIS          default "arm64-v8a" (phones); add x86_64 for the emulator
#   JOBS          parallel jobs
#
# Settings are those of the official AAR (tools/ci_build/github/android/default_full_aar_build_settings.json:
# LTO, NNAPI, XNNPACK, API 24) except --no_telemetry and --use_webgpu: WebGPU is not used by the app.
# The dependencies are downloaded by the ONNX Runtime CMake scripts and checked by the hashes in cmake/deps.txt.
#
# Result: $OUT_DIR/m2 (Maven repository: com.involta.onnxruntime:onnxruntime-android:$VERSION-notelemetry),
# $OUT_DIR/headers and $OUT_DIR/jni/<abi>/*.so (tools/build-sherpa.sh links against them).
set -euo pipefail

: "${ORT_SRC:?ORT_SRC is not set}" "${ANDROID_NDK:?ANDROID_NDK is not set}" "${JAVA_HOME:?JAVA_HOME is not set}"
: "${BUILD_DIR:?BUILD_DIR is not set}" "${OUT_DIR:?OUT_DIR is not set}"
CMAKE=${CMAKE:-$(command -v cmake)}
NINJA=${NINJA:-$(command -v ninja)}
ABIS=${ABIS:-arm64-v8a}
JOBS=${JOBS:-$(nproc)}
API=24
VERSION=$(tr -d '[:space:]' < "$ORT_SRC/VERSION_NUMBER")
LLVM=$ANDROID_NDK/toolchains/llvm/prebuilt/linux-x86_64/bin
export PATH=$(dirname "$CMAKE"):$(dirname "$NINJA"):$PATH

# build.py refuses to run as root (containers) without this option.
root_args=()
[ "$(id -u)" -ne 0 ] || root_args=(--allow_running_as_root)

PKG=$BUILD_DIR/aar
rm -rf "$PKG" "$BUILD_DIR/java"
mkdir -p "$PKG/headers" "$BUILD_DIR/java/classes" "$BUILD_DIR/java/jni"

echo "onnxruntime $VERSION: Java API"
find "$ORT_SRC/java/src/main/java" "$ORT_SRC/java/src/main/android" -name '*.java' | sort > "$BUILD_DIR/java/sources.txt"
"$JAVA_HOME/bin/javac" -nowarn --release 8 -h "$BUILD_DIR/java/jni" -d "$BUILD_DIR/java/classes" @"$BUILD_DIR/java/sources.txt"
"$JAVA_HOME/bin/jar" --create --file "$PKG/classes.jar" -C "$BUILD_DIR/java/classes" .

for abi in $ABIS; do
  echo "onnxruntime $VERSION: $abi, $JOBS jobs"
  python3 "$ORT_SRC/tools/ci_build/build.py" --update --build --skip_tests --skip_submodule_sync \
    --config Release --build_dir "$BUILD_DIR/$abi" --cmake_generator Ninja --parallel "$JOBS" \
    --android --android_abi "$abi" --android_api $API --android_ndk_path "$ANDROID_NDK" --android_sdk_path "$ANDROID_NDK" \
    --build_shared_lib --enable_lto --use_nnapi --use_xnnpack --no_telemetry --target onnxruntime "${root_args[@]}"
  mkdir -p "$PKG/jni/$abi"
  so=$BUILD_DIR/$abi/Release/libonnxruntime.so
  # JNI part of the Java API (java/src/main/native).
  case $abi in arm64-v8a) triple=aarch64-linux-android ;; x86_64) triple=x86_64-linux-android ;; *) echo "error: ABI $abi" >&2; exit 1 ;; esac
  "$LLVM/$triple$API-clang" -std=c11 -O2 -fPIC -shared -Wl,-z,max-page-size=16384 -Wl,-soname,libonnxruntime4j_jni.so \
    -I"$BUILD_DIR/java/jni" -I"$ORT_SRC/java/src/main/native" -I"$ORT_SRC/include" -I"$ORT_SRC/include/onnxruntime/core/session" \
    -I"$BUILD_DIR/$abi/Release" -I"$ORT_SRC/orttraining/orttraining/training_api/include" \
    -DUSE_NNAPI=1 -I"$ORT_SRC/include/onnxruntime/core/providers/nnapi" \
    "$ORT_SRC"/java/src/main/native/*.c "$so" -llog -o "$PKG/jni/$abi/libonnxruntime4j_jni.so"
  cp "$so" "$PKG/jni/$abi/libonnxruntime.so"
  "$LLVM/llvm-strip" --strip-unneeded "$PKG/jni/$abi"/*.so
  # Nothing of the uploader may be left in the library.
  if grep -aqE "OneDsTelemetry|Microsoft12Applications6Events|telemetry_HttpClient|events\.data\.microsoft\.com" "$PKG/jni/$abi"/*.so; then
    echo "error: telemetry code found in $abi libraries" >&2; exit 1
  fi
done

cp "$ORT_SRC"/include/onnxruntime/core/session/*.h "$ORT_SRC"/include/onnxruntime/core/session/*.inc \
   "$ORT_SRC"/include/onnxruntime/core/providers/nnapi/nnapi_provider_factory.h \
   "$ORT_SRC"/include/onnxruntime/core/providers/cpu/cpu_provider_factory.h "$PKG/headers/"
cp "$ORT_SRC/LICENSE" "$ORT_SRC/ThirdPartyNotices.txt" "$PKG/"
cat > "$PKG/AndroidManifest.xml" <<EOF
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="ai.onnxruntime">
    <uses-sdk android:minSdkVersion="$API" />
</manifest>
EOF
: > "$PKG/R.txt"

v=$VERSION-notelemetry
m=$OUT_DIR/m2/com/involta/onnxruntime/onnxruntime-android/$v
rm -rf "$OUT_DIR"
mkdir -p "$m"
(cd "$PKG" && "$JAVA_HOME/bin/jar" --create --no-manifest --file "$m/onnxruntime-android-$v.aar" .)
cat > "$m/onnxruntime-android-$v.pom" <<EOF
<project xmlns="http://maven.apache.org/POM/4.0.0">
  <modelVersion>4.0.0</modelVersion>
  <groupId>com.involta.onnxruntime</groupId>
  <artifactId>onnxruntime-android</artifactId>
  <version>$v</version>
  <packaging>aar</packaging>
</project>
EOF
cp -a "$PKG/headers" "$PKG/jni" "$OUT_DIR/"
echo "onnxruntime $VERSION: done"
ls -l "$OUT_DIR"/jni/* "$m"
