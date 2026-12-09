import subprocess

import adb_common
import device_adb
import hid_client
import test_testapp


def test_load_properties_is_the_only_property_parser(tmp_path):
    props_file = tmp_path / "src" / "local.properties"
    props_file.parent.mkdir(parents=True)
    props_file.write_text(
        "# comment\n"
        "hid.host=127.0.0.1\n"
        "hid.port=7209\n"
        "hid.token=secret-hid\n",
        encoding="utf-8",
    )

    assert hid_client.load_properties(tmp_path) == {
        "hid.host": "127.0.0.1",
        "hid.port": "7209",
        "hid.token": "secret-hid",
    }


def test_parse_foreground_package_handles_focus_and_garbage():
    assert (
        adb_common.parse_foreground_package(
            "mFocusedApp=AppWindowToken{abc u0 com.aiou.testapp/.FormActivity}\n"
        )
        == "com.aiou.testapp"
    )
    assert adb_common.parse_foreground_package("unrelated output") == "unknown"


def test_parse_observation_elements_keeps_exact_visible_text():
    from device_adb import parse_observation_elements

    elements = parse_observation_elements(
        "[顶栏]\n@1 文本:欧宝测试 App(500,49)\n@2 输入框:你好，测试(500,420)\n[内容区]\n@3 可点:打开列表页(500,203)",
        "com.aiou.testapp",
    )

    assert [item["text"] for item in elements] == ["欧宝测试 App", "你好，测试", "打开列表页"]
    assert [item["role"] for item in elements] == ["文本", "输入框", "可点"]
    assert all(item["resource_id"] == "" for item in elements)
    assert elements[1]["nx"] == 500 and elements[1]["ny"] == 420


def test_device_adb_and_testapp_share_adb_common_layer(monkeypatch):
    assert issubclass(device_adb.DeviceAdb, adb_common.AdbBase)

    calls = []

    def fake_run(cmd, capture_output=True, text=True, timeout=30):
        calls.append(cmd)
        if "dumpsys window" in cmd[-1]:
            return subprocess.CompletedProcess(
                cmd, 0, "mCurrentFocus=Window{1 u0 com.aiou.testapp/.FormActivity}\n", ""
            )
        return subprocess.CompletedProcess(cmd, 0, "ok\n", "")

    monkeypatch.setattr(adb_common.subprocess, "run", fake_run)

    device = device_adb.DeviceAdb(serial="SER-1")
    assert device.current_package() == "com.aiou.testapp"
    device.input_text("你好 world")
    device.tap_pixel(120, 340)
    device.swipe_pixel(10, 20, 30, 40, 250)
    device.keyevent("KEYCODE_BACK")
    device.back()

    ui = test_testapp.Ui(device)
    node = test_testapp.Node("按钮", "android.widget.Button", (100, 200, 300, 400), True)
    ui.tap_node(node)
    ui.find = lambda text, contains=False, timeout=0: node
    ui.long_press("按钮", ms=700)
    ui.swipe_node("按钮", -50, 10, ms=300)

    expected_broadcast = (
        "am broadcast -a com.aiou.testapp.action.SET_TEXT "
        "-n com.aiou.testapp/.TestTextReceiver --es text '你好 world'"
    )
    shell_cmds = [cmd[-1] for cmd in calls if "shell" in cmd]
    assert shell_cmds.count(expected_broadcast) == 1
    assert "input tap 120 340" in shell_cmds
    assert "input swipe 10 20 30 40 250" in shell_cmds
    assert "input keyevent KEYCODE_BACK" in shell_cmds
    assert "input keyevent KEYCODE_BACK" in shell_cmds
    assert "input tap 200 300" in shell_cmds
    assert "input swipe 200 300 200 300 700" in shell_cmds
    assert "input swipe 200 300 150 310 300" in shell_cmds
    assert any(cmd[1:3] == ["-s", "SER-1"] for cmd in calls)


def test_device_adb_input_text_only_targets_test_app(monkeypatch):
    import pytest

    device = device_adb.DeviceAdb(serial="unit")
    sent = []
    monkeypatch.setattr(device, "send_testapp_text", sent.append)
    monkeypatch.setattr(device, "current_package", lambda: "com.example.other")
    with pytest.raises(device_adb.DeviceError, match="仅测试 App 允许输入"):
        device.input_text("hello")
    assert sent == []

    monkeypatch.setattr(device, "current_package", lambda: device_adb.TEST_APP)
    device.input_text("hello")
    assert sent == ["hello"]
