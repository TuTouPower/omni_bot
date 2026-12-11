#!/usr/bin/env bash
# 零依赖发现欧宝设备：mDNS (dns-sd, best-effort) + 同网段 /24 HTTP 探活双通道合并。
# 仅系统自带工具（curl/sed/awk）；有 python3 时仅用于缓存合并。
# 用法: find_devices.sh [--simulate] [--subnet 192.168.1.0/24] [--port 8765] [--timeout-ms 450] [--cache PATH]
set -u

SIMULATE=0
SUBNET=""
PORT=8765
TIMEOUT_MS=450
CACHE="${HOME:-.}/.obot/devices.json"

while [ $# -gt 0 ]; do
  case "$1" in
    --simulate) SIMULATE=1 ;;
    --subnet) SUBNET="${2:-}"; shift ;;
    --port) PORT="${2:-8765}"; shift ;;
    --timeout-ms) TIMEOUT_MS="${2:-450}"; shift ;;
    --cache) CACHE="${2:-}"; shift ;;
    *) echo "unknown arg: $1" >&2; exit 2 ;;
  esac
  shift
done

json_escape() {
  printf '%s' "$1" | sed -e 's/\\/\\\\/g' -e 's/"/\\"/g' -e 's/\t/\\t/g' -e 's/\r//g'
}

json_field_str() {
  # $1=body $2=field -> string value or empty
  printf '%s' "$1" | sed -n "s/.*\"$2\"[[:space:]]*:[[:space:]]*\"\([^\"]*\)\".*/\1/p" | head -n 1
}

json_field_bool() {
  printf '%s' "$1" | sed -n "s/.*\"$2\"[[:space:]]*:[[:space:]]*\(true\|false\).*/\1/p" | head -n 1
}

emit_device() {
  # $1=body $2=base_url $3=source -> one-line JSON object on stdout
  local body="$1" base="$2" source="$3"
  local dev_id dev_name dev_group edition busy link board
  dev_id=$(json_field_str "$body" "device_id")
  dev_name=$(json_field_str "$body" "device_name")
  dev_group=$(json_field_str "$body" "device_group")
  edition=$(json_field_str "$body" "edition")
  busy=$(json_field_bool "$body" "busy")
  link=$(json_field_str "$body" "peripheral_link")
  board=$(json_field_str "$body" "board_name")
  printf '{"device_id":"%s","device_name":"%s","device_group":"%s","base_url":"%s","edition":"%s","busy":%s,"peripheral_link":"%s","board_name":"%s","discovery_source":"%s"}\n' \
    "$(json_escape "$dev_id")" "$(json_escape "$dev_name")" "$(json_escape "$dev_group")" \
    "$(json_escape "$base")" "$(json_escape "$edition")" "${busy:-false}" \
    "$(json_escape "$link")" "$(json_escape "$board")" "$source"
}

TIMEOUT_SEC=$(awk -v ms="$TIMEOUT_MS" 'BEGIN { s = ms / 1000; if (s < 0.2) s = 0.2; printf "%.2f", s }')

probe_ip() {
  # $1=ip $2=source $3=outfile
  local ip="$1" source="$2" out="$3"
  local body
  body=$(curl -s -m "$TIMEOUT_SEC" "http://$ip:$PORT/v1/health" 2>/dev/null) || return 0
  case "$body" in
    *'"obot-open-api"'*) emit_device "$body" "http://$ip:$PORT" "$source" >> "$out" ;;
  esac
}

detect_subnet() {
  if [ -n "$SUBNET" ]; then
    printf '%s\n' "$SUBNET"
    return
  fi
  local ip="" iface=""
  if command -v route >/dev/null 2>&1; then
    iface=$(route -n get default 2>/dev/null | awk '/^[[:space:]]*interface:/{print $2; exit}')
    if [ -n "$iface" ]; then
      ip=$(ifconfig "$iface" 2>/dev/null | awk '/inet /{print $2; exit}')
    fi
    if [ -z "$ip" ]; then
      ip=$(route -n get default 2>/dev/null | awk '/^[[:space:]]*ifaddr:/{print $2; exit}')
    fi
  fi
  if [ -z "$ip" ]; then
    ip=$(ip -4 route get 1.1.1.1 2>/dev/null | awk '{for (i = 1; i <= NF; i++) if ($i == "src") {print $(i + 1); exit}}')
  fi
  if [ -z "$ip" ]; then
    ip=$(ifconfig 2>/dev/null | awk '/inet / && $2 !~ /^127\./ {print $2; exit}')
  fi
  if [ -z "$ip" ]; then
    ip=$(ip -4 addr show scope global 2>/dev/null | awk '/inet /{split($2,a,"/"); print a[1]; exit}')
  fi
  case "$ip" in
    [!0-9]*|"") printf '192.168.1.0/24\n' ;;
    *) printf '%s\n' "$(printf '%s' "$ip" | cut -d. -f1-3).0/24" ;;
  esac
}

