package com.vc68.permcenter

import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 轻量运行日志：
 *  - 写入 /sdcard/Android/data/com.vc68.permcenter/files/logs/permcenter.log
 *  - 记录每次 Shizuku 命令、返回码、耗时、stdout/stderr 摘要，以及关键 UI 操作与未捕获异常
 *  - 超过 512KB 自动轮转为 permcenter.prev.log
 */
object Log {
    private const val MAX_SIZE = 512 * 1024L
    private val fmt = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)

    @Volatile
    private var logFile: File? = null

    @Volatile
    private var inited = false

    val logDir: File?
        get() = logFile?.parentFile

    val logPath: String
        get() = logFile?.absolutePath ?: "(未初始化)"

    @Synchronized
    fun init(ctx: Context) {
        if (inited) return
        inited = true
        try {
            val base = ctx.getExternalFilesDir(null) ?: ctx.filesDir
            val dir = File(base, "logs")
            dir.mkdirs()
            val f = File(dir, "permcenter.log")
            if (f.length() > MAX_SIZE) {
                val bak = File(dir, "permcenter.prev.log")
                bak.delete()
                f.renameTo(bak)
            }
            logFile = f
        } catch (t: Throwable) {
            try {
                val dir = File(ctx.filesDir, "logs")
                dir.mkdirs()
                logFile = File(dir, "permcenter.log")
            } catch (_: Throwable) {
            }
        }
        installCrashHandler()
        i("App", "==== 启动 权限中心 ${BuildConfig.VERSION_NAME} ====")
        i("App", "device=${Build.MANUFACTURER} ${Build.MODEL} android=${Build.VERSION.RELEASE} sdk=${Build.VERSION.SDK_INT} incremental=${Build.VERSION.INCREMENTAL} display=${Build.DISPLAY}")
        i("App", "logPath=$logPath")
    }

    private fun installCrashHandler() {
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                e("Crash", "thread=${thread.name} ${throwable.javaClass.name}: ${throwable.message}")
                e("Crash", throwable.stackTraceToString())
            } catch (_: Throwable) {
            }
            prev?.uncaughtException(thread, throwable)
        }
    }

    private fun oneLine(msg: String): String = msg.replace("\r", "").replace("\n", " \\n ")

    private fun write(level: String, tag: String, msg: String) {
        val line = "${fmt.format(Date())} $level/$tag: ${oneLine(msg)}\n"
        synchronized(this) {
            try {
                logFile?.appendText(line)
            } catch (_: Throwable) {
            }
        }
    }

    fun i(tag: String, msg: String) = write("I", tag, msg)
    fun w(tag: String, msg: String) = write("W", tag, msg)
    fun e(tag: String, msg: String) = write("E", tag, msg)

    fun readAll(): String {
        return try {
            logFile?.let { if (it.exists()) it.readText() else "(暂无日志)" } ?: "(暂无日志)"
        } catch (t: Throwable) {
            "读取日志失败: $t"
        }
    }

    fun clear() {
        synchronized(this) {
            try {
                logFile?.writeText("")
            } catch (_: Throwable) {
            }
        }
        i("App", "日志已清空")
    }

    /** 复制一份到 cacheDir 供分享（文件名带时间戳） */
    fun exportCopy(ctx: Context): File? {
        return try {
            val src = logFile ?: return null
            if (!src.exists()) return null
            val dir = File(ctx.cacheDir, "logs")
            dir.mkdirs()
            val dst = File(dir, "permcenter-log-${SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())}.txt")
            src.copyTo(dst, overwrite = true)
            dst
        } catch (t: Throwable) {
            e("Log", "exportCopy failed: $t")
            null
        }
    }
}
