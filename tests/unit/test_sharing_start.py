from unittest.mock import Mock

import pytest

from e2e_agent import Adb, E2EError


def sharing_button(label, enabled="true"):
    return (
        '<hierarchy><node package="com.aiou.agent" resource-id="com.aiou.agent:id/btnShare" '
        f'text="{label}" enabled="{enabled}" clickable="true" bounds="[20,200][120,260]" /></hierarchy>'
    )


def test_adb_starts_sharing_through_enabled_app_button():
    adb = Adb()
    adb.shell = Mock()
    adb.current_package = Mock(return_value="com.aiou.agent")
    adb.shell_text = Mock(return_value=sharing_button("开始共享画面"))

    adb.start_sharing()

    assert adb.shell.call_args_list[0].args[0].startswith("am start -W -n ")
    dump_command = adb.shell_text.call_args.args[0]
    assert "uiautomator dump" in dump_command
    assert "cat " in dump_command
    assert adb.shell.call_args_list[-1].args == ("input tap 70 230",)


def test_adb_leaves_active_sharing_running():
    adb = Adb()
    adb.shell = Mock()
    adb.current_package = Mock(return_value="com.aiou.agent")
    adb.shell_text = Mock(return_value=sharing_button("停止共享"))

    adb.start_sharing()

    assert adb.shell.call_count == 1


@pytest.mark.parametrize("xml", [
    sharing_button("开始共享画面", enabled="false"),
    sharing_button("开始共享画面").replace('package="com.aiou.agent"', 'package="unrelated.app"'),
    sharing_button("开始共享画面").replace('clickable="true"', 'clickable="false"'),
    sharing_button("开始共享画面").replace("[20,200][120,260]", "[20,200][20,260]"),
    "<hierarchy/>",
    "not XML",
])
def test_adb_rejects_unavailable_share_control(xml):
    adb = Adb()
    adb.shell = Mock()
    adb.current_package = Mock(return_value="com.aiou.agent")
    adb.shell_text = Mock(return_value=xml)

    with pytest.raises(E2EError, match="开始共享"):
        adb.start_sharing()

    assert adb.shell.call_count == 1


def test_adb_refuses_to_tap_after_foreground_switch():
    adb = Adb()
    adb.shell = Mock()
    adb.current_package = Mock(return_value="unrelated.app")
    adb.shell_text = Mock(return_value=sharing_button("开始共享画面"))

    with pytest.raises(E2EError, match="开始共享"):
        adb.start_sharing()

    assert adb.shell.call_count == 1


def debug_sheet_sharing_button(label, enabled="true"):
    return (
        '<hierarchy><node package="com.aiou.agent" resource-id="com.aiou.agent:id/btnDebugMacShare" '
        f'text="{label}" enabled="{enabled}" clickable="true" bounds="[40,600][340,676]" /></hierarchy>'
    )


def test_adb_opens_debug_share_sheet_and_taps_debug_mac_share_button():
    adb = Adb()
    adb.shell = Mock()
    adb.current_package = Mock(return_value="com.aiou.agent")
    adb.shell_text = Mock(return_value=debug_sheet_sharing_button("共享画面至电脑"))

    adb.start_sharing()

    assert "--ez open_debug_share true" in adb.shell.call_args_list[0].args[0]
    assert adb.shell.call_args_list[-1].args == ("input tap 190 638",)


def test_adb_leaves_active_debug_sheet_sharing_running():
    adb = Adb()
    adb.shell = Mock()
    adb.current_package = Mock(return_value="com.aiou.agent")
    adb.shell_text = Mock(return_value=debug_sheet_sharing_button("停止共享画面"))

    adb.start_sharing()

    assert adb.shell.call_count == 1
