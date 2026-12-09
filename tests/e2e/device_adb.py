#!/usr/bin/env python3
"""ADB 设备访问与测试靶场控件快照（确定性回归与开放 API 模型回归共用）。"""

from __future__ import annotations

import re
import shlex
import time
from dataclasses import dataclass

from adb_common import AdbBase, TEST_APP, parse_foreground_package
from flow_benchmark import ObservationSample, WindowState

APP = "com.aiou.agent"
ACCESSIBILITY = f"{APP}/{APP}.service.AiOuAccessibilityService"
ACCESSIBILITY_LABEL = "欧宝画面采集"
TEST_HOME = f"{TEST_APP}/.TestHomeActivity"


class DeviceError(RuntimeError):
    """真机不可用、未解锁或界面读取失败。"""


@dataclass(frozen=True)
class DeviceWindowState:
    package: str
    unlocked: bool
    width: int
    height: int


OBSERVATION_ELEMENT = re.compile(r"^@(\d+)\s+([^:]+):(.*)\((-?\d+),(-?\d+)\)")


def parse_observation_elements(elements_text: str, package: str) -> list[dict]:
    """把开放 API 的 `@编号` 观察文本转换为状态验证图条目（以可见文本为判据）。"""
    elements: list[dict] = []
    for raw in (elements_text or "").splitlines():
        match = OBSERVATION_ELEMENT.match(raw.strip())
        if not match:
            continue
        index, role, label, nx, ny = match.groups()
        elements.append(
            {
                "package": package,
                "resource_id": "",
                "text": label.strip(),
                "role": role.strip(),
                "ref": f"@{index}",
                "nx": int(nx),
                "ny": int(ny),
            }
        )
    return elements


class DeviceAdb(AdbBase):
    def __init__(self, serial: str | None = None):
        super().__init__(serial=serial, error_cls=DeviceError)

    def require_device(self) -> None:
        state = self.run("get-state").strip()
        if state != "device":
            raise DeviceError(f"ADB 设备状态为 {state}，请先连接并授权")

    def installed_version(self, package: str = APP) -> str:
        output = self.shell_text(f"dumpsys package {package}")
        match = re.search(r"versionName=(\S+)", output)
        return match.group(1) if match else "unknown"

    def ensure_test_app(self) -> None:
        if not self.shell_text(f"pm path {TEST_APP}").startswith("package:"):
            raise DeviceError("测试 App 未安装，请先运行 ./src/gradlew -p src :testapp:installDebug")
        self.shell(f"pm grant {TEST_APP} android.permission.CAMERA", check=False)

    def start_test_app(self) -> None:
        self.shell(f"am force-stop {TEST_APP}", check=False)
        time.sleep(0.3)
        self.shell(f"am start -W -n {TEST_HOME}")
        for _ in range(10):
            if self.current_package() == TEST_APP:
                return
            time.sleep(0.3)
        raise DeviceError("测试 App 未能进入前台")

    @staticmethod
    def _parse_unlocked(power: str, window: str) -> bool | None:
        wakefulness = re.search(r"mWakefulness=(\w+)", power)
        keyguard = re.search(r"isKeyguardShowing=(true|false)", window)
        if wakefulness is None or keyguard is None:
            return None
        return wakefulness.group(1) == "Awake" and keyguard.group(1) == "false"

    @staticmethod
    def _parse_screen_size(window: str) -> tuple[int, int] | None:
        size = re.search(r"\bcur=(\d+)x(\d+)", window)
        return (int(size.group(1)), int(size.group(2))) if size else None

    def is_unlocked(self) -> bool:
        power = self.shell_text("dumpsys power")
        window = self.shell_text("dumpsys window")
        return bool(self._parse_unlocked(power, window))

    def screen_state(self) -> DeviceWindowState:
        power = self.shell_text("dumpsys power")
        window = self.shell_text("dumpsys window")
        size = self._parse_screen_size(window)
        unlocked = self._parse_unlocked(power, window)
        if unlocked is None or size is None:
            raise DeviceError("无法从 dumpsys 解析锁屏或屏幕几何")
        return DeviceWindowState(
            package=parse_foreground_package(window),
            unlocked=unlocked,
            width=size[0],
            height=size[1],
        )

    def accessibility_enabled(self) -> bool:
        services = self.shell_text("settings get secure enabled_accessibility_services")
        return ACCESSIBILITY in services.split(":")

    def accessibility_bound(self) -> bool:
        return ACCESSIBILITY_LABEL in self.shell_text("dumpsys accessibility")

    def rebind_accessibility(self) -> None:
        services = self.shell_text("settings get secure enabled_accessibility_services")
        enabled = [item for item in services.split(":") if item]
        if ACCESSIBILITY not in enabled:
            enabled.append(ACCESSIBILITY)
        without = ":".join(item for item in enabled if item != ACCESSIBILITY)
        self.shell(f"settings put secure enabled_accessibility_services {shlex.quote(without)}")
        time.sleep(0.5)
        self.shell(
            "settings put secure enabled_accessibility_services "
            + shlex.quote(":".join(enabled))
        )
        self.shell("settings put secure accessibility_enabled 1")
        for _ in range(10):
            time.sleep(0.5)
            if self.accessibility_bound():
                return
        raise DeviceError("无障碍服务仍未绑定，请在系统设置中手动关闭再开启「欧宝画面采集」")

    def ensure_accessibility(self) -> None:
        if not self.accessibility_enabled() or not self.accessibility_bound():
            self.rebind_accessibility()

    def input_text(self, text: str) -> None:
        if not text:
            return
        package = self.current_package()
        if package != TEST_APP:
            raise DeviceError(f"拒绝向 {package} 输入文字，仅测试 App 允许输入")
        self.send_testapp_text(text)

    def back(self) -> None:
        self.keyevent("KEYCODE_BACK")

    def home(self) -> None:
        self.keyevent("KEYCODE_HOME")

class DeviceWindowSampler:
    """为声明式状态验证图采集测试靶场活动窗口状态。

    快照走端侧开放 API，避免 `uiautomator dump` 的 UiAutomation 抢占无障碍窗口。
    """

    def __init__(self, adb: DeviceAdb, api):
        self.adb = adb
        self.api = api

    def prepare(self) -> None:
        self.adb.require_device()
        state = self.adb.screen_state()
        if not state.unlocked:
            raise DeviceError("手机未解锁，请先解锁并保持亮屏")
        self.adb.ensure_test_app()
        self.adb.ensure_accessibility()
        self.adb.home()
        time.sleep(0.5)
        self.adb.start_test_app()
        time.sleep(2.5)

    def sample(self) -> ObservationSample:
        body = self.api.observation()
        package = str(body.get("foreground_package") or "")
        elements = parse_observation_elements(str(body.get("elements") or ""), package)
        return ObservationSample(
            state=WindowState(
                package=package,
                unlocked=not bool(body.get("locked", False)),
                width=int(body.get("width") or 0),
                height=int(body.get("height") or 0),
            ),
            elements=elements,
        )
