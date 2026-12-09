import json

import pytest

from flow_benchmark import ObservationSample, WindowState
from flow_kpis import HarnessRunResult, HarnessStepRecord
from harness_api import HarnessApiError
import run_regression
from run_regression import (
    DEFAULT_SCENARIOS,
    FORM_TEXT,
    MULTI_PAGE,
    RegressionScenario,
    build_api_runner,
    build_parser,
    resolve_api_client,
    run_scenarios,
    select_scenarios,
)

TEST_APP = "com.aiou.testapp"


def _sample(*controls, page_unlocked=True, package=TEST_APP):
    return ObservationSample(
        state=WindowState(package=package, unlocked=page_unlocked, width=1080, height=2400),
        elements=[
            {
                "package": package,
                "resource_id": f"{package}:id/{res_id}" if ":" not in res_id else res_id,
                "text": text,
            }
            for res_id, text in controls
        ],
    )


HOME = _sample(("tvHomeStatus", "当前页面：首页"))
LIST = _sample(("tvListTitle", "列表页"))
FORM = _sample(("tvFormTitle", "表单页"), ("etName", FORM_TEXT))
FORM_EMPTY = _sample(("tvFormTitle", "表单页"))


class FakeSampler:
    def __init__(self, samples):
        self.initial = list(samples)
        self.index = 0
        self.prepare_calls = 0
        self.sample_calls = 0

    def prepare(self):
        self.prepare_calls += 1
        self.index = 0

    def sample(self):
        self.sample_calls += 1
        sample = self.initial[min(self.index, len(self.initial) - 1)]
        self.index += 1
        return sample


class FakeApi:
    def __init__(self, statuses=None, steps_jsonl="", settings=None, log_id="log-1", reset_on_create=False):
        self.settings = dict(
            settings
            or {
                "scope_mode": "DAILY",
                "execution_limit_mode": "TIME",
                "max_steps": 40,
            }
        )
        self.statuses = list(statuses or ["finished"])
        self.initial_statuses = list(self.statuses)
        self.reset_on_create = reset_on_create
        self.steps_jsonl = steps_jsonl
        self.log_id = log_id
        self.calls = []
        self.task = {
            "task_id": "api-1",
            "goal": "",
            "status": "running",
            "steps": 4,
            "reply": "完成",
            "blocked_reason": "",
            "runtime_log_id": log_id,
        }
        self.stopped = False

    def get_settings(self):
        self.calls.append(("get_settings", None))
        return {"ok": True, "settings": dict(self.settings)}

    def observation(self, include_screenshot=False):
        self.calls.append(("observation", include_screenshot))
        return {"ok": True, "foreground_package": TEST_APP}

    def patch_settings(self, patch):
        self.calls.append(("patch_settings", dict(patch)))
        self.settings.update(patch)
        return {"ok": True, "settings": dict(self.settings)}

    def create_task(self, goal):
        self.calls.append(("create_task", goal))
        if self.reset_on_create:
            self.statuses = list(self.initial_statuses)
        self.task["goal"] = goal
        return {"task_id": "api-1", "status": "running"}

    def get_task(self, task_id):
        self.calls.append(("get_task", task_id))
        status = self.statuses.pop(0) if len(self.statuses) > 1 else self.statuses[0]
        self.task["status"] = status
        return dict(self.task)

    def stop_all(self):
        self.calls.append(("stop_all", None))
        self.stopped = True
        self.task["status"] = "stopped"
        return {"stopped": True}

    def get_runtime_log(self, log_id):
        self.calls.append(("get_runtime_log", log_id))
        return {"ok": True, "steps_jsonl": self.steps_jsonl}


def _runner(api, sampler, *, timeout=10, poll=0.0, ready=10):
    args = build_parser().parse_args(
        [
            "--api-url",
            "http://127.0.0.1:1",
            "--api-token",
            "token",
            "--task-timeout",
            str(timeout),
            "--poll-interval",
            str(poll),
            "--ready-timeout",
            str(ready),
        ]
    )
    return build_api_runner(args, api, sampler, sleep=lambda _seconds: None)


