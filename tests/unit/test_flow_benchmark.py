import json
import xml.etree.ElementTree as ET
from types import SimpleNamespace

import pytest

import e2e_agent
from agent_runtime import RunResult, RuntimeConfig, StepRecord
from agent_runtime_common import TEST_APP
from agent_runtime_model import WorkBuddyClient
from agent_runtime_observation import UiObservation
from flow_benchmark import (
    FlowVerificationGraph,
    ObservationSample,
    compute_harness_kpis,
    evaluate_flow_graph,
    format_kpi_console_summary,
    instantiate_parameters,
    load_verification_graph,
    resolve_seed,
)
from run_regression import (
    FORM_TEXT,
    MULTI_PAGE,
    _device_runner_factory,
    build_parser,
    main,
    run_scenarios,
    select_scenarios,
)


def _sample(package: str, controls: list[tuple[str, str]], unlocked: bool = True) -> ObservationSample:
    return ObservationSample(
        state=UiObservation(package=package, unlocked=unlocked, width=1080, height=2400),
        elements=[
            {
                "package": package,
                "resource_id": f"{package}:id/{res_id}" if ":" not in res_id else res_id,
                "text": text,
            }
            for res_id, text in controls
        ],
    )


def test_seeded_parameterization_reproducible_and_distinct():
    params_a1 = instantiate_parameters(20261207)
    params_a2 = instantiate_parameters(20261207)
    params_b = instantiate_parameters(20261208)

    assert params_a1 == params_a2
    assert params_a1["person_name"] != params_b["person_name"]
    assert params_a1["form_text"] != params_b["form_text"]
    assert params_a1["list_item"] != params_b["list_item"]

    scenarios_a1 = select_scenarios(mode="multi_step", seed=20261207)
    scenarios_a2 = select_scenarios(mode="multi_step", seed=20261207)
    scenarios_b = select_scenarios(mode="multi_step", seed=20261208)
    scenarios_legacy = select_scenarios(mode="multi_step")

    assert scenarios_a1[0].goal == scenarios_a2[0].goal
    assert scenarios_a1[0].parameters == params_a1
    assert scenarios_a1[0].goal != scenarios_b[0].goal
    assert FORM_TEXT in scenarios_legacy[0].goal

    random_seed = resolve_seed("random")
    assert isinstance(random_seed, int) and random_seed > 0
    replayed = select_scenarios(mode="multi_step", seed=random_seed)
    assert replayed[0].parameters == instantiate_parameters(random_seed)


def test_verification_graph_loads_json_and_yaml_and_enforces_and_deps():
    yaml_spec = """
id: filter_and_remark_flow
has_post_finish_sample: false
nodes:
  - id: home_start
    description: 靶场首页
    deps: []
    next: [filter_applied, remark_filled]
    match:
      package: com.aiou.testapp
      all_texts: ["当前页面：首页"]
  - id: filter_applied
    description: 筛选关键词已激活
    deps: [home_start]
    next: [submit_confirmed]
    match:
      package: com.aiou.testapp
      controls_all:
        - ["com.aiou.testapp:id/tvFilterChip", "已筛选：唤醒"]
  - id: remark_filled
    description: 备注框已填入参数值
    deps: [home_start]
    next: [submit_confirmed]
    match:
      package: com.aiou.testapp
      controls_any:
        - ["com.aiou.testapp:id/etNote", "周牧野预约"]
        - ["com.aiou.testapp:id/etRemark", "周牧野预约"]
  - id: submit_confirmed
    description: 提交结果回执页
    deps: [filter_applied, remark_filled]
    next: []
    terminal: true
    match:
      package: com.aiou.testapp
      any_texts: ["提交完成", "已保存记录"]
"""
    graph_from_yaml = load_verification_graph(yaml_spec)
    graph_from_json = load_verification_graph(json.dumps(graph_from_yaml.to_dict(), ensure_ascii=False))
    assert isinstance(graph_from_yaml, FlowVerificationGraph)
    assert graph_from_yaml.to_dict() == graph_from_json.to_dict()

    # 两条 AND 前置均满足（即使先填备注再点筛选）-> 通过
    both_ok = evaluate_flow_graph(
        graph_from_yaml,
        [
            _sample(TEST_APP, [("tvHomeStatus", "当前页面：首页")]),
            _sample(TEST_APP, [("etRemark", "周牧野预约")]),
            _sample(TEST_APP, [("tvFilterChip", "已筛选：唤醒")]),
            _sample(TEST_APP, [("tvResult", "已保存记录")]),
        ],
    )
    assert both_ok.passed is True
    assert both_ok.missing_nodes == ()

    # 缺少 filter_applied 一条 AND 前置但模型谎报完成 -> 判败并指出缺失节点
    missing_one_dep = evaluate_flow_graph(
        graph_from_yaml,
        [
            _sample(TEST_APP, [("tvHomeStatus", "当前页面：首页")]),
            _sample(TEST_APP, [("etRemark", "周牧野预约")]),
            _sample(TEST_APP, [("tvResult", "已保存记录")]),
        ],
    )
    assert missing_one_dep.passed is False
    assert "filter_applied" in missing_one_dep.missing_nodes
    assert "filter_applied" in missing_one_dep.reason
    assert "筛选关键词已激活" in missing_one_dep.reason


