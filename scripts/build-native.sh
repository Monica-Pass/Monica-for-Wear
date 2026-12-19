#!/usr/bin/env bash
# Bash equivalent of build-native.ps1 for Linux/macOS hosts, including GitHub Actions.
# Builds the Wear JNI cdylib for every shipped ABI into app/src/main/jniLibs.
set -euo pipefail

wear_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
targets=("${@:-}")
if [ -z "${targets[0]:-}" ]; then
  targets=(armv7-linux-androideabi aarch64-linux-android i686-linux-android x86_64-linux-android)
fi

export CARGO_HOME="$wear_root/native/.cargo-home"
export CARGO_TARGET_DIR="$wear_root/native/target"
export TEMP="$wear_root/.local/tmp"
export TMP="$TEMP"
mkdir -p "$TEMP"

# Keep parity with build-native.ps1, which pins NDK 28.2.13676358 on the Windows host.
wear_ndk_version="28.2.13676358"
wear_ndk="${ANDROID_NDK_HOME:-${ANDROID_NDK_LATEST_HOME:-}}"
if [ -z "$wear_ndk" ]; then
  for wear_sdk in "${ANDROID_HOME:-}" "${ANDROID_SDK_ROOT:-}"; do
    if [ -n "$wear_sdk" ] && [ -d "$wear_sdk/ndk/$wear_ndk_version" ]; then
      wear_ndk="$wear_sdk/ndk/$wear_ndk_version"
      break
    fi
  done
fi
if [ -z "$wear_ndk" ]; then
  for wear_sdk in "${ANDROID_HOME:-}" "${ANDROID_SDK_ROOT:-}"; do
    if [ -n "$wear_sdk" ] && [ -d "$wear_sdk/ndk" ]; then
      wear_ndk="$(ls -d "$wear_sdk"/ndk/*/ 2>/dev/null | sort -V | tail -n 1)"
      wear_ndk="${wear_ndk%/}"
      break
    fi
  done
fi
if [ -z "$wear_ndk" ] || [ ! -d "$wear_ndk" ]; then
  echo "error: Android NDK not found. Set ANDROID_NDK_HOME to the NDK that provides the clang wrappers." >&2
  exit 1
fi

case "$(uname -s)" in
  Darwin) wear_host_tag="darwin-x86_64" ;;
  *) wear_host_tag="linux-x86_64" ;;
esac
wear_toolchain="$wear_ndk/toolchains/llvm/prebuilt/$wear_host_tag/bin"
if [ ! -d "$wear_toolchain" ]; then
  echo "error: NDK toolchain not found at $wear_toolchain" >&2
  exit 1
fi

for wear_target in "${targets[@]}"; do
  clang_target="$wear_target"
  case "$wear_target" in
    armv7-linux-androideabi) wear_abi="armeabi-v7a"; clang_target="armv7a-linux-androideabi" ;;
    aarch64-linux-android) wear_abi="arm64-v8a" ;;
    i686-linux-android) wear_abi="x86" ;;
    x86_64-linux-android) wear_abi="x86_64" ;;
    *) echo "error: unsupported target $wear_target" >&2; exit 1 ;;
  esac

  wear_compiler="$wear_toolchain/${clang_target}30-clang"
  if [ ! -x "$wear_compiler" ]; then
    echo "error: missing NDK compiler $wear_compiler" >&2
    exit 1
  fi

  wear_env_name="CARGO_TARGET_$(echo "$wear_target" | tr 'a-z-' 'A-Z_')_LINKER"
  export "${wear_env_name}=$wear_compiler"

  echo "Building $wear_target for $wear_abi"
  cargo build --manifest-path "$wear_root/native/bridge/Cargo.toml" --target "$wear_target" --release

  wear_output="$wear_root/app/src/main/jniLibs/$wear_abi"
  mkdir -p "$wear_output"
  cp "$CARGO_TARGET_DIR/$wear_target/release/libmonica_wear_sync.so" "$wear_output/libmonica_wear_sync.so"
  echo "Staged $wear_output/libmonica_wear_sync.so"
done
