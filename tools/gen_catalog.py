# -*- coding: utf-8 -*-
"""Generate app/src/main/java/com/vc68/permcenter/OpCatalog.kt.

- 输入: tools/op_catalog_raw.json  (从 App Ops 9.0.7 中文资源提取的 op 名称 -> 中文标签，97 项)
- 下方 E 列表为人工整理的 (op, 分类, 关联权限, 最低 API, 标签覆盖)，新增/修正权限项改这里后重新运行:
      python tools/gen_catalog.py
"""
import json, os

base = os.path.dirname(os.path.abspath(__file__))
raw = json.load(open(os.path.join(base, 'op_catalog_raw.json'), encoding='utf-8'))
labels = {o['op']: o['label'] for o in raw}

# (op, category, permission, since, label_override)
E = [
 ("COARSE_LOCATION","LOCATION","ACCESS_COARSE_LOCATION",23,None),
 ("FINE_LOCATION","LOCATION","ACCESS_FINE_LOCATION",23,None),
 ("GPS","LOCATION",None,23,None),
 ("WIFI_SCAN","LOCATION","ACCESS_FINE_LOCATION",23,None),
 ("NEIGHBORING_CELLS","LOCATION","ACCESS_FINE_LOCATION",23,None),
 ("MONITOR_LOCATION","LOCATION",None,23,None),
 ("MONITOR_HIGH_POWER_LOCATION","LOCATION",None,23,None),
 ("MOCK_LOCATION","LOCATION",None,23,None),
 ("CAMERA","CAMERA","CAMERA",23,None),
 ("RECORD_AUDIO","MICROPHONE","RECORD_AUDIO",23,None),
 ("MUTE_MICROPHONE","MICROPHONE",None,23,None),
 ("READ_CONTACTS","CONTACTS","READ_CONTACTS",23,None),
 ("WRITE_CONTACTS","CONTACTS","WRITE_CONTACTS",23,None),
 ("GET_ACCOUNTS","CONTACTS","GET_ACCOUNTS",23,None),
 ("READ_CALENDAR","CALENDAR","READ_CALENDAR",23,None),
 ("WRITE_CALENDAR","CALENDAR","WRITE_CALENDAR",23,None),
 ("READ_CALL_LOG","PHONE","READ_CALL_LOG",23,None),
 ("WRITE_CALL_LOG","PHONE","WRITE_CALL_LOG",23,None),
 ("CALL_PHONE","PHONE","CALL_PHONE",23,None),
 ("READ_PHONE_STATE","PHONE","READ_PHONE_STATE",23,None),
 ("READ_PHONE_NUMBERS","PHONE","READ_PHONE_NUMBERS",26,None),
 ("ADD_VOICEMAIL","PHONE","ADD_VOICEMAIL",23,None),
 ("USE_SIP","PHONE","USE_SIP",23,None),
 ("PROCESS_OUTGOING_CALLS","PHONE","PROCESS_OUTGOING_CALLS",23,None),
 ("ANSWER_PHONE_CALLS","PHONE","ANSWER_PHONE_CALLS",26,None),
 ("ACCEPT_HANDOVER","PHONE","ACCEPT_HANDOVER",28,None),
 ("MANAGE_ONGOING_CALLS","PHONE","MANAGE_ONGOING_CALLS",31,"管理进行中的通话"),
 ("READ_SMS","SMS","READ_SMS",23,None),
 ("RECEIVE_SMS","SMS","RECEIVE_SMS",23,None),
 ("RECEIVE_EMERGECY_SMS","SMS",None,23,None),
 ("RECEIVE_MMS","SMS","RECEIVE_MMS",23,None),
 ("RECEIVE_WAP_PUSH","SMS","RECEIVE_WAP_PUSH",23,None),
 ("SEND_SMS","SMS","SEND_SMS",23,None),
 ("WRITE_SMS","SMS",None,23,None),
 ("READ_ICC_SMS","SMS",None,23,None),
 ("WRITE_ICC_SMS","SMS",None,23,None),
 ("READ_CELL_BROADCASTS","SMS",None,23,None),
 ("SMS_FINANCIAL_TRANSACTIONS","SMS","SMS_FINANCIAL_TRANSACTIONS",29,None),
 ("READ_EXTERNAL_STORAGE","STORAGE","READ_EXTERNAL_STORAGE",23,None),
 ("WRITE_EXTERNAL_STORAGE","STORAGE","WRITE_EXTERNAL_STORAGE",23,None),
 ("READ_MEDIA_IMAGES","STORAGE","READ_MEDIA_IMAGES",33,None),
 ("READ_MEDIA_VIDEO","STORAGE","READ_MEDIA_VIDEO",33,None),
 ("READ_MEDIA_AUDIO","STORAGE","READ_MEDIA_AUDIO",33,None),
 ("WRITE_MEDIA_IMAGES","STORAGE",None,30,None),
 ("WRITE_MEDIA_VIDEO","STORAGE",None,30,None),
 ("WRITE_MEDIA_AUDIO","STORAGE",None,30,None),
 ("ACCESS_MEDIA_LOCATION","STORAGE","ACCESS_MEDIA_LOCATION",29,None),
 ("MANAGE_EXTERNAL_STORAGE","STORAGE","MANAGE_EXTERNAL_STORAGE",30,None),
 ("USE_FINGERPRINT","SENSORS","USE_FINGERPRINT",23,None),
 ("BODY_SENSORS","SENSORS","BODY_SENSORS",23,None),
 ("USE_BIOMETRIC","SENSORS","USE_BIOMETRIC",28,None),
 ("ACTIVITY_RECOGNITION","SENSORS","ACTIVITY_RECOGNITION",29,None),
 ("READ_CLIPBOARD","CLIPBOARD",None,23,None),
 ("WRITE_CLIPBOARD","CLIPBOARD",None,23,None),
 ("READ_DEVICE_IDENTIFIERS","DEVICE",None,29,None),
 ("BLUETOOTH_SCAN","DEVICE","BLUETOOTH_SCAN",31,None),
 ("BLUETOOTH_CONNECT","DEVICE","BLUETOOTH_CONNECT",31,"连接蓝牙设备"),
 ("BLUETOOTH_ADVERTISE","DEVICE","BLUETOOTH_ADVERTISE",31,"广播蓝牙设备"),
 ("NEARBY_WIFI_DEVICES","DEVICE","NEARBY_WIFI_DEVICES",33,"附近的 WLAN 设备"),
 ("UWB_RANGING","DEVICE","UWB_RANGING",31,"UWB 测距"),
 ("SYSTEM_ALERT_WINDOW","APPS","SYSTEM_ALERT_WINDOW",23,None),
 ("WRITE_SETTINGS","APPS","WRITE_SETTINGS",23,None),
 ("REQUEST_INSTALL_PACKAGES","APPS","REQUEST_INSTALL_PACKAGES",26,None),
 ("REQUEST_DELETE_PACKAGES","APPS","REQUEST_DELETE_PACKAGES",26,None),
 ("GET_USAGE_STATS","APPS","PACKAGE_USAGE_STATS",23,None),
 ("PICTURE_IN_PICTURE","APPS","PICTURE_IN_PICTURE",26,None),
 ("QUERY_ALL_PACKAGES","APPS","QUERY_ALL_PACKAGES",29,None),
 ("BIND_ACCESSIBILITY_SERVICE","APPS","BIND_ACCESSIBILITY_SERVICE",23,None),
 ("ACCESS_ACCESSIBILITY","APPS",None,29,"使用无障碍功能"),
 ("ACTIVATE_VPN","APPS",None,23,None),
 ("ACTIVATE_PLATFORM_VPN","APPS",None,30,"激活系统 VPN"),
 ("MANAGE_IPSEC_TUNNELS","APPS","MANAGE_IPSEC_TUNNELS",28,None),
 ("INTERACT_ACROSS_PROFILES","APPS","INTERACT_ACROSS_PROFILES",30,"跨配置文件交互"),
 ("ACCESS_NOTIFICATIONS","APPS",None,23,None),
 ("SCHEDULE_EXACT_ALARM","APPS","SCHEDULE_EXACT_ALARM",31,"设置精确闹钟"),
 ("USE_FULL_SCREEN_INTENT","APPS","USE_FULL_SCREEN_INTENT",29,"使用全屏通知"),
 ("ACCESS_NOTIFICATION_POLICY","APPS","ACCESS_NOTIFICATION_POLICY",23,"访问勿扰模式设置"),
 ("POST_NOTIFICATION","OTHER","POST_NOTIFICATIONS",33,None),
 ("RUN_IN_BACKGROUND","BACKGROUND",None,23,None),
 ("RUN_ANY_IN_BACKGROUND","BACKGROUND",None,23,"任意后台运行"),
 ("START_FOREGROUND","BACKGROUND",None,28,None),
 ("WAKE_LOCK","BACKGROUND",None,23,None),
 ("TURN_ON_SCREEN","BACKGROUND",None,23,None),
 ("AUDIO_MASTER_VOLUME","AUDIO",None,23,None),
 ("AUDIO_VOICE_VOLUME","AUDIO",None,23,None),
 ("AUDIO_RING_VOLUME","AUDIO",None,23,None),
 ("AUDIO_MEDIA_VOLUME","AUDIO",None,23,None),
 ("AUDIO_ALARM_VOLUME","AUDIO",None,23,None),
 ("AUDIO_NOTIFICATION_VOLUME","AUDIO",None,23,None),
 ("AUDIO_BLUETOOTH_VOLUME","AUDIO",None,23,None),
 ("AUDIO_ACCESSIBILITY_VOLUME","AUDIO",None,23,None),
 ("PLAY_AUDIO","AUDIO",None,23,None),
 ("TAKE_AUDIO_FOCUS","AUDIO",None,23,None),
 ("TAKE_MEDIA_BUTTONS","AUDIO",None,23,None),
 ("VIBRATE","OTHER","VIBRATE",23,None),
 ("TOAST_WINDOW","OTHER",None,23,None),
 ("PROJECT_MEDIA","OTHER",None,23,None),
 ("WRITE_WALLPAPER","OTHER",None,23,None),
 ("ASSIST_STRUCTURE","OTHER",None,23,None),
 ("ASSIST_SCREENSHOT","OTHER",None,23,None),
 ("MANAGE_MEDIA","OTHER","MANAGE_MEDIA",31,"管理媒体"),
]