def test_verification_graph_supports_or_next_branches_and_rejects_false_finish():
    graph = FlowVerificationGraph.from_dict(
        {
            "id": "or_branch_flow",
            "has_post_finish_sample": False,
            "nodes": [
                {
                    "id": "entry",
                    "description": "进入列表入口",
                    "deps": [],
                    "next": ["quick_toggle_done", "detail_page_opened"],
                    "match": {"package": TEST_APP, "all_texts": ["列表页"]},
                },
                {
                    "id": "quick_toggle_done",
                    "description": "列表行内快捷勾选完成",
                    "deps": ["entry"],
                    "next": [],
                    "terminal": True,
                    "match": {
                        "package": TEST_APP,
                        "controls_all": [[f"{TEST_APP}:id/cbQuick", "已勾选"]],
                    },
                },
                {
                    "id": "detail_page_opened",
                    "description": "打开详情编辑页",
                    "deps": ["entry"],
                    "next": ["detail_saved"],
                    "match": {"package": TEST_APP, "all_texts": ["详情页"]},
                },
                {
                    "id": "detail_saved",
                    "description": "详情页保存成功",
                    "deps": ["detail_page_opened"],
                    "next": [],
                    "terminal": True,
                    "match": {"package": TEST_APP, "any_texts": ["详情已保存"]},
                },
            ],
        }
    )

    branch_a = evaluate_flow_graph(
        graph,
        [
            _sample(TEST_APP, [("tvListTitle", "列表页")]),
            _sample(TEST_APP, [("cbQuick", "已勾选")]),
        ],
    )
    assert branch_a.passed is True

    branch_b = evaluate_flow_graph(
        graph,
        [
            _sample(TEST_APP, [("tvListTitle", "列表页")]),
            _sample(TEST_APP, [("tvDetail", "详情页")]),
            _sample(TEST_APP, [("tvToast", "详情已保存")]),
        ],
    )
    assert branch_b.passed is True

    premature_finish = evaluate_flow_graph(
        graph,
        [_sample(TEST_APP, [("tvListTitle", "列表页")])],
    )
    assert premature_finish.passed is False
    assert set(premature_finish.missing_nodes) == {"quick_toggle_done", "detail_page_opened"}
    assert "quick_toggle_done" in premature_finish.reason


