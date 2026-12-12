# Task spec

## 背景

- 现象：手机 WiFi 断开后重连并获得新 IP（或切换网络）时，电脑端可能持续发现不到手机。监听本身无恙（绑 `0.0.0.0` 全接口，换 IP 不掉线），问题只在 mDNS 广播地址滞后。
- 影响：电脑控制链路在换 IP 后无法自动恢复发现，需用户打开 App 改名/重存身份等动作间接触发重注册才恢复；同 IP 重连不受影响。用户 2026-12-12 裁定先记录不修。
- 根因：代码无 `ConnectivityManager` 网络回调（全仓零命中）；`LanDiscoveryPublisher.sync` 以（实例名，端口，TXT）签名去重，IP 不在签名内，签名未变时直接返回，即使 `refreshDiscovery`/保存身份也无法强制重注册；`DiscoveryController.refresh` 仅由外设状态流驱动。换 IP 后是否恢复取决于系统 mDNS 守护进程是否随接口变化更新宣告，无保证。
- 测试缺口：现有发现用例只覆盖开关/改名/链路变化的注册周期，无网络变化（IP 变更）用例；修复后须补「IP 变化 → 强制注销+重注册」用例（内存 registry 替身断言调用序列）。
- 线索：`src/app/src/main/java/com/obot/app/api/lan_discovery.kt`（`LanDiscoveryPublisher.sync` 签名去重、`DiscoveryController`）、`standalone_open_api_runtime.kt`（discovery 装配）；来源：用户 2026-12-12 场景提问（重启/WiFi 重连是否自动恢复）。
