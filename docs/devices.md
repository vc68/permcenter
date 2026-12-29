# 已验证设备与环境

## 测试设备

| 项 | 平板（主测试机） | 小米 13 |
|---|---|---|
| 型号 | Lenovo TB371FC | Xiaomi 13 (2211133C) |
| 系统 | ZUI 15.0.664（`TB371FC_CN_OPEN_USER_Q00028.1_T_ZUI_15.0.664_ST_240414`） | MIUI 14（`V140`，`TKQ1.220905.001`） |
| Android | 13（SDK 33） | 13（SDK 33） |
| adb 地址 | `192.168.2.107:5555` | `192.168.2.104:5555` |
| Root | Magisk（`/product/bin/su`，`su -c id` → `uid=0 context=u:r:magisk:s0`） | 无可用 `su`（adb shell 找不到），但 Shizuku 服务端以 root 运行 |
| Shizuku | 13.7.0-thedjchi（`shizuku_server` uid 0） | 13.6.0.r1086（`shizuku_server` uid 0） |
| 应用数量 | 455 个已安装包（约 240 个第三方） | 243 个第三方包 + 系统应用 |
| `dumpsys appops` | 约 354KB / 9430 行 / 0.13~0.19s | 约 1.45MB / 39700 行 / 0.15s |
| 测试情况 | v1.0.0~v1.0.3 全部实测 | 仅 adb 验证 `appops` 命令可用、`pm grant` 被 shell 拒绝；新版本未实测 |

## 设备上已安装的相关软件（用于对比分析）

- `moe.shizuku.privileged.api` Shizuku 13.6.0 / 13.7.0-thedjchi
- `io.github.muntashirakon.AppManager` 4.1.1（推荐给用户的现成替代品，开源免费，支持 Shizuku）
- `com.mirfatif.permissionmanagerx` v1.30-foss（Permission Manager X）
- `com.byyoung.setting` 爱玩机工具箱 S-22.1.1.1
- 小米 13 上另有 KernelSU 管理器、LSPosed 等（未使用）

## 设备侧限制备忘

- **小米 13（MIUI 14）**
  - `adb shell pm grant/revoke` → `SecurityException`（shell 无 `GRANT_RUNTIME_PERMISSIONS`）
  - `adb shell input keyevent/tap` → `SecurityException`（shell 无 `INJECT_EVENTS`）
  - `sendevent /dev/input/eventX` → `Permission denied`（SELinux）
  - `adb install` → `INSTALL_FAILED_USER_RESTRICTED`（需开发者选项开「USB 安装」）
  - 屏幕处于 AOD 时无法用 adb 唤醒/交互
- **平板（ZUI 15）**
  - `adb install -r` 可直接安装
  - `su -c ...` 在 adb shell 下可用（Magisk）
  - `/data/system/appops.xml` 为二进制 ABX 格式，`grep` 文本匹配不到属正常；看 mtime 判断落盘
  - `appops write-settings` 作为 shell 身份可执行，返回 `Current settings written.`

## 开发机环境（原维护者）

- Windows 10，Git Bash；JDK 17（`D:\AndroidDev\jdk`）、Android SDK（`D:\AndroidDev\sdk`，platform android-35，build-tools 34.0.0/35.0.0）、Gradle 8.9（`D:\AndroidDev\gradle-home` 缓存，AGP 8.7.3、Kotlin 2.0.21、Shizuku 13.1.5 均已缓存）。
- 构建命令见 `docs/ai-handover.md` §4；仓库自带 Gradle Wrapper，普通环境直接 `./gradlew assembleDebug` 即可（首次联网拉依赖）。
