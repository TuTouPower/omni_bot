"""靶场参数化种子生成、声明式状态验证图（MobiFlow DAG）与五项 Harness 操控指标。"""
from __future__ import annotations

import json
import random
import secrets
from dataclasses import asdict, dataclass, field
from pathlib import Path
from typing import Any, Optional

from agent_runtime import RunResult
from agent_runtime_common import TEST_APP
from agent_runtime_observation import UiObservation

PERSON_NAMES = (
    "林知夏", "周牧野", "苏晚晴", "陈嘉树", "许星河", "顾清欢", "唐景行", "沈书意",
    "陆云深", "宋知微", "江屿白", "温南枝", "谢怀瑾", "叶明澜", "韩叙白", "程予安",
)
LIST_ITEMS = (
    "蓝牙触控校准", "离线唤醒模型", "随身小账本", "高风险付款拦截", "免键盘直填", "纯视觉兜底",
    "配对安全窗口", "无线固件升级", "剪贴板瞬态粘贴", "低功耗闭眼待命", "语义索引视图", "防重复黑名单",
)
FILTER_KEYWORDS = (
    "校准", "唤醒", "账本", "拦截", "直填", "视觉", "配对", "升级", "粘贴", "待命", "语义", "黑名单",
)
TOGGLE_OPTIONS = (
    "开启语音提示", "仅无线触控", "保留历史摘要", "自动回退相对指针",
    "启用安全护栏", "严格回读核验", "隐藏悬浮胶囊", "深色外观主题",
)


def resolve_seed(seed_arg: Optional[int | str]) -> Optional[int]:
    """解析命令行或调用方传入的种子参数；支持 None、'random' 或显式整数。"""
    if seed_arg is None or seed_arg == "":
        return None
    if isinstance(seed_arg, int) and not isinstance(seed_arg, bool):
        return seed_arg
    raw = str(seed_arg).strip()
    if not raw:
        return None
    if raw.lower() == "random":
        return secrets.randbelow(2**31 - 1) + 1
    return int(raw)


def instantiate_parameters(seed: int) -> dict[str, Any]:
    """按确定性整数种子生成靶场任务参数（相同种子完全复现，相邻异种子互不碰撞）。"""
    normalized = int(seed)
    rng = random.Random(normalized)
    person_name = PERSON_NAMES[(normalized * 7 + 3) % len(PERSON_NAMES)]
    list_item = LIST_ITEMS[(normalized * 5 + 1) % len(LIST_ITEMS)]
    filter_keyword = FILTER_KEYWORDS[(normalized * 5 + 4) % len(FILTER_KEYWORDS)]
    toggle_option = TOGGLE_OPTIONS[(normalized * 3 + 2) % len(TOGGLE_OPTIONS)]
    quantity = 2 + ((normalized * 37 + rng.randint(0, 96)) % 97)
    remark_text = f"{person_name}预约{quantity}份·{toggle_option}"
    form_text = f"你好，{person_name}（{remark_text}）"
    return {
        "person_name": person_name,
        "list_item": list_item,
        "filter_keyword": filter_keyword,
        "toggle_option": toggle_option,
        "quantity": quantity,
        "remark_text": remark_text,
        "form_text": form_text,
        "list_title": "列表页",
    }


@dataclass(frozen=True)
class ObservationSample:
    """单次界面观察样本（活动窗口状态 + 控件树条目）。"""
    state: UiObservation
    elements: list[dict[str, Any]]


def _parse_scalar_or_inline(value: str) -> Any:
    raw = value.strip()
    if raw.startswith("[") and raw.endswith("]"):
        try:
            return json.loads(raw)
        except json.JSONDecodeError:
            inner = raw[1:-1].strip()
            if not inner:
                return []
            return [_parse_scalar_or_inline(part) for part in inner.split(",")]
    if (raw.startswith('"') and raw.endswith('"')) or (raw.startswith("'") and raw.endswith("'")):
        return raw[1:-1]
    lowered = raw.lower()
    if lowered == "true":
        return True
    if lowered == "false":
        return False
    if lowered in ("null", "~", "none"):
        return None
    if raw.lstrip("-").isdigit():
        return int(raw)
    return raw


