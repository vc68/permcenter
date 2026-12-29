# 权限管理软件拆包分析报告 + 自研「权限中心」说明

分析时间：2026-12-29
分析设备：Xiaomi 13（2211133C），Android 13（SDK 33），MIUI 14（V140），未 Root（adb shell 为 uid 2000），
Shizuku 13.6.0 正在运行且服务端身份为 **root（uid 0）**（`/data/local/tmp/shizuku` 存在，`shizuku_server` 以 root 运行）。
设备上第三方应用 243 个。

---

## 一、四个软件的拆包结论

| 软件 | 包名 / 版本 | targetSdk | 权限实现方式 | 现状 / 为什么 |
|---|---|---|---|---|
| App Ops（Apps） | `rikka.appops` 9.0.7.r1709（2021 年末停更） | 32 | Shizuku 远程进程（`rikka.appops.remote.b`）+ 自带的 JNI 原生库 `libappops.so`；通过反射 `ServiceManager.getService("appops")` 拿到 `IAppOpsService`，直接调 4 参数的 `setMode(op, uid, pkg, mode)`（`ma.m3145`）；op 名称表靠反射隐藏字段 `AppOpsManager.sOpNames / sOpPerms / sOpDefaultMode`（`fb.m2327`） | 停更于 Android 12 时代。它强依赖 **隐藏 API + IAppOpsService 内部签名 + 原生 binder 布局**，Android 13 上这些内部结构/隐藏 API 限制已变化（op 表读取失败、`setMode` 对不上），所以列表为空或改了不生效。另：它现在是**付费完整版**（清单里有 `com.android.vending.BILLING`、支付宝支付、`解锁完整版`），即使能用也要充值 |
| 权限狗 | `com.web1n.permissiondog` 0.1.0.45（2020 年停更） | 29 | 同样直接 `IAppOpsService.Stub.asInterface(ServiceManager.getService("appops")).setMode(op, uid, pkg, mode)`（`im.java / jm.java / hm.java`）；支持 root `su`、Shizuku、以及自带的 `app_process` 提权（Maxwell）；清单声明 `GET_APP_OPS_STATS / DUMP / INTERACT_ACROSS_USERS` | targetSdk 29 的老应用，在 Android 13 上隐藏 API 灰/黑名单限制 + 4 参数 `setMode` 失效 + MIUI 改动，早已不适配，属正常结果 |
| Permission Manager X（权限管理 X） | `com.mirfatif.permissionmanagerx` v1.30-foss（仍在维护） | 36 | **不碰隐藏 API**。用自带的原生守护进程（`privs/NativeDaemon`、`privs/DaemonStarter`，dex 在 `/data/local/tmp/com.mirfatif.privdaemon.pmx.dex`）以 root 或 ADB 启动方式运行，再解析 `dumpsys package` 输出与 AppOps 状态 | 能正常工作（你设备上就装着 v1.30-foss）。界面偏工程化、ADB 模式启动麻烦，但它是"还活着"的同类工具 |
| 爱玩机工具箱 | `com.byyoung.setting` S-22.1.1.1 | 28 | 360 加固（`libjiagu*.so` + `assets/.jgapp`），本质是 **root 工具箱**：`assets/system/bin/*.sh` 一堆 shell 脚本 + `su` 执行系统命令；权限模块内置 `PermissionLabelInfo.json` 做中文名映射 | 之所以还能用：它走的是 **root shell 命令** 而不是隐藏 API，不受 Android 13 隐藏 API 限制。但重、广告/会员体系（VIP 充值）、功能堆砌，体验差 |

### 关键结论

- **能用的**（爱玩机、PMX、我们的新应用）共同点：不直接调用 `IAppOpsService` 隐藏 binder，而是执行稳定的 shell 命令：
  - `appops get <包名>` / `dumpsys appops` 读状态
  - `appops set <包名> <OP> <allow|foreground|ignore|deny|ask|default>` 写状态
  - `pm grant / pm revoke <包名> <权限>` 管理运行时权限
- **不能用的**（App Ops、权限狗）共同点：硬编码隐藏 API 反射 + 旧版 `IAppOpsService` 4 参数 `setMode` + 原生库，Android 13 / MIUI 14 上必然失效。
- 本机实测（adb shell，uid 2000）：`appops get/set` 全部可用（`ignore / foreground / deny / allow / ask / default` 六种模式都能写入并读回）；但 `pm grant / pm revoke` 用 shell 身份会被 MIUI 拒绝（`SecurityException: Neither user 2000 nor current process has GRANT_RUNTIME_PERMISSIONS`）。本机 Shizuku 服务端是 **root**，root 身份执行 `pm grant/revoke` 可通过，因此新应用把运行时权限开关也做进去了（若日志显示仍被拒绝，再改用 appops 兜底）。

---

## 二、现成软件推荐（不想用自研的话）

