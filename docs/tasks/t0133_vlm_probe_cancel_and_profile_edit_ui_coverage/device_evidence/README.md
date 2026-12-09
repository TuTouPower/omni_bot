# AC-0006 真机证据链（2026-12-09，魅族 20）

操作序列与文件时间戳（落盘/导出时刻，+08:00；按实际操作因果排列）：

1. 21:29:07 `ui_vlm_editor_filled2.xml`：纯 UI 手输四字段回读值（DeployProbe / 本机回放 Base URL / 掩码 Key / probe-model）。
2. 21:29:20 `after_save.png`：保存后模型列表含 DeployProbe（2 个模型变为 3 个模型）。保存动作触发探测与回放服务器的一次请求，服务器应答实时参与判定，其日志在事后导出时落盘为下条。
3. 21:29:38 `ui_editor_existing.xml`：重新打开该配置，四字段完整回填。
4. 21:29:48 `ui_after_delete.xml` 与 21:29:49 `after_delete.png`：删除临时配置后列表计数恢复 2 个模型（当前 DeepSeek-Flash），设备配置无残留；该 XML 仅含计数行回执，不含「已删除模型」文本。
5. 21:29:53 `probe_server.txt`（事后导出件）：回放服务器记录 `model=probe-model session_present=True reply=左白，右红`——回复色值由服务器对第 2 步当次随机挑战图片现场解码计算，与请求一一对应；时间戳为日志文件导出时刻，不代表请求发生时刻。

截图未单独捕获保存反馈文本行：保存成功的界面反馈改以 `tvConfigStatus` 存续（离线 UI 用例 `save success feedback stays visible...` 精确断言），删除回执以列表计数变化为准。
