# Task spec

## 背景

无麦 ESP32-S3 外设现行构建脚本（`src/firmware/build.sh`）与分区表（`partitions.csv`）硬编码依赖 `16MB Flash + OPI PSRAM + 6MB srmodels 唤醒词分区`、统一广播名 `AI Fei Bluetooth HID`（多板同场不可区分）、编译期手工 `HID_TOKEN` 口令以及默认满功率无退避广播（10～20 块板同排插近距离通电时易发生广播碰撞与近场邻道阻塞）。同时，无麦控制固件关闭离线语音（`ENABLE_VOICE=0`）后完全不使用外部 PSRAM，应用体积仅约 `1.1 MiB`。本 task 新增无麦通用 4MB 双槽 OTA 构建模式（单一镜像同时兼容 4MB 单口板与 16MB 双口板），并落地基于 MAC 的唯一 BLE 广播名、免手工 `HID_TOKEN` 控制会话、多板射频降功率与错峰广播，以及出厂烧录核验技术文档。

## 契约区

### 范围

- 无麦通用 4MB 双槽 OTA 构建档：新增 `partitions_4m.csv`（含 `nvs`、`otadata` 与双应用槽 `app0` / `app1`，不分配 `model` 分区），`src/firmware/build.sh` 支持无麦通用构建模式（`ENABLE_VOICE=0`、`FlashSize=4M`、`PSRAM=disabled`），跳过 `pack_wake_models.py`；保留默认 16MB 带麦合一构建模式不破坏 `standalone` 链路。`scripts/firmware_flash.py` 与 `scripts/sync_firmware_asset.py` 支持 4MB Flash 容量参数与无麦通用镜像校验。
- 唯一 BLE 广播设备名：由芯片蓝牙 MAC 后 3 字节派生 `AI Fei-<MAC 后 6 位大写十六进制>`，保持 `AI Fei` 前缀兼容扫描过滤；派生逻辑抽独立纯函数头文件并补宿主单测。
- 免手工 `HID_TOKEN` 控制握手：当编译期 `HID_TOKEN` 为空字符串时，`GattControlSession` 在已通过 BLE SMP 链路加密且命中 NVS 主人（`ownerLink` 有效）的控制会话上接受免口令 `hello` 握手；当编译期显式注入非空 `HID_TOKEN` 时仍严格校验口令，保持既有口令单测兼容。
- 多板 2.4GHz 射频抗干扰：BLE 初始化将发射功率下调至近场防饱和档位（如 `0 dBm`），并在上电首次广播及断连重广播时引入由蓝牙 MAC 派生的有界确定性抖动退避（如 `0..600 ms`），避免同排插多板集体上电广播信道同步碰撞。
- 技术规范文档 `docs/guides/factory_board.md`：记录 4MB 通用镜像烧录与回读校验命令、板面 QR 载荷格式（蓝牙 MAC 标准格式）、6 位尾号标签对应规则、产测机验证后 `unpair` 解绑流程与出厂未绑定检查项（`ble_paired=false`）。

### 非范围

- USB CDC 虚拟串口控制通道与 Android 双模传输切换（归 `t0149`）。
- Android App 扫码配对 UI 与 `hidToken` 门禁移除（归 `t0145` / `t0150`）。
- BLE OTA 传输协议本身与 180 秒配对窗 NVS 主人所有权模型保持不变。

### 验收标准

<!-- 规范（门禁必留，不得删除） -->

只写可观察、可独立验证的行为；每条使用稳定且不复用的 `AC-NNNN`（0001~9999，0000 为模板占位符）。需真实部署或人工环境验证时在编号前加 `[deploy]`。创建时均为未勾选（`- [ ]`）；实施验证通过后由实施 Agent 就地打勾（`- [x]`）；由 Review Agent 独立复核打勾真实性。技术选型不作为行为 AC。review 判 FAIL 且需修改交付内容时，实施 Agent 撤回全部打勾，修复并重验后重新打勾；reviewer 用 `TICK-VALID` / `TICK-VOID` 逐条判定。

<!-- /规范 -->