1. **App Manager（`io.github.muntashirakon.AppManager`）v4.1.1 —— 你设备上已经装了**
   开源免费、持续维护、支持 Shizuku/ADB/root。用法：打开 App Manager → 选应用 → 「App ops」页可逐项改模式，「权限」页可改运行时权限。这是目前最接近"好用的现成软件"的答案，唯一缺点是功能多、入口深。
2. **Permission Manager X**（也已安装）：能用，但界面和 ADB 守护进程模式不友好。
3. 不建议再折腾 App Ops / 权限狗（停更 + 隐藏 API 失效 + 付费）；Scene / Thanox 等属于另一类（系统调校/Xposed），门槛更高。

---

## 三、自研应用「权限中心」（PermCenter）

- 包名：`com.vc68.permcenter`，版本 1.0.0，minSdk 26 / targetSdk 33
- 工程：`PermCenter/`（Kotlin，AGP 8.7.3，Gradle 8.9，无第三方 UI 框架，仅 appcompat/material/recyclerview + Shizuku SDK 13.1.5）
- 安装包：`dist/权限中心-v1.0.0.apk`（约 7 MB，debug 签名，可直接侧载）

### 工作原理

- 通过 **Shizuku**（本机服务端是 root）执行命令：`Shizuku.newProcess` 反射调用私有方法拿到远程 `Process`。
- 一次性 `dumpsys appops`（约 1.4 MB / 0.15 s）解析出所有 UID 级 + 包级 op 模式（`AppOpsParser`）。
- 应用列表用 PackageManager 枚举（`QUERY_ALL_PACKAGES`）：名称、图标、版本、uid、系统应用标记、请求的权限、危险权限授予状态。
- 修改：`appops set <pkg> <OP> <mode>`；运行时权限：`pm grant/revoke --user 0 <pkg> <perm>`；改完重新 `dumpsys appops` 校验同步。
- 内置 101 个 op 的中文目录（标签取自 App Ops 中文资源，分类/关联权限人工整理），并兼容系统里未收录的 op（如 MIUI 私有 `MIUIOP(10xxx)` 只展示已修改的）。

### 界面（仿 App Ops）

1. **应用视图（主页）**：搜索框 + 筛选 Chip（系统应用 / 仅已修改 / 仅已拒绝）+ 应用列表（图标、名称、包名、右侧"已修改 N"角标）；顶部 Shizuku 状态横幅（未运行/未授权/已就绪）。
2. **应用详情**：
   - 头部：图标、名称、版本、uid、包名
   - 「运行时权限」：危险权限清单 + 开关（`pm grant/revoke`）
   - 「应用操作（AppOps）」：按分类列出相关 op（应用请求的权限关联的 op + 已修改的 op），右侧彩色显示当前模式；点击弹单选对话框（默认 / 允许 / 仅在使用时允许 / 忽略 / 拒绝 / 每次询问）；「显示全部」可展开全部 101 项
   - 菜单：刷新、强行停止、应用信息、重置 AppOps 设置
3. **权限视图**：全部 op 列表（含"N 个应用已修改"），点进去看是哪些应用改过，点击应用可直接改模式，长按进应用详情。
4. **运行日志**：见下。

### 日志功能（按你的要求新增）

- 文件：`/sdcard/Android/data/com.vc68.permcenter/files/logs/permcenter.log`（>512KB 自动轮转为 `permcenter.prev.log`）
- 记录内容：
  - 启动设备信息（厂商/型号/Android 版本/SDK/增量版本）、Shizuku 状态（binder 是否存活、授权结果、serverUid 是 root 还是 shell）
  - **每一条** Shizuku 命令：完整命令、退出码、耗时 ms、stdout 摘要（超长截断并标注总长度）、stderr 摘要
  - `loadAll` 各阶段耗时与数量（dumpsys 行数、pkgOps/uidOps 数量、应用数、已修改应用数）
  - 每次 UI 操作：`applyOp pkg=… op=… 旧→新`、`togglePerm pkg=… perm=… grant=…`、强行停止、重置、失败原因
  - 未捕获异常完整堆栈（Crash）
- 查看方式：主页右上角菜单 → 「运行日志」→ 可 刷新 / 复制到剪贴板 / 分享（文件）/ 清空。
- 我读取日志的方式（二选一）：你把日志页「复制」的内容发给我，或点「分享」把 txt 发给我；也可以直接告诉我，我用 adb 读取上面那个文件路径。

### 测试步骤建议

1. 安装 `dist/权限中心-v1.0.0.apk`（adb 被 MIUI 拦了 `INSTALL_FAILED_USER_RESTRICTED`，请用文件管理器/MT 管理器点击安装；或开发者选项里打开"USB安装"后再 adb install）。
2. 确认 Shizuku 正在运行 → 打开权限中心 → 顶部横幅点「授权」→ 在 Shizuku 弹窗点「允许」→ 等待应用列表加载完成（应显示"显示 N / 244 个应用"）。
3. 依次测试：
   - 进入任意应用 → 改一个 AppOps 项（如 剪贴板 / 显示在其他应用上层 / 后台运行）→ 看是否提示成功、状态是否变化、重进是否保持；
   - 在应用详情里切一个「运行时权限」开关（如 相机/麦克风）；
   - 主页筛选「仅已修改」、搜索；
   - 右上角「权限视图」→ 点某个权限看应用列表；
   - 应用详情右上角「强行停止」「重置 AppOps 设置」；
   - 右上角「运行日志」→ 看内容 → 复制或分享给我。
