#!/usr/bin/env python3
"""零依赖发现欧宝设备：mDNS (_obot._tcp) + 同网段 /24 HTTP 探活双通道合并。

仅使用 Python 标准库。输出严格同构 JSON 数组（字段：device_id, device_name,
device_group, base_url, edition, busy, peripheral_link, board_name,
discovery_source），合并结果写入 ~/.obot/devices.json（按 device_id 去重）。
用法: find_devices.py [--simulate] [--subnet 192.168.1.0/24] [--port 8765]
                      [--timeout-ms 450] [--cache PATH]
"""
import argparse
import ipaddress
import json
import os
import socket
import struct
import sys
import threading
import time
import urllib.request
from concurrent.futures import ThreadPoolExecutor

SERVICE = b"_obot._tcp.local"
FIELDS = [
    "device_id", "device_name", "device_group", "base_url", "edition",
    "busy", "peripheral_link", "board_name", "discovery_source",
]


def dns_name(data: bytes, offset: int) -> tuple[str, int]:
    parts: list[str] = []
    jumped = False
    end = offset
    while True:
        length = data[offset]
        if length == 0:
            if not jumped:
                end = offset + 1
            break
        if length & 0xC0 == 0xC0:
            pointer = ((length & 0x3F) << 8) | data[offset + 1]
            suffix, _ = dns_name(data, pointer)
            if suffix:
                parts.append(suffix)
            if not jumped:
                end = offset + 2
            break
        offset += 1
        parts.append(data[offset:offset + length].decode("utf-8", "replace"))
        offset += length
    return ".".join(parts), end


def mdns_candidates(timeout_sec: float = 1.5) -> list[str]:
    """多播查询 _obot._tcp.local；返回 PTR 目标主机名解析出的 IP 列表（best-effort）。"""
    query_name = b"".join(bytes([len(p)]) + p for p in SERVICE.split(b".")) + b"\x00"
    packet = struct.pack(">HHHHHH", 0, 0, 1, 0, 0, 0) + query_name + struct.pack(">HH", 12, 1)
    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    hosts: list[str] = []
    try:
        sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        sock.bind(("", 5353))
        sock.settimeout(0.3)
        sock.sendto(packet, ("224.0.0.251", 5353))
        deadline = time.monotonic() + timeout_sec
        while time.monotonic() < deadline:
            try:
                data, _ = sock.recvfrom(65535)
            except socket.timeout:
                continue
            try:
                _, _, qd, an = struct.unpack(">HHHH", data[4:12])
                pos = 12
                for _ in range(qd):
                    _, pos = dns_name(data, pos)
                    pos += 4
                for _ in range(an):
                    name, pos = dns_name(data, pos)
                    rtype, _, _, rdlen = struct.unpack(">HHIH", data[pos:pos + 10])
                    pos += 10
                    if rtype == 12:  # PTR
                        target, _ = dns_name(data, pos)
                        if target and target not in hosts:
                            hosts.append(target)
                    pos += rdlen
            except Exception:
                continue
    except Exception:
        return []
    finally:
        sock.close()
    ips: list[str] = []
    for host in hosts:
        try:
            ip = socket.gethostbyname(host)
            if ip not in ips:
                ips.append(ip)
        except Exception:
            continue
    return ips


MAX_HEALTH_BYTES = 65536


def probe_health(ip: str, port: int, timeout_ms: int) -> dict | None:
    url = f"http://{ip}:{port}/v1/health"
    budget_sec = max(timeout_ms, 1) / 1000.0
    deadline = time.monotonic() + budget_sec
    try:
        with urllib.request.urlopen(url, timeout=budget_sec) as resp:
            if resp.status != 200:
                return None
            # 总时限 + 体积上限：read1 每读至多一次 recv，慢速滴流主机超预算即放弃，
            # 与 sh curl -m / ps1 HttpClient.Timeout 的总超时语义对齐。
            read_chunk = getattr(resp, "read1", resp.read)
            body = b""
            while time.monotonic() < deadline:
                chunk = read_chunk(8192)
                if not chunk:
                    break
                body += chunk
                if len(body) > MAX_HEALTH_BYTES:
                    return None
            else:
                return None
            if time.monotonic() > deadline:
                return None
            payload = json.loads(body.decode("utf-8", "replace"))
    except Exception:
        return None
    if not isinstance(payload, dict) or payload.get("service") != "obot-open-api":
        return None
    return payload


def device_from_health(health: dict, base_url: str, source: str) -> dict:
    device = {
        "device_id": str(health.get("device_id") or ""),
        "device_name": str(health.get("device_name") or ""),
        "device_group": str(health.get("device_group") or ""),
        "base_url": base_url,
        "edition": str(health.get("edition") or ""),
        "busy": bool(health.get("busy")),
        "peripheral_link": str(health.get("peripheral_link") or ""),
        "board_name": str(health.get("board_name") or ""),
        "discovery_source": source,
    }
    return device


