# Task spec

## 背景

- 来源：t0146 AC-0004 无人值守偏差登记（Gate 1 授权适配：物理上仅一台真机可用，禁假报通过）
- 内容：同局域网至少 2 台开启电脑控制的设备（或真机 + 同网第二受控实例，如第二部测试机/模拟器实例）并存时，用 `assets/user_skill/omni-bot/scripts/find_devices.sh|py|ps1` 一次列齐全部设备并区分 `device_name`/`device_group` 与板标识（`board_name`），定向对指定编号设备执行一次 batch/tap 不误触另一台；受控实例不可用时以双 mock 顺序探活 + 缓存合并为下限证据并如实登记剩余缺口。t0146 已证：单真机真实发现、双 mock 载荷解析与缓存双存、定向 base_url batch。
