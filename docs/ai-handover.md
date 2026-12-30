# AI / 维护者交接文档

> 目标：任何人（或 AI）只看本仓库就能接手维护、构建、测试、读日志、发布新版本。
> 先读：本文件 → [`pitfalls.md`](pitfalls.md) → [`analysis-report.md`](analysis-report.md)。

## 1. 项目现状（截至 v1.0.3，2026-12-29）

- 应用名：**权限中心**，包名 `com.vc68.permcenter`，`versionCode=4 / versionName=1.0.3`，minSdk 26，targetSdk 33，compileSdk 35。
- 纯 Kotlin + 原生 View（AppCompat + Material3 + RecyclerView），无协程、无 ViewModel、无第三方网络库。
- 执行后端：`ShizukuUtil.exec(cmd)` —— Shizuku 已授权则用 `Shizuku.newProcess`（反射私有静态方法）起 `sh -c`；否则若 `RootUtil.available` 则 `ProcessBuilder("su","-c",cmd)`；都没有则报错。
- 权限读写全部通过 shell 命令：`dumpsys appops`（读）、`appops set` / `appops write-settings` / `appops reset`（写）、`pm grant|revoke`（运行时权限）、`am force-stop`。
- 运行日志：`Log.kt` 写 `/sdcard/Android/data/com.vc68.permcenter/files/logs/permcenter.log`，应用内 `LogActivity` 可查看/复制/分享/清空。

### 已实测通过（平板 Lenovo TB371FC，Android 13，Magisk root + Shizuku root）

| 功能 | 证据（日志） |
|---|---|
| Shizuku 读取 `dumpsys appops` | `exec[shizuku] <<< code=0 dur=160~190ms ... [共354xxx字符]`，`parsed dumpsys: lines=9430 pkgOps=231 uidOps=203`，`loadAll done in ~3.5s apps=455 modifiedApps=281` |
| 单点修改 AppOps（应用详情 / 权限统一管理页） | 5 个应用的 `TAKE_AUDIO_FOCUS` 改为 `ignore`：`appops set ... ignore` code=0，设备 `appops get` 复核为 ignore |
| 运行时权限开关 | `pm grant/revoke --user 0 com.bilibili.app.in android.permission.READ_*` 全部 code=0，`dumpsys package` 复核 granted 状态正确 |
| Root 授权 | 首次启动自动 `su -c id` 弹出 Magisk 授权，日志 `probe result finished=true out=uid=0(root) ... context=u:r:magisk:s0`，`available=true` |
| 关闭应用后修改仍生效 | `am force-stop com.vc68.permcenter` 后 `appops get com.dragon.read TAKE_AUDIO_FOCUS` 仍为 ignore |
| 主页权限搜索 / 统一管理页 / 详情页 | 用户实际操作并截图确认（搜索"音频焦点"→ 点番茄小说等逐个改 ignore） |

### 尚未实测（代码已写完、编译通过，但用户还没点过，接手后优先验证）

1. **批量设置**（OpAppsActivity.runBatch）：`for p in ...; do appops set "$p" OP mode; done; appops write-settings; echo BATCH_DONE ok=.. fail=..`。注意逐个 `appops` 进程较慢（455 个应用约 20~30 秒），超时设了 300s，结果看日志 `I/Batch:` 行。
2. **应用详情页内搜索**（`etOpFilter`）：输入关键字从全部 op 中过滤该应用匹配项。
3. **权限视图带关键字跳转**（`OpListActivity` 的 `query` extra）与权限视图本身。
4. **强行停止 / 重置 AppOps / 应用信息** 菜单。
5. **Root 执行路径**：`RootUtil.available=true` 后，因 Shizuku 也授权着，实际 exec 仍走 Shizuku；纯 Root（Shizuku 未授权/未运行）分支未实测。验证方法：撤销 Shizuku 对权限中心的授权（或停掉 Shizuku），再改一个权限，日志应为 `exec[root]`。
6. **小米 13（MIUI 14，192.168.2.104）** 上的新版本未实测（该机 Shizuku 13.6.0 root 在跑，但 MIUI 的 shell 限制多，见 pitfalls）。

## 2. 代码地图