def _parse_simple_yaml(text: str) -> dict[str, Any]:
    lines: list[tuple[int, str]] = []
    for raw_line in text.splitlines():
        stripped = raw_line.strip()
        if not stripped or stripped.startswith("#"):
            continue
        indent = len(raw_line) - len(raw_line.lstrip(" "))
        lines.append((indent, stripped))

    def parse_block(idx: int, base_indent: int) -> tuple[Any, int]:
        if idx >= len(lines):
            return {}, idx
        if lines[idx][1].startswith("- "):
            items: list[Any] = []
            while idx < len(lines) and lines[idx][0] == base_indent and lines[idx][1].startswith("- "):
                rest = lines[idx][1][2:].strip()
                if rest.startswith("[") or ":" not in rest or rest.startswith(('"', "'")):
                    items.append(_parse_scalar_or_inline(rest))
                    idx += 1
                    continue
                item_map: dict[str, Any] = {}
                key, _, val = rest.partition(":")
                key, val = key.strip(), val.strip()
                idx += 1
                if not val and idx < len(lines) and lines[idx][0] > base_indent:
                    item_map[key], idx = parse_block(idx, lines[idx][0])
                else:
                    item_map[key] = _parse_scalar_or_inline(val)
                while idx < len(lines) and lines[idx][0] > base_indent:
                    prop_indent, prop_text = lines[idx]
                    pk, _, pv = prop_text.partition(":")
                    pk, pv = pk.strip(), pv.strip()
                    idx += 1
                    if not pv and idx < len(lines) and lines[idx][0] > prop_indent:
                        item_map[pk], idx = parse_block(idx, lines[idx][0])
                    else:
                        item_map[pk] = _parse_scalar_or_inline(pv)
                items.append(item_map)
            return items, idx

        mapping: dict[str, Any] = {}
        while idx < len(lines) and lines[idx][0] == base_indent and not lines[idx][1].startswith("- "):
            key, _, val = lines[idx][1].partition(":")
            key, val = key.strip(), val.strip()
            idx += 1
            if not val and idx < len(lines) and lines[idx][0] > base_indent:
                mapping[key], idx = parse_block(idx, lines[idx][0])
            else:
                mapping[key] = _parse_scalar_or_inline(val)
        return mapping, idx

    parsed, _ = parse_block(0, lines[0][0] if lines else 0)
    if not isinstance(parsed, dict):
        raise ValueError("状态验证图顶层必须为字典结构")
    return parsed


@dataclass(frozen=True)
class ConditionMatch:
    """单个状态节点的界面与汇报匹配条件。"""
    package: Optional[str] = TEST_APP
    require_unlocked: bool = True
    resource_ids: tuple[str, ...] = ()
    controls_all: tuple[tuple[str, str], ...] = ()
    controls_any: tuple[tuple[str, str], ...] = ()
    all_texts: tuple[str, ...] = ()
    any_texts: tuple[str, ...] = ()
    reply_equals: Optional[str] = None
    reply_contains_all: tuple[str, ...] = ()
    reply_only: bool = False

    @classmethod
    def from_dict(cls, data: dict[str, Any]) -> ConditionMatch:
        return cls(
            package=data.get("package", TEST_APP),
            require_unlocked=bool(data.get("require_unlocked", True)),
            resource_ids=tuple(str(x) for x in data.get("resource_ids", ())),
            controls_all=tuple((str(a), str(b)) for a, b in data.get("controls_all", ())),
            controls_any=tuple((str(a), str(b)) for a, b in data.get("controls_any", ())),
            all_texts=tuple(str(x) for x in data.get("all_texts", ())),
            any_texts=tuple(str(x) for x in data.get("any_texts", ())),
            reply_equals=None if data.get("reply_equals") is None else str(data["reply_equals"]),
            reply_contains_all=tuple(str(x) for x in data.get("reply_contains_all", ())),
            reply_only=bool(data.get("reply_only", False)),
        )

    def matches(self, sample: Optional[ObservationSample], explicit_reply: str) -> bool:
        if self.reply_equals is not None and explicit_reply != self.reply_equals:
            return False
        if self.reply_contains_all and not all(sub in explicit_reply for sub in self.reply_contains_all):
            return False
        if self.reply_only:
            return True
        if sample is None or (self.require_unlocked and not sample.state.unlocked):
            return False
        if self.package and sample.state.package != self.package:
            return False
        elems = [e for e in sample.elements if not self.package or e.get("package") == self.package]
        pairs = {(str(e.get("resource_id", "")), str(e.get("text", ""))) for e in elems}
        res_ids = {str(e.get("resource_id", "")) for e in elems}
        texts = [str(e.get("text", "")) for e in elems]
        if self.resource_ids and not all(rid in res_ids for rid in self.resource_ids):
            return False
        if self.controls_all and not all(pair in pairs for pair in self.controls_all):
            return False
        if self.controls_any and not any(pair in pairs for pair in self.controls_any):
            return False
        if self.all_texts and not all(any(kw in t for t in texts) for kw in self.all_texts):
            return False
        if self.any_texts and not any(any(kw in t for t in texts) for kw in self.any_texts):
            return False
        return True


