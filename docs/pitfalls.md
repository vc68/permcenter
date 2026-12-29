# 踩坑记录（Pitfalls）

按遇到顺序整理，每条含现象、根因、解决。后续改代码前请先扫一眼。

---

## 1. Shizuku 远程进程 "38ms 假超时"（v1.0.0 → v1.0.1 修复）

**现象**：平板（Lenovo TB371FC）上首次加载报「读取 AppOps 状态失败：命令执行超时」，但日志显示
`exec <<< code=-2 dur=38ms cmd=[dumpsys appops] out=[] err=[命令执行超时]` —— 38ms 就"超时"，而设备上 `dumpsys appops` 实际只要 0.13s。

**根因**：`ShizukuRemoteProcess` 继承 `Process` 并重写了 `waitFor()`，但 `Process.waitFor(long, TimeUnit)` 的默认实现是通过循环调用 `exitValue()` 判断的；Shizuku 的 `exitValue()` 在进程未结束时抛的是包装后的 `RuntimeException(RemoteException)`，而不是 `IllegalThreadStateException`，异常被 `runCatching{}.getOrDefault(false)` 吞掉后直接返回 false → 被误判为超时。

**解决**：`ShizukuUtil.runProcess()` 改为起一个独立线程阻塞调用 `p.waitFor()`，主线程 `waiter.join(timeoutSec * 1000)`；`waiter.isAlive` 才算超时并 `p.destroy()`。**不要再改回 `waitFor(timeout, unit)`。**

---

## 2. `Shizuku.newProcess` 在 13.1.5 是私有方法

**现象**：编译时 `Shizuku.newProcess(...)` 不可见（javap 显示 `private static ShizukuRemoteProcess newProcess(String[], String[], String)`）。
**解决**：反射调用：
```kotlin
Shizuku::class.java.getDeclaredMethod("newProcess",
    Array<String>::class.java, Array<String>::class.java, String::class.java)
    .apply { isAccessible = true }
```
返回对象是 `Process` 子类，可直接 `inputStream / errorStream / waitFor() / destroy()`。aidl 包里有 `IShizukuService.newProcess`，但反射更简单。

---

## 3. Shizuku 接入的清单要求

- `<uses-permission android:name="moe.shizuku.manager.permission.API_V23"/>`
- `<queries><package android:name="moe.shizuku.privileged.api"/></queries>`
- 显式声明 provider：
```xml
<provider android:name="rikka.shizuku.ShizukuProvider"
    android:authorities="${applicationId}.shizuku"
    android:exported="true" android:multiprocess="false"
    android:permission="moe.shizuku.manager.permission.API_V23"/>
```
- 首次要 `Shizuku.requestPermission(code)` + `addRequestPermissionResultListener`；`Shizuku.addBinderReceivedListenerSticky` 可立即拿到已存在的 binder。

---

## 4. 为什么不用 App Ops / 权限狗的方式（隐藏 API）

拆包结论（详见 `analysis-report.md`）：
- App Ops 9.0.7：`IAppOpsService.setMode(op, uid, pkg, mode)`（4 参数）+ 原生库 `libappops.so` + 反射 `AppOpsManager.sOpNames` 等隐藏字段；
- 权限狗 0.1.0.45：同样 `IAppOpsService.Stub.asInterface(ServiceManager.getService("appops")).setMode(...)`。
在 Android 13 上隐藏 API 限制/内部签名变化导致失效。
**本项目的路线**：只用 `appops get/set`、`dumpsys appops`、`pm grant/revoke` 这些稳定 shell 命令。

---

## 5. `appops get` 的输出无法区分 UID 级与包级

`appops get <pkg>` 先输出 `Uid mode: OP: mode` 块（首行带前缀、后续行无前缀），紧接包级 `OP: mode; time=...`，中间没有分隔符，解析会混。
**解决**：改用一次 `dumpsys appops`（全量），其结构清晰：
```
  Uid u0a553:
    ...
    hasForegroundWatchers=true
      COARSE_LOCATION: mode=foreground      <- uid 级（6 空格 + ": mode="）
    Package com.tencent.mm:                 <- 包级开始（4 空格）
      CAMERA (foreground):                  <- 包级 op（6 空格 + "(mode)"）
      GPS (allow / switch COARSE_LOCATION=foreground):
        null=[                              <- 8 空格详情，忽略
          Access: ...
        ]
```
其他要点：
- UID 字符串 `u0a553` → `10000+553=10553`；`u0i60` 隔离进程、`u0s..` 沙箱、非 0 用户一律跳过。
- `MIUIOP(10022) (allow):` 这类带括号的 op 名不匹配 `[A-Za-z0-9_]+ \(` 正则，自动跳过；`      MIUIOP(10022): SILENT`（foregroundOps）也跳过。
- 包级条目可能是 `(default)`，解析后 `isModified=false`，合并时忽略（保留 uid 级值）。
- 合并规则：uid 级非 default 作为底，包级非 default 覆盖之。

