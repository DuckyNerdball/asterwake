#!/bin/sh
# build.sh <mesa checkout> <work dir>: the Thor's bundled Turnip (NX_THOR_DRIVER). Mesa at MESA_COMMIT with quickcap.patch (pipeline libraries holding one
# shader half, the step a draw waits on, stop the shader optimizer after 2 rounds; whole pipelines get every round), a KGSL release build tuned for
# Cortex-X3, stripped and zipped with meta.json as <work dir>/turnip-944ddb8-aw.zip.
# Needs ANDROID_NDK_HOME (r28), meson, ninja and bison 3 or newer on PATH. A rebuild does not reproduce the zip byte for byte: put its SHA-256 in build.gradle.
set -eu
MESA_COMMIT=944ddb88a181fdc2b9545e17356b00854f2f2518
src=$1 work=$2 here=$(cd "$(dirname "$0")" && pwd)
bin=$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/$(uname -s | tr '[:upper:]' '[:lower:]')-x86_64/bin
git -C "$src" checkout -q --detach "$MESA_COMMIT"
git -C "$src" apply "$here/quickcap.patch"
mkdir -p "$work/zip"
cat > "$work/cross.ini" <<EOF
[binaries]
ar = '$bin/llvm-ar'
c = ['$bin/aarch64-linux-android34-clang']
cpp = ['$bin/aarch64-linux-android34-clang++', '-fno-exceptions', '-fno-unwind-tables', '-fno-asynchronous-unwind-tables', '-static-libstdc++']
c_ld = 'lld'
cpp_ld = 'lld'
strip = '$bin/llvm-strip'
pkg-config = ['/usr/bin/false']

[host_machine]
system = 'android'
cpu_family = 'aarch64'
cpu = 'armv8'
endian = 'little'
EOF
meson setup "$work/build" "$src" --cross-file="$work/cross.ini" -Dbuildtype=release -Db_lto=false -Dstrip=false -Db_ndebug=true \
  -Dplatforms=android -Dplatform-sdk-version=34 -Dandroid-stub=true -Dandroid-libbacktrace=disabled -Dgallium-drivers= -Dvulkan-drivers=freedreno \
  -Dfreedreno-kmds=kgsl -Dvulkan-beta=true -Dllvm=disabled -Dgles1=disabled -Dgles2=disabled -Dopengl=false -Dglx=disabled -Degl=disabled -Dzstd=disabled \
  -Dexpat=disabled -Dvalgrind=disabled -Dlibunwind=disabled -Dperfetto=false -Dc_args=-mtune=cortex-x3 "-Dcpp_args=-Wno-c++11-narrowing -mtune=cortex-x3"
ninja -C "$work/build" src/freedreno/vulkan/libvulkan_freedreno.so
"$bin/llvm-strip" -o "$work/zip/libvulkan_freedreno.so" "$work/build/src/freedreno/vulkan/libvulkan_freedreno.so"
cp "$here/meta.json" "$work/zip/"
rm -f "$work/turnip-944ddb8-aw.zip"
(cd "$work/zip" && zip -q -X ../turnip-944ddb8-aw.zip libvulkan_freedreno.so meta.json)
shasum -a 256 "$work/turnip-944ddb8-aw.zip"
