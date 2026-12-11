"""t0146：用户零安装 Skill 包与三平台发现脚本契约（simulate 同构、mock 探活、文档同步）。"""
import json
import re
import shutil
import socket
import subprocess
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[2]
USER_SKILL_DIR = ROOT / "assets/user_skill/obot"
REPO_SKILL = ROOT / ".repo_template/skills/obot-api/SKILL.md"
EXPECTED_FIELDS = {
    "device_id", "device_name", "device_group", "base_url", "edition",
    "busy", "peripheral_link", "board_name", "discovery_source",
}


def run_script(args, env_extra=None):
    import os

    env = dict(os.environ)
    if env_extra:
        env.update(env_extra)
    return subprocess.run(args, capture_output=True, text=True, timeout=120, env=env)


def test_simulate_outputs_are_isomorphic():
    py_out = run_script(["python3", str(USER_SKILL_DIR / "scripts/find_devices.py"), "--simulate"])
    assert py_out.returncode == 0, py_out.stderr
    py_devices = json.loads(py_out.stdout)

    sh_out = run_script(["bash", str(USER_SKILL_DIR / "scripts/find_devices.sh"), "--simulate"])
    assert sh_out.returncode == 0, sh_out.stderr
    sh_devices = json.loads(sh_out.stdout)

    assert {frozenset(d) for d in py_devices} == {frozenset(d) for d in sh_devices}
    for device in py_devices + sh_devices:
        assert set(device) == EXPECTED_FIELDS
        assert device["discovery_source"] == "simulate"
        # bridge 变体已删除（t0182），simulate 样本 edition 必须与真机恒定值一致。
        assert device["edition"] == "standalone"


def test_ps1_static_contract_without_pwsh(tmp_path):
    ps1_path = USER_SKILL_DIR / "scripts/find_devices.ps1"
    ps1 = ps1_path.read_text(encoding="utf-8")
    for token in ["HttpClient", "Simulate", "discovery_source", "device_id", "board_name", "/v1/health", "5353"]:
        assert token in ps1, token
    assert 'edition = "standalone"' in ps1
    assert 'edition = "bridge"' not in ps1
    assert "Import-Module" not in ps1
    assert "Invoke-WebRequest" not in ps1
    # 输出恒数组：禁止管道形式 ConvertTo-Json（单设备裸对象/零设备无输出），走 -InputObject 数组转换
    assert "| ConvertTo-Json" not in ps1
    assert "ConvertTo-Json -InputObject" in ps1
    if shutil.which("pwsh"):
        parse = run_script([
            "pwsh", "-NoProfile", "-Command",
            "$e = $null; [void][System.Management.Automation.Language.Parser]::ParseFile("
            f"'{ps1_path}', [ref]$null, [ref]$e); if ($e) {{ $e | ForEach-Object {{ $_.Message }}; exit 1 }}",
        ])
        assert parse.returncode == 0, parse.stdout + parse.stderr
        out = run_script(["pwsh", "-NoProfile", "-File", str(ps1_path), "-Simulate"])
        assert out.returncode == 0, out.stderr
        devices = json.loads(out.stdout)
        assert isinstance(devices, list)
        assert all(set(d) == EXPECTED_FIELDS for d in devices)
        # 单设备实探活必须输出 JSON 数组（f0002 回归锁）
        port = _free_port()
        server = _start_mock(port, MOCK_PAYLOADS[0])
        try:
            probe = run_script([
                "pwsh", "-NoProfile", "-File", str(ps1_path),
                "-Subnet", "127.0.0.0/24", "-Port", str(port),
                "-TimeoutMs", "300", "-Cache", str(tmp_path / "ps1_devices.json"),
            ])
            assert probe.returncode == 0, probe.stderr
            found = json.loads(probe.stdout)
            assert isinstance(found, list), probe.stdout
            assert {d["device_id"] for d in found} == {"mock-dev-001"}
            assert all(set(d) == EXPECTED_FIELDS for d in found)
        finally:
            _stop_mock(server)


def _free_port():
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        return sock.getsockname()[1]


def _health_handler(payload):
    class Handler(BaseHTTPRequestHandler):
        def do_GET(self):
            if self.path != "/v1/health":
                self.send_response(404)
                self.end_headers()
                return
            body = json.dumps(payload).encode()
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

        def log_message(self, *args):
            pass

    return Handler


MOCK_PAYLOADS = [
    {
        "ok": True, "service": "obot-open-api", "device_id": "mock-dev-001",
        "device_name": "MEIZU20-0001", "device_group": "A", "edition": "standalone",
        "busy": False, "peripheral_link": "ble_gatt", "board_name": "AI Fei-5B1249",
    },
    {
        "ok": True, "service": "obot-open-api", "device_id": "mock-dev-002",
        "device_name": "MEIZU20-0002", "device_group": "B", "edition": "standalone",
        "busy": True, "peripheral_link": "usb_cdc", "board_name": "AI Fei-5B1250",
    },
]


