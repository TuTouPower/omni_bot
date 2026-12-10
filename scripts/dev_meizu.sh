#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
VARIANT="${1:-standalone}"

case "$VARIANT" in
  standalone)
    APK_PATH="$ROOT_DIR/src/app/build/outputs/apk/standalone/debug/app-standalone-debug.apk"
    ASSEMBLE_TASK="assembleStandaloneDebug"
    LAUNCHER="com.aiou.agent/.ui.MainActivity"
    ;;
  bridge)
    APK_PATH="$ROOT_DIR/src/app/build/outputs/apk/bridge/debug/app-bridge-debug.apk"
    ASSEMBLE_TASK="assembleBridgeDebug"
    LAUNCHER="com.aiou.agent/.ui.BridgeHomeActivity"
    ;;
  *)
    echo "未知变体：$VARIANT（可选 standalone | bridge）"
    exit 2
    ;;
esac

if ! adb get-state >/dev/null 2>&1; then
  echo "请通过 USB 或无线 ADB 连接一台已授权的安卓设备。"
  exit 1
fi

if [ ! -f "$APK_PATH" ]; then
  echo "请先运行 ./src/gradlew -p src :app:$ASSEMBLE_TASK 构建 $VARIANT Debug APK。"
  exit 1
fi

if ! install_result=$(adb install -r "$APK_PATH" 2>&1); then
  echo "$install_result" >&2
  if [[ "$install_result" == *INSTALL_FAILED_USER_RESTRICTED* ]]; then
    echo "系统拒绝安装。请在手机上检查开发者选项的安装权限，并确认安装提示。" >&2
  fi
  exit 1
fi

echo "$install_result"
adb shell am start -n "$LAUNCHER"
