#!/usr/bin/env bash
# Rebuilds the OpenVPN binaries in vpnLib/src/main/{jniLibs,assets} from source.
#
# Usage: ANDROID_HOME=/path/to/sdk vpnLib/native/build-native.sh [work-dir]
#
# Needs git, cmake, ninja and the NDK version below
# (sdkmanager "ndk;30.0.14904198").
set -euo pipefail

ICS_OPENVPN_REPO=https://github.com/schwabe/ics-openvpn
ICS_OPENVPN_COMMIT=69f3336676a710d048845df11fddc67ced58645a
NDK_VERSION=30.0.14904198
MIN_SDK=26
ABIS=(arm64-v8a armeabi-v7a x86 x86_64)

here="$(cd "$(dirname "$0")" && pwd)"
out="$here/../src/main"
work="$(mkdir -p "${1:-$here/build}" && cd "${1:-$here/build}" && pwd)"
ndk="${ANDROID_HOME:?set ANDROID_HOME to your Android SDK}/ndk/$NDK_VERSION"
[ -d "$ndk" ] || { echo "NDK $NDK_VERSION is not installed in $ANDROID_HOME" >&2; exit 1; }

src="$work/ics-openvpn"
if [ ! -d "$src/.git" ]; then
    git init -q "$src"
    git -C "$src" remote add origin "$ICS_OPENVPN_REPO"
fi
git -C "$src" fetch -q --depth 1 origin "$ICS_OPENVPN_COMMIT"
git -C "$src" checkout -q FETCH_HEAD
git -C "$src" submodule update --init --depth 1

for abi in "${ABIS[@]}"; do
    # The word "skeleton" in this path is how the upstream CMake file knows to
    # leave out the OpenVPN 3 core, which OpenCloak does not use.
    build="$work/build/intermediates/cmake/skeleton/$abi"
    cmake -S "$src/main/src/main/cpp" -B "$build" -G Ninja \
        -DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake" \
        -DCMAKE_BUILD_TYPE=Release \
        -DCMAKE_POLICY_VERSION_MINIMUM=3.5 \
        -DCMAKE_LIBRARY_OUTPUT_DIRECTORY="$build/out/" \
        -DCMAKE_RUNTIME_OUTPUT_DIRECTORY="$build/out/" \
        -DANDROID_ABI="$abi" \
        -DANDROID_PLATFORM="android-$MIN_SDK"
    cmake --build "$build" --target openvpn ovpnutil libovpnexec.so "pie_openvpn.$abi"

    mkdir -p "$out/jniLibs/$abi" "$out/assets"
    strip="$(echo "$ndk"/toolchains/llvm/prebuilt/*/bin/llvm-strip)"
    for lib in libopenvpn.so libovpnutil.so libovpnexec.so; do
        "$strip" --strip-unneeded "$build/out/$lib" -o "$out/jniLibs/$abi/$lib"
    done
    "$strip" --strip-unneeded "$build/out/pie_openvpn.$abi" -o "$out/assets/pie_openvpn.$abi"
done

# 64-bit libraries must be aligned for 16 KB memory pages.
readelf="$(echo "$ndk"/toolchains/llvm/prebuilt/*/bin/llvm-readelf)"
for file in "$out"/jniLibs/{arm64-v8a,x86_64}/*.so; do
    if "$readelf" -lW "$file" | awk '$1 == "LOAD" { print $NF }' | grep -qv '^0x4000$'; then
        echo "$file is not 16 KB aligned" >&2
        exit 1
    fi
done
echo "Done: OpenVPN binaries updated in $out"