| 文件 | 职责 | 关键点 |
|---|---|---|
| `ShizukuUtil.kt` | `ShizukuUtil` 执行引擎 + `RootUtil` | `exec(cmd, timeoutSec)` 统一入口；`runProcess()` 用**独立线程 `p.waitFor()` + join 超时**（不要改回 `waitFor(timeout, TimeUnit)`，见 pitfalls #1）；`newProcessMethod` 反射 `Shizuku.newProcess(String[],String[],String)`；`backendLabel()` 显示执行方式；`RootUtil.probe(ctx)` 会弹 root 授权并写 SharedPreferences `root_probed` |
| `AppOpsParser.kt` | 解析 `dumpsys appops` 文本 | 状态机：`Uid xxx:` → `    Package pkg:` → 6 空格 `OP (mode / switch OP2=mode2):`；uid 级模式是 `      OP: mode=xxx`；跳过 8 空格详情行、多用户/隔离进程、`MIUIOP(n)` 行 |
| `Repo.kt` | 单例数据仓库 | `loadAll()`：`dumpsys appops` + `PackageManager.getInstalledPackages(GET_PERMISSIONS)`；`mergeOps(pkg, uid)` 合并 uid 级与包级（包级非 default 优先）；`setOp()`/`setRuntimePerm()`/`resetAppOps()` 成功后调用 `flushAppOps()`（`appops write-settings`）；`refreshOps()` 重新 dumpsys 并 `apps = apps.map { it.copy(ops=...) }`；`icon()` LruCache；`permissionLabel()` 带缓存 |
| `Models.kt` | `OpState(mode, switchOp, switchMode)`、`RuntimePerm`、`AppEntry`、`ModeOption` | `AppEntry.modifiedCount / deniedCount / requests(meta)` |
| `OpCatalog.kt` | 101 个 op 的中文目录 | `OpMeta(name, label, category, perm, since)`；`available(sdk)` 按 `since` 过滤；**由 `tools/gen_catalog.py` 生成**，改目录请改脚本的 `E` 列表后重跑 |
| `Ui.kt` | `modeLabel()` / `modeColor()` / `isRuntimeOp()` / `optionsFor()` | 运行时权限关联的 op 只给 默认/允许/仅前台/忽略；其余给 默认/允许/仅前台/忽略/拒绝；当前为 ask 时追加"每次都询问" |
| `Log.kt` | 日志单例 | `init(ctx)` 在 `Repo.init` 里调用；`i/w/e(tag,msg)`；崩溃堆栈；`readAll()/clear()/exportCopy()` |
| `MainActivity.kt` | 主页 | 状态：`showSystem/onlyModified/onlyDenied/query`；`applyFilter()` 同时做应用过滤 + `searchOps(q)` 权限搜索 + `renderOpResults()`；`autoRequestRoot()` 首次启动探测 root；`manualRootAuth()` 菜单项；Shizuku 三个监听器 |
| `AppDetailActivity.kt` | 应用详情 | `rebuild()` 构建 `DetailAdapter.Item` 列表（Header/Section/OpRow/PermRow/Note）；`opQuery` 非空时在全部 op 中搜索并隐藏运行时权限段；`applyOp()`、`togglePerm()`、`refreshAll()`、菜单动作 |
| `OpListActivity.kt` | 权限视图 | `Row(name,label,count,permLabel)`；`buildRows()` 统计每个 op 已修改应用数 + 未收录 op；支持 `intent query` 预填搜索 |
| `OpAppsActivity.kt` | 单个 op 的统一管理页 | 列全部应用（已修改在前）；`showModeDialog`/`applyOp`；`showBatchDialog` → `confirmBatch` → `runBatch`（脚本批量 `appops set` + `write-settings` + `BATCH_DONE ok=.. fail=..`） |
| `LogActivity.kt` | 日志查看 | 刷新/复制/分享(FileProvider `$packageName.files`, `xml/file_paths.xml`)/清空 |

数据流：
```
MainActivity.onCreate → Repo.init (Log.init) → Shizuku listeners → maybeLoad()
  → Thread { Repo.loadAll() } → runOnUiThread { applyFilter() }
  → 点击应用 → AppDetailActivity(pkg) → Repo.find(pkg)
  → 点击 op → Dialog → Repo.setOp → 成功则 Repo.refreshOps() → rebuild()
  → 搜索框输入 → searchOps(q) → 点结果 → OpAppsActivity(op) → 逐个/批量修改
```

## 3. 设备、安装、读日志

- 测试机（adb）：平板 `192.168.2.107:5555`（Lenovo TB371FC，ZUI 15 / Android 13，Magisk root，Shizuku 13.7.0-thedjchi root）；小米 13 `192.168.2.104:5555`（MIUI 14，Shizuku 13.6.0 root）。
- 安装：`adb -s 192.168.2.107:5555 install -r dist/permcenter-v1.0.3.apk`（平板可直接装；小米 13 会被 MIUI 拦 `INSTALL_FAILED_USER_RESTRICTED`，需在手机开发者选项开「USB 安装」或手动点安装）。
- 读日志（推荐）：
  ```bash
  adb -s 192.168.2.107:5555 shell cat /sdcard/Android/data/com.vc68.permcenter/files/logs/permcenter.log
  ```
  或让用户在应用内「运行日志」页复制/分享。