@dataclass(frozen=True)
class FlowNode:
    """MobiFlow 式声明式验证图节点（deps 为 AND 前置，next 为 OR 后继分支）。"""
    id: str
    description: str
    deps: tuple[str, ...] = ()
    next: tuple[str, ...] = ()
    terminal: bool = False
    check_on_final_only: bool = False
    match: ConditionMatch = field(default_factory=ConditionMatch)

    @classmethod
    def from_dict(cls, data: dict[str, Any]) -> FlowNode:
        return cls(
            id=str(data["id"]),
            description=str(data.get("description", data["id"])),
            deps=tuple(str(x) for x in data.get("deps", ())),
            next=tuple(str(x) for x in data.get("next", ())),
            terminal=bool(data.get("terminal", False)),
            check_on_final_only=bool(data.get("check_on_final_only", False)),
            match=ConditionMatch.from_dict(dict(data.get("match") or {})),
        )


@dataclass(frozen=True)
class FlowVerificationGraph:
    """声明式状态验证图。"""
    id: str
    nodes: tuple[FlowNode, ...]
    has_post_finish_sample: bool = True

    @classmethod
    def from_dict(cls, data: dict[str, Any]) -> FlowVerificationGraph:
        return cls(
            id=str(data.get("id", "flow_graph")),
            nodes=tuple(FlowNode.from_dict(item) for item in data.get("nodes", ())),
            has_post_finish_sample=bool(data.get("has_post_finish_sample", True)),
        )

    def to_dict(self) -> dict[str, Any]:
        return asdict(self)


@dataclass(frozen=True)
class GraphEvaluation:
    """验证图独立判定结果与缺失节点诊断。"""
    passed: bool
    satisfied_steps: dict[str, int]
    missing_nodes: tuple[str, ...] = ()
    reason: str = ""


def load_verification_graph(raw: str | Path | dict[str, Any]) -> FlowVerificationGraph:
    """从字典、JSON 文本、YAML 文本或文件路径加载状态验证图。"""
    if isinstance(raw, dict):
        return FlowVerificationGraph.from_dict(raw)
    text = raw.read_text(encoding="utf-8") if isinstance(raw, Path) else str(raw)
    stripped = text.strip()
    if stripped.startswith("{"):
        return FlowVerificationGraph.from_dict(json.loads(stripped))
    return FlowVerificationGraph.from_dict(_parse_simple_yaml(text))


def evaluate_flow_graph(
    graph: FlowVerificationGraph,
    observations: list[ObservationSample],
    explicit_reply: str = "",
) -> GraphEvaluation:
    """独立执行验证图的 deps(AND) / next(OR) 状态流转判定并生成缺失节点诊断。"""
    node_map = {n.id: n for n in graph.nodes}
    earliest: dict[str, int] = {}
    pre_end = max(0, len(observations) - 1) if graph.has_post_finish_sample else len(observations)
    for _ in range(len(graph.nodes) + 1):
        progressed = False
        for node in graph.nodes:
            if node.id in earliest or not all(d in earliest for d in node.deps):
                continue
            min_idx = max((earliest[d] for d in node.deps), default=-1) + 1
            if node.match.reply_only:
                if (observations or not node.deps) and node.match.matches(None, explicit_reply):
                    earliest[node.id] = max(0, min_idx - 1)
                    progressed = True
            elif node.check_on_final_only:
                final_idx = len(observations) - 1
                if final_idx >= 0 and final_idx >= min_idx and node.match.matches(observations[final_idx], explicit_reply):
                    earliest[node.id] = final_idx
                    progressed = True
            else:
                for idx in range(min_idx, pre_end):
                    if node.match.matches(observations[idx], explicit_reply):
                        earliest[node.id] = idx
                        progressed = True
                        break
        if not progressed:
            break

    memo: dict[str, bool] = {}

    def valid_path(nid: str, visiting: frozenset[str] = frozenset()) -> bool:
        if nid in memo:
            return memo[nid]
        if nid in visiting or nid not in earliest or nid not in node_map:
            return False
        node = node_map[nid]
        if not all(d in earliest for d in node.deps):
            memo[nid] = False
            return False
        if node.terminal and not node.next:
            memo[nid] = True
            return True
        ok = bool(node.next) and any(valid_path(nxt, visiting | {nid}) for nxt in node.next)
        memo[nid] = ok or node.terminal
        return memo[nid]

    roots = [n.id for n in graph.nodes if not n.deps] or ([graph.nodes[0].id] if graph.nodes else [])
    if roots and all(valid_path(r) for r in roots):
        return GraphEvaluation(passed=True, satisfied_steps=earliest)

    missing: list[str] = []
    seen_frontier: set[str] = set()

    def collect_missing(nid: str) -> None:
        if nid in seen_frontier or nid not in node_map:
            return
        seen_frontier.add(nid)
        node = node_map[nid]
        if nid not in earliest:
            unmet_deps = [d for d in node.deps if d not in earliest]
            for dep in unmet_deps or [nid]:
                if dep not in missing:
                    missing.append(dep)
            return
        if valid_path(nid):
            return
        progressed_next = [nxt for nxt in node.next if nxt in earliest]
        for target in progressed_next or list(node.next):
            collect_missing(target)

    for root in roots:
        collect_missing(root)
    if not missing:
        missing = [n.id for n in graph.nodes if n.id not in earliest][:1]
    details = [f"[{mid}] {node_map[mid].description}" if mid in node_map else f"[{mid}]" for mid in missing]
    return GraphEvaluation(
        passed=False,
        satisfied_steps=earliest,
        missing_nodes=tuple(missing),
        reason=f"状态验证图未通过，缺失节点：{' / '.join(details)}",
    )