def _log(*steps):
    return "\n".join(json.dumps(step, ensure_ascii=False) for step in steps)


def _step(number, at_ms, previous=None, changed=None, reply=None, parsed=None, stuck=0):
    payload = {
        "kind": "step",
        "step": number,
        "at_ms": at_ms,
        "foreground_package": TEST_APP,
        "parsed_actions": parsed or ["tap(target)"],
    }
    if previous is not None:
        payload["previous_action_summary"] = previous
    if changed is not None:
        payload["previous_screen_changed"] = changed
    if reply is not None:
        payload["reply"] = reply
    if stuck:
        payload["stuck_count"] = stuck
    return payload


def test_select_scenarios_filters_by_mode():
    multi = select_scenarios(mode="multi_step")
    all_items = select_scenarios(mode="all")

    assert len(multi) >= 1
    assert len(all_items) == len(DEFAULT_SCENARIOS)


def test_api_runner_enables_dev_test_and_restores_original_settings():
    log = _log(
        _step(1, 1_000),
        _step(2, 1_200, previous="tap(100, 200) 已执行", changed=True),
        _step(3, 1_500, previous="type(你好，测试) 已执行", changed=True, parsed=["finish(success)"], reply="完成"),
    )
    api = FakeApi(statuses=["running", "finished"], steps_jsonl=log)
    sampler = FakeSampler([HOME, LIST, HOME, FORM, HOME])
    scenario = select_scenarios(mode="multi_step")[0]
    observed = []

    result = _runner(api, sampler)(scenario, lambda state, elements: observed.append((state, elements)))

    patches = [value for name, value in api.calls if name == "patch_settings"]
    assert patches[0] == {
        "scope_mode": "DEV_TEST",
        "execution_limit_mode": "STEPS",
        "max_steps": scenario.max_steps,
    }
    assert patches[-1] == {
        "scope_mode": "DAILY",
        "execution_limit_mode": "TIME",
        "max_steps": 40,
    }
    assert sampler.prepare_calls == 1
    assert len(observed) >= 3
    assert result.status == "finished"
    assert result.finish_reply == "完成"
    assert ("create_task", scenario.goal) in api.calls
    assert ("get_runtime_log", "log-1") in api.calls
    assert api.stopped is False


def test_api_runner_refuses_to_continue_when_dev_test_fence_not_applied():
    class FenceIgnoredApi(FakeApi):
        def patch_settings(self, patch):
            super().patch_settings(patch)
            self.settings["scope_mode"] = "DAILY"
            return {"ok": True, "settings": dict(self.settings)}

    api = FenceIgnoredApi()
    scenario = select_scenarios(mode="multi_step")[0]

    with pytest.raises(HarnessApiError) as exc_info:
        _runner(api, FakeSampler([HOME]))(scenario, lambda *_: None)

    assert "DEV_TEST" in str(exc_info.value)
    assert ("create_task", scenario.goal) not in api.calls


def test_api_runner_refuses_when_target_is_not_foreground():
    class WrongForegroundApi(FakeApi):
        def observation(self, include_screenshot=False):
            return {"ok": True, "foreground_package": "com.tencent.mm"}

    api = WrongForegroundApi()
    scenario = select_scenarios(mode="multi_step")[0]

    with pytest.raises(HarnessApiError) as exc_info:
        _runner(api, FakeSampler([HOME]), ready=0)(scenario, lambda *_: None)

    assert "测试靶场未进入前台" in str(exc_info.value)
    assert ("create_task", scenario.goal) not in api.calls


def test_api_runner_stops_running_task_on_timeout_and_restores_settings():
    api = FakeApi(statuses=["running"], steps_jsonl=_log(_step(1, 1_000)))
    scenario = select_scenarios(mode="multi_step")[0]

    with pytest.raises(HarnessApiError) as exc_info:
        _runner(api, FakeSampler([HOME]), timeout=0)(scenario, lambda *_: None)

    assert "超时" in str(exc_info.value)
    assert api.stopped is True
    assert [value for name, value in api.calls if name == "patch_settings"][-1]["scope_mode"] == "DAILY"


