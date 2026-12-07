#!/usr/bin/env python3
import argparse
import json
import subprocess
import sys
import time
from dataclasses import asdict, dataclass, field, replace
from pathlib import Path
from typing import Any, Callable, Optional

SCRIPT_DIR = Path(__file__).resolve().parent
ROOT = SCRIPT_DIR.parents[1]
SCRIPTS_DIR = ROOT / "scripts"
for path in (SCRIPTS_DIR, SCRIPT_DIR):
    if str(path) not in sys.path:
        sys.path.insert(0, str(path))

from agent_runtime import RunResult
from agent_runtime_common import TEST_APP, AgentRuntimeError
from agent_runtime_observation import ObservationHook, UiObservation
from e2e_agent import STATE_DIR, E2EAbort, common_fault_message, execute_goal
from flow_benchmark import (
    FlowVerificationGraph,
    HarnessKpiReport,
    ObservationSample,
    build_multi_page_graph,
    build_vision_list_graph,
    compute_harness_kpis,
    evaluate_flow_graph,
    format_kpi_console_summary,
    instantiate_parameters,
    load_verification_graph,
    resolve_seed,
)
from hid_client import BridgeError


@dataclass(frozen=True)
class RegressionScenario:
    """回归测试场景定义（支持参数化种子与声明式状态验证图）。"""

    name: str
    goal: str
    max_steps: int = 12
    vision_only: bool = False
    mode: str = "multi_step"  # "multi_step" | "vision_only"
    seed: Optional[int] = None
    parameters: dict[str, Any] = field(default_factory=dict)
    verification_graph: Optional[FlowVerificationGraph] = None


MULTI_PAGE = "multi_page_navigation_and_chinese_form"
VISION_LIST = "vision_only_list_and_back"
LIST_TITLE = "列表页"
FORM_TEXT = "你好，测试"

PageEvidence = set[tuple[str, str]]
HOME = {(f"{TEST_APP}:id/tvHomeStatus", "当前页面：首页")}
LIST = {(f"{TEST_APP}:id/tvListTitle", LIST_TITLE)}
FORM = {(f"{TEST_APP}:id/tvFormTitle", "表单页")}
FILLED_FORM = tuple(FORM | {(f"{TEST_APP}:id/{field_id}", FORM_TEXT)} for field_id in ("etName", "etNote"))


def build_scenarios(seed: Optional[int] = None) -> list[RegressionScenario]:
    """构建默认或按种子动态参数化的靶场评测场景。"""
    if seed is None:
        form_text = FORM_TEXT
        params: dict[str, Any] = {"form_text": FORM_TEXT, "list_title": LIST_TITLE}
        goal_extra = ""
    else:
        params = instantiate_parameters(seed)
        params["list_title"] = LIST_TITLE
        form_text = params["form_text"]
        goal_extra = f"（目标列表项关注「{params['list_item']}」，筛选词「{params['filter_keyword']}」）"
    return [
        RegressionScenario(
            name=MULTI_PAGE,
            goal=(
                f"在测试 App 中先打开列表页查看内容{goal_extra}，再返回首页，"
                f"接着打开表单页并在输入框中输入中文「{form_text}」，最后返回首页并 finish 汇报结果"
            ),
            max_steps=14,
            vision_only=False,
            mode="multi_step",
            seed=seed,
            parameters=dict(params),
            verification_graph=build_multi_page_graph(form_text),
        ),
        RegressionScenario(
            name=VISION_LIST,
            goal="在纯视觉模式下打开测试 App 的列表页，确认页面标题后返回首页并 finish，reply 只填写页面标题",
            max_steps=10,
            vision_only=True,
            mode="vision_only",
            seed=seed,
            parameters=dict(params),
            verification_graph=build_vision_list_graph(LIST_TITLE),
        ),
    ]


DEFAULT_SCENARIOS = build_scenarios(seed=None)


@dataclass
class ScenarioResult:
    """单个场景回归结果。"""

    name: str
    mode: str
    vision_only: bool
    passed: bool
    status: str
    steps_executed: int
    stuck_recoveries: int
    duration_ms: int
    reply: str = ""
    blocked_reason: str = ""
    seed: Optional[int] = None
    parameters: dict[str, Any] = field(default_factory=dict)
    verification_graph_id: str = ""
    missing_nodes: list[str] = field(default_factory=list)
    kpis: dict[str, Any] = field(default_factory=dict)


@dataclass
class RegressionSummary:
    """E2E 回归结构化汇总报告（含种子与五项 Harness 操控硬指标）。"""

    mode: str
    total: int
    passed: int
    failed: int
    results: list[ScenarioResult] = field(default_factory=list)
    seed: Optional[int] = None
    kpis: dict[str, Any] = field(default_factory=dict)

    def to_dict(self) -> dict[str, Any]:
        return asdict(self)