# 各 op 的系统默认模式（AOSP 13 AppOpsManager.sOpDefaultMode；未列出的均为 allow）。
# 用于「默认（跟随系统）」：Android 13 的 `appops set pkg op default` 会把 MODE_DEFAULT(3)
# 写成显式覆盖，对默认模式不是 default 的 op 会被 noteOp 当成非 ALLOWED 而拒绝，
# 所以必须改成该 op 真正的默认模式，才能等价于系统默认。
DEFAULT_MODES = {
    "WRITE_SMS": "ignore",
    "PROJECT_MEDIA": "ignore",
    "ACTIVATE_VPN": "ignore",
    "ACTIVATE_PLATFORM_VPN": "ignore",
    "MOCK_LOCATION": "deny",
    "MANAGE_IPSEC_TUNNELS": "deny",
    "WRITE_MEDIA_AUDIO": "deny",
    "WRITE_MEDIA_VIDEO": "deny",
    "WRITE_MEDIA_IMAGES": "deny",
    "READ_DEVICE_IDENTIFIERS": "deny",
    "NO_ISOLATED_STORAGE": "deny",
    "OP_NO_ISOLATED_STORAGE": "deny",
    "WRITE_SETTINGS": "default",
    "GET_USAGE_STATS": "default",
    "REQUEST_INSTALL_PACKAGES": "default",
    "SMS_FINANCIAL_TRANSACTIONS": "default",
    "LEGACY_STORAGE": "default",
    "QUERY_ALL_PACKAGES": "default",
    "MANAGE_EXTERNAL_STORAGE": "default",
    "INTERACT_ACROSS_PROFILES": "default",
    "LOADER_USAGE_STATS": "default",
    "MANAGE_ONGOING_CALLS": "default",
    "MANAGE_CREDENTIALS": "default",
    "USE_ICC_AUTH_WITH_DEVICE_IDENTIFIER": "default",
    "SCHEDULE_EXACT_ALARM": "default",
    "MANAGE_MEDIA": "default",
    "SYSTEM_ALERT_WINDOW": "default",
}

