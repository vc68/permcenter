# 更新日志

## v1.0.4（2027-01-02）
- 修复「默认（跟随系统）」实际仍会拦截权限的问题：Android 13 的 `appops set <pkg> <op> default` 会把 `MODE_DEFAULT(3)` 作为显式覆盖写入（`appops.xml` 里 `m="3"`），对默认模式不是 default 的 op（如 `TAKE_AUDIO_FOCUS` 默认 allow）`noteOp` 判定 `3 != MODE_ALLOWED` 会直接拒绝；现改为写入该 op 真正的默认模式（`OpCatalog` 新增 `defaultMode`），单点与批量设置均已修正
- 启动时自动修复旧版本遗留的 “显式 default” 覆盖（改回该 op 真正的默认模式并落盘）
- 与系统默认模式相同的模式不再算作「已修改」（`dumpsys appops` 无法区分显式 allow 与默认 allow，之前会把带访问记录的默认 op 误报为已修改/允许）
- 应用详情页默认列表补充展示「系统里有记录但无关联运行时权限」的 op（如音频焦点、保持唤醒），选「默认」后不再从详情页消失

## v1.0.3（2026-12-29）
- 每次 `appops set` / `pm grant|revoke` / `appops reset` / 批量设置成功后立即执行 `appops write-settings` 强制落盘（系统默认延迟约 30 分钟写盘，避免重启/断电丢修改）
- 选到与当前相同的模式时给出 Toast 提示「已是该模式，未修改」
- 确认无后台服务：改完直接关掉应用，修改依然生效（`am force-stop` 后复核通过）

## v1.0.2（2026-12-29）
- 主页搜索框支持直接搜索权限项（中文名 / op 名 / 关联权限中文名，如「音频焦点」），结果显示在列表上方，点击进入该权限的统一管理页；超过 6 项可跳转权限视图并带入关键字
- 权限统一管理页重做（OpAppsActivity）：列出所有应用（已修改的排前、未修改显示「默认」），页内可搜索应用，支持单个修改与**批量设置**（选模式 → 仅用户应用 / 全部应用 → 一条 sh 脚本批量 `appops set` 并同步）
- 应用详情页新增权限搜索框（`etOpFilter`），可在该应用的全部权限项中搜索并直接修改
- 首次启动自动申请 Root 授权（`su -c id` 触发 Magisk/KernelSU 弹窗，SharedPreferences 记录避免重复打扰）；右上角菜单新增「Root 授权」手动触发
- 状态栏显示执行方式：`Shizuku(root)` / `Root(su)` / `Shizuku(root) + Root(su)`
- 权限中文名查询增加缓存

## v1.0.1（2026-12-29）
- 修复 Shizuku 远程进程「命令执行超时」假超时（`Process.waitFor(timeout, TimeUnit)` 对 `ShizukuRemoteProcess` 立即返回 false → 改用等待线程 `p.waitFor()` + `join(timeout)`）
- 新增 Root(su) 执行后端（`RootUtil`：`su -c id` 探测、`ProcessBuilder("su","-c",cmd)` 执行）；Shizuku 未授权时可点横幅「用 Root 授权」
- 日志中标注执行后端 `exec[shizuku]` / `exec[root]`

## v1.0.0（2026-12-29）
- 首个可用版本：应用视图（搜索/筛选/已修改角标）、应用详情（运行时权限开关 + AppOps 分组 + 模式对话框 + 显示全部）、权限视图、强行停止 / 应用信息 / 重置 AppOps
- 通过 Shizuku 执行 `dumpsys appops` 解析与 `appops set` / `pm grant|revoke` 写入
- 内置 101 个 op 中文目录（取自 App Ops 中文资源 + 人工整理分类/关联权限）
- 运行日志（文件 + 应用内查看/复制/分享/清空 + 崩溃堆栈捕获）