def select_scenarios(
    mode: str = "all",
    scenario_name: Optional[str] = None,
    scenarios: Optional[list[RegressionScenario]] = None,
    seed: Optional[int | str] = None,
) -> list[RegressionScenario]:
    """按模式、名称或随机种子筛选并实例化回归场景。"""
    resolved_seed = resolve_seed(seed)
    if scenarios is not None:
        pool = list(scenarios)
    elif resolved_seed is not None:
        pool = build_scenarios(seed=resolved_seed)
    else:
        pool = list(DEFAULT_SCENARIOS)
    if mode != "all":
        pool = [item for item in pool if item.mode == mode]
    if scenario_name:
        pool = [item for item in pool if item.name == scenario_name]
    return pool


def _explicit_finish_reply(run_result: RunResult) -> str:
    """提取纯视觉回归所需的显式 finish reply（不接受 thought 回退）。"""
    for record in reversed(run_result.history):
        if record.action == "finish":
            return record.reply
    return run_result.reply


def _resolve_graph(scenario: RegressionScenario) -> Optional[FlowVerificationGraph]:
    if scenario.verification_graph is not None:
        return scenario.verification_graph
    if scenario.name == MULTI_PAGE:
        return build_multi_page_graph(str(scenario.parameters.get("form_text", FORM_TEXT)))
    if scenario.name == VISION_LIST:
        return build_vision_list_graph(str(scenario.parameters.get("list_title", LIST_TITLE)))
    return None


def run_scenarios(
    scenarios: list[RegressionScenario],
    runner: Callable[[RegressionScenario, ObservationHook], RunResult],
    mode: str = "all",
    seed: Optional[int] = None,
) -> RegressionSummary:
    """依次执行回归场景，基于声明式状态验证图裁决成败并汇总五项操控指标。"""
    results: list[ScenarioResult] = []
    kpi_inputs: list[tuple[bool, int, Optional[RunResult]]] = []

    for scenario in scenarios:
        started = time.monotonic()
        samples: list[ObservationSample] = []
        graph = _resolve_graph(scenario)
        graph_id = graph.id if graph is not None else ""
        eff_seed = scenario.seed if scenario.seed is not None else seed

        def observe(state: UiObservation, elements: list[dict[str, Any]]) -> None:
            samples.append(ObservationSample(state=state, elements=list(elements)))

        try:
            run_result = runner(scenario, observe)
            status = run_result.status
            reason = run_result.blocked_reason
            missing_nodes: list[str] = []
            if status == "finished":
                if graph is None:
                    status = "oracle_failed"
                    reason = "场景未配置独立验收判据"
                else:
                    verdict = evaluate_flow_graph(graph, samples, _explicit_finish_reply(run_result))
                    if not verdict.passed:
                        status = "oracle_failed"
                        reason = verdict.reason
                        missing_nodes = list(verdict.missing_nodes)
            duration_ms = round((time.monotonic() - started) * 1000)
            passed = status == "finished"
            scen_kpis = compute_harness_kpis([(passed, duration_ms, run_result)]).to_dict()
            kpi_inputs.append((passed, duration_ms, run_result))
            results.append(
                ScenarioResult(
                    name=scenario.name,
                    mode=scenario.mode,
                    vision_only=scenario.vision_only,
                    passed=passed,
                    status=status,
                    steps_executed=run_result.steps_executed,
                    stuck_recoveries=run_result.stuck_recoveries,
                    duration_ms=duration_ms,
                    reply=run_result.reply,
                    blocked_reason=reason,
                    seed=eff_seed,
                    parameters=dict(scenario.parameters),
                    verification_graph_id=graph_id,
                    missing_nodes=missing_nodes,
                    kpis=scen_kpis,
                )
            )
        except E2EAbort as aborted:
            run_result = aborted.result
            duration_ms = round((time.monotonic() - started) * 1000)
            scen_kpis = compute_harness_kpis([(False, duration_ms, run_result)]).to_dict()
            kpi_inputs.append((False, duration_ms, run_result))
            results.append(
                ScenarioResult(
                    name=scenario.name,
                    mode=scenario.mode,
                    vision_only=scenario.vision_only,
                    passed=False,
                    status=run_result.status,
                    steps_executed=run_result.steps_executed,
                    stuck_recoveries=run_result.stuck_recoveries,
                    duration_ms=duration_ms,
                    reply=run_result.reply,
                    blocked_reason=run_result.blocked_reason,
                    seed=eff_seed,
                    parameters=dict(scenario.parameters),
                    verification_graph_id=graph_id,
                    kpis=scen_kpis,
                )
            )
        except (AgentRuntimeError, BridgeError, OSError, subprocess.TimeoutExpired) as error:
            duration_ms = round((time.monotonic() - started) * 1000)
            kpi_inputs.append((False, duration_ms, None))
            results.append(
                ScenarioResult(
                    name=scenario.name,
                    mode=scenario.mode,
                    vision_only=scenario.vision_only,
                    passed=False,
                    status="error",
                    steps_executed=0,
                    stuck_recoveries=0,
                    duration_ms=duration_ms,
                    blocked_reason=common_fault_message(error),
                    seed=eff_seed,
                    parameters=dict(scenario.parameters),
                    verification_graph_id=graph_id,
                    kpis=compute_harness_kpis([]).to_dict(),
                )
            )

    passed_count = sum(1 for item in results if item.passed)
    overall_kpis = compute_harness_kpis(kpi_inputs).to_dict()
    return RegressionSummary(
        mode=mode,
        total=len(results),
        passed=passed_count,
        failed=len(results) - passed_count,
        results=results,
        seed=seed,
        kpis=overall_kpis,
    )