def _start_mock(port, payload):
    # macOS loopback 仅绑定 127.0.0.1（127.0.0.2 需特权别名），双设备逐轮同端口启动；
    # 每轮断言单设备探活解析，第二轮缓存合并后断言双设备齐存。
    server = ThreadingHTTPServer(("127.0.0.1", port), _health_handler(payload))
    threading.Thread(target=server.serve_forever, daemon=True).start()
    return server


def _stop_mock(server):
    server.shutdown()
    server.server_close()


def test_py_discovers_two_mock_devices_via_subnet_probe(tmp_path):
    port = _free_port()
    cache = tmp_path / "devices.json"
    discovered = {}
    for payload in MOCK_PAYLOADS:
        server = _start_mock(port, payload)
        try:
            out = run_script([
                "python3", str(USER_SKILL_DIR / "scripts/find_devices.py"),
                "--subnet", "127.0.0.0/24", "--port", str(port),
                "--timeout-ms", "300", "--cache", str(cache),
            ], env_extra={"HOME": str(tmp_path)})
            assert out.returncode == 0, out.stderr
            devices = json.loads(out.stdout)
            assert all(set(d) == EXPECTED_FIELDS for d in devices)
            for device in devices:
                discovered[device["device_id"]] = device
        finally:
            _stop_mock(server)
    by_id = discovered
    assert set(by_id) == {"mock-dev-001", "mock-dev-002"}
    assert by_id["mock-dev-001"]["board_name"] == "AI Fei-5B1249"
    assert by_id["mock-dev-002"]["board_name"] == "AI Fei-5B1250"
    assert by_id["mock-dev-002"]["busy"] is True
    cached = json.loads(cache.read_text(encoding="utf-8"))
    assert {d["device_id"] for d in cached} == {"mock-dev-001", "mock-dev-002"}


def test_sh_discovers_two_mock_devices_via_subnet_probe(tmp_path):
    port = _free_port()
    discovered = {}
    for payload in MOCK_PAYLOADS:
        server = _start_mock(port, payload)
        try:
            cache = tmp_path / "devices.json"
            out = run_script([
                "bash", str(USER_SKILL_DIR / "scripts/find_devices.sh"),
                "--subnet", "127.0.0.0/24", "--port", str(port),
                "--timeout-ms", "300", "--cache", str(cache),
            ], env_extra={"HOME": str(tmp_path)})
            assert out.returncode == 0, out.stderr
            devices = json.loads(out.stdout)
            assert all(set(d) == EXPECTED_FIELDS for d in devices)
            for device in devices:
                discovered[device["device_id"]] = device
        finally:
            _stop_mock(server)
    by_id = discovered
    assert set(by_id) == {"mock-dev-001", "mock-dev-002"}, discovered
    assert by_id["mock-dev-001"]["board_name"] == "AI Fei-5B1249"
    assert by_id["mock-dev-002"]["device_group"] == "B"


def _strip_front_matter(text):
    if text.startswith("---\n"):
        end = text.find("\n---\n", 4)
        assert end > 0
        return text[end + 5:]
    return text


def test_user_skill_sync_and_zero_install_contract():
    user = (USER_SKILL_DIR / "SKILL.md").read_text(encoding="utf-8")
    repo = REPO_SKILL.read_text(encoding="utf-8")

    assert "disable-model-invocation: true" in repo
    assert "disable-model-invocation" not in user
    assert _strip_front_matter(user) == _strip_front_matter(repo)

    for doc in (user, repo):
        assert "Bearer" not in doc
        assert "连接码" not in doc

    # 风险开关三步规则齐全且同段有序（对话确认 -> PATCH -> GET 回读），删确认步即红
    for token in ["risk_guard_enabled", "PATCH /v1/settings", "GET /v1/settings"]:
        assert token in user, token
    risk_start = user.index("风险安全红线")
    risk_segment = user[risk_start:user.index("\n## ", risk_start)]
    assert "在对话中" in risk_segment and "明确同意" in risk_segment
    patch_pos = risk_segment.index("PATCH /v1/settings")
    get_pos = risk_segment.index("GET /v1/settings", patch_pos)
    assert "回读确认" in risk_segment[get_pos:get_pos + 40]
    # 语义邻接：PATCH 调用前必须对话确认（「PATCH … 前必须在对话中 … 明确同意」同句），
    # 确认步错位到 PATCH 调用之后即红（t0146_gen_f0007）
    confirm_stmt = risk_segment[patch_pos:risk_segment.index("。", patch_pos)]
    assert "前必须在对话中" in confirm_stmt and "明确同意" in confirm_stmt

    # 全路由覆盖：user 副本含 controller ROUTE_SPECS 每个模板
    controller = (ROOT / "src/app/src/main/java/com/obot/app/api/open_api_controller.kt").read_text(encoding="utf-8")
    specs_start = controller.index("val ROUTE_SPECS")
    templates = sorted(set(re.findall(r'"(/v1/[^"]+)"', controller[specs_start:])))
    assert templates, "ROUTE_SPECS 解析为空"
    for template in templates:
        assert template in user, f"user SKILL 缺路由 {template}"

    for script in ["find_devices.sh", "find_devices.py", "find_devices.ps1"]:
        assert (USER_SKILL_DIR / "scripts" / script).is_file(), script
