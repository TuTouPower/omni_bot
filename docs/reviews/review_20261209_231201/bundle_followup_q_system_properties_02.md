# bundle_followup_q_system_properties_02

## Summary

结论confirmed（范围限定）：supralinear结构成立且中度触顶在校验范围内可达并击穿onResume主线程帧预算/日志写放大/1024步累计本地开销；默认负载不可感；崩溃级（数十MB快照ANR/OOM循环）触顶需数小时已认证脚本或恶意端点持续投入、二次成本自限，非默认路径。逐项上界：[1]每步全量解密：无缓存，loadMemory+loadRecords每次decrypt+decode全量S，DAILY每decide至少2次、典型STEP_PROGRESS步3次（+announceSteps loadConfig），DEV_TEST至少1次；remember步额外putMemory=load+persist（encode+decode自检+encrypt+decrypt候选校验+读回decrypt，约5-7趟S+两次整文件读+fsync）；任务开始+2次load（sink config/quota refresh，此后quota缓存、sink缓存model/baseUrl为真实反证），任务结束append一次load+persist。1024步恒定S总量≥2048-3072次全量解密+解析，呈O(步数×S)，S随remember增长时总量O(N²Δ)。默认S估10-100KB时每步约ms级、相对秒级VLM不可感；S=1MB时每步约90-300ms量级（静态估算）、1024步累计90-300s；S=10MB时每步0.9-3s量级、onResume单次100-400ms量级必破16ms帧预算。onResume同步loadSnapshot在主线程且静态锁与后台persist串行，另可排队等待正在fsync的persist。反证仅部分成立：聊天digest以O(条数）id/status/notes.size摘要命中缓存跳过整表重建，但reloadLocalSettings先于digest全量解密。[2]历史：默认50条/30天（HistoryPruner），maxHistory/historyMaxAgeDays仅校验>=1、decode仅>0、无上限，API PATCH optInt可设Int级，备份恢复绕validationError但备份文件≤16MB封顶明文约12MB；append每任务1条、增长速率受真实任务数限制；单条notes由TaskNotebook封30×160+80≈4.9K字符，goal/reply无存储层长度上限（API创建体≤64KiB限goal的API路径，reply受诚实端点max_tokens4096约≤16KB约束、端点不诚实则body整读无界）。默认最坏约50×(goal+≤16KB reply+4.9KB notes)≈1MB级、典型约37KB。[3]持久记忆：条数/key/value长度均无上限、无淘汰无清理入口，putMemory无界Map累加且跨任务保留；remember解析仅非空、每步至多1次、连续纯工具>4被拦，故单1024步任务理论上限约819条（4/5×1024，需真实动作重置），诚实端点单条受max_tokens4096约束约≤16KB、恶意端点整读无界；1MB记忆约需1000条×1KB≈2个极限任务或625条×16KB一个任务，10MB约12个极限任务或恶意端点单任务；正常偏好积累可忽略，且记忆全量入每步提示词使1MB级先撞模型上下文/费用而非本地先死。[4]VLM档案：数量与各字段长度均无上限（upsert只增、profileFromJson/validation仅非空与URL格式），已认证API每源120/min、每请求≤64KiB故毛增≤7.2MB/min，约167个满长档案即10MB；每次创建当前配置读2次全量+saveConfig全量persist使总创建功O(N²·字段长）,在分钟-小时量级自限流（静态估算），本机UI手输满长字段不现实；此路是最确定的无模型配合触顶路径，但需已认证Token（受信主体自伤式）。[5]运行日志：磁盘硬有界于配额10-1000MB默认100MB，配额内每步增量记账O(1）、beginTask才refreshQuota，默认256步单任务按每步截图20-300KB（720短边JPEGq75)+jsonl要素行估算约5-80MB不触100MB；超配额且仅活跃任务仍超配额时每步全树走查×2+全量readLines/writeText整steps.jsonl+逐文件indexOfFirst配对扫描（最坏O(F×L）JSONObject解析，典型最旧配对靠前）+全树重建索引，单线程无界队列异步执行不直接卡decide但造成写放大（每步重写保留jsonl，10MB配额约数MB/步、100MB配额jsonl占比高时可达数十MB/步）与帧引用积压；10MB最低配额在默认256步、均步≥40KB即触顶（常规截图可达），100MB默认配额需1024步任务且均步≥100KB（照片级720p或大树elements行可达），两档均为校验内可配。[6]索引O(n²)：渲染封48节点/2400B仅限输出，收集与indexedElements保留全部候选，horizontalPositionOf对每个可点元素扫全表count=O(n²），BFS采集无节点上限；每步至少contentSignature+buildObservation两次构建、执行后waitAndCheck再两次、launch settle以100ms片重复contentSignature至多约9次，空包名snapshot另可整树重试6次；普通原生页n≈20-150可忽略，WebView/长列表n≈500-2000时每步数百万次比较加多次全树采集约数十ms量级、仍小于秒级VLM步，但1024步累计显著，大树elements全量入日志放大[5]；n为环境量（所访页面）非配置量。综合：默认配置256步+小快照+小树+配额内日志不可感；触顶可达指校验内中度配置（quota置10MB、maxSteps置1024、API批量档案/抬高maxHistory、模型配合型remember循环、大节点页面），已足以使onResume破帧、单步本地开销与VLM同量级、日志每步整文件重写；S≥50MB级崩溃循环静态可达但需持续已认证滥用数小时且创建功二次增长，现实可达性低。全部ms量级为静态字节量级估算，无真机剖面，方向性结论不依赖精确系数。

## Findings

No findings.

## evidence

```json
[
  "每步解密≥2：src/app/src/main/java/com/aiou/agent/agent/local_agent_controller.kt:72 memory={loadMemory()+extraContext()}每decide求值（local_agent_runtime.kt:120）；standalone_agent_host.kt:1855 extraContext经buildExtraContext:1765 loadRecords().take(5)仍全量loadSnapshot后截取，DEV_TEST在:1763提前返回至少1次",
  "典型第3次：standalone_agent_host.kt:1826 announceSteps={store.loadConfig().announceSteps}，voice/voice_dialog_coordinator.kt:62仅STEP_PROGRESS时求值，正常执行步（agent_action_chain.kt:174）与纯工具步（local_agent_runtime.kt:202）各至少1次notify",
  "无缓存全量路径：local_agent_store.kt:14-20,34 loadSnapshot/loadConfig/loadRecords/loadMemory均synchronized后load()，:62-68 secrets.read解密+AgentState.decode；secret_store.kt:60-66每次Files.readAllBytes+AES-GCM decrypt，无解码快照缓存（lock仅同步）",
  "persist趟数：local_agent_store.kt:92-96 encode+decode自检+write+read读回比对；secret_store.kt:69-83 encrypt+写临时文件fsync+decrypt候选校验+原子move+双目录syncDirectory；update=:58-60 load+persist，putMemory=:36与append=:24-31共用此路",
  "任务级反证边界：standalone_agent_host.kt:1856 sink config lambda仅start时调用（runtime_log_store.kt:840-842并缓存taskModel/baseUrl字段836-837）；runtimeLogStore quota lambda standalone_agent_host.kt:465 loadConfig仅beginTask refresh（runtime_log_store.kt:140,454-456），步间resolvedQuotaBytes缓存:452",
  "历史默认有界但配置无上界：agent_config.kt:107-108 DEFAULT_MAX_HISTORY=50/30天，HistoryPruner:154-164按龄+条数take；validationError:86-87仅>=1，agent_state.kt:105-106 decode仅require>0；API PATCH open_api_controller.kt:451-455 optInt直设max_history仅过validationError；restoreBackup local_agent_store.kt:47-56 decode后direct persist不调validation；备份上限agent_backup.kt:13,29,33 ≤16MB",
  "单条记录内部界：agent/task_notebook.kt:81-83 MAX_ENTRIES=30/160字符/进度80字符，record:57-61超限截断；但goal/reply无存储层截断（agent_state.kt:42-61全量encode），reply上界仅诚实端点请求max_tokens=4096（vlm_protocol.kt:264）与响应整读无界vlm_client.kt:51 body?.string()、append每任务1条local_agent_controller.kt:30-45且先prune后存（local_agent_store.kt:24-31）",
  "记忆无界：vlm_protocol.kt:640-650 remember仅trim非空无长度限；standalone_agent_host.kt:1873-1875直通store.putMemory；local_agent_store.kt:36 Map无限累加无淘汰，全仓无clearMemory（仅putMemory写入点，agent_state.kt:64,133全量编解码）",
  "记忆速率界：local_agent_runtime.kt:153-155,190 Remember走纯工具单步执行1次，:181-186 consecutiveToolCalls>MAX(370=4）拦截不执行，真实动作:156重置计数，故可持续约4次/5步、1024步约819条上限；每步全量记忆入提示vlm_protocol.kt:239-241 memory.joinToString，响应总长受vlm_protocol.kt:264 max_tokens=4096（诚实端点）",
  "VLM档案无界：agent_config.kt:48-58 upsert新id即append无计数限；vlm_profile.kt:25-33 validation仅blank/URL；open_api_controller.kt:620-632 profileFromJson无字段长度限、id缺省UUID，:471-476 POST校验后upsert+saveConfig",
  "档案速率界：api/api_audit_log.kt:89-90每源120次/60s，open_api_http.kt:273先限流后鉴权、:234-235与:362体>64KiB回413，故≤120×64KiB≈7.2MB/min毛增；每次POST走open_api_controller.kt:474 currentConfig全量读+saveConfig全量persist（local_agent_store.kt:58-60,92-96）使创建总功随S二次增长（自限流）",
  "日志配额内有界：agent_config.kt:88-89,110-112 quota校验10..1000MB默认100MB、maxSteps校验1..1024(:80,99-109）；runtime_log_store.kt:123-129,478-482增量索引记账、439-444未超配额O(1)返回、452缓存配额",
  "日志超配额每步全扫：runtime_log_store.kt:439-450超配额Retention.enforce+rebuildIndexLocked；:660-686 enforce先totalBytes全树+逐任务dirSize再trimActive；:688-711 trimActive整读readLines+writeText整文件；:731-745 evictPairedSteps逐截图indexOfFirst线性扫行并JSONObject(line)解析（783-793）；750-762 orphan再全行解析；806-820 totalBytes递归listFiles；462-476 rebuildIndex再全树；653-656单线程执行器（默认无界队列）异步承接",
  "日志单步字节与触顶路径：runtime_log_store.kt:188,207每步写截图+整行JSON（含observation.elements全量与raw_response:215）；agent_observation_runtime.kt:54 elements=全部indexed元素格式化（非48渲染上限）；截图为captureMaxShortSide默认720范围480..1080（agent_config.kt:104-106）JPEG quality75（service/capture_scale.kt:35,86），静态估20-300KB/步、jsonl数KB至大树数十KB；10MB配额256步均步≥40KB即活跃任务单独触顶，100MB需1024步均步≥100KB；超配额后enforce先删他任务、活跃保留，故持续trim仅活跃单独>配额时成立",
  "索引O(n²)与渲染上限分离：service/observation_indexer.kt:13-14 DEFAULT_MAX_NODES=48/2400B仅渲染预算（151-155传renderBudgetedView），:78-108候选全窗无cap收集、:117-149 rawElements/indexedElements全量且每元素horizontalPositionOf扫全表、:167 elements=indexedElements全量持有；:231-240 count同行peers为单元素O(n)总O(n²、191-205 tryShow内elements.any再线性扫",
  "索引每步重复构建：agent/local_agent_runtime.kt:95 contentSignature+agent_observation_runtime.kt:44 buildObservation再observeIndexed（每步至少2构建，各含accessibility_ui_observer.kt:169-180全窗采集+索引）；执行后agent_observation_runtime.kt:146-148 contentSignature+observeIndexed再2构建；peripheral_actuator.kt:490-505 launch settle以100ms片重复uiSignatureProvider（=contentSignature）预算800ms（508-511）至多约9次；accessibility_ui_observer.kt:276-295 BFS采集无节点数上限、143-154 snapshot空包重试至多1+5次（337-338）",
  "onResume主线程全量读：ui/MainActivity.kt:260-263 onResume同步reloadLocalSettings，:524-536内loadSnapshot（:526）后才赋值records/config；renderChatIfChanged:713-724 digest由records id/status/notes.size拼接O(条数）并缓存lastRenderedChatDigest命中跳过重建，但发生在全量解密之后，该反证只省视图重建不省解密",
  "1024步合法性：agent_config.kt:99,109 DEFAULT_MAX_STEPS=256、MAX_STEPS_LIMIT=1024 validation:80；local_agent_runtime.kt:62 TIME模式stepCap同为1024、STEPS模式时长上限在步首:65仅TIME/BOTH生效，故1024步可达且STEPS模式无墙钟本地开销预算，本地开销只表现为步延迟与累计时长"
]
```

## result

```json
"confirmed"
```