---

## 6. AppOpsService 延迟写盘（v1.0.3 修复）

**现象**：改完权限后 `appops get` 立即生效，但 `su -c grep /data/system/appops.xml` 找不到对应内容；文件 mtime 滞后。
**根因**：Android 的 `AppOpsService` 默认延迟约 30 分钟才把内存状态写入 `/data/system/appops.xml`（或关机时写）。期间重启/断电可能丢修改。
**解决**：每次 `appops set` / `pm grant|revoke` / `appops reset` / 批量脚本成功后立刻执行 `appops write-settings`（返回 `Current settings written.`）。`Repo.flushAppOps()` 已封装。
（`appops.xml` 在 Android 13 是二进制 ABX 格式，`grep` 文本匹配不到是正常的，看 mtime 即可。）

---

## 7. MIUI / shell 身份限制（小米 13 上实测）

- `adb shell pm grant/revoke` 被拒：`SecurityException: Neither user 2000 nor current process has android.permission.GRANT_RUNTIME_PERMISSIONS` → 必须用 Shizuku（root）或 root(su) 身份执行。平板上 `pm grant/revoke` via Shizuku(root) 返回 code=0 并生效。
- `adb shell input keyevent/tap` 被拒：`INJECT_EVENTS` 权限缺失；`sendevent /dev/input/eventX` 也被 SELinux 拒（Permission denied）。所以自动化测试不能靠 adb 注入按键（平板/小米都一样）。
- `adb install` 报 `INSTALL_FAILED_USER_RESTRICTED: Install canceled by user`（小米 13）→ 需在开发者选项打开「USB 安装」或手动点安装；平板可直接 `adb install`。
- Git Bash 下 `adb push /data/local/tmp/x` 路径会被 MSYS 改写，需 `MSYS_NO_PATHCONV=1`。

---

## 8. 运行时权限与 AppOps 的联动（正常现象，不是 bug）

- 给应用 `pm grant READ_MEDIA_VIDEO` 后，对应 appop 从显式 `ignore` 回到默认 `allow`，于是从"已修改"列表消失，详情页 op 数量减少（23→20 属正常）。
- 对运行时权限关联的 op（相机/麦克风/位置/联系人等），Android 11+ 只允许 允许 / 仅前台 / 忽略 / 默认，所以 `Ui.optionsFor()` 对这些 op 不提供"拒绝"。
- 用户对已是"忽略"的应用再次选"忽略"时最初没有反馈，v1.0.3 已加 Toast「已是该模式，未修改」。

---

## 9. 构建环境坑

- 离线缓存里缺 `androidx.lifecycle:*:2.6.2`、`kotlinx-coroutines-*:1.7.3` 等传递依赖：本项目未使用 lifecycle-runtime-ktx，直接不引入该依赖；首次构建需要联网（或 Android Studio 同步一次）。
- AGP 8.x 默认不生成 `BuildConfig`：`Log.kt` 用到 `BuildConfig.VERSION_NAME`，需在 `app/build.gradle.kts` 加 `buildFeatures { buildConfig = true }`。
- `PermissionInfo.protectionLevel` 与 `PROTECTION_MASK_BASE` 在 API 28+ 标记 deprecated，但仍是判断 dangerous 权限最简方式（编译有警告，可忽略）。
- 权限中文名查询 `pm.getPermissionInfo` 是 IPC，搜索时对 101 个 op 逐个查会卡 → `Repo.permissionLabel` 用 `ConcurrentHashMap` 缓存。
- 文件写入编码：Kotlin 源文件全部 UTF-8；Windows 下用 python 改文件时指定 `newline='\n'`，避免 CRLF 混入。
- `tools/gen_catalog.py` 输出路径相对 `tools/` 目录（`../app/src/main/java/...`），移动仓库结构时同步改。

---

## 10. 其他

- `dumpsys appops` 在平板约 354KB / 9430 行 / 0.15s；小米 13 约 1.45MB / 39700 行 / 0.15s。解析与日志摘要（只记前 260 字符 + 总长度）都要考虑大输出。
- 用户设备上 `Shizuku` 与 `KernelSU/Magisk` 可能同时存在：`backend()` 优先 Shizuku（已授权时），Root 仅作后备；状态栏会显示 `Shizuku(root) + Root(su)`。
- 日志里 `exec[...]` 的 out 只保留摘要，排查命令细节时直接看 `cmd=[...]` 与 `code=...`。
