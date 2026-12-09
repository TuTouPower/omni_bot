import json
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

import pytest

from harness_api import HarnessApiError, OpenApiClient, build_run_result, parse_runtime_log


class _Handler(BaseHTTPRequestHandler):
    routes = {}
    requests = []

    def _read(self):
        length = int(self.headers.get("Content-Length", "0"))
        raw = self.rfile.read(length) if length else b""
        return json.loads(raw.decode("utf-8")) if raw else None

    def _respond(self):
        body = self._read()
        self.requests.append(
            {
                "method": self.command,
                "path": self.path,
                "authorization": self.headers.get("Authorization"),
                "body": body,
            }
        )
        status, payload = self.routes.get(self.path.split("?")[0], (404, {"error": "missing"}))
        data = json.dumps(payload).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    do_GET = _respond
    do_POST = _respond

    def log_message(self, *_args):
        pass


@pytest.fixture
def api_server():
    _Handler.routes = {}
    _Handler.requests = []
    server = ThreadingHTTPServer(("127.0.0.1", 0), _Handler)
    thread = threading.Thread(target=server.serve_forever, daemon=True)
    thread.start()
    try:
        yield server, _Handler
    finally:
        server.shutdown()
        server.server_close()
        thread.join(timeout=2)


def test_open_api_client_sends_bearer_and_parses_json(api_server):
    server, handler = api_server
    handler.routes["/v1/health"] = (200, {"ok": True, "busy": False})
    handler.routes["/v1/tasks"] = (202, {"task_id": "api-1", "status": "running"})
    client = OpenApiClient(f"http://127.0.0.1:{server.server_port}", "secret-token")

    assert client.health()["ok"] is True
    created = client.create_task("打开列表页")

    assert created["task_id"] == "api-1"
    assert [item["authorization"] for item in handler.requests] == [
        "Bearer secret-token",
        "Bearer secret-token",
    ]
    assert handler.requests[1]["body"] == {"goal": "打开列表页"}


def test_open_api_client_rejects_empty_token():
    with pytest.raises(HarnessApiError, match="缺少开放 API Bearer Token"):
        OpenApiClient("http://127.0.0.1:8765", "")


def test_open_api_client_surfaces_status_and_body_on_error(api_server):
    server, handler = api_server
    handler.routes["/v1/health"] = (401, {"error": "缺少或错误 Token"})
    client = OpenApiClient(f"http://127.0.0.1:{server.server_port}", "bad")

    with pytest.raises(HarnessApiError) as exc_info:
        client.health()

    assert exc_info.value.status == 401
    assert "Token" in str(exc_info.value)


def _runtime_log_lines():
    return "\n".join(
        [
            json.dumps(
                {
                    "kind": "step",
                    "step": 1,
                    "at_ms": 1_000,
                    "foreground_package": "com.aiou.testapp",
                    "parsed_actions": ["tap(100, 200)"],
                    "reply": None,
                }
            ),
            json.dumps(
                {
                    "kind": "step",
                    "step": 2,
                    "at_ms": 1_150,
                    "foreground_package": "com.aiou.testapp",
                    "previous_action_summary": "tap(100, 200) 已执行",
                    "previous_screen_changed": True,
                    "parsed_actions": ["type(林知夏)"],
                    "stuck_count": 1,
                    "reply": None,
                }
            ),
            json.dumps(
                {
                    "kind": "step",
                    "step": 3,
                    "at_ms": 1_420,
                    "foreground_package": "com.aiou.testapp",
                    "previous_action_summary": "type(林知夏) 未确认上屏",
                    "previous_screen_changed": False,
                    "guard_reason": "发送前未确认输入",
                    "parsed_actions": ["tap(300, 320)"],
                    "stuck_count": 2,
                    "reply": None,
                }
            ),
            json.dumps(
                {
                    "kind": "step",
                    "step": 4,
                    "at_ms": 1_700,
                    "foreground_package": "com.aiou.testapp",
                    "previous_action_summary": "tap(300, 320) 已执行",
                    "previous_screen_changed": True,
                    "parsed_actions": ["finish(success)"],
                    "reply": "列表页",
                    "stuck_count": 2,
                }
            ),
        ]
    )


def test_parse_runtime_log_builds_kpi_records_and_explicit_finish_reply():
    parsed = parse_runtime_log(_runtime_log_lines())

    assert parsed.steps == 4
    assert parsed.finish_reply == "列表页"
    assert parsed.stuck_recoveries == 2
    records = parsed.records
    assert [record.action for record in records] == ["tap", "type", "tap"]
    assert [record.changed for record in records] == ["是", "否", "是"]
    assert [record.duration_ms for record in records] == [150, 270, 280]
    assert records[1].description == "type(林知夏) 未确认上屏"
    assert records[1].blocked_reason == "发送前未确认输入"


def test_build_run_result_prefers_runtime_log_reply_and_task_status():
    parsed = parse_runtime_log(_runtime_log_lines())
    task = {
        "task_id": "api-1",
        "status": "finished",
        "steps": 4,
        "reply": "模型回退文本",
        "blocked_reason": "",
        "runtime_log_id": "log-1",
    }

    result = build_run_result(task, parsed)

    assert result.status == "finished"
    assert result.steps_executed == 4
    assert result.reply == "模型回退文本"
    assert result.finish_reply == "列表页"
    assert result.stuck_recoveries == 2
    assert len(result.history) == 3