- [x] AC-0001：`src/firmware/build.sh` 无麦 4MB 通用模式离线编译通过，产出的应用镜像小于 `partitions_4m.csv` 单应用槽上限且通过 `sync_firmware_asset.py` 头部/SHA-256 校验；既有 16MB 带麦模式离线编译照常通过。
- [x] AC-0002：广播名派生与广播退避纯函数宿主单测覆盖：6 位大写十六进制尾缀、空/异常 MAC 确定性回退、不同 MAC 派生不同名称与不同退避毫秒值（有界区间内确定可复现）。
- [x] AC-0003：免口令握手宿主单测覆盖：`HID_TOKEN=""` 时已授权加密链路发送无口令 `hello` 可进入已认证态并执行 `status`/`tap`，未授权链路仍被拒绝；非空 `HID_TOKEN` 构建下错误或空口令仍被拒绝。
- [x] [deploy] AC-0004：将 4MB 通用无麦镜像烧录至真板并验证正常启动自检 `valid`、BLE 广播名为 `AI Fei-<6 位尾缀>`、手机扫描可见且免口令握手与 BLE OTA `ota_info` 正常返回。
- [x] AC-0005：`docs/guides/factory_board.md` 存在且完整写明 4MB 通用镜像烧录回读校验、QR 内容格式、尾号标签、产测后 `unpair` 解绑及 `ble_paired=false` 出厂检查，无商业无关内容且与固件实现一致。

### 可测试性声明

<!-- 规范（门禁必留，不得删除） -->

逐条说明不可自动测试的 AC 及替代验证；全部可测则写“全部 AC 可自动测试”。

<!-- /规范 -->

- AC-0004：真实射频广播名、BLE 发射功率生效与真板 4MB 分区表启动自检需物理 ESP32-S3 板与真机验证，以烧录校验日志、扫描截图与 `status`/`ota_info` 回执留证替代，登记于 `progress.md`。其余 AC 均可由编译门禁与宿主单测自动验证。

## 上下文区

- 关联 spec：docs/specs/lan_bridge_fleet_control.md
- 来源：无

### 有意不测

- 全 MAC 后 6 位碰撞（1677 万空间同场 20 块板碰撞概率可忽略，板面二维码承载完整 48 位 MAC 精确锁定）。

### 测试策略

- 固件宿主单测：新增设备名派生与广播抖动退避单测，扩充 `control_session` 免口令/有口令双分支单测及 `firmware_flash` 4MB 容量参数单测。
- 离线双档编译校验：分别跑通无麦 4MB 通用构建与 16MB 带麦构建。
- 真板验证：在 ESP32-S3 真板执行全盘备份校验后刷入 4MB 通用无麦镜像核验 AC-0004。

### 未知契约清单

<!-- 规范（门禁必留，不得删除） -->

未核实的外部契约标为 `UNVERIFIED-BLOCKING` 或 `UNVERIFIED-SPIKE`；核实后改写为结论和验证方式。无则写“无”。

<!-- /规范 -->

- NimBLE 广播载荷可承载 13 字符名称 `AI Fei-XXXXXX` 与 `0x1812` HID UUID，不截断。结论依据（esp32:esp32@4.0.0 安装库源码 + 本仓接线）：legacy 广播上限 31 字节（`libraries/BLE/src/advertising/BLEAdvertisementData.h` 的 `LEGACY_MAX_PAYLOAD`）；`BLEAdvertising::start()`（NimBLE 后端 `BLEAdvertising.nimble.cpp`）在 `scanResponseEnabled` 时把本地名从主广播字段中省略、只写入扫描响应字段，故主广播仅 Flags(3B)+Appearance(4B)+0x1812 UUID(4B)+TX Power(3B)=14B，扫描响应仅完整本地名字段 2B 头+13B=15B，均远低于 31B；即便把名字放主广播也只有 29B。落点：`src/firmware/hid_bridge/ble_hid.h` 的 `BLEAdvertising::setName/setTxPower/setScanResponse(true)`。真机扫描可见性仍按 AC-0004 在真板上复核（旁支草稿任务承接），不影响本结论。

### 风险与回退

- 风险：旧配对手机缓存了旧广播名与旧 GATT 表；文档与 App 侧保留重刷不同分区布局或描述符变更后重新绑定的标准指引。
- 回退：用 `scripts/firmware_flash.py rollback` 经已校验 16MB 备份字节级恢复真板，代码侧 revert 本提交。

### 依赖与约束

- 平台：ESP32-S3（`esp32:esp32@4.0.0`），严禁在未执行 `firmware_flash.py backup` + `verify-backup` 前覆盖非空白开发板。
- 安全：180 秒配对窗与 NVS 主人锁闭机制保持不变。

### Finalization 时更新的 blueprint

- `docs/blueprint/architecture.md`：固件章节补充无麦 4MB 通用双槽构建档、唯一 BLE 尾缀广播名、免口令加密会话与射频功率/错峰广播说明。
- `src/firmware/hid_bridge/README.md`：补充 4MB 无麦通用构建参数与广播名规则。