4. 有任何失败/异常，直接告诉我现象，我读日志定位后改代码再发新 APK。

---

## 四、v1.0.1 修复记录（2026-12-29 15:10）

平板（192.168.2.107，Lenovo TB371FC，ZUI 15，Android 13，Magisk root，Shizuku 13.7.0-thedjchi root 运行）实测日志：
`exec <<< code=-2 dur=38ms cmd=[dumpsys appops] err=[命令执行超时]` —— 38ms 就"超时"，不是真的慢。

根因：`ShizukuRemoteProcess.exitValue()` 在进程未结束时抛的是包装过的 `RuntimeException(RemoteException)` 而不是 `IllegalThreadStateException`，
`Process.waitFor(timeout, TimeUnit)` 的默认实现只捕获后者，异常被 `runCatching` 吞掉后返回 false，于是被当成超时。

修复：
1. 改为独立线程阻塞调用 `Process.waitFor()` + `join(timeout)` 判断超时，不再用 `waitFor(timeout, TimeUnit)`。
2. 新增 **Root(su) 执行后端**：`RootUtil`（`su -c id` 探测 + `ProcessBuilder("su","-c",cmd)` 执行）。
   - 优先级：Shizuku 已授权 → Shizuku；否则 Root 可用 → Root；都没有 → 横幅显示「授权」+「用 Root 授权」两个按钮（点后者会触发 Magisk/KernelSU 授权弹窗）。
   - 状态栏显示当前执行方式：`Shizuku(root)` / `Root(su)`。
3. 版本号 1.0.1（versionCode 2），日志里 `exec[shizuku]` / `exec[root]` 标注后端。

修复后验证（平板 1.0.1 启动日志）：
`exec[shizuku] <<< code=0 dur=176ms`（dumpsys 354245 字符）→ `parsed dumpsys: lines=9430 pkgOps=231 uidOps=203` → `loadAll done in 3473ms apps=455 modifiedApps=281`。
界面正常显示：显示 172 / 455 个应用 · 已修改 281 个 · 执行方式: Shizuku(root)。

---

## 五、v1.0.2 更新（2026-12-29 15:20）

1. **主页直接搜权限**：主页搜索框现在同时搜「应用」和「权限项」（匹配中文名 / op 名 / 关联权限中文名，例如输入"音频焦点"会命中 `TAKE_AUDIO_FOCUS 音频焦点`）。匹配的权限显示在列表上方的「匹配的权限」区，点击进入该权限的统一管理页；超过 6 项时显示"查看全部 N 个匹配权限 →"跳到权限视图并带入关键字。
2. **权限统一管理页（OpAppsActivity 重做）**：
   - 列出**所有应用**（已修改的排前面，未修改显示"默认"），页内可搜索应用名/包名；
   - 点单个应用改模式；长按进应用详情；
   - 新增「批量设置」：选择模式（默认/允许/仅前台/忽略/拒绝）→ 选择范围（仅用户应用 N 个 / 全部应用 M 个）→ 一条 sh 脚本循环执行 `appops set`，完成后自动 `dumpsys appops` 同步并提示"成功 X 失败 Y"。
3. **应用详情页内权限搜索**：新增搜索框 `etOpFilter`，输入关键字（如 音频、相机、剪贴板）时在**全部**权限项中过滤该应用的匹配项，可直接点开改模式；清空恢复原视图（相关项 / 显示全部）。
4. **Root 授权主动申请**：首次启动自动在后台执行 `su -c id` 触发 Magisk/KernelSU 授权弹窗并 Toast 提示；右上角菜单新增「Root 授权」可随时手动重试；状态栏显示 `Shizuku(root) + Root(su)`。是否已申请过用 SharedPreferences(`root_probed`) 记录，避免每次启动都弹。
5. 权限中文名查询加了缓存，避免搜索时重复 IPC。

---

## 六、v1.0.3（2026-12-29 15:24）：修改立即落盘，无需后台常驻

- 本应用没有任何 Service / 守护进程 / 定时任务，所有修改都在点击瞬间通过 Shizuku/Root 执行 `appops set` / `pm grant|revoke`，改完直接关掉（甚至强行停止）应用，修改依然生效（实测 `am force-stop com.vc68.permcenter` 后 `appops get com.dragon.read TAKE_AUDIO_FOCUS` 仍为 ignore）。
- 发现并修复一个持久化隐患：AppOpsService 默认延迟约 30 分钟才把内存修改写入 `/data/system/appops.xml`，期间重启/断电可能丢失。现在每次 `appops set` / `pm grant|revoke` / `appops reset` / 批量设置成功后都会立刻执行 `appops write-settings` 强制落盘。
- 顺手加了"已是该模式，未修改"的 Toast 提示。