def local_subnet() -> ipaddress.IPv4Network:
    try:
        sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        sock.connect(("192.168.0.1", 80))
        ip = sock.getsockname()[0]
        sock.close()
        return ipaddress.IPv4Network(f"{ip}/24", strict=False)
    except Exception:
        return ipaddress.IPv4Network("192.168.1.0/24")


def discover(subnet: ipaddress.IPv4Network, port: int, timeout_ms: int) -> list[dict]:
    found: dict[str, dict] = {}

    def ingest(ip: str, source: str) -> None:
        health = probe_health(ip, port, timeout_ms)
        if health is None:
            return
        device = device_from_health(health, f"http://{ip}:{port}", source)
        key = device["device_id"] or device["base_url"]
        existing = found.get(key)
        if existing is None:
            found[key] = device
        else:
            merged = dict(existing)
            # 仅跳过空串：busy=false 等合法假值按后到值覆盖先到状态。
            merged.update({k: v for k, v in device.items() if v != ""})
            merged["discovery_source"] = (
                "mdns+probe" if {existing["discovery_source"], source} == {"mdns", "probe"} else source
            )
            found[key] = merged

    mdns_ips = mdns_candidates()
    with ThreadPoolExecutor(max_workers=64) as pool:
        futures = [pool.submit(ingest, ip, "mdns") for ip in mdns_ips]
        for fut in futures:
            fut.result()
    hosts = [str(ip) for ip in subnet.hosts()]
    with ThreadPoolExecutor(max_workers=64) as pool:
        futures = [pool.submit(ingest, ip, "probe") for ip in hosts if ip not in mdns_ips]
        for fut in futures:
            fut.result()
    return [found[key] for key in sorted(found)]


def simulate() -> list[dict]:
    return [
        {
            "device_id": "sample-device-001",
            "device_name": "MEIZU20-0001",
            "device_group": "A",
            "base_url": "http://192.168.1.101:8765",
            "edition": "standalone",
            "busy": False,
            "peripheral_link": "ble_gatt",
            "board_name": "AI Fei-5B1249",
            "discovery_source": "simulate",
        },
        {
            "device_id": "sample-device-002",
            "device_name": "MEIZU20-0002",
            "device_group": "A",
            "base_url": "http://192.168.1.102:8765",
            "edition": "standalone",
            "busy": True,
            "peripheral_link": "usb_cdc",
            "board_name": "AI Fei-5B1250",
            "discovery_source": "simulate",
        },
    ]


def update_cache(cache_path: str, devices: list[dict]) -> None:
    merged: dict[str, dict] = {}
    if os.path.exists(cache_path):
        try:
            with open(cache_path, encoding="utf-8") as fh:
                for entry in json.load(fh):
                    if isinstance(entry, dict):
                        merged[entry.get("device_id") or entry.get("base_url") or ""] = entry
        except Exception:
            merged = {}
    for device in devices:
        merged[device.get("device_id") or device.get("base_url") or ""] = device
    os.makedirs(os.path.dirname(cache_path) or ".", exist_ok=True)
    with open(cache_path, "w", encoding="utf-8") as fh:
        json.dump([merged[k] for k in sorted(merged)], fh, ensure_ascii=False, indent=2)


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="发现局域网欧宝设备（零依赖）")
    parser.add_argument("--simulate", action="store_true", help="输出契约样例 JSON 数组且不写缓存")
    parser.add_argument("--subnet", default=None, help="目标网段 CIDR（缺省由本机默认路由地址推导 /24）")
    parser.add_argument("--port", type=int, default=8765)
    parser.add_argument("--timeout-ms", type=int, default=450)
    parser.add_argument("--cache", default=os.path.expanduser("~/.obot/devices.json"))
    args = parser.parse_args(argv)

    if args.simulate:
        print(json.dumps(simulate(), ensure_ascii=False, indent=2))
        return 0

    subnet = ipaddress.IPv4Network(args.subnet, strict=False) if args.subnet else local_subnet()
    if subnet.prefixlen < 24:
        # 探活范围收敛到本机地址所在的 /24，保证 254 地址量级。
        local_ip = str(subnet.network_address + 1)
        subnet = ipaddress.IPv4Network(f"{local_ip}/24", strict=False)
    devices = discover(subnet, args.port, args.timeout_ms)
    try:
        update_cache(args.cache, devices)
    except Exception:
        pass
    print(json.dumps(devices, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    sys.exit(main())
