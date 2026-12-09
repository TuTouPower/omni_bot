# Task spec

## 背景

- 来源：`t0128` 首轮 review 的代码 minor（`t0128_code_f0002`~`f0004`）与测试 minor（`t0128_test_f0004`~`f0008`）。
- 内容：
    1. 待命通知保留不可达的「欧宝画面共享已开启」分支与未使用 `show()`；清理退役残留死代码：`share_test_cert.pem` 孤儿 fixture、`adb_common.py` 无用 scripts 路径注入、`DeviceAdb.installed_version/is_unlocked` 与 `OpenApiClient.stop_task` 零调用。
    2. `api audit/runtime log` 用例名不符实且重复断言；主页 `btnMainHardStop` 无入口级测试；补 Token/健康检查/`adb forward` 用例；清理 `test_adb_common.py` 重复断言行。
    3. `test_testapp.py` 仍向 `sys.path` 注入无消费者的 `scripts/` 路径；`standalone_agent_host.kt` 注释仍提「调试配对」，随本 task 一并清理。