lines = []
lines.append("package com.vc68.permcenter")
lines.append("")
lines.append("enum class OpCategory(val title: String) {")
lines.append('    LOCATION("位置"), CAMERA("相机"), MICROPHONE("麦克风"), CONTACTS("通讯录"), CALENDAR("日历"),')
lines.append('    PHONE("电话"), SMS("短信"), STORAGE("存储"), SENSORS("传感器"), CLIPBOARD("剪贴板"),')
lines.append('    DEVICE("设备与附近设备"), APPS("特殊权限与应用"), BACKGROUND("后台与电池"), AUDIO("音频"), OTHER("其他")')
lines.append("}")
lines.append("")
lines.append("data class OpMeta(val name: String, val label: String, val category: OpCategory, val perm: String?, val since: Int, val defaultMode: String? = null)")
lines.append("")
lines.append("object OpCatalog {")
lines.append("    val ALL: List<OpMeta> = listOf(")
for op, cat, perm, since, label in E:
    lab = label if label else labels.get(op, '')
    if not lab:
        raise SystemExit('missing label for ' + op)
    perm_k = ('"' + perm + '"') if perm else 'null'
    dm = DEFAULT_MODES.get(op, "allow")
    lines.append('        OpMeta("%s", "%s", OpCategory.%s, %s, %d, "%s"),' % (op, lab.replace('"', '\\"'), cat, perm_k, since, dm))
lines.append("    )")
lines.append("")
lines.append("    private val byName: Map<String, OpMeta> = ALL.associateBy { it.name }")
lines.append("    private val byPerm: Map<String, List<OpMeta>> = ALL.filter { it.perm != null }.groupBy { it.perm!! }")
lines.append("")
lines.append("    fun find(name: String): OpMeta? = byName[name]")
lines.append("")
lines.append("    fun forPerm(perm: String): List<OpMeta> = byPerm[perm] ?: emptyList()")
lines.append("")
lines.append("    fun available(sdk: Int): List<OpMeta> = ALL.filter { it.since <= sdk }")
lines.append("")
lines.append("    fun metaFor(name: String, sdk: Int): OpMeta = byName[name] ?: OpMeta(name, name, OpCategory.OTHER, null, 0, null)")
lines.append("}")
out = os.path.join(base, '..', 'app', 'src', 'main', 'java', 'com', 'vc68', 'permcenter', 'OpCatalog.kt')
open(out, 'w', encoding='utf-8').write('\n'.join(lines) + '\n')
print('written', out, len(E), 'ops')