def test_seeded_regression_rejects_memorized_fixed_text_and_passes_seeded_text(monkeypatch):
    seed = 77
    scenarios = select_scenarios(mode="multi_step", seed=seed)
    expected_text = scenarios[0].parameters["form_text"]
    assert expected_text != FORM_TEXT

    def run_with_input(typed_value: str):
        page = {"name": "home", "form_text": ""}

        class SeededApp:
            def ui_state(self):
                return UiObservation(TEST_APP, True, 1000, 1000)

            def ui_elements(self, width, height):
                mapping = {
                    "home": [("tvHomeStatus", "当前页面：首页", "widget.TextView")],
                    "list": [("tvListTitle", "列表页", "widget.TextView")],
                    "form": [
                        ("tvFormTitle", "表单页", "widget.TextView"),
                        ("etName", page["form_text"], "widget.EditText"),
                    ],
                }
                root = ET.Element("hierarchy")
                for res, txt, cls in mapping[page["name"]]:
                    ET.SubElement(
                        root,
                        "node",
                        {
                            "package": TEST_APP,
                            "resource-id": f"{TEST_APP}:id/{res}",
                            "text": txt,
                            "class": f"android.{cls}",
                            "bounds": "[20,20][200,90]",
                        },
                    )
                return e2e_agent.parse_ui_elements(ET.tostring(root, encoding="unicode"), width, height)

            def capture(self, min_sequence=0, timeout=10, not_before=None):
                return SimpleNamespace(
                    sequence=min_sequence + 1,
                    width=1000,
                    height=1000,
                    jpeg=f"{page['name']}:{page['form_text']}".encode(),
                )

            def tap(self, nx, ny, width, height):
                if nx == 100:
                    page["name"] = "list"
                elif nx == 200:
                    page["name"] = "form"

            def back(self):
                page["name"] = "home"

            def input_text(self, text):
                if page["name"] == "form":
                    page["form_text"] = text

            def is_unlocked(self):
                return True

            def no_op(self):
                pass

            require_device = ensure_test_app = ensure_accessibility = start_test_app = no_op
            home = stop_sharing = no_op

        app = SeededApp()
        decisions = iter(
            [
                {"action": "tap", "nx": 100},
                {"action": "back"},
                {"action": "tap", "nx": 200},
                {"action": "input_text", "nx": 300, "text": typed_value},
                {"action": "back"},
                {"action": "finish", "reply": "完成"},
            ]
        )

        class FakeWB(WorkBuddyClient):
            def check(self):
                pass

            def complete(self, messages, max_tokens):
                return json.dumps(next(decisions), ensure_ascii=False)

        monkeypatch.setattr(e2e_agent, "Adb", lambda serial: app)
        monkeypatch.setattr(e2e_agent, "workbuddy_config", lambda: ("", "", ""))
        monkeypatch.setattr(e2e_agent, "WorkBuddy", FakeWB)
        monkeypatch.setattr(e2e_agent, "pairing_config", lambda state_dir: {})
        monkeypatch.setattr(e2e_agent, "receiver_running", lambda pairing: True)
        monkeypatch.setattr(e2e_agent, "ensure_frame_after_start", lambda *args: app.capture())
        monkeypatch.setattr(e2e_agent, "wait_frame", lambda *args, **kwargs: app.capture(**kwargs))
        monkeypatch.setattr(e2e_agent, "ScreenFrameSource", lambda *args: app)
        monkeypatch.setattr(e2e_agent, "time", SimpleNamespace(sleep=lambda _: None))
        monkeypatch.setattr(
            e2e_agent,
            "RuntimeConfig",
            lambda **kwargs: RuntimeConfig(post_action_delay=0, input_tap_delay=0, **kwargs),
        )
        args = build_parser().parse_args(["--mode", "multi_step", "--executor", "adb", "--seed", str(seed)])
        return run_scenarios(scenarios, _device_runner_factory(args), mode="multi_step", seed=seed)

    memorized_summary = run_with_input(FORM_TEXT).to_dict()
    assert memorized_summary["failed"] == 1
    assert memorized_summary["results"][0]["status"] == "oracle_failed"
    assert "filled_form" in memorized_summary["results"][0]["missing_nodes"]
    assert expected_text in memorized_summary["results"][0]["blocked_reason"]

    seeded_summary = run_with_input(expected_text).to_dict()
    assert seeded_summary["passed"] == 1
    assert seeded_summary["seed"] == seed
    assert seeded_summary["results"][0]["seed"] == seed
    assert seeded_summary["results"][0]["parameters"]["form_text"] == expected_text


