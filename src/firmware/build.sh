#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/hid_bridge"

if ! command -v arduino-cli >/dev/null 2>&1; then
  echo "缺少 arduino-cli。安装 arduino-cli 和 esp32:esp32@4.0.0。" >&2
  exit 1
fi

# Modes:
#   default          16MB + OPI PSRAM + ENABLE_VOICE=1 + wake models (unchanged)
#   --generic-4m     4MB + PSRAM disabled + ENABLE_VOICE=0, partitions_4m.csv,
#                    no wake-model packing (mic-less factory generic image)
# BUILD_GENERIC_4M=1 is the env equivalent of --generic-4m.
generic_4m="${BUILD_GENERIC_4M:-0}"
download=()
while [[ $# -gt 0 ]]; do
  case "$1" in
    --download-models) download=(--download) ;;
    --generic-4m) generic_4m=1 ;;
    *)
      echo "Usage: $0 [--download-models] [--generic-4m]" >&2
      exit 2
      ;;
  esac
  shift
done
if [[ "$generic_4m" != 0 && "$generic_4m" != 1 ]]; then
  echo "BUILD_GENERIC_4M 只能为 0 或 1。" >&2
  exit 2
fi
if [[ "$generic_4m" == 1 && ${#download[@]} -gt 0 ]]; then
  echo "无麦通用 4MB 模式不打包唤醒模型，不能与 --download-models 同时使用。" >&2
  exit 2
fi

ENABLE_WIFI_DEBUG="${ENABLE_WIFI_DEBUG:-0}"
if [[ "$ENABLE_WIFI_DEBUG" != 0 && "$ENABLE_WIFI_DEBUG" != 1 ]]; then
  echo "ENABLE_WIFI_DEBUG 只能为 0 或 1。" >&2
  exit 2
fi
if [[ "$ENABLE_WIFI_DEBUG" == 1 && ! -f secrets.h ]]; then
  echo "Wi-Fi 调试需要填写本地 secrets.h。" >&2
  exit 1
fi

if [[ "$generic_4m" == 1 ]]; then
  FQBN="${FQBN:-esp32:esp32:esp32s3:USBMode=default,CDCOnBoot=cdc,FlashSize=4M,PSRAM=disabled,PartitionScheme=custom}"
  output="${BUILD_OUTPUT:-build/unified_4m}"
  DEFS="-DENABLE_WIFI_DEBUG=$ENABLE_WIFI_DEBUG -DENABLE_VOICE=0"
  # esp32:esp32@4.0.0 prebuild hook copies the sketch partitions.csv last,
  # so the 4MB table must be swapped in for the compile and restored after.
  partitions_backup="$(mktemp)"
  restore_partitions() {
    cp -f "$partitions_backup" partitions.csv
    rm -f "$partitions_backup"
  }
  trap restore_partitions EXIT
  cp -f partitions.csv "$partitions_backup"
  cp -f partitions_4m.csv partitions.csv
  arduino-cli compile -b "$FQBN" --build-property "compiler.cpp.extra_flags=$DEFS" \
    --output-dir "$output" .
  echo "无麦通用 4MB 镜像: $output （跳过唤醒模型打包）" >&2
  exit 0
fi

FQBN="${FQBN:-esp32:esp32:esp32s3:USBMode=default,CDCOnBoot=cdc,FlashSize=16M,PSRAM=opi,PartitionScheme=custom}"
output=build/unified
DEFS="-DENABLE_WIFI_DEBUG=$ENABLE_WIFI_DEBUG -DENABLE_VOICE=1"

arduino-cli compile -b "$FQBN" --build-property "compiler.cpp.extra_flags=$DEFS" \
  --output-dir "$output" .

python3 ../../../scripts/pack_wake_models.py --cache build/wake_models --build "$output" \
  ${download[@]+"${download[@]}"}