mdns_ips() {
  # best-effort: dns-sd browse+resolve; failures ignored (probe channel still covers).
  command -v dns-sd >/dev/null 2>&1 || return 0
  local tmp="${TMPDIR:-/tmp}/obot_mdns_names.$$"
  ( dns-sd -B _obot._tcp local. > "$tmp" 2>/dev/null ) &
  local bgpid=$!
  sleep 2
  kill "$bgpid" 2>/dev/null
  [ -f "$tmp" ] || return 0
  local names_file="${TMPDIR:-/tmp}/obot_mdns_instances.$$"
  awk 'NF>=4 && $(NF-1) ~ /_obot/ {
    name=""
    for (i = 2; i <= NF-2; i++) name = name (i > 2 ? " " : "") $i
    if (name != "") print name
  }' "$tmp" 2>/dev/null | sort -u > "$names_file"
  rm -f "$tmp"
  local resolved_count=0
  while IFS= read -r name || [ -n "$name" ]; do
    [ "$resolved_count" -ge 25 ] && break
    resolved_count=$((resolved_count + 1))
    local resolved target ip=""
    resolved=$( ( dns-sd -L "$name" _obot._tcp local. 2>/dev/null ) & rp=$!; sleep 2; kill $rp 2>/dev/null; wait $rp 2>/dev/null )
    target=$(printf '%s\n' "$resolved" | grep -oE '[A-Za-z0-9_.-]+\.local\.?' | head -n 1)
    [ -n "$target" ] || continue
    if command -v dscacheutil >/dev/null 2>&1; then
      ip=$(dscacheutil -q host -a name "$target" 2>/dev/null | awk '/ip_address/{print $2; exit}')
    fi
    [ -n "${ip:-}" ] && printf '%s\n' "$ip"
  done < "$names_file"
  rm -f "$names_file"
}

merge_results() {
  # $1=mdns_jsonl $2=probe_jsonl -> merged JSON array on stdout (dedupe by device_id/base_url, source merge rule).
  awk '
    function getid(line,    id) {
      if (match(line, /"device_id":"[^"]*"/)) {
        id = substr(line, RSTART + 13, RLENGTH - 14)
        if (id != "") return id
      }
      if (match(line, /"base_url":"[^"]*"/)) return substr(line, RSTART + 12, RLENGTH - 13)
      return line
    }
    {
      id = getid($0)
      this_src = (FILENAME == ARGV[1]) ? "mdns" : "probe"
      if (id in seen) {
        if (seen_src[id] != this_src) {
          line = $0
          gsub(/"discovery_source":"[^"]*"/, "\"discovery_source\":\"mdns+probe\"", line)
          out[id] = line
          seen_src[id] = "mdns+probe"
        }
      } else {
        seen[id] = 1
        seen_src[id] = this_src
        out[id] = $0
        order[++count] = id
      }
    }
    END {
      printf "["
      for (i = 1; i <= count; i++) {
        if (i > 1) printf ","
        printf "\n%s", out[order[i]]
      }
      if (count > 0) printf "\n"
      printf "]\n"
    }
  ' "$1" "$2"
}

if [ "$SIMULATE" = "1" ]; then
  cat <<'JSON'
[
  {"device_id":"sample-device-001","device_name":"MEIZU20-0001","device_group":"A","base_url":"http://192.168.1.101:8765","edition":"standalone","busy":false,"peripheral_link":"ble_gatt","board_name":"AI Fei-5B1249","discovery_source":"simulate"},
  {"device_id":"sample-device-002","device_name":"MEIZU20-0002","device_group":"A","base_url":"http://192.168.1.102:8765","edition":"standalone","busy":true,"peripheral_link":"usb_cdc","board_name":"AI Fei-5B1250","discovery_source":"simulate"}
]
JSON
  exit 0
fi

WORKDIR=$(mktemp -d "${TMPDIR:-/tmp}/obot_find.XXXXXX")
trap 'rm -rf "$WORKDIR"' EXIT
MDNS_OUT="$WORKDIR/mdns.jsonl"
PROBE_OUT="$WORKDIR/probe.jsonl"
: > "$MDNS_OUT"
: > "$PROBE_OUT"

# mDNS 通道（best-effort）
for ip in $(mdns_ips); do
  probe_ip "$ip" "mdns" "$MDNS_OUT"
done

# /24 HTTP 探活通道（并发）
NET8=$(detect_subnet | awk -F/ '{print $1}' | cut -d. -f1-3)
i=1
while [ "$i" -le 254 ]; do
  probe_ip "$NET8.$i" "probe" "$PROBE_OUT" &
  i=$((i + 1))
done
wait

MERGED=$(merge_results "$MDNS_OUT" "$PROBE_OUT")

# 本地缓存合并：有 python3 时按 device_id 合并旧缓存，无则以本次结果覆盖写入。
mkdir -p "$(dirname "$CACHE")"
if command -v python3 >/dev/null 2>&1 && [ -f "$CACHE" ]; then
  printf '%s' "$MERGED" > "$WORKDIR/current.json"
  python3 - "$CACHE" "$WORKDIR/current.json" <<'PYEOF'
import json, sys
cache_path, current_path = sys.argv[1], sys.argv[2]
merged = {}
try:
    for entry in json.load(open(cache_path, encoding="utf-8")):
        if isinstance(entry, dict):
            merged[entry.get("device_id") or entry.get("base_url") or ""] = entry
except Exception:
    pass
for entry in json.load(open(current_path, encoding="utf-8")):
    merged[entry.get("device_id") or entry.get("base_url") or ""] = entry
with open(cache_path, "w", encoding="utf-8") as fh:
    json.dump([merged[k] for k in sorted(merged)], fh, ensure_ascii=False, indent=2)
PYEOF
else
  printf '%s\n' "$MERGED" > "$CACHE"
fi

printf '%s\n' "$MERGED"