def test_five_harness_kpis_exact_calculation_and_zero_denominator_safety():
    run_1 = RunResult(
        status="finished",
        goal="g1",
        vision_only=False,
        steps_executed=6,
        max_steps=12,
        history=[
            StepRecord(1, TEST_APP, "tap", "点击 (100,200)", "", "否", duration_ms=120),
            StepRecord(2, TEST_APP, "tap", "点击 (140,220)", "", "是", duration_ms=140),
            StepRecord(3, TEST_APP, "input_text", "输入 '林知夏'", "", "否", duration_ms=200),
            StepRecord(4, TEST_APP, "tap", "点击 (300,320)", "", "是", duration_ms=150),
            StepRecord(5, TEST_APP, "input_text", "输入 '林知夏'", "", "是", duration_ms=170),
            StepRecord(6, TEST_APP, "finish", "finish", "", "否", reply="完成", duration_ms=60),
        ],
    )
    run_2 = RunResult(
        status="finished",
        goal="g2",
        vision_only=False,
        steps_executed=4,
        max_steps=12,
        history=[
            StepRecord(1, TEST_APP, "tap", "点击 (100,200)", "", "是", duration_ms=100),
            StepRecord(2, TEST_APP, "input_text", "输入 '苏晚晴'", "", "是", duration_ms=150),
            StepRecord(3, TEST_APP, "back", "返回", "", "是", duration_ms=90),
            StepRecord(4, TEST_APP, "finish", "finish", "", "否", reply="完成", duration_ms=60),
        ],
    )
    run_3 = RunResult(
        status="stopped_stuck",
        goal="g3",
        vision_only=False,
        steps_executed=3,
        max_steps=12,
        stuck_recoveries=2,
        blocked_reason="连续无变化终止",
        history=[
            StepRecord(1, TEST_APP, "tap", "点击 (500,500)", "", "否", duration_ms=100),
            StepRecord(2, TEST_APP, "tap", "点击 (500,500)", "", "否", duration_ms=100),
            StepRecord(3, TEST_APP, "tap", "点击 (500,500)", "", "否", duration_ms=120),
        ],
    )

    kpis = compute_harness_kpis(
        [
            (True, 840, run_1),
            (True, 400, run_2),
            (False, 320, run_3),
        ]
    )
    assert kpis.first_tap_accuracy == pytest.approx(0.6)
    assert kpis.first_text_landing_rate == pytest.approx(0.5)
    assert kpis.avg_completed_steps == pytest.approx(5.0)
    assert kpis.avg_step_duration_ms == pytest.approx(120.0)
    assert kpis.no_change_recovery_rate == pytest.approx(round(2 / 3, 4))

    zero_kpis = compute_harness_kpis([])
    assert zero_kpis.first_tap_accuracy == 0.0
    assert zero_kpis.first_text_landing_rate == 0.0
    assert zero_kpis.avg_completed_steps == 0.0
    assert zero_kpis.avg_step_duration_ms == 0.0
    assert zero_kpis.no_change_recovery_rate == 0.0

    banner = format_kpi_console_summary(zero_kpis)
    for label in ("一次点准率", "文字一次上屏率", "平均完成步数", "单步平均耗时", "无变化卡死自救率"):
        assert label in banner


def test_dev_test_fence_and_cli_exit_codes(monkeypatch, tmp_path, capsys):
    # 1. 真机模式围栏：即使带种子参数化运行，打开第三方商业应用仍被安全围栏拦截
    scenarios = select_scenarios(mode="multi_step", seed=99)

    def blocked_runner(scenario, observe):
        raise e2e_agent.E2EAbort(
            RunResult(
                status="blocked_package",
                goal=scenario.goal,
                vision_only=False,
                steps_executed=1,
                max_steps=scenario.max_steps,
                blocked_reason="拒绝打开未授权应用: com.ss.android.ugc.aweme",
            )
        )

    blocked_summary = run_scenarios(scenarios, blocked_runner, mode="multi_step", seed=99)
    assert blocked_summary.failed == 1
    assert blocked_summary.results[0].status == "blocked_package"
    assert "com.ss.android.ugc.aweme" in blocked_summary.results[0].blocked_reason

    # 2. CLI 追问退出码 3 与成功退出码 0 及 JSON/控制台五项指标输出
    out_file = tmp_path / "summary.json"
    monkeypatch.setattr(
        "run_regression._device_runner_factory",
        lambda args: (
            lambda scenario, observe: RunResult(
                status="ask_user",
                goal=scenario.goal,
                vision_only=scenario.vision_only,
                steps_executed=1,
                max_steps=scenario.max_steps,
                reply="请确认目标条目",
            )
        ),
    )
    monkeypatch.setattr(
        "sys.argv",
        ["run_regression.py", "--mode", "multi_step", "--seed", "123", "--output", str(out_file)],
    )
    with pytest.raises(SystemExit) as exc_info:
        main()
    assert exc_info.value.code == 3

    captured = capsys.readouterr()
    payload = json.loads(out_file.read_text(encoding="utf-8"))
    assert payload["seed"] == 123
    assert "kpis" in payload
    assert set(payload["kpis"]) >= {
        "first_tap_accuracy",
        "first_text_landing_rate",
        "avg_completed_steps",
        "avg_step_duration_ms",
        "no_change_recovery_rate",
    }
    assert "一次点准率" in captured.err