def test_api_runner_stops_ask_user_task_after_recording_status():
    log = _log(_step(1, 1_000, parsed=["ask_user"], reply="请确认条目"))
    api = FakeApi(statuses=["ask_user"], steps_jsonl=log)
    api.task["reply"] = "请确认条目"
    scenario = select_scenarios(mode="multi_step")[0]

    result = _runner(api, FakeSampler([HOME]))(scenario, lambda *_: None)

    assert result.status == "ask_user"
    assert result.reply == "请确认条目"
    assert api.stopped is True


def test_run_scenarios_uses_graph_verdict_and_reports_missing_nodes():
    log = _log(
        _step(1, 1_000),
        _step(2, 1_200, previous="tap(100, 200) 已执行", changed=True),
        _step(3, 1_500, previous="type(你好，测试) 已执行", changed=True, parsed=["finish(success)"], reply="完成"),
    )
    api = FakeApi(statuses=["running", "running", "finished"], steps_jsonl=log)
    sampler = FakeSampler([HOME, LIST, HOME, FORM_EMPTY, HOME])
    scenario = select_scenarios(mode="multi_step")[0]

    summary = run_scenarios([scenario], _runner(api, sampler), mode="multi_step")

    assert summary.failed == 1
    assert summary.results[0].status == "oracle_failed"
    assert "filled_form" in summary.results[0].missing_nodes
    assert FORM_TEXT in summary.results[0].blocked_reason


def test_run_scenarios_passes_ordered_observed_outcomes_and_exact_form_value():
    log = _log(
        _step(1, 1_000),
        _step(2, 1_200, previous="tap(100, 200) 已执行", changed=True),
        _step(3, 1_500, previous="type(你好，测试) 已执行", changed=True, parsed=["finish(success)"], reply="完成"),
    )
    api = FakeApi(statuses=["running", "running", "running", "finished"], steps_jsonl=log)
    sampler = FakeSampler([HOME, LIST, HOME, FORM, HOME])
    scenario = select_scenarios(mode="multi_step")[0]

    summary = run_scenarios([scenario], _runner(api, sampler), mode="multi_step")

    assert summary.passed == 1
    assert summary.results[0].reply == "完成"


def test_run_scenarios_records_api_fault_and_keeps_other_scenarios():
    class FaultyApi(FakeApi):
        def create_task(self, goal):
            if goal == "faulty":
                raise HarnessApiError("开放 API 不可达")
            return super().create_task(goal)

    log = _log(
        _step(1, 1_000),
        _step(2, 1_200, previous="tap(100, 200) 已执行", changed=True),
        _step(3, 1_500, previous="type(你好，测试) 已执行", changed=True, parsed=["finish(success)"], reply="完成"),
    )
    api = FaultyApi(
        statuses=["running", "running", "running", "finished"],
        steps_jsonl=log,
        reset_on_create=True,
    )
    sampler = FakeSampler([HOME, LIST, HOME, FORM, HOME])
    scenarios = [
        RegressionScenario(name=MULTI_PAGE, goal="first"),
        RegressionScenario(name="faulty", goal="faulty"),
        RegressionScenario(name=MULTI_PAGE, goal="last"),
    ]

    summary = run_scenarios(scenarios, _runner(api, sampler))

    assert [item.status for item in summary.results] == ["finished", "error", "finished"]
    assert summary.results[1].blocked_reason == "开放 API 不可达"
    assert summary.total == 3 and summary.failed == 1


