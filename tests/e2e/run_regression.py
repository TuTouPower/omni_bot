#!/usr/bin/env python3
"""多步靶场模型回归：通过端侧开放 API 驱动手机真实 LocalAgentRuntime。

回归始终强制切入 DEV_TEST 开发测试围栏，只操作测试靶场与许可系统界面。
"""
import argparse
import json
import logging
import os
import subprocess
import sys
import time
from dataclasses import asdict, dataclass, field, replace
from pathlib import Path
from typing import Any, Callable, Optional

SCRIPT_DIR = Path(__file__).resolve().parent
ROOT = SCRIPT_DIR.parents[1]
for path in (SCRIPT_DIR,):
    if str(path) not in sys.path:
        sys.path.insert(0, str(path))

from device_adb import DeviceAdb, DeviceError, DeviceWindowSampler
from adb_common import TEST_APP
from flow_benchmark import (
    FlowVerificationGraph,
    ObservationSample,
    WindowState,
    build_multi_page_graph,
    evaluate_flow_graph,
    format_kpi_console_summary,
    instantiate_parameters,
    load_verification_graph,
    resolve_seed,
)
from flow_kpis import (
    HarnessKpiReport,
    HarnessRunResult,
    compute_harness_kpis,
)
from harness_api import (
    HarnessApiError,
    OpenApiClient,
    ParsedRuntimeLog,
    build_run_result,
    parse_runtime_log,
)

logger = logging.getLogger(__name__)

TERMINAL_STATUSES = frozenset(
    {
        "finished",
        "finished_partial",
        "finished_blocked",
        "blocked_goal",
        "blocked_risk",
        "blocked_stale",
        "blocked_decision",
        "blocked_execution",
        "stopped_stuck",
        "blocked_non_multimodal",
        "stopped",
        "max_steps",
        "max_time",
        "rejected",
        "ask_user",
    }
)
RUNNING_STATUSES = frozenset({"running", "ask_user"})


@dataclass(frozen=True)
class RegressionScenario:
    """回归测试场景定义（支持参数化种子与声明式状态验证图）。"""

    name: str
    goal: str
    max_steps: int = 14
    mode: str = "multi_step"
    seed: Optional[int] = None
    parameters: dict[str, Any] = field(default_factory=dict)
    verification_graph: Optional[FlowVerificationGraph] = None


MULTI_PAGE = "multi_page_navigation_and_chinese_form"
LIST_TITLE = "列表页"
FORM_TEXT = "你好，测试"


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
            max_steps=20,
            mode="multi_step",
            seed=seed,
            parameters=dict(params),
            verification_graph=build_multi_page_graph(form_text),
        ),
    ]


DEFAULT_SCENARIOS = build_scenarios(seed=None)


@dataclass
class ScenarioResult:
    """单个场景回归结果。"""

    name: str
    mode: str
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


def _resolve_graph(scenario: RegressionScenario) -> Optional[FlowVerificationGraph]:
    if scenario.verification_graph is not None:
        return scenario.verification_graph
    if scenario.name == MULTI_PAGE:
        return build_multi_page_graph(str(scenario.parameters.get("form_text", FORM_TEXT)))
    return None


def common_fault_message(error: BaseException) -> str:
    """把 API、设备、I/O 与子进程超时转成可诊断的中文原因。"""
    if isinstance(error, subprocess.TimeoutExpired):
        return f"命令超时: {error.cmd}（{error.timeout} 秒）"
    if isinstance(error, OSError):
        return f"I/O 错误: {error}"
    return str(error) or error.__class__.__name__


def _observe_sample(observe: Callable[[WindowState, list[dict]], None], sample: ObservationSample) -> None:
    observe(sample.state, sample.elements)


def build_api_runner(
    args: argparse.Namespace,
    client: OpenApiClient,
    sampler: DeviceWindowSampler,
    *,
    sleep: Callable[[float], None] = time.sleep,
    clock: Callable[[], float] = time.monotonic,
) -> Callable[[RegressionScenario, Callable[[WindowState, list[dict]], None]], HarnessRunResult]:
    """构造通过端侧开放 API 驱动真实 Agent 的场景执行器。"""

    def run(
        scenario: RegressionScenario,
        observe: Callable[[WindowState, list[dict]], None],
    ) -> HarnessRunResult:
        original = {}
        task_id: Optional[str] = None
        stopped = False
        last_task: dict = {}
        try:
            original = dict(client.get_settings().get("settings") or {})
            runtime_patch = {
                "scope_mode": "DEV_TEST",
                "execution_limit_mode": "STEPS",
                "max_steps": scenario.max_steps,
            }
            client.patch_settings(runtime_patch)
            applied = dict(client.get_settings().get("settings") or {})
            if applied.get("scope_mode") != "DEV_TEST":
                raise HarnessApiError(
                    "无法切入 DEV_TEST 开发测试围栏，拒绝执行模型回归"
                )

            sampler.prepare()
            ready_deadline = clock() + float(args.ready_timeout)
            while True:
                observation = client.observation()
                if (
                    observation.get("ok") is True
                    and observation.get("foreground_package") == TEST_APP
                ):
                    break
                if clock() >= ready_deadline:
                    raise HarnessApiError(
                        "测试靶场未进入前台或无障碍窗口不可读，拒绝启动模型回归"
                    )
                sleep(0.5)
            _observe_sample(observe, sampler.sample())
            sleep(1.0)

            created = client.create_task(scenario.goal)
            task_id = str(created.get("task_id") or "")
            if not task_id:
                raise HarnessApiError("开放 API 未返回 task_id")

            deadline = clock() + max(0.0, float(args.task_timeout))
            while True:
                last_task = client.get_task(task_id)
                status = str(last_task.get("status") or "")
                if status in TERMINAL_STATUSES:
                    break
                if clock() >= deadline:
                    stopped = True
                    client.stop_all()
                    raise HarnessApiError(
                        f"任务超时（{args.task_timeout:g} 秒），已调用开放 API 急停"
                    )
                _observe_sample(observe, sampler.sample())
                sleep(float(args.poll_interval))

            # 终态后再采一次，供 has_post_finish_sample 的最终页裁决。
            _observe_sample(observe, sampler.sample())

            parsed = ParsedRuntimeLog()
            log_id = last_task.get("runtime_log_id")
            if isinstance(log_id, str) and log_id:
                parsed = parse_runtime_log(
                    str(client.get_runtime_log(log_id).get("steps_jsonl") or "")
                )
            return build_run_result(last_task, parsed)
        finally:
            if task_id and not stopped:
                try:
                    current = client.get_task(task_id)
                    if str(current.get("status") or "") in RUNNING_STATUSES:
                        client.stop_all()
                except Exception as error:  # noqa: BLE001 - 清理失败不覆盖主结果
                    logger.warning("回归结束清理任务失败: %s", error)
            restore = {
                key: original[key]
                for key in ("scope_mode", "execution_limit_mode", "max_steps")
                if key in original
            }
            if restore:
                try:
                    client.patch_settings(restore)
                except Exception as error:  # noqa: BLE001 - 恢复失败需可追溯
                    logger.warning("恢复回归前设置失败: %s", error)

    return run


