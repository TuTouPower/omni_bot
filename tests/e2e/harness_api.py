#!/usr/bin/env python3
"""端侧开放 API 最小客户端与运行日志到回归指标的解析。"""

from __future__ import annotations

import json
import urllib.error
import urllib.request
from dataclasses import dataclass, field

from flow_kpis import HarnessRunResult, HarnessStepRecord


class HarnessApiError(RuntimeError):
    """开放 API 不可达、鉴权失败或返回非法数据。"""

    def __init__(self, message: str, status: int | None = None):
        super().__init__(message)
        self.status = status


def _action_name(summary: str) -> str:
    text = summary.strip()
    head = text.split("(", 1)[0].split(" ", 1)[0]
    return head or text


@dataclass(frozen=True)
class ParsedRuntimeLog:
    records: list[HarnessStepRecord] = field(default_factory=list)
    steps: int = 0
    finish_reply: str = ""
    stuck_recoveries: int = 0


def parse_runtime_log(steps_jsonl: str) -> ParsedRuntimeLog:
    """把 `steps.jsonl` 转换为回归 KPI 所需的动作轨迹与显式 finish 回复。"""
    step_lines: list[dict] = []
    for raw in (steps_jsonl or "").splitlines():
        line = raw.strip()
        if not line:
            continue
        try:
            payload = json.loads(line)
        except json.JSONDecodeError:
            continue
        if isinstance(payload, dict) and payload.get("kind") == "step":
            step_lines.append(payload)

    records: list[HarnessStepRecord] = []
    for index, line in enumerate(step_lines):
        summary = str(line.get("previous_action_summary") or "").strip()
        if not summary:
            continue
        changed_raw = line.get("previous_screen_changed")
        changed = "是" if changed_raw is True else "否" if changed_raw is False else "未知"
        previous_at = step_lines[index - 1].get("at_ms") if index > 0 else None
        current_at = line.get("at_ms")
        duration = 0
        if isinstance(previous_at, (int, float)) and isinstance(current_at, (int, float)):
            duration = max(0, int(current_at) - int(previous_at))
        records.append(
            HarnessStepRecord(
                step=int(line.get("step") or index + 1),
                package=str(line.get("foreground_package") or ""),
                action=_action_name(summary),
                description=summary,
                changed=changed,
                duration_ms=duration,
                blocked_reason=str(line.get("guard_reason") or ""),
            )
        )

    finish_reply = ""
    for line in reversed(step_lines):
        actions = line.get("parsed_actions") or []
        if any(str(action).startswith("finish(") for action in actions):
            reply = line.get("reply")
            finish_reply = "" if reply is None else str(reply)
            break

    stuck = max(
        (int(line.get("stuck_count") or 0) for line in step_lines),
        default=0,
    )
    return ParsedRuntimeLog(
        records=records,
        steps=len(step_lines),
        finish_reply=finish_reply,
        stuck_recoveries=stuck,
    )


def build_run_result(task: dict, parsed: ParsedRuntimeLog) -> HarnessRunResult:
    steps = task.get("steps")
    return HarnessRunResult(
        status=str(task.get("status") or "error"),
        steps_executed=int(steps) if isinstance(steps, int) else parsed.steps,
        stuck_recoveries=parsed.stuck_recoveries,
        reply=str(task.get("reply") or ""),
        finish_reply=parsed.finish_reply,
        blocked_reason=str(task.get("blocked_reason") or ""),
        history=parsed.records,
    )


class OpenApiClient:
    """Bearer Token 鉴权的端侧开放 API 客户端。"""

    def __init__(self, base_url: str, token: str, timeout: float = 15.0):
        if not token:
            raise HarnessApiError("缺少开放 API Bearer Token")
        self.base_url = base_url.rstrip("/")
        self.token = token
        self.timeout = timeout

    def _request(self, method: str, path: str, payload: dict | None = None) -> dict:
        data = None
        headers = {"Authorization": f"Bearer {self.token}"}
        if payload is not None:
            data = json.dumps(payload, ensure_ascii=False).encode("utf-8")
            headers["Content-Type"] = "application/json"
        request = urllib.request.Request(
            f"{self.base_url}{path}",
            data=data,
            headers=headers,
            method=method,
        )
        try:
            with urllib.request.urlopen(request, timeout=self.timeout) as response:
                body = response.read().decode("utf-8")
        except urllib.error.HTTPError as error:
            detail = ""
            try:
                detail = error.read().decode("utf-8", errors="replace")
            except Exception:  # noqa: BLE001 - 错误响应体仅用于诊断
                detail = ""
            message = f"开放 API {method} {path} 返回 HTTP {error.code}"
            if detail:
                message = f"{message}: {detail[:300]}"
            raise HarnessApiError(message, status=error.code) from error
        except (urllib.error.URLError, OSError) as error:
            raise HarnessApiError(
                f"开放 API 不可达（{self.base_url}{path}）：{error}"
            ) from error
        try:
            parsed = json.loads(body) if body else {}
        except json.JSONDecodeError as error:
            raise HarnessApiError(f"开放 API 返回非 JSON：{body[:200]}") from error
        if not isinstance(parsed, dict):
            raise HarnessApiError(f"开放 API 返回结构非法：{type(parsed).__name__}")
        return parsed

    def health(self) -> dict:
        return self._request("GET", "/v1/health")

    def observation(self, include_screenshot: bool = False) -> dict:
        suffix = "?include_screenshot=true" if include_screenshot else ""
        return self._request("GET", f"/v1/observation{suffix}")

    def get_settings(self) -> dict:
        return self._request("GET", "/v1/settings")

    def patch_settings(self, patch: dict) -> dict:
        return self._request("PATCH", "/v1/settings", patch)

    def create_task(self, goal: str) -> dict:
        return self._request("POST", "/v1/tasks", {"goal": goal})

    def get_task(self, task_id: str) -> dict:
        return self._request("GET", f"/v1/tasks/{task_id}")

    def stop_all(self) -> dict:
        return self._request("POST", "/v1/tasks/stop")

    def get_runtime_log(self, log_id: str) -> dict:
        return self._request("GET", f"/v1/runtime-logs/{log_id}")

    def stop_task(self, task_id: str) -> dict:
        return self._request("POST", f"/v1/tasks/{task_id}/stop")