@pytest.mark.parametrize("status", ["blocked_goal", "stopped_stuck", "max_steps"])
def test_run_scenarios_preserves_non_finished_task_status_and_steps(status):
    log = _log(
        _step(1, 1_000, parsed=["launch(com.tencent.mm)"]),
        _step(2, 1_200, previous="launch(com.tencent.mm) 已执行", changed=False, stuck=2),
    )
    api = FakeApi(statuses=[status], steps_jsonl=log)
    api.task["steps"] = 2
    api.task["blocked_reason"] = "拒绝打开未授权应用: com.tencent.mm"
    scenario = RegressionScenario(name="s", goal="g")

    summary = run_scenarios([scenario], _runner(api, FakeSampler([HOME])))

    item = summary.results[0]
    assert item.passed is False
    assert item.status == status
    assert item.steps_executed == 2
    assert item.stuck_recoveries == 2
    assert item.blocked_reason == "拒绝打开未授权应用: com.tencent.mm"


def test_run_scenarios_aggregates_five_kpis_from_runtime_logs():
    log = _log(
        _step(1, 1_000),
        _step(2, 1_100, previous="tap(100, 200) 已执行", changed=True),
        _step(3, 1_300, previous="type(林知夏) 已执行", changed=False),
        _step(4, 1_450, previous="tap(300, 320) 已执行", changed=False),
        _step(5, 1_650, previous="tap(500, 520) 已执行", changed=True, parsed=["finish(success)"], reply="完成"),
    )
    api = FakeApi(statuses=["running", "running", "running", "finished"], steps_jsonl=log)
    sampler = FakeSampler([HOME, LIST, HOME, FORM, HOME])
    scenario = select_scenarios(mode="multi_step")[0]

    summary = run_scenarios([scenario], _runner(api, sampler), mode="multi_step")

    assert summary.kpis["tap_targets_total"] == 3
    assert summary.kpis["tap_first_hit"] == 2
    assert summary.kpis["text_targets_total"] == 1
    assert summary.kpis["text_first_landed"] == 0
    assert summary.kpis["completed_scenarios"] == 1
    assert summary.kpis["total_steps"] == 4


def test_runner_result_history_is_exposed_for_kpi_aggregation():
    log = _log(
        _step(1, 1_000),
        _step(2, 1_200, previous="tap(1, 2) 已执行", changed=True),
    )
    api = FakeApi(statuses=["finished"], steps_jsonl=log)
    scenario = RegressionScenario(name="s", goal="g")

    result = _runner(api, FakeSampler([HOME]))(scenario, lambda *_: None)

    assert result.history == [
        HarnessStepRecord(
            step=2,
            package=TEST_APP,
            action="tap",
            description="tap(1, 2) 已执行",
            changed="是",
            duration_ms=200,
        )
    ]


class _FakeOkClient:
    def __init__(self, base_url, token, timeout=15.0):
        self.base_url = base_url
        self.token = token

    def health(self):
        return {"ok": True}


class _FakeUnhealthyClient(_FakeOkClient):
    def health(self):
        return {"ok": False}


def test_resolve_api_client_rejects_missing_token(monkeypatch):
    monkeypatch.delenv("OMNI_BOT_API_TOKEN", raising=False)
    args = build_parser().parse_args([])

    with pytest.raises(HarnessApiError, match="缺少开放 API Token"):
        resolve_api_client(args)


def test_resolve_api_client_rejects_unhealthy_api(monkeypatch):
    monkeypatch.setattr(run_regression, "OpenApiClient", _FakeUnhealthyClient)
    args = build_parser().parse_args(
        ["--api-url", "http://127.0.0.1:9999", "--api-token", "token"]
    )

    with pytest.raises(HarnessApiError, match="健康检查未通过"):
        resolve_api_client(args)


def test_resolve_api_client_defaults_to_adb_forward(monkeypatch):
    calls = []

    class FakeAdb:
        def __init__(self, serial=None):
            pass

        def run(self, *argv):
            calls.append(argv)

    monkeypatch.setattr(run_regression, "DeviceAdb", FakeAdb)
    monkeypatch.setattr(run_regression, "OpenApiClient", _FakeOkClient)
    args = build_parser().parse_args(["--api-token", "token", "--api-port", "8766"])

    client = resolve_api_client(args)

    assert calls == [("forward", "tcp:8766", "tcp:8766")]
    assert client.base_url == "http://127.0.0.1:8766"
