# 权限中心（PermCenter）

一个开源、免费、无广告、无需会员的 Android 权限管理工具，界面与交互参考经典的 **App Ops（Rikka）**，通过 **Shizuku** 或 **Root（su）** 直接调用系统 `appops` / `pm` 命令，在 Android 13 及更新的系统上管理每个应用的 AppOps 权限与运行时权限。

> 起因：作者设备（Android 13）上 App Ops、权限狗等工具已停更失效，爱玩机工具箱要开会员且难用，于是拆包分析了它们的工作原理后自研了本应用。
> 拆包分析报告见 [`docs/analysis-report.md`](docs/analysis-report.md)。

---

## 下载

- **最新版本**：见 GitHub [Releases](https://github.com/vc68/permcenter/releases/latest)（推荐下载 `permcenter-v1.0.4.apk`）
- 历史版本也保存在仓库 [`dist/`](dist/) 目录

安装：把 APK 传到手机/平板点击安装（MIUI 需在开发者选项打开「USB 安装」，否则 `adb install` 会被拦截）。

首次使用：
1. 确保设备已运行 **Shizuku**（无线调试或 root 方式启动），或设备已有 **Root（Magisk / KernelSU）**。
2. 打开权限中心 → 点顶部横幅的「授权」（Shizuku 弹窗点允许）；首次启动会自动弹出 Root 授权申请（也可在右上角菜单「Root 授权」手动触发）。
3. 列表加载完成后即可管理权限。**本应用没有任何后台服务，改完直接关掉即可**，所有修改立即写入系统并落盘。

![主界面](docs/screenshots/main-tablet.png)

---

## 功能

- **应用视图（主页）**：应用列表（图标 / 名称 / 包名 / "已修改 N" 角标），搜索应用名或包名，筛选：系统应用 / 仅已修改 / 仅已拒绝
- **权限搜索 + 统一管理**：主页搜索框可直接搜权限（中文名 / op 名 / 关联权限中文名，如输入「音频焦点」）→ 点结果进入该权限的**统一管理页**
  - 列出所有应用（已修改的排前，未修改显示「默认」），页内可搜应用
  - 点单个应用改模式；长按进应用详情
  - **批量设置**：选模式 → 选范围（仅用户应用 / 全部应用含系统）→ 一次性批量 `appops set`
- **应用详情**：
  - 头部：图标、名称、版本、uid、包名
  - 「运行时权限」：危险权限清单 + 开关（`pm grant / pm revoke`）
  - 「应用操作（AppOps）」：按分类列出相关 op（应用请求的权限关联的 op + 已修改的 op），右侧彩色显示当前模式；点击弹单选：默认 / 允许 / 仅在使用时允许 / 忽略 / 拒绝 / 每次询问
  - 「显示全部」展开全部 101 个内置权限项；页内搜索框可搜索该应用的任意权限项
  - 菜单：刷新、强行停止、应用信息、重置 AppOps 设置
- **权限视图**：全部权限项列表（含"N 个应用已修改"），点进去即统一管理页
- **运行日志**：记录每条命令、耗时、返回码、stdout/stderr 摘要、UI 操作、崩溃堆栈；应用内可查看/复制/分享，方便排查问题
- **双执行后端**：Shizuku（优先）或 Root(su)，状态栏显示当前执行方式

---

## 工作原理

```
┌──────────────┐   Shizuku.newProcess / su -c   ┌─────────────────────────────┐
│  权限中心 App │ ─────────────────────────────▶ │  dumpsys appops  (读状态)    │
│  (Kotlin)    │                                │  appops set pkg OP MODE     │
│              │ ◀───────────────────────────── │  appops write-settings      │
└──────────────┘       解析 / 结果               │  pm grant / revoke          │
                                                │  am force-stop / appops reset│
                                                └─────────────────────────────┘
```

- **读**：一次 `dumpsys appops`（约 0.15s、350KB~1.4MB）解析出所有 UID 级 + 包级 op 模式（`AppOpsParser`）。
- **写**：`appops set <包名> <OP> <allow|foreground|ignore|deny|ask|default>`；运行时权限 `pm grant/revoke --user 0 <包名> <权限>`；每次写完立刻 `appops write-settings` 强制落盘（系统默认延迟约 30 分钟才写盘）。
- **不依赖隐藏 API**：不走 `IAppOpsService` 内部 binder（那正是 App Ops / 权限狗在 Android 13 上失效的原因），只使用版本间稳定的 shell 命令，因此兼容性好。

---

## 目录结构

```
.
├── app/                         Android 应用源码（Kotlin）
│   └── src/main/java/com/vc68/permcenter/
│       ├── ShizukuUtil.kt       Shizuku / Root 执行引擎、进程等待、日志
│       ├── RootUtil (同文件)     su -c 探测与执行
│       ├── AppOpsParser.kt      dumpsys appops 解析
│       ├── Repo.kt              数据仓库：加载应用列表/权限、setOp、运行时权限、落盘
│       ├── OpCatalog.kt         101 个 op 的中文目录（由 tools/gen_catalog.py 生成）
│       ├── Models.kt            OpState / AppEntry / RuntimePerm
│       ├── Ui.kt                模式文案、颜色、可选项
│       ├── Log.kt               运行日志（文件 + 崩溃捕获）
│       ├── MainActivity.kt      主页：应用列表 + 权限搜索 + 横幅 + Root 申请
│       ├── AppDetailActivity.kt 应用详情（运行时权限 + AppOps + 页内搜索）
│       ├── OpListActivity.kt    权限视图（全部 op）
│       ├── OpAppsActivity.kt    单个 op 的统一管理页（含批量设置）
│       └── LogActivity.kt       运行日志查看/复制/分享/清空
├── docs/
│   ├── analysis-report.md       四个竞品 APK 的拆包分析 + 本项目各版本记录
│   ├── ai-handover.md           ★ 给后续 AI / 维护者的交接文档（先读这个）
│   ├── pitfalls.md              踩坑记录与根因分析
│   ├── log-format.md            运行日志格式与排查方法
│   └── devices.md               已验证设备与环境
├── tools/
│   ├── gen_catalog.py           重新生成 OpCatalog.kt
│   └── op_catalog_raw.json      op 名称→中文标签 原始数据
├── dist/                        各版本 APK
├── CHANGELOG.md
└── README.md
```

---

## 构建

环境：JDK 17、Android SDK（platform `android-35`，build-tools 34/35）、Gradle 8.9（仓库自带 wrapper）、AGP 8.7.3、Kotlin 2.0.21。

```bash
# Linux / macOS
./gradlew assembleDebug

# Windows
gradlew.bat assembleDebug
```

产物：`app/build/outputs/apk/debug/app-debug.apk`（`./gradlew assembleRelease` 则输出 `app/build/outputs/apk/release/app-release.apk`）。
（首次构建需要联网下载依赖；用 Android Studio 直接打开仓库根目录也可以。）

### 签名与包名（重要，别改）

- **包名（applicationId）**：`com.vc68.permcenter`（`app/build.gradle.kts` 的 `applicationId` 与 `namespace`，改动会导致覆盖安装失败）；
- **签名密钥**：`keystore/debug.keystore`（仓库自带，alias `androiddebugkey`，store/key 密码均为 `android`），`app/build.gradle.kts` 的 `signingConfigs.debug` 已指向它，release 也复用它；证书 SHA-256 = `43805eab87e002fd16baa70eb1389459e80ed04fd40e29d8934e886faa4090b4`（与已发布的 `dist/permcenter-v1.0.x.apk` 一致）；
- 用其他密钥 / 改包名重新打包，已安装用户无法覆盖安装（`INSTALL_FAILED_UPDATE_INCOMPATIBLE`），只能卸载重装。任何 AI / 开发者接手时：**不要重新生成 keystore、不要改包名**，直接 `./gradlew assembleDebug` 或 `assembleRelease` 即可。

依赖：`androidx.core:core-ktx:1.15.0`、`androidx.appcompat:appcompat:1.7.0`、`com.google.android.material:material:1.12.0`、`androidx.recyclerview:recyclerview:1.3.2`、`androidx.constraintlayout:constraintlayout:2.0.1`、`dev.rikka.shizuku:api:13.1.5`、`dev.rikka.shizuku:provider:13.1.5`。

修改权限目录：编辑 `tools/gen_catalog.py` 里的 `E` 列表后运行 `python tools/gen_catalog.py`。

---

## 运行日志与排查

- 文件：`/sdcard/Android/data/com.vc68.permcenter/files/logs/permcenter.log`（>512KB 自动轮转为 `permcenter.prev.log`）
- 应用内：主页右上角菜单 →「运行日志」→ 刷新 / 复制 / 分享 / 清空
- adb 读取：`adb shell cat /sdcard/Android/data/com.vc68.permcenter/files/logs/permcenter.log`

日志格式、tag 含义、常见失败对照表见 [`docs/log-format.md`](docs/log-format.md)。

---

## 已验证环境

| 设备 | 系统 | Root / Shizuku | 状态 |
|---|---|---|---|
| Lenovo TB371FC（平板） | ZUI 15 / Android 13 (SDK 33) | Magisk root；Shizuku 13.7.0-thedjchi（root） | v1.0.3 主测试机，单点修改 / 运行时权限 / 音频焦点统一管理 / Root 授权均已实测通过 |
| Xiaomi 13 (2211133C) | MIUI 14 (V140) / Android 13 (SDK 33) | Shizuku 13.6.0（root） | 仅早期通过 adb 验证了 `appops` 命令可用性，新版本未实测 |

详见 [`docs/devices.md`](docs/devices.md)。

---

## 版本历史

见 [`CHANGELOG.md`](CHANGELOG.md)：
- v1.0.0 首个可用版本（应用列表 / 详情 / 权限视图 / 运行日志）
- v1.0.1 修复 Shizuku 远程进程"38ms 假超时"；新增 Root(su) 后端
- v1.0.2 主页权限搜索 + 权限统一管理页（批量设置）+ 详情页权限搜索 + 首次启动申请 Root
- v1.0.3 每次修改后 `appops write-settings` 立即落盘；同模式选择提示

---

## 给后续维护者 / 其他 AI

请先阅读 [`docs/ai-handover.md`](docs/ai-handover.md)：里面写了当前代码地图、数据流、已验证/未验证功能清单、读日志命令、发版流程和待办事项；
踩过的坑在 [`docs/pitfalls.md`](docs/pitfalls.md)。按这两份文档即可接手开发、构建、安装、读日志与发布新版本。
