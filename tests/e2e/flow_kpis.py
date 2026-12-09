"""Mobile Phone-Use Harness 五项核心操控质量指标聚合与控制台摘要格式化。"""
from __future__ import annotations

from dataclasses import asdict, dataclass, field
from typing import Any, Optional


@dataclass(frozen=True)
class HarnessStepRecord:
    """单步动作与回读结果，字段语义与原回归轨迹保持一致。"""

    step: int
    package: str
    action: str
    description: str
    changed: str
    duration_ms: int = 0
    blocked_reason: str = ""
    reply: str = ""


@dataclass
class HarnessRunResult:
    """单个场景的端侧执行结果，供验证图与 KPI 消费。"""

    status: str
    steps_executed: int
    stuck_recoveries: int = 0
    reply: str = ""
    finish_reply: str = ""
    blocked_reason: str = ""
    history: list[HarnessStepRecord] = field(default_factory=list)


@dataclass(frozen=True)
class HarnessKpiReport:
    """五项 Harness 操控硬指标汇总（零分母场景统一安全输出 0.0）。"""
    first_tap_accuracy: float = 0.0
    first_text_landing_rate: float = 0.0
    avg_completed_steps: float = 0.0
    avg_step_duration_ms: float = 0.0
    no_change_recovery_rate: float = 0.0
    tap_first_hit: int = 0
    tap_targets_total: int = 0
    text_first_landed: int = 0
    text_targets_total: int = 0
    completed_scenarios: int = 0
    total_steps: int = 0
    no_change_recovered: int = 0
    no_change_episodes: int = 0

    def to_dict(self) -> dict[str, Any]:
        return asdict(self)


def _safe_ratio(numerator: float, denominator: int) -> float:
    return round(numerator / denominator, 4) if denominator > 0 else 0.0


def compute_harness_kpis(
    runs: list[tuple[bool, int, Optional[HarnessRunResult]]],
) -> HarnessKpiReport:
    """从 (passed, scenario_duration_ms, HarnessRunResult) 序列计算五项操控质量指标。"""
    tap_hit = 0
    tap_total = 0
    text_landed = 0
    text_total = 0
    completed_count = 0
    completed_steps_sum = 0
    total_steps = 0
    total_duration_ms = 0
    no_change_recovered = 0
    no_change_episodes = 0

    for passed, scenario_duration_ms, run_result in runs:
        if run_result is None:
            continue
        history = list(run_result.history)
        steps_count = len(history) if history else max(0, int(run_result.steps_executed))
        if passed:
            completed_count += 1
            completed_steps_sum += int(run_result.steps_executed)
        total_steps += steps_count
        step_dur_sum = sum(max(0, int(getattr(rec, "duration_ms", 0))) for rec in history)
        if step_dur_sum > 0:
            total_duration_ms += step_dur_sum
        elif steps_count > 0:
            total_duration_ms += max(0, int(scenario_duration_ms))

        pending_failed_tap: Optional[tuple[str, str]] = None
        unlanded_texts: set[tuple[str, str]] = set()
        active_stall_sig: Optional[tuple[str, str]] = None
        switched_during_stall = False

        for rec in history:
            progressed = rec.changed == "是" and not rec.blocked_reason
            if rec.action in ("tap", "tap_element", "long_press"):
                sig = (rec.package, rec.description)
                if pending_failed_tap == sig:
                    if progressed:
                        pending_failed_tap = None
                else:
                    tap_total += 1
                    if progressed:
                        tap_hit += 1
                        pending_failed_tap = None
                    else:
                        pending_failed_tap = sig
            elif progressed:
                pending_failed_tap = None

            if rec.action in ("input_text", "type"):
                tkey = (rec.package, rec.description)
                if tkey in unlanded_texts:
                    if progressed:
                        unlanded_texts.discard(tkey)
                else:
                    text_total += 1
                    if progressed:
                        text_landed += 1
                    else:
                        unlanded_texts.add(tkey)

            if rec.action in ("finish", "ask_user"):
                continue
            cur_sig = (rec.action, rec.description)
            if active_stall_sig is None:
                if rec.changed == "否":
                    no_change_episodes += 1
                    active_stall_sig = cur_sig
                    switched_during_stall = False
            else:
                if cur_sig != active_stall_sig:
                    switched_during_stall = True
                if progressed:
                    if switched_during_stall and run_result.status != "stopped_stuck":
                        no_change_recovered += 1
                    active_stall_sig = None
                    switched_during_stall = False

    return HarnessKpiReport(
        first_tap_accuracy=_safe_ratio(tap_hit, tap_total),
        first_text_landing_rate=_safe_ratio(text_landed, text_total),
        avg_completed_steps=_safe_ratio(completed_steps_sum, completed_count),
        avg_step_duration_ms=_safe_ratio(total_duration_ms, total_steps),
        no_change_recovery_rate=_safe_ratio(no_change_recovered, no_change_episodes),
        tap_first_hit=tap_hit,
        tap_targets_total=tap_total,
        text_first_landed=text_landed,
        text_targets_total=text_total,
        completed_scenarios=completed_count,
        total_steps=total_steps,
        no_change_recovered=no_change_recovered,
        no_change_episodes=no_change_episodes,
    )


def format_kpi_console_summary(kpis: HarnessKpiReport, seed: Optional[int] = None) -> str:
    """渲染五项核心操控指标的控制台中文摘要行。"""
    seed_tag = f" | 种子: {seed}" if seed is not None else ""
    return (
        f"[Harness 操控指标{seed_tag}] "
        f"一次点准率: {kpis.first_tap_accuracy * 100:.1f}% ({kpis.tap_first_hit}/{kpis.tap_targets_total}) | "
        f"文字一次上屏率: {kpis.first_text_landing_rate * 100:.1f}% ({kpis.text_first_landed}/{kpis.text_targets_total}) | "
        f"平均完成步数: {kpis.avg_completed_steps:.2f} | "
        f"单步平均耗时: {kpis.avg_step_duration_ms:.1f}ms | "
        f"无变化卡死自救率: {kpis.no_change_recovery_rate * 100:.1f}% ({kpis.no_change_recovered}/{kpis.no_change_episodes})"
    )