def test_real_runtime_enforces_dev_test_package_fence_under_seeded_benchmark(monkeypatch):
    from agent_runtime_observation import package_allowed

    assert package_allowed(TEST_APP) is True
    assert package_allowed("com.android.systemui") is True
    assert package_allowed("com.tencent.mm") is False
    assert package_allowed("com.ss.android.ugc.aweme") is False

    class FenceApp:
        def ui_state(self):
            return UiObservation(TEST_APP, True, 1000, 1000)

        def ui_elements(self, width, height):
            root = ET.Element("hierarchy")
            ET.SubElement(
                root,
                "node",
                {
                    "package": TEST_APP,
                    "resource-id": f"{TEST_APP}:id/tvHomeStatus",
                    "text": "当前页面：首页",
                    "class": "android.widget.TextView",
                    "bounds": "[20,20][200,90]",
                },
            )
            return e2e_agent.parse_ui_elements(ET.tostring(root, encoding="unicode"), width, height)

        def capture(self, min_sequence=0, timeout=10, not_before=None):
            return SimpleNamespace(sequence=min_sequence + 1, width=1000, height=1000, jpeg=b"home")

        def is_unlocked(self):
            return True

        def no_op(self):
            pass

        require_device = ensure_test_app = ensure_accessibility = start_test_app = no_op
        home = stop_sharing = no_op

    app = FenceApp()

    class AttemptWechatWB(WorkBuddyClient):
        def check(self):
            pass

        def complete(self, messages, max_tokens):
            return json.dumps({"action": "open_app", "app": "com.tencent.mm"}, ensure_ascii=False)

    monkeypatch.setattr(e2e_agent, "Adb", lambda serial: app)
    monkeypatch.setattr(e2e_agent, "workbuddy_config", lambda: ("", "", ""))
    monkeypatch.setattr(e2e_agent, "WorkBuddy", AttemptWechatWB)
    monkeypatch.setattr(e2e_agent, "pairing_config", lambda state_dir: {})
    monkeypatch.setattr(e2e_agent, "receiver_running", lambda pairing: True)
    monkeypatch.setattr(e2e_agent, "ensure_frame_after_start", lambda *args: app.capture())
    monkeypatch.setattr(e2e_agent, "wait_frame", lambda *args, **kwargs: app.capture(**kwargs))
    monkeypatch.setattr(e2e_agent, "ScreenFrameSource", lambda *args: app)
    monkeypatch.setattr(
        e2e_agent,
        "RuntimeConfig",
        lambda **kwargs: RuntimeConfig(post_action_delay=0, input_tap_delay=0, **kwargs),
    )

    scenarios = select_scenarios(mode="multi_step", seed=2026)
    args = build_parser().parse_args(["--mode", "multi_step", "--executor", "adb", "--seed", "2026"])
    summary = run_scenarios(scenarios, _device_runner_factory(args), mode="multi_step", seed=2026).to_dict()
    assert summary["failed"] == 1
    assert summary["results"][0]["status"] == "blocked_package"
    assert "com.tencent.mm" in summary["results"][0]["blocked_reason"]
