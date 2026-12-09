# bundle_local_testapp_android

## responsibilities

- 确定性回归靶场 App（com.aiou.testapp）：首页分发列表/表单/上传/相机/输入检测/标签/控件/高级列表/网页/媒体/画板 11 个页面，均为本地假数据与固定状态文本，不操作第三方应用（activity_test_home.xml:35、TestHomeActivity.kt:15-47）
- 输入观测：TestInputProbeActivity 记录 MotionEvent 结构化 JSONL；TestCanvasView 提供画线/单击/双击/长按/缩放手势状态机；AdvancedListAdapter 提供过滤、多选、滑动删除、拖动排序、滚动与下拉追加
- 系统能力靶面：WebView 本地 HTML（表单/密码/弹窗/文件 input）、PickVisualMedia 图片选择、OpenDocument 文件选择、CameraX 预览拍照、通知/剪贴板/分享/日期时间/弹窗控件
- 调试通道（仅 debug 源集）：SET_TEXT 向当前聚焦 EditText 写文本，DUMP_UI 将当前 Activity 可见视图树文本/几何写 filesDir/ui.json

## interfaces

- 深链：AndroidManifest.xml:47-58 导出的 TestHomeActivity 声明 VIEW+BROWSABLE+aiou-test scheme；TestHomeActivity.route() 仅按 host 分发 tabs/controls/list(高级列表)/web/media/canvas/input（:58-66），其余参数与 extras 不消费
- 广播：com.aiou.testapp.action.SET_TEXT（extra=text）与 com.aiou.testapp.action.DUMP_UI，声明于 src/debug/AndroidManifest.xml:5-18；运行时由 BroadcastAuthorization.isAuthorized() 校验 FLAG_DEBUGGABLE 与 action（BroadcastAuthorization.kt:12-15）
- 文件契约：ui.json 字段 text/desc/hint/class/clickable/editable/left/top/right/bottom[/checked]（TestUiDumpReceiver.kt:41-53）；input_probe.jsonl 含 action/source/tool/x/y/device/event_ms 等字段（TestInputProbeActivity.kt:46-62）
- 页面文本契约：各页状态 TextView 的中文固定字面（提交成功/上传完成/网页已加载/画线/已撤销/画廊第 N 页等）为 tests/e2e/test_testapp.py 与 README 的等待文本依据
- 出站系统接口：OpenDocument 的 */*、PickVisualMedia ImageOnly、CameraX、ACTION_SEND text/plain 分享、剪贴板读写、POST_NOTIFICATIONS 通知，均经用户在页面内点击触发

## dependencies

- AndroidX（appcompat/activity-ktx/lifecycle/recyclerview/viewpager2/swiperefreshlayout/camera 1.3.4/material）与 Robolectric 4.14.1（build.gradle.kts:45-58）；minSdk 30、target/compileSdk 35
- 仓内消费者（单元外）：tests/e2e/adb_common.py:27-32,73-74 构造 SET_TEXT 显式广播，tests/e2e/test_testapp.py 消费页面文本/input_probe.jsonl/深链 tabs+canvas，tests/unit/test_testapp_broadcast_access.py 断言清单变体门禁
- 生产 App（src/app）静态 grep 未见消费 com.aiou.testapp.action.\* 或读取 testapp 的 ui.json：两应用 applicationId 不同（build.gradle.kts:11 为 com.aiou.testapp），动作命名空间隔离，生产观察面走 uiautomator（见 uncertainties）
- 媒体资源引用 R.raw.test_video/test_audio（TestMediaActivity.kt:39,60），对应 res/raw/test_video.mp4、test_audio.wav 在磁盘存在但为二进制、不在单元 files 清单内

## flows

- 首页按钮或深链 host → TestHomeActivity.route() → 对应内部 Activity（其余 Activity 均 exported=false，AndroidManifest.xml:13-45）
- adb am broadcast SET_TEXT（显式组件 .TestTextReceiver）→ BroadcastAuthorization 校验 → TestActivityTracker.current（TestBaseActivity.onResume 写入/onPause 清除）→ currentFocus 的 EditText.setText
- DUMP_UI → 遍历当前 Activity decorView 写 filesDir/ui.json；当前无 Activity 时写 []（TestUiDumpReceiver.kt:18-26）
- 页面内点击 → 系统选择器/权限请求返回 → 状态文本回显：WebView 文件选择回调（TestWebActivity.kt:16-49）、Upload OpenDocument 光标取 DISPLAY_NAME/SIZE（TestUploadActivity.kt:35-46）、CameraX 权限回调（TestCameraActivity.kt:21-41）
- 触摸 inputPad/canvas → TestInputProbeActivity.record() 同步追加 JSONL 并刷新状态文本；TestCanvasView 手势机更新 tvCanvasStatus 与 pathCount

## constraints

- 权限最小面：main 清单仅 CAMERA、POST_NOTIFICATIONS（AndroidManifest.xml:3-4），相机与通知均运行时申请（TestCameraActivity.kt:35-41、TestControlsActivity.kt:86-94）；无 INTERNET、无存储权限，图片/文件走系统选择器（Photo Picker/OpenDocument）
- allowBackup=false（AndroidManifest.xml:9），ui.json/input_probe.jsonl 位于应用私有 filesDir，普通他应用不可读；无 FileProvider、无 content:// 对外分享
- WebView 无 addJavascriptInterface（全仓 grep 0 命中），页面为内置静态 HTML 经 loadDataWithBaseURL("https://aiou.test/") 加载（TestWebActivity.kt:61），HTML 密码提交仅回显'已输入'不回显明文（:105-108）
- 无硬编码 secret/token/password 值：grep password/token/secret 仅命中密码输入框与占位文案；表单字段 inputType=textVisiblePassword+importantForAutofill=no 是为可观测/免自动填充的刻意靶面设置（activity_test_form.xml:27-38）
- 调试广播只在 debug 源集清单声明（main/release 无 receiver），运行时再校验 FLAG_DEBUGGABLE；docs/blueprint/testing.md:11 明示 debug APK 不随发布分发、同机应用也可向其发广播

## decisions

- t0019/t0076 已将广播入口由 main 迁至 debug 源集并增加 FLAG_DEBUGGABLE 运行时校验，Python 侧 tests/unit/test_testapp_broadcast_access.py 另行断言 main/release 清单无 receiver、debug 声明两入口，test_cmd 含 :testapp:processReleaseMainManifest 合并清单核对
- t0010 后 Python 观察源改用 uiautomator dump 并显式否定 am broadcast/ui.json 旧路径，DUMP_UI 在当前 e2e 脚本中无发送方（grep tests/e2e 仅 SET_TEXT 在用），仅剩其 Robolectric 用例与文档提及
- 画板/高级列表为刻意设计的确定性状态机并有较完整 Robolectric 用例（canvas_gesture_test.kt、advanced_list_test.kt 含手势时序、像素、过滤拖动、二次过滤删行等场景）

## evidence

- 广播门禁：src/debug/AndroidManifest.xml:3-18（exported=true 无 android:permission）+ BroadcastAuthorization.kt:12-15（仅本进程 FLAG_DEBUGGABLE+action）+ TestTextReceiver.kt:10-15/TestUiDumpReceiver.kt:17-26 的实际写入面
- 深链：AndroidManifest.xml:46-58 与 TestHomeActivity.kt:48,51-66（onCreate/onNewIntent 均 route，route 仅读 intent.data.host）
- WebView：TestWebActivity.kt:27-28（JS+DOM storage 开启）、:29-60（无 shouldOverrideUrlLoading、无文件访问设置）、:61 静态 HTML、全文无 onDestroy（118 行）
- 同步 IO：TestInputProbeActivity.kt:22-25 触摸监听→:62 appendText，内存日志限 20 行（:76-78）但文件仅手动清空（:30）；TestUiDumpReceiver.kt:21,26 writeText；TestUploadActivity.kt:49-51 writeText
- 列表上限：TestAdvancedListActivity.kt:41 滚动追加条件 itemCount\<80 与 :60-66 下拉刷新无上限 addItems("刷新条目",5)；AdvancedListAdapter.kt:70-79 无条件追加
- 测试形态：TestBroadcastAccessTest.kt:44-62 以改 FLAG_DEBUGGABLE+直构 receiver.onReceive 模拟 release/debug；单元测试对 TestHome/TestWeb/TestUpload/TestMedia/TestCamera/TestControls/TestInputProbe/TestTabs/TestList 引用计数均为 0（grep src/testapp/src/test）
- 无 secret 证据：grep token/secret/api_key/addJavascriptInterface 在 src/testapp 仅命中测试密码框文案与 Robolectric 仓库 URL（build.gradle.kts:40）

## uncertainties

- 静态审阅未跑构建/测试：getSendingUid 等调用方校验在 Meizu/Android 35 上与 adb shell 显式广播（adb_common.py:29-31）的兼容性未经设备验证，f_testapp_01 的修复路径需真机确认后再定型
- WebView allowFileAccess/allowContentAccess 默认值随设备 WebView 提供方版本变化，静态只能确认代码未显式设置（TestWebActivity.kt:27-28 仅两项设置），实际风险触发面未实测
- 单元外脚本可能还有未检索到的 DUMP_UI 手工/ad-hoc 用法；"无消费者"结论基于 tests/e2e、tests/unit、scripts 的 DUMP_UI grep（仅清单门禁测试命中）
- res/raw/test_video.mp4、test_audio.wav 为二进制且不在 files_reviewed 清单内，内容/体积/时长未审；TestMediaActivity 的完成回调契约依赖其实际可播性
- 生产 App 不误信结论基于其源码 grep（src/app 无 testapp 动作消费）与 t0010 记录，设备上已安装版本与源码一致性未核

## Findings

- [Medium][85] src/testapp/src/main/java/com/aiou/testapp/BroadcastAuthorization.kt:12 — 调试广播无调用方鉴权，任意同机应用可注入文本并触发 UI 转储，且 DUMP_UI 已无脚本消费者

    - ID: f_testapp_01; verification: static
    - Evidence: isAuthorized(context,intent,expectedAction) 仅判断 context.applicationInfo 的 FLAG_DEBUGGABLE 与 intent.action 相等（BroadcastAuthorization.kt:12-15），不校验发送方包名/UID/签名; debug 清单两个 receiver 均 exported=true 且未声明 android:permission（src/debug/AndroidManifest.xml:5-18），同机任意应用可发显式广播；SET_TEXT 可覆盖当前聚焦 EditText（TestTextReceiver.kt:11-15），DUMP_UI 可触发向私有 filesDir/ui.json 写全量可见视图文本（TestUiDumpReceiver.kt:18-26,32-52）; 缓解面：仅 debug 源集声明、release 不携带、独立 applicationId、allowBackup=false 且 ui.json 私有，他应用不能直接读文件，生产 App 亦不消费该动作；残余面为测试完整性干扰与已输入测试文本的转储落盘; grep tests/e2e、tests/unit、scripts：SET_TEXT 有 adb_common 发送方，DUMP_UI 无任何脚本发送方（仅清单门禁测试引用动作字符串），该导出面当前无功能消费者
    - Impact: debug 测试 APK 装在设备上时，任意同机应用即可向测试靶场聚焦框灌入任意文本、诱发/扰乱确定性回归状态，并触发含已输入文本/hint 的 ui.json 生成；若 debug APK 被误分发则超出测试边界。生产 App 本身不监听同名动作，不构成对生产链路的直接误信
    - Fix: 优先删除无消费者的 DUMP_UI receiver 与 ui.json 写入（及对应单测分支），保留 SET_TEXT；或对保留的广播增加调用方校验（如发送方 UID 为 shell/system 或同签名包的签名级 permission）并以 tests/e2e/adb_common 的显式广播在真机回归后再定型。无论何种路径，保持 debug 源集+不分发 debug APK 的既有约束并在 testing 文档标注残余风险

- [Low][88] src/testapp/src/main/java/com/aiou/testapp/TestHomeActivity.kt:57 — 深链路由只按 host 分发、未校验 scheme/action，且 host 契约不完整并与按钮命名冲突

    - ID: f_testapp_02; verification: static
    - Evidence: route() 的 when 仅匹配 intent?.data?.host（TestHomeActivity.kt:58-66），不校验 intent.action 与 scheme；清单虽声明 VIEW+BROWSABLE+aiou-test scheme（AndroidManifest.xml:53-58），显式 Intent 绕过 intent-filter 时该约束失效，任意 data scheme 如 x://tabs 同样命中; host 仅覆盖 tabs/controls/list/web/media/canvas/input 七项；首页按钮的 form/upload/camera 与简单列表页（btnList→TestListActivity，TestHomeActivity.kt:15-17）无 host 入口，未知 host 静默无操作（无 else 分支）; "list" 映射到 TestAdvancedListActivity（:61）而非按钮同名的简单列表页，按字面猜 host 的脚本作者会落到高级列表页; 当前脚本 tests/e2e/test_testapp.py:420-425 仅用 aiou-test://tabs 与 aiou-test://canvas，故现行回归不失败；单元内无 host 契约文档（route 无 KDoc/表）
    - Impact: 任意网页 aiou-test:// 链接或他应用显式 Intent 可在未打开测试 App 时突然拉起内部页面（干扰当前前台与正在跑的回归）；契约含糊使新增脚本易猜错 host 或因未知 host 静默停在首页而误判
    - Fix: route() 增加 ACTION_VIEW 与 scheme==aiou-test 双校验；在 route 上方或 testing 文档给出完整 host 表：明确 list=高级列表（或新增 advanced-list 别名）、form/upload/camera 是否刻意不支持；未知 host 给出可观测的状态/日志而非静默，并补 Robolectric 路由测试锁定主机表

- [Low][82] src/testapp/src/main/java/com/aiou/testapp/TestWebActivity.kt:27 — WebView 启用 JS/DOM 存储但未做文件与导航加固，文件选择器异常与销毁清理缺失

    - ID: f_testapp_03; verification: static
    - Evidence: 仅设置 javaScriptEnabled=true 与 domStorageEnabled=true（:27-28）；内置 HTML 的脚本（:100-113）未使用 localStorage/sessionStorage，DOM 存储非必需; WebViewClient 仅重写 onPageFinished（:29-33），无 shouldOverrideUrlLoading 导航白名单；代码未显式关闭 allowFileAccess/allowContentAccess（grep 仅命中 domStorage 一行）; 正向面：无 addJavascriptInterface，页面为固定的 loadDataWithBaseURL 静态 HTML（:61），Activity exported=false（AndroidManifest.xml:20-21），当前外部不可控 URL 不可达; onShowFileChooser 将 callback 存入 fileCallback 后直接 fileChooser.launch(params.createIntent())（:40-48），无 try/catch；全文无 onDestroy，WebView 未 destroy、待决 fileCallback 未以 null 兑现，Activity 销毁时回调悬挂
    - Impact: 当前为低风险：若后续 HTML 增删链接/重定向/脚本来源，JS 已启用且导航与文件访问未显式收紧，靶场页可能被引向 file/content/外部页；无选择器应用或页面销毁时 launch 异常可使回调永不返回、WebView 资源滞留。靶场本身即以 JS 弹窗/文件 input 为被测对象，核心 JS 能力需保留
    - Fix: 保持 javaScriptEnabled，关闭非必需的 domStorageEnabled 并显式 setAllowFileAccess(false)、setAllowContentAccess(false)；在 shouldOverrideUrlLoading 中仅放行初始 data 页与锚点导航；launch 包 try/catch（失败时 fileCallback?.onReceiveValue(null) 并置空）；新增 onDestroy 中 webView.stopLoading()/destroy() 并兑现悬挂回调

- [Low][88] src/testapp/src/main/java/com/aiou/testapp/TestInputProbeActivity.kt:62 — 多处主线程同步文件写入且无容错/上限，输入探针日志无限增长

    - ID: f_testapp_04; verification: static
    - Evidence: inputPad 触摸监听对每个 MotionEvent（含高频 ACTION_MOVE）调用 record()（:22-25），record() 内 probeFile.appendText(...) 同步开写关（:62）；内存 ArrayDeque 限 20 行（:76-78）但文件仅靠手动"清空记录"写空（:30），无大小/行数上限与轮转; TestUiDumpReceiver.onReceive 在主线程对 file.writeText(nodes.toString())（:21,26）与 TestUploadActivity.useBuiltInFile() writeText（:49-51）同样同步且无 try/catch，IO 失败直接崩溃接收器/页面; input_probe.jsonl 是 e2e 契约文件（tests/e2e/test_testapp.py:262-264 以 run-as cat 读取并查 TOUCHSCREEN），其字段 schema 需保持，但写入频率与总量脚本不约束
    - Impact: 长时间触摸/拖动画板检测时主线程反复文件 IO 造成掉帧甚至触摸事件丢失（探针记录失真）；input_probe.jsonl 在私有目录无界增长消耗存储；磁盘满等 IO 异常使靶场页或广播接收直接崩溃，干扰回归归因
    - Fix: 探针改为单线程后台写入并保持 JSONL 字段顺序，或对 MOVE 事件采样/合并后批量落盘；为 probe 文件设行数/字节上限（超限丢弃最旧或截断并保留头行）；UiDump 与内置示例文件写入加 runCatching 失败降级（状态文本或空 [] 语义并明确）。保持 ui.json/input_probe.jsonl 的字段与文件名不变以兼容现有脚本

- [Low][85] src/testapp/src/main/java/com/aiou/testapp/TestAdvancedListActivity.kt:60 — 高级列表下拉刷新绕过 80 项上限，可无限追加条目

    - ID: f_testapp_05; verification: static
    - Evidence: 滚动加载路径以 adapter.itemCount < 80 为追加门槛（:41），满足时 addItems("新条目",10)（:44）; 下拉刷新路径的 setOnRefreshListener 无任何数量检查，直接 addItems("刷新条目",5)（:60-65）; AdvancedListAdapter.addItems 对 all/visible 无条件 append 并 notifyDataSetChanged（AdvancedListAdapter.kt:70-79），无内部上限
    - Impact: 反复下拉刷新即可使列表条目无界增长，与滚动路径隐含的 80 项场景上限不一致；每次追加都触发全量 notifyDataSetChanged，条目越多刷新/过滤成本越高，长时间手测时内存与 UI 性能劣化。现有单测（advanced_list_test.kt）只断言过滤/多选/拖动语义，未覆盖刷新追加上限
    - Fix: 在刷新回调复用同一上限判断（如 itemCount\<80 才追加，达到上限给出状态提示），或把上限收敛进 Adapter.addItems 的单一入口并由两条路径共同遵守；补一条 Activity 级用例断言连续刷新后条目数不越界

- [Low][90] src/testapp/src/test/java/com/aiou/testapp/TestBroadcastAccessTest.kt:53 — 广播单测以改标志位+直调 onReceive 模拟 release，未验证清单声明与真实广播投递

    - ID: f_testapp_06; verification: static
    - Evidence: setText/dump 直接 new TestTextReceiver()/TestUiDumpReceiver() 并调用 onReceive（:53-62），release/debug 差异仅靠手工改写 ApplicationInfo.FLAG_DEBUGGABLE（:44-51）；Robolectric 运行的仍是 debug 变体应用进程; 用例名宣称 "release build ignores..."（:65,104）但实际只证明"不可调试标志下接收器逻辑拒绝"，不证明 release 清单未声明 receiver、系统不投递、exported 行为; 变体门禁实际由单元外 tests/unit/test_testapp_broadcast_access.py:29-47 以 XML 断言（main/release 无 receiver、debug 两项）与 test_cmd 的 processReleaseMainManifest 承担，单元内测试与该门禁无交叉引用说明，容易误读其覆盖范围
    - Impact: 单看本测试类会高估release安全性证据；若清单门禁（外部 Python 测试）被跳过或改版，receiver 逻辑测试全绿仍可能放行 release 携带广播入口。逻辑分支本身（标志位+action）已有正反断言，问题在命名与证据边界
    - Fix: 将用例命名/注释收敛为 debuggable on/off 语义并注明 release 不携带入口由清单门禁测试与合并清单核对承担；或新增经 ShadowApplication 注册 receiver 后以 sendBroadcast 投递的 Robolectric 用例覆盖声明-投递链

- [Low][80] src/testapp/src/test/java/com/aiou/testapp/TestBroadcastAccessTest.kt:22 — 单元测试仅覆盖广播/高级列表/画板，深链与多数页面分支缺 Robolectric 覆盖，靠设备端 e2e 兜底

    - ID: f_testapp_07; verification: static
    - Evidence: src/testapp/src/test 仅三个文件：TestBroadcastAccessTest、advanced_list_test.kt、canvas_gesture_test.kt；grep 引用计数：TestHomeActivity/TestWebActivity/TestUploadActivity/TestMediaActivity/TestCameraActivity/TestControlsActivity/TestInputProbeActivity/TestTabsActivity/TestListActivity 及 route/aiou-test 均为 0; 未覆盖的确定性分支包括：route 七个 host（TestHomeActivity.kt:58-66）、WebView 文件选择/JS 弹窗状态（TestWebActivity.kt:34-60）、Upload 光标名/大小映射与进度状态机（TestUploadActivity.kt:35-83）、Camera 权限拒绝文案（TestCameraActivity.kt:24,35-41）、Media 播放完成/错误状态（TestMediaActivity.kt:33-38,58-91）、InputProbe 文件记录（TestInputProbeActivity.kt:44-79）、Form 提交校验（TestFormActivity.kt:16-25）; 设备端 tests/e2e/test_testapp.py 覆盖多数页面点击流（深链仅 tabs/canvas:420-425，Upload 仅内置示例文件:241-248，相机/简单列表仅入口可见，见 docs/blueprint/testing.md:52），离线门禁无设备时这些分支无快速回归
    - Impact: 重构深链映射、WebView 设置、媒体回调、权限分支时，离线单元门禁（test_cmd）可能全绿而真机回归才发现页面契约漂移；真机不可用环境下靶场自身缺陷与被测 App 缺陷难以区分
    - Fix: 优先补低成本 Robolectric 用例：深链 host 表（断言 next started activity）、WebView 初始设置与文件回调空结果、相机权限拒绝状态、表单提交校验；Upload SAF 光标与 Media 播放回调可抽纯映射/状态 helper 后单测，设备专属部分保留在 e2e。按被测面逐项补，勿以 e2e 代替全部离线门禁

## views

```json
{
  "security": {
    "status": "completed",
    "reviewer": "subagent_local_testapp"
  },
  "correctness": {
    "status": "completed",
    "reviewer": "subagent_local_testapp"
  },
  "contracts": {
    "status": "completed",
    "reviewer": "subagent_local_testapp"
  },
  "performance": {
    "status": "completed",
    "reviewer": "subagent_local_testapp"
  },
  "design": {
    "status": "completed",
    "reviewer": "subagent_local_testapp"
  },
  "robustness": {
    "status": "completed",
    "reviewer": "subagent_local_testapp"
  },
  "tests": {
    "status": "completed",
    "reviewer": "subagent_local_testapp"
  },
  "documentation": {
    "status": "completed",
    "reviewer": "subagent_local_testapp"
  }
}
```

## files_reviewed

```json
[
  "src/testapp/build.gradle.kts",
  "src/testapp/src/debug/AndroidManifest.xml",
  "src/testapp/src/main/AndroidManifest.xml",
  "src/testapp/src/main/java/com/aiou/testapp/AdvancedListAdapter.kt",
  "src/testapp/src/main/java/com/aiou/testapp/BroadcastAuthorization.kt",
  "src/testapp/src/main/java/com/aiou/testapp/TestActivityTracker.kt",
  "src/testapp/src/main/java/com/aiou/testapp/TestAdvancedListActivity.kt",
  "src/testapp/src/main/java/com/aiou/testapp/TestBaseActivity.kt",
  "src/testapp/src/main/java/com/aiou/testapp/TestCameraActivity.kt",
  "src/testapp/src/main/java/com/aiou/testapp/TestCanvasActivity.kt",
  "src/testapp/src/main/java/com/aiou/testapp/TestCanvasView.kt",
  "src/testapp/src/main/java/com/aiou/testapp/TestControlsActivity.kt",
  "src/testapp/src/main/java/com/aiou/testapp/TestFormActivity.kt",
  "src/testapp/src/main/java/com/aiou/testapp/TestHomeActivity.kt",
  "src/testapp/src/main/java/com/aiou/testapp/TestInputProbeActivity.kt",
  "src/testapp/src/main/java/com/aiou/testapp/TestListActivity.kt",
  "src/testapp/src/main/java/com/aiou/testapp/TestMediaActivity.kt",
  "src/testapp/src/main/java/com/aiou/testapp/TestTabsActivity.kt",
  "src/testapp/src/main/java/com/aiou/testapp/TestTextReceiver.kt",
  "src/testapp/src/main/java/com/aiou/testapp/TestUiDumpReceiver.kt",
  "src/testapp/src/main/java/com/aiou/testapp/TestUploadActivity.kt",
  "src/testapp/src/main/java/com/aiou/testapp/TestWebActivity.kt",
  "src/testapp/src/main/res/layout/activity_test_advanced_list.xml",
  "src/testapp/src/main/res/layout/activity_test_camera.xml",
  "src/testapp/src/main/res/layout/activity_test_canvas.xml",
  "src/testapp/src/main/res/layout/activity_test_controls.xml",
  "src/testapp/src/main/res/layout/activity_test_form.xml",
  "src/testapp/src/main/res/layout/activity_test_home.xml",
  "src/testapp/src/main/res/layout/activity_test_input.xml",
  "src/testapp/src/main/res/layout/activity_test_list.xml",
  "src/testapp/src/main/res/layout/activity_test_media.xml",
  "src/testapp/src/main/res/layout/activity_test_tabs.xml",
  "src/testapp/src/main/res/layout/activity_test_upload.xml",
  "src/testapp/src/main/res/layout/activity_test_web.xml",
  "src/testapp/src/main/res/layout/item_test_row.xml",
  "src/testapp/src/main/res/layout/view_test_gallery_page.xml",
  "src/testapp/src/main/res/layout/view_test_sheet.xml",
  "src/testapp/src/main/res/layout/view_test_tab_page.xml",
  "src/testapp/src/main/res/values/arrays.xml",
  "src/testapp/src/main/res/values/strings.xml",
  "src/testapp/src/main/res/values/themes.xml",
  "src/testapp/src/test/java/com/aiou/testapp/TestBroadcastAccessTest.kt",
  "src/testapp/src/test/java/com/aiou/testapp/advanced_list_test.kt",
  "src/testapp/src/test/java/com/aiou/testapp/canvas_gesture_test.kt"
]
```
