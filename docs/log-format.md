# 运行日志格式与排查指南

## 文件位置

- 当前日志：`/sdcard/Android/data/com.vc68.permcenter/files/logs/permcenter.log`
- 轮转日志（>512KB 时）：同目录 `permcenter.prev.log`
- 应用内：主页右上角菜单 →「运行日志」→ 刷新 / 复制 / 分享（生成到 `cache/logs/permcenter-log-<时间>.txt` 经 FileProvider 分享）/ 清空

## 读取方式

```bash
# adb 直接读
adb -s <设备IP:5555> shell cat /sdcard/Android/data/com.vc68.permcenter/files/logs/permcenter.log

# 只看错误与警告
adb -s <设备IP:5555> shell "grep -nE ' (E|W)/' /sdcard/Android/data/com.vc68.permcenter/files/logs/permcenter.log"

# 只看某次操作之后
adb -s <设备IP:5555> shell "tail -n 80 /sdcard/Android/data/com.vc68.permcenter/files/logs/permcenter.log"
```

## 格式

```
MM-dd HH:mm:ss.SSS 级别/Tag: 内容
```
- 每条一行；多行内容（如 stdout/堆栈）里的换行被替换为 ` \n `，方便 grep。
- 级别：`I` 信息、`W` 警告、`E` 错误。
- 日志文件跨版本追加，不自动清空（用户可在应用内清空）；看版本时找 `==== 启动 权限中心 x.y.z ====` 分隔。

## Tag 一览

| Tag | 含义 | 关键字段 |
|---|---|---|
| `App` | 启动信息 | 版本、`device=厂商 型号 android=.. sdk=.. incremental=.. display=..`、`logPath=..` |
| `Shizuku` | Shizuku 状态机 | `binder received` / `binder dead` / `requestPermission(1001)` / `permission result requestCode=.. grantResult=0(允许)` / `state=ready-shizuku\|no-permission\|ready-root\|dead serverUid=..` |
| `Root` | Root 探测 | `first launch: auto request root permission` / `probe: su -c id (waiting for root manager prompt)` / `probe result finished=true out=uid=0(root) ...` / `available=true\|false` / `user clicked 用 Root 授权` |
| `Exec` | 每条 shell 命令（核心） | `exec[shizuku\|root] >>> <cmd>` 与 `exec[shizuku\|root] <<< code=.. dur=..ms cmd=[..] out=[摘要] err=[摘要]`；`code=0` 成功，`-1` 后端不可用/异常，`-2` 超时 |
| `Repo` | 数据加载与修改 | `loadAll start (sdk=33 backend=Shizuku(root))` / `parsed dumpsys: lines=.. pkgOps=.. uidOps=..` / `loadAll done in ..ms apps=.. modifiedApps=..` / `setOp pkg=.. op=.. mode=..` / `setRuntimePerm pkg=.. perm=.. grant=..` / `setOp failed ...` / `setRuntimePerm failed ...` |
| `Main` | 主页交互 | `startLoad force=..`、`banner button clicked` |
| `Detail` | 应用详情页 | `rebuild pkg=.. showAll=.. query=[..] ops=.. runtime=..`、`applyOp pkg=.. op=.. 旧 -> 新`、`togglePerm pkg=.. perm=.. grant=..`、`forceStop pkg=..`、`resetAppOps pkg=..` |
| `OpApps` | 统一管理页单点修改 | `applyOp pkg=.. op=.. 旧 -> 新` |
| `Batch` | 批量设置 | `batch set op=.. mode=.. targets=N`；完成后 `batch done code=.. result=BATCH_DONE ok=N fail=M err=..` |
| `Crash` | 未捕获异常 | `thread=.. 异常类: 消息` + 完整堆栈 |

## 典型正常日志样例

```
12-29 15:17:37.487 I/App: ==== 启动 权限中心 1.0.2 ====
12-29 15:17:37.591 I/Shizuku: binder received
12-29 15:17:37.592 I/Shizuku: state=ready-shizuku serverUid=0
12-29 15:17:37.596 I/Root: first launch: auto request root permission
12-29 15:17:37.596 I/Repo: loadAll start (sdk=33 backend=Shizuku(root))
12-29 15:17:37.597 I/Exec: exec[shizuku] >>> dumpsys appops
12-29 15:17:37.761 I/Exec: exec[shizuku] <<< code=0 dur=160ms cmd=[dumpsys appops] out=[... [共354308字符]] err=[]
12-29 15:17:38.001 I/Repo: parsed dumpsys: lines=9436 pkgOps=231 uidOps=203
12-29 15:17:39.862 I/Root: probe result finished=true out=uid=0(root) gid=0(root) groups=0(root) context=u:r:magisk:s0
12-29 15:17:39.867 I/Root: available=true
12-29 15:17:41.171 I/Repo: loadAll done in 3578ms apps=455 modifiedApps=281
12-29 15:18:18.854 I/OpApps: applyOp pkg=com.dragon.read op=TAKE_AUDIO_FOCUS allow -> ignore
12-29 15:18:18.858 I/Exec: exec[shizuku] >>> appops set com.dragon.read TAKE_AUDIO_FOCUS ignore
12-29 15:18:18.924 I/Exec: exec[shizuku] <<< code=0 dur=67ms cmd=[appops set com.dragon.read TAKE_AUDIO_FOCUS ignore] out=[] err=[]
12-29 15:18:18.926 I/Exec: exec[shizuku] >>> dumpsys appops
12-29 15:18:19.086 I/Exec: exec[shizuku] <<< code=0 dur=160ms ... 
```
（v1.0.3 起每次修改后还会紧跟一条 `appops write-settings` 的 exec 记录。）

## 常见失败对照表

| 日志特征 | 原因 | 处理 |
|---|---|---|
| `exec skipped (no backend)` / `Shizuku 未授权且无 Root 权限` | Shizuku 没运行或未授权，Root 也没授权 | 启动 Shizuku 并点「授权」，或菜单「Root 授权」 |
| `exec <<< code=-2 ... err=[命令执行超时]` 且 dur 很小（几十 ms） | 旧版 waitFor 坑（见 pitfalls #1）；若 dur 接近 timeout 才是真的慢 | 确认代码用的是 `runProcess()` 线程等待版 |
| `code=-1 ... err=...SecurityException...` | 命令权限不足（例如 shell 身份执行 `pm grant`） | 确保走 Shizuku(root)/Root(su)；查看 `backend=` |
| `setOp failed ... code=1 err=...` | 该 op 在当前系统不支持 / 模式不允许（如对运行时权限用 deny） | 核对 op 是否在 `OpCatalog.available(sdk)` 内、模式是否受支持 |
| `setRuntimePerm failed ... SecurityException` | 当前后端非 root | 同上 |
| `loadAll done ... apps=0` 或 `getInstalledPackages 返回 0` | 缺少 `QUERY_ALL_PACKAGES` 或被系统限制 | 检查清单权限 |
| `I/Crash:` | 应用崩溃 | 看堆栈定位；日志文件保留现场 |
| `Batch` 无 `batch done` | 批量命令超时/异常 | 看前一条 `exec` 的 code；必要时增大超时或分块 |
