# Task spec

## 背景

- 来源：t0151 Round3 测试审查 t0151_test_f0010 遗留
- 内容：补媒体宿主路径执行用例——StandaloneAgentHost.uploadMedia 的 IS_PENDING 孤儿清理（拷贝中断/超限删行后列表不可见）、单上传槽并发 BUSY、PNG/WebP/MP4 种类表写入与列表可见性；控制器层映射与 copyMediaBounded 上限已由 t0151 覆盖，本草稿只补宿主 MediaStore 执行面。
