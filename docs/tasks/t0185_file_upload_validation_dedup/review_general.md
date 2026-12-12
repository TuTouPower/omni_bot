# Task review t0185（reviewer_focus: 通用）

- task：`t0185_file_upload_validation_dedup`
- spec：`docs/tasks/t0185_file_upload_validation_dedup/task.md`
- diff_anchor：`379dee1b472e48f255637e8e258a9cb1bd9a2473`
- target：`git diff 379dee1b472e48f255637e8e258a9cb1bd9a2473`
- round：1
- reviewed_at：2026-12-12T09:10:58+08:00

reviewed_scope: 6edb9fc7ea78b4b9

## Findings

### t0185_gen_f0001 - 两入口前置守卫仍各写一份长度与坏名错误配对

- 严重度：minor
- 锚点：AC-0001 / AC-0005（字面单源残余；当前无行为分叉）
- 位置：`src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt:2209-2214` 与 `src/app/src/main/java/com/obot/app/agent/standalone_agent_host.kt:2423-2428`
- 问题：谓词 `isValidUploadFileName`、失败构造 `fileUploadFailed`、槽位 `withFileUploadSlot` 与拷贝映射 `mapFileCopyFailure` 已单源（`:2160-2193`），但长度守卫（`<=0` / `>FILE_MAX_BYTES`）与 `INVALID_FILE_NAME` 的错误码-文案配对仍在 `uploadFile`、`writeAppFile` 两入口各一份，`TOO_LARGE` 文案另在映射内 `:2183` 再出现一次。两份当前逐字一致、无行为差异；后续改任一文案须同步两处，与原 t0183_code_f0009 的漂移模式同类（程度小得多）。
- 建议：抽前置校验 helper（入参声明长度与文件名，回失败回执或 trim 后文件名），两入口共用，并保持「先校验、后取槽位」的现有顺序。非阻断，可遗留处置。

## 结论

- 本轮新发现：1 条（minor 1，critical/important 0）
- 未进表的提示：槽位释放时机有一处方向正确的漂移——基线在 `sanitizeFileMime`/`contentResolver`（公共路径）或 `appFilesDownloadDir`（App 路径）于取槽后、入 try 前抛错时槽位永不释放；新实现由 `withFileUploadSlot` 的 finally 统一释放，异常仍原样上抛。属修复性差异，契合 AC-0002「结束后槽位释放」，非回归，不列 finding。其余七视角（安全/正确性/契约·Breaking/性能·资源/架构·可维护性/健壮性·可观测/测试·文档·规格）已扫 diff 触及路径，无其他命中；跨路径 BUSY 由共享槽位代码保证，同路径 BUSY 已有用例（见 AC-0002）。
- 总体判断：校验、槽位与拷贝错误映射已收敛为单一实现，错误码/文案/上限/超时/清理语义与基线逐项一致，仅余前置守卫残余重复 minor，无阻断项。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。相对 diff_anchor 逐项比对基线：无效长度、超限、坏文件名、空内容、长度不符、超时与写失败的错误码与文案不变，谓词/构造/槽位/映射单源于 `standalone_agent_host.kt:2160-2193`；f0001 仅字面残余。
- AC-0002：TICK-VALID，re_verified。两路径共用同一 `AtomicBoolean` 与 `withFileUploadSlot`（`:2120`、`:2168-2177`，调用点 `:2215`、`:2429`），先校验后取槽顺序不变；同路径 BUSY 用例通过（`file_upload_media_store_test.kt:317-338`），结束后可再次写入由同类用例序列与 finally 释放保证。
- AC-0003：TICK-VALID，re_verified。同目录临时文件落盘校验后原子重命名、失败删临时文件不触目标（`:2435-2473`）；符号链接替换与长度不符保留存量用例通过（`standalone_agent_host_files_test.kt:386-424`）。
- AC-0004：TICK-VALID，re_verified。MediaStore pending 插入/确认/实际名回读与失败删行路径原样保留（`:2219-2267`）；成功回执字段、同名实际名、短读/发布失败/中断删行用例通过（`file_upload_media_store_test.kt:190-296`）。
- AC-0005：TICK-VALID，re_verified。定向重跑 `ApiFullSurfaceTest` 45 项、`StandaloneAgentHostFilesTest` 12 项、`FileUploadMediaStoreTest` 12 项、`FileUploadHostTest` 6 项全绿（0 failure/error）；grep 确认校验谓词/槽位/拷贝映射仅一处定义，前置守卫残余见 f0001（minor，不推翻本条主结论）。

coverage = 5 / 5

verdict: PASS

## Round 2 (2026-12-12T09:12:59+08:00)

reviewed_scope: 91b96a75b0129692

## Findings

无。

## 结论

- 前轮 finding 复核：f0001 已消除。证据：前置校验收敛为单一 `validateUploadRequest`（`standalone_agent_host.kt:2169-2183`），两路径各一行调用（`:2227`、`:2437`），校验顺序（无效长度→超限→坏文件名）与错误码/文案不变；`FILE_TOO_LARGE_MESSAGE` 常量（`:2118`）供前置校验（`:2177`）与拷贝映射（`:2201`）共用；grep 确认 `INVALID_CONTENT_LENGTH`、`INVALID_FILE_NAME` 与超限文案在宿主文件内各仅一处定义；调用方仍自算 trim 后文件名（`:2228`、`:2438`）与改造前同源。修复过程未引入新问题（槽位、映射、清理路径未动）。
- 本轮新发现：0 条
- 未进表的提示：槽位 pre-try 释放改进仍在（Round 1 已记，不重复列）；helper 内 trim 与调用方再 trim 为纯字符串操作，无行为差异。七视角复扫 diff 触及路径，无新增命中。
- 总体判断：f0001 真修闭合，无新发现，五条 AC 打勾成立。
- 系统性 follow-up：无

### AC 复验方式

- AC-0001：TICK-VALID，re_verified。前置校验单源 `validateUploadRequest`（`:2169-2183`）、拷贝映射单源 `mapFileCopyFailure`（`:2198-2211`）共用 `FILE_TOO_LARGE_MESSAGE`（`:2118`）；两路径无效长度/超限/坏文件名/空内容/长度不符/超时/写失败回执与改造前逐项一致，定向重跑全绿。
- AC-0002：TICK-VALID，re_verified。两路径共用同一 `AtomicBoolean` 与 `withFileUploadSlot`（`:2121`、`:2186-2195`，调用点 `:2229`、`:2439`），先校验后取槽顺序不变；同路径 BUSY 用例通过（`file_upload_media_store_test.kt:317-338`），结束后释放可再次写入。
- AC-0003：TICK-VALID，re_verified。同目录临时文件落盘校验后原子重命名、失败删临时文件不触目标（`writeAppFile` `:2439` 起）；符号链接替换与长度不符保留存量用例通过（`standalone_agent_host_files_test.kt:386-424`）。
- AC-0004：TICK-VALID，re_verified。MediaStore pending 插入/确认/实际名回读与失败删行路径原样保留（`uploadFile` `:2229` 起）；成功回执字段、同名实际名、短读/发布失败/中断删行用例通过（`file_upload_media_store_test.kt:190-296`）。
- AC-0005：TICK-VALID，re_verified。定向重跑 `ApiFullSurfaceTest` 45 项、`StandaloneAgentHostFilesTest` 12 项、`FileUploadMediaStoreTest` 12 项、`FileUploadHostTest` 6 项全绿（0 failure/error）；grep 确认校验/映射单源，Round 1 的 f0001 残余已消除。

coverage = 5 / 5

verdict: PASS