def run_scenarios(
    scenarios: list[RegressionScenario],
    runner: Callable[[RegressionScenario, Callable[[WindowState, list[dict]], None]], HarnessRunResult],
    mode: str = "all",
    seed: Optional[int] = None,
) -> RegressionSummary:
    """依次执行回归场景，基于声明式状态验证图裁决成败并汇总五项操控指标。"""
    results: list[ScenarioResult] = []
    kpi_inputs: list[tuple[bool, int, Optional[HarnessRunResult]]] = []

    for scenario in scenarios:
        started = time.monotonic()
        samples: list[ObservationSample] = []
        graph = _resolve_graph(scenario)
        graph_id = graph.id if graph is not None else ""
        eff_seed = scenario.seed if scenario.seed is not None else seed

        def observe(state: WindowState, elements: list[dict[str, Any]]) -> None:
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
                    verdict = evaluate_flow_graph(graph, samples, run_result.finish_reply)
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
        except (HarnessApiError, DeviceError, OSError, subprocess.TimeoutExpired) as error:
            duration_ms = round((time.monotonic() - started) * 1000)
            kpi_inputs.append((False, duration_ms, None))
            results.append(
                ScenarioResult(
                    name=scenario.name,
                    mode=scenario.mode,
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


def resolve_api_client(args: argparse.Namespace) -> OpenApiClient:
    """解析 Token 与地址；默认经 ADB 本机端口转发访问手机端开放 API。"""
    token = (args.api_token or os.environ.get("OMNI_BOT_API_TOKEN") or "").strip()
    if not token:
        raise HarnessApiError(
            "缺少开放 API Token；请从手机设置页复制后通过 --api-token 或 "
            "OMNI_BOT_API_TOKEN 提供"
        )
    if args.api_url:
        base_url = args.api_url
    else:
        adb = DeviceAdb(args.serial)
        adb.run(
            "forward",
            f"tcp:{args.api_port}",
            f"tcp:{args.api_port}",
        )
        base_url = f"http://127.0.0.1:{args.api_port}"
    client = OpenApiClient(base_url, token, timeout=args.api_timeout)
    health = client.health()
    if health.get("ok") is not True:
        raise HarnessApiError("开放 API 健康检查未通过；请确认手机端已开启开放 API")
    return client


def _device_runner_factory(
    args: argparse.Namespace,
) -> Callable[[RegressionScenario, Callable[[WindowState, list[dict]], None]], HarnessRunResult]:
    client = resolve_api_client(args)
    sampler = DeviceWindowSampler(DeviceAdb(args.serial), client)
    return build_api_runner(args, client, sampler)


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(description="通过端侧开放 API 的参数化状态验证图模型回归")
    parser.add_argument("--mode", choices=["all", "multi_step"], default="all")
    parser.add_argument("--scenario", help="仅运行指定名称的场景")
    parser.add_argument("--seed", help="参数化任务生成种子（整数或 random；省略则使用默认固定基线）")
    parser.add_argument("--graph-file", type=Path, help="自定义声明式状态验证图路径（YAML 或 JSON）")
    parser.add_argument("--serial", help="ADB 设备序列号")
    parser.add_argument("--api-url", help="端侧开放 API 地址；省略时经 ADB 端口转发访问本机回环")
    parser.add_argument("--api-token", help="开放 API Bearer Token；也可用 OMNI_BOT_API_TOKEN")
    parser.add_argument("--api-port", type=int, default=8765)
    parser.add_argument("--api-timeout", type=float, default=15.0)
    parser.add_argument("--poll-interval", type=float, default=1.0)
    parser.add_argument("--ready-timeout", type=float, default=15.0)
    parser.add_argument("--task-timeout", type=float, default=300.0)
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

    try:
        runner = _device_runner_factory(args)
    except (HarnessApiError, DeviceError, OSError, subprocess.TimeoutExpired) as error:
        parser.exit(1, f"{common_fault_message(error)}\n")
    summary = run_scenarios(scenarios, runner, mode=args.mode, seed=resolved_seed)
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
