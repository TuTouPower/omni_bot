#!/usr/bin/env bash
# 真机安装口径（t0186 后续）：干净 release 构建 -> debug keystore 签名 ->
# 绝对路径覆盖安装到全部已授权设备 -> speed-profile 编译并复验 dexopt 状态。
# 背景：Gradle 只产 DEX 字节码，adb install 默认 run-from-apk（不生成机器码）；
# debuggable 包即便执行 cmd compile 也封顶 verify；release 包须先编译后安装才可 AOT。
# 另注意：增量构建残留可导致设备运行旧代码，安装前清 build 并用绝对路径，装后以路由响应复验。
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT_DIR"

export JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home}"
export ANDROID_HOME="${ANDROID_HOME:-/opt/homebrew/share/android-commandlinetools}"
BUILD_TOOLS="$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)"
KEYSTORE="${HOME}/.android/debug.keystore"
RELEASE_DIR="src/app/build/outputs/apk/standalone/release"
SIGNED_APK="$(mktemp -d)/app-standalone-release-signed.apk"

rm -rf "$RELEASE_DIR"
./src/gradlew -p src :app:assembleStandaloneRelease --console=plain

if [ -f "$KEYSTORE" ]; then
  "$BUILD_TOOLS/apksigner" sign \
    --ks "$KEYSTORE" --ks-pass pass:android --key-pass pass:android \
    --out "$SIGNED_APK" "$RELEASE_DIR/app-standalone-release-unsigned.apk"
  APK="$SIGNED_APK"
else
  echo "未找到 debug keystore，改用 debug 包（不可 AOT，仅可安装）" >&2
  ./src/gradlew -p src :app:assembleStandaloneDebug --console=plain >/dev/null
  APK="$ROOT_DIR/src/app/build/outputs/apk/standalone/debug/app-standalone-debug.apk"
fi

seen_serialnos=" "
for serial in $(adb devices | awk 'NR>1 && $2=="device" {print $1}'); do
  # 同一设备可能同时以 IP 串号与 _adb-tls-connect 串号出现，按硬件序列号去重
  device_no="$(adb -s "$serial" shell getprop ro.serialno | tr -d '\r')"
  case "$seen_serialnos" in
    *" $device_no "*) echo "跳过重复通道 $serial ($device_no)"; continue ;;
  esac
  seen_serialnos="${seen_serialnos}${device_no} "
  model="$(adb -s "$serial" shell getprop ro.product.model | tr -d '\r')"
  echo "=== $serial ($model) ==="
  adb -s "$serial" install -r --no-incremental "$APK" | tail -1
  adb -s "$serial" shell am force-stop com.obot.app || true
  adb -s "$serial" shell am start -n com.obot.app/.ui.MainActivity >/dev/null || true
  sleep 2
  adb -s "$serial" shell cmd package compile -m speed-profile com.obot.app >/dev/null || true
  status="$(adb -s "$serial" shell dumpsys package dexopt 2>/dev/null | grep -A2 '^\s*\[com.obot.app\]' | grep -o 'status=[a-z-]*' | head -1)"
  case "$status" in
    status=speed-profile|status=speed)
      echo "dexopt: $status"
      ;;
    *)
      echo "speed-profile 未生效（当前 ${status}），改用 speed 全量编译"
      adb -s "$serial" shell cmd package compile -m speed com.obot.app >/dev/null || true
      adb -s "$serial" shell dumpsys package dexopt 2>/dev/null | grep -A2 '^\s*\[com.obot.app\]' | grep -o 'status=[a-z-]*' | head -1
      ;;
  esac
done