- 核实设备真实状态（绕开应用直接看系统）：
  ```bash
  adb shell appops get <pkg> <OP>
  adb shell dumpsys appops | grep -A20 "Package <pkg>:"
  adb shell dumpsys package <pkg> | grep "<permission>: granted"
  adb shell su -c "grep -a ..."   # 平板有 su；注意 appops.xml 是二进制 ABX，别直接 grep 文本
  ```
- 注意：Git Bash 下 adb push/pull 的 `/data/...` 路径会被 MSYS 转换，需加 `MSYS_NO_PATHCONV=1`。

## 4. 构建与发版流程

```bash
# 1. 改代码 / 改版本号（app/build.gradle.kts: versionCode+1, versionName）
# 2. 构建（本机离线缓存可用；否则去掉 --offline）
export JAVA_HOME=/d/AndroidDev/jdk GRADLE_USER_HOME=/d/AndroidDev/gradle-home ANDROID_HOME='D:\AndroidDev\sdk'
GRADLE=/d/AndroidDev/gradle-home/wrapper/dists/gradle-8.9-bin/90cnw93cvbtalezasaz0blq0a/gradle-8.9/bin/gradle
$GRADLE assembleDebug --offline --console=plain
# 3. 产物复制为 dist/permcenter-vX.Y.Z.apk 并安装到测试机
# 4. 更新 CHANGELOG.md、docs/analysis-report.md 版本记录、README 版本历史
# 5. git add/commit/tag vX.Y.Z/push；gh release create vX.Y.Z dist/permcenter-vX.Y.Z.apk --title ... --notes ...
```
（若 `./gradlew` 可用也可直接 `./gradlew assembleDebug`；首次会下载 Gradle 8.9 与依赖。）
APK 统一使用仓库自带 **`keystore/debug.keystore`** 签名（alias `androiddebugkey`，密码 `android`；`app/build.gradle.kts` 的 `signingConfigs.debug` 指向它，release 也复用它；证书 SHA-256 `43805eab87e002fd16baa70eb1389459e80ed04fd40e29d8934e886faa4090b4`，与 `dist/permcenter-v1.0.x.apk` 一致）。**不要重新生成 keystore、不要改包名 `com.vc68.permcenter`**，否则已安装用户无法覆盖安装（`INSTALL_FAILED_UPDATE_INCOMPATIBLE`），只能卸载重装。

## 5. 已知问题 / 待办（按优先级）

1. 验证上面「尚未实测」6 项，尤其是**批量设置**（日志关键字 `I/Batch:`，关注 `BATCH_DONE ok=.. fail=..` 与耗时；若超时把 `ShizukuUtil.exec(script, 300)` 调大，或改为分块执行）。
2. 批量设置目前逐个 `appops set` 起进程，455 个应用约 20~30s；优化方向：分批（每次 50 个）并在 UI 显示进度；或改用 `ShizukuBinderWrapper` 直接调 `IAppOpsService`（需自行处理 Android 13 的 AIDL，风险高，不推荐轻易改）。
3. 统一管理页"已修改排前"导致每改一个就跳到顶部，用户提过体验问题，尚未改（可保持顺序或只排一次）。
4. 未支持：多用户/工作资料（解析时只处理 user 0）、MIUI 私有 `MIUIOP(10xxx)` op 的中文名、模板/备份恢复、新应用自动套用模板、剪贴板监视器等 App Ops 高级功能。
5. `OpCatalog` 里少数 op 的 `since`/关联权限是人工整理的，可能有小偏差；发现"设置失败/Unknown operation"时核对 `appops set` 报错并修 `tools/gen_catalog.py`。
6. 小米 13（MIUI 14）上未回归；MIUI 可能对 `pm grant/revoke`（shell 身份）有限制，但我们走 Shizuku root 身份，预计正常，需实测。
7. 应用详情「运行时权限」的 granted 状态用 `PackageManager.checkPermission` 查询；极少数 MIUI 特例可能不同步，以系统设置为准。

## 6. 改代码时的注意事项

- **不要**把 `runProcess()` 改回 `Process.waitFor(timeout, TimeUnit)`（pitfalls #1）。
- 任何新增的修改类命令成功后都要 `Repo.flushAppOps()`（或脚本里加 `appops write-settings`），保证断电不丢。
- 日志格式保持 `时间 级别/Tag: 内容`（单行，`\n` 转义为 ` \n `），方便后续 AI 用 grep 分析；新增关键操作请加 `Log.i("Tag", ...)`。
- 修改 op 目录只能改 `tools/gen_catalog.py` 再运行生成，别手改 `OpCatalog.kt`。
- 权限/包名拼进 shell 命令前来自系统数据（包名、op 名、固定 mode），无用户自由输入拼接；如果以后加入自定义输入务必做白名单校验。
- 保持"无后台服务"：不要添加 Service/前台通知/定时任务，用户明确要求改完即可关闭应用。