def build_multi_page_graph(form_text: str) -> FlowVerificationGraph:
    """构造多页面导航与参数化表单填写的状态验证图。"""
    home_ctrl = [[f"{TEST_APP}:id/tvHomeStatus", "当前页面：首页"]]
    return FlowVerificationGraph.from_dict({
        "id": "multi_page_navigation_and_chinese_form",
        "has_post_finish_sample": True,
        "nodes": [
            {"id": "init_home", "description": "未按顺序观察到初始首页", "deps": [], "next": ["list_page"], "match": {"controls_all": home_ctrl}},
            {"id": "list_page", "description": "未按顺序观察到列表页", "deps": ["init_home"], "next": ["back_home"], "match": {"controls_all": [[f"{TEST_APP}:id/tvListTitle", "列表页"]]}},
            {"id": "back_home", "description": "未按顺序观察到列表页后返回首页", "deps": ["list_page"], "next": ["filled_form"], "match": {"controls_all": home_ctrl}},
            {"id": "filled_form", "description": f"未按顺序观察到表单页输入框内容「{form_text}」", "deps": ["back_home"], "next": ["final_home"], "match": {"controls_all": [[f"{TEST_APP}:id/tvFormTitle", "表单页"]], "controls_any": [[f"{TEST_APP}:id/etName", form_text], [f"{TEST_APP}:id/etNote", form_text]]}},
            {"id": "final_home", "description": "未观察到最终首页", "deps": ["filled_form"], "next": [], "terminal": True, "check_on_final_only": True, "match": {"controls_all": home_ctrl}},
        ],
    })


def build_vision_list_graph(list_title: str) -> FlowVerificationGraph:
    """构造纯视觉模式打开列表页并汇报标题的状态验证图。"""
    home_ctrl = [[f"{TEST_APP}:id/tvHomeStatus", "当前页面：首页"]]
    return FlowVerificationGraph.from_dict({
        "id": "vision_only_list_and_back",
        "has_post_finish_sample": True,
        "nodes": [
            {"id": "init_home", "description": "未按顺序观察到初始首页", "deps": [], "next": ["list_page"], "match": {"controls_all": home_ctrl}},
            {"id": "list_page", "description": "未按顺序观察到列表页", "deps": ["init_home"], "next": ["final_home"], "match": {"controls_all": [[f"{TEST_APP}:id/tvListTitle", list_title]]}},
            {"id": "final_home", "description": "未观察到最终首页", "deps": ["list_page"], "next": ["report_title"], "check_on_final_only": True, "match": {"controls_all": home_ctrl}},
            {"id": "report_title", "description": f"模型未汇报观察到的列表标题「{list_title}」", "deps": ["final_home"], "next": [], "terminal": True, "match": {"reply_only": True, "reply_equals": list_title}},
        ],
    })

from flow_kpis import HarnessKpiReport, compute_harness_kpis, format_kpi_console_summary  # noqa: E402
