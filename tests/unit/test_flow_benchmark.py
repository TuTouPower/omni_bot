import json

import pytest

from flow_benchmark import (
    FlowVerificationGraph,
    ObservationSample,
    WindowState,
    evaluate_flow_graph,
    instantiate_parameters,
    load_verification_graph,
    resolve_seed,
)
from flow_kpis import (
    HarnessKpiReport,
    HarnessRunResult,
    HarnessStepRecord,
    compute_harness_kpis,
    format_kpi_console_summary,
)
from run_regression import (
    FORM_TEXT,
    MULTI_PAGE,
    build_parser,
    main,
    run_scenarios,
    select_scenarios,
)

TEST_APP = "com.obot.testapp"


def _sample(package, controls, unlocked=True):
    return ObservationSample(
        state=WindowState(package=package, unlocked=unlocked, width=1080, height=2400),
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
      package: com.obot.testapp
      all_texts: ["当前页面：首页"]
  - id: filter_applied
    description: 筛选关键词已激活
    deps: [home_start]
    next: [submit_confirmed]
    match:
      package: com.obot.testapp
      controls_all:
        - ["com.obot.testapp:id/tvFilterChip", "已筛选：唤醒"]
  - id: remark_filled
    description: 备注框已填入参数值
    deps: [home_start]
    next: [submit_confirmed]
    match:
      package: com.obot.testapp
      controls_any:
        - ["com.obot.testapp:id/etNote", "周牧野预约"]
        - ["com.obot.testapp:id/etRemark", "周牧野预约"]
  - id: submit_confirmed
    description: 提交结果回执页
    deps: [filter_applied, remark_filled]
    next: []
    terminal: true
    match:
      package: com.obot.testapp
      any_texts: ["提交完成", "已保存记录"]
"""
    graph_from_yaml = load_verification_graph(yaml_spec)
    graph_from_json = load_verification_graph(json.dumps(graph_from_yaml.to_dict(), ensure_ascii=False))
    assert isinstance(graph_from_yaml, FlowVerificationGraph)
    assert graph_from_yaml.to_dict() == graph_from_json.to_dict()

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


def test_graph_requires_unlocked_testapp_and_does_not_accept_wrong_control():
    graph = FlowVerificationGraph.from_dict(
        {
            "id": "home_only",
            "has_post_finish_sample": False,
            "nodes": [
                {
                    "id": "home",
                    "description": "首页",
                    "deps": [],
                    "next": [],
                    "terminal": True,
                    "match": {
                        "package": TEST_APP,
                        "controls_all": [[f"{TEST_APP}:id/tvHomeStatus", "当前页面：首页"]],
                    },
                }
            ],
        }
    )

    assert evaluate_flow_graph(graph, [_sample(TEST_APP, [("tvHomeStatus", "当前页面：首页")], unlocked=False)]).passed is False
    assert evaluate_flow_graph(graph, [_sample(TEST_APP, [("tvOtherTitle", "当前页面：首页")])]).passed is False
    assert evaluate_flow_graph(graph, [_sample("com.tencent.mm", [("tvHomeStatus", "当前页面：首页")])]).passed is False


def test_seeded_regression_rejects_memorized_fixed_text_and_passes_seeded_text():
    seed = 77
    scenario = select_scenarios(mode="multi_step", seed=seed)[0]
    expected_text = scenario.parameters["form_text"]
    assert expected_text != FORM_TEXT
    assert expected_text in scenario.goal
    graph = scenario.verification_graph

    observations = [
        _sample(TEST_APP, [("tvHomeStatus", "当前页面：首页")]),
        _sample(TEST_APP, [("tvListTitle", "列表页")]),
        _sample(TEST_APP, [("tvHomeStatus", "当前页面：首页")]),
        _sample(TEST_APP, [("tvFormTitle", "表单页"), ("etName", FORM_TEXT)]),
        _sample(TEST_APP, [("tvHomeStatus", "当前页面：首页")]),
    ]
    memorized = evaluate_flow_graph(graph, observations, explicit_reply="完成")
    assert memorized.passed is False
    assert "filled_form" in memorized.missing_nodes
    assert expected_text in memorized.reason

    observations[3] = _sample(TEST_APP, [("tvFormTitle", "表单页"), ("etName", expected_text)])
    seeded = evaluate_flow_graph(graph, observations, explicit_reply="完成")
    assert seeded.passed is True


def test_builtin_graph_accepts_text_only_open_api_observations():
    scenario = select_scenarios(mode="multi_step")[0]
    graph = scenario.verification_graph
    form_text = scenario.parameters["form_text"]

    def text_sample(*labels):
        return ObservationSample(
            state=WindowState(package=TEST_APP, unlocked=True, width=1080, height=2400),
            elements=[{"package": TEST_APP, "resource_id": "", "text": label} for label in labels],
        )

    verdict = evaluate_flow_graph(
        graph,
        [
            text_sample("当前页面：首页"),
            text_sample("列表页"),
            text_sample("当前页面：首页"),
            text_sample("表单页", form_text),
            text_sample("当前页面：首页"),
        ],
        explicit_reply="完成",
    )

    assert verdict.passed is True


def test_five_harness_kpis_exact_calculation_and_zero_denominator_safety():
    run_1 = HarnessRunResult(
        status="finished",
        steps_executed=6,
        history=[
            HarnessStepRecord(1, TEST_APP, "tap", "点击 (100,200)", "否", 120),
            HarnessStepRecord(2, TEST_APP, "tap", "点击 (140,220)", "是", 140),
            HarnessStepRecord(3, TEST_APP, "type", "输入 '林知夏'", "否", 200),
            HarnessStepRecord(4, TEST_APP, "tap", "点击 (300,320)", "是", 150),
            HarnessStepRecord(5, TEST_APP, "type", "输入 '林知夏'", "是", 170),
            HarnessStepRecord(6, TEST_APP, "finish", "finish", "否", 60),
        ],
    )
    run_2 = HarnessRunResult(
        status="finished",
        steps_executed=4,
        history=[
            HarnessStepRecord(1, TEST_APP, "tap", "点击 (100,200)", "是", 100),
            HarnessStepRecord(2, TEST_APP, "type", "输入 '苏晚晴'", "是", 150),
            HarnessStepRecord(3, TEST_APP, "back", "返回", "是", 90),
            HarnessStepRecord(4, TEST_APP, "finish", "finish", "否", 60),
        ],
    )
    run_3 = HarnessRunResult(
        status="stopped_stuck",
        steps_executed=3,
        stuck_recoveries=2,
        blocked_reason="连续无变化终止",
        history=[
            HarnessStepRecord(1, TEST_APP, "tap", "点击 (500,500)", "否", 100),
            HarnessStepRecord(2, TEST_APP, "tap", "点击 (500,500)", "否", 100),
            HarnessStepRecord(3, TEST_APP, "tap", "点击 (500,500)", "否", 120),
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


def test_cli_exit_codes_and_json_console_output(monkeypatch, tmp_path, capsys):
    scenarios = select_scenarios(mode="multi_step", seed=99)

    def blocked_runner(scenario, observe):
        return HarnessRunResult(
            status="blocked_goal",
            steps_executed=1,
            blocked_reason="拒绝打开未授权应用: com.ss.android.ugc.aweme",
        )

    blocked_summary = run_scenarios(scenarios, blocked_runner, mode="multi_step", seed=99)
    assert blocked_summary.failed == 1
    assert blocked_summary.results[0].status == "blocked_goal"
    assert "com.ss.android.ugc.aweme" in blocked_summary.results[0].blocked_reason

    out_file = tmp_path / "summary.json"
    monkeypatch.setattr(
        "run_regression._device_runner_factory",
        lambda args: (
            lambda scenario, observe: HarnessRunResult(
                status="ask_user",
                steps_executed=1,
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


def test_build_parser_requires_api_token_and_uses_forwarded_default():
    args = build_parser().parse_args([])
    assert args.api_port == 8765
    assert args.task_timeout > 0
    assert args.mode in ("all", "multi_step")