def _device_runner_factory(args: argparse.Namespace) -> Callable[[RegressionScenario, ObservationHook], RunResult]:
    def _run(scenario: RegressionScenario, observe: ObservationHook) -> RunResult:
        run_args = argparse.Namespace(
            goal=scenario.goal,
            max_steps=scenario.max_steps,
            stuck_threshold=args.stuck_threshold,
            max_recoveries=args.max_recoveries,
            vision_only=scenario.vision_only,
            serial=args.serial,
            state_dir=args.state_dir,
            keep_current=False,
            keep_sharing=args.keep_sharing,
            allow_risky=False,
            executor=args.executor,
            hid_host=args.hid_host,
            hid_port=args.hid_port,
            hid_token=args.hid_token,
            summary_json=None,
        )
        return execute_goal(run_args, on_observation=observe)

    return _run


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(description="多步长任务与纯视觉模式 E2E 参数化状态验证图评测入口")
    parser.add_argument("--mode", choices=["all", "multi_step", "vision_only"], default="all")
    parser.add_argument("--scenario", help="仅运行指定名称的场景")
    parser.add_argument("--seed", help="参数化任务生成种子（整数或 random；省略则使用默认固定基线）")
    parser.add_argument("--graph-file", type=Path, help="自定义声明式状态验证图路径（YAML 或 JSON）")
    parser.add_argument("--executor", choices=["adb", "hid"], default="hid")
    parser.add_argument("--serial")
    parser.add_argument("--state-dir", type=Path, default=STATE_DIR)
    parser.add_argument("--stuck-threshold", type=int, default=3)
    parser.add_argument("--max-recoveries", type=int, default=2)
    parser.add_argument("--keep-sharing", action="store_true")
    parser.add_argument("--hid-host")
    parser.add_argument("--hid-port")
    parser.add_argument("--hid-token")
    parser.add_argument("--output", type=Path, help="写入结构化 JSON 汇总的路径")
    parser.add_argument("--list", action="store_true", help="列出预设场景并退出")
    return parser


def main() -> None:
    parser = build_parser()
    args = parser.parse_args()
    try:
        resolved_seed = resolve_seed(args.seed)
    except ValueError:
        parser.exit(2, f"非法种子参数: {args.seed!r}（需为整数或 random）\n")
    scenarios = select_scenarios(mode=args.mode, scenario_name=args.scenario, seed=resolved_seed)
    if args.graph_file:
        custom_graph = load_verification_graph(args.graph_file)
        scenarios = [replace(s, verification_graph=custom_graph) for s in scenarios]
    if args.list:
        print(json.dumps([asdict(s) for s in scenarios], ensure_ascii=False, indent=2))
        return
    if not scenarios:
        parser.exit(1, "没有匹配的回归场景\n")

    summary = run_scenarios(scenarios, _device_runner_factory(args), mode=args.mode, seed=resolved_seed)
    payload = json.dumps(summary.to_dict(), ensure_ascii=False, indent=2)
    if args.output:
        args.output.parent.mkdir(parents=True, exist_ok=True)
        args.output.write_text(payload, encoding="utf-8")
    print(payload)
    print(format_kpi_console_summary(HarnessKpiReport(**summary.kpis), seed=resolved_seed), file=sys.stderr)
    if summary.failed > 0:
        if all(item.status == "ask_user" for item in summary.results if not item.passed):
            raise SystemExit(3)
        raise SystemExit(1)


if __name__ == "__main__":
    main()
