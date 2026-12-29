package com.vc68.permcenter

import android.content.pm.PackageManager
import android.os.SystemClock
import rikka.shizuku.Shizuku
import java.util.concurrent.TimeUnit

object ShizukuUtil {
    data class ExecResult(val code: Int, val out: String, val err: String) {
        val ok: Boolean get() = code == 0
        fun errorText(): String {
            val e = err.trim().lines().firstOrNull { it.isNotBlank() }
                ?: out.trim().lines().lastOrNull { it.isNotBlank() }
                ?: "未知错误"
            return e.take(200)
        }
    }

    enum class Backend { SHIZUKU, ROOT, NONE }

    private val newProcessMethod by lazy {
        Shizuku::class.java.getDeclaredMethod(
            "newProcess",
            Array<String>::class.java,
            Array<String>::class.java,
            String::class.java
        ).apply { isAccessible = true }
    }

    fun isBinderAlive(): Boolean = try {
        Shizuku.pingBinder()
    } catch (t: Throwable) {
        false
    }

    fun hasPermission(): Boolean = isBinderAlive() && try {
        Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (t: Throwable) {
        false
    }

    /** 是否具备执行能力：Shizuku 已授权，或已获得 Root（su） */
    fun canExec(): Boolean = hasPermission() || RootUtil.available

    fun backend(): Backend = when {
        hasPermission() -> Backend.SHIZUKU
        RootUtil.available -> Backend.ROOT
        else -> Backend.NONE
    }

    fun serverUid(): Int = try {
        if (isBinderAlive()) Shizuku.getUid() else -1
    } catch (t: Throwable) {
        -1
    }

    fun serverUidLabel(): String {
        val uid = serverUid()
        return when (uid) {
            0 -> "root"
            2000 -> "shell"
            -1 -> "未知"
            else -> "uid $uid"
        }
    }

    fun backendLabel(): String {
        val b = backend()
        val main = when (b) {
            Backend.SHIZUKU -> "Shizuku(${serverUidLabel()})"
            Backend.ROOT -> "Root(su)"
            Backend.NONE -> "未就绪"
        }
        return if (b == Backend.SHIZUKU && RootUtil.available) "$main + Root(su)" else main
    }

    fun requestPermission(requestCode: Int) {
        try {
            Log.i("Shizuku", "requestPermission($requestCode)")
            Shizuku.requestPermission(requestCode)
        } catch (t: Throwable) {
            Log.e("Shizuku", "requestPermission failed: $t")
        }
    }

    /** 以 Shizuku 服务或 Root(su) 身份执行一条 sh 命令，并记录完整日志。 */
    fun exec(cmd: String, timeoutSec: Long = 60): ExecResult {
        val start = SystemClock.elapsedRealtime()
        val useShizuku = hasPermission()
        if (!useShizuku && !RootUtil.available) {
            Log.w("Exec", "exec skipped (no backend): $cmd")
            return ExecResult(-1, "", "Shizuku 未授权且无 Root 权限")
        }
        val backend = if (useShizuku) "shizuku" else "root"
        Log.i("Exec", "exec[$backend] >>> $cmd")
        val result = try {
            val p: Process = if (useShizuku) {
                newProcessMethod.invoke(null, arrayOf("sh", "-c", cmd), null, null) as Process
            } else {
                RootUtil.startSu(cmd)
            }
            runProcess(p, timeoutSec)
        } catch (t: Throwable) {
            val cause = t.cause ?: t
            ExecResult(-1, "", cause.message ?: cause.toString())
        }
        val dur = SystemClock.elapsedRealtime() - start
        val outLog = if (result.out.length <= 500) result.out else result.out.take(260) + " ...[共${result.out.length}字符]"
        val errLog = if (result.err.length <= 600) result.err else result.err.take(600) + " ...[截断]"
        Log.i("Exec", "exec[$backend] <<< code=${result.code} dur=${dur}ms cmd=[$cmd] out=[$outLog] err=[$errLog]")
        return result
    }

    /**
     * 等待进程结束并收集输出。
     * 注意：不能使用 Process.waitFor(timeout, TimeUnit)，ShizukuRemoteProcess 的 exitValue()
     * 在进程未结束时抛的是 RuntimeException（包装的 RemoteException），会导致默认实现立刻返回 false。
     * 这里改用独立线程阻塞调用 waitFor() + join 超时。
     */
    private fun runProcess(p: Process, timeoutSec: Long): ExecResult {
        val outBuf = StringBuilder()
        val errBuf = StringBuilder()
        val t1 = Thread {
            runCatching {
                p.inputStream.bufferedReader().use { r -> r.forEachLine { l -> outBuf.append(l).append('\n') } }
            }
        }
        val t2 = Thread {
            runCatching {
                p.errorStream.bufferedReader().use { r -> r.forEachLine { l -> errBuf.append(l).append('\n') } }
            }
        }
        t1.isDaemon = true
        t2.isDaemon = true
        t1.start()
        t2.start()

        var exitCode = -1
        var waitErr: Throwable? = null
        val waiter = Thread {
            try {
                exitCode = p.waitFor()
            } catch (t: Throwable) {
                waitErr = t
            }
        }
        waiter.isDaemon = true
        waiter.start()
        waiter.join(timeoutSec * 1000L)
        if (waiter.isAlive) {
            runCatching { p.destroy() }
            waiter.join(500)
            return ExecResult(-2, outBuf.toString(), "命令执行超时")
        }
        if (waitErr != null) {
            exitCode = try {
                p.exitValue()
            } catch (t: Throwable) {
                -1
            }
        }
        t1.join(3000)
        t2.join(3000)
        return ExecResult(exitCode, outBuf.toString(), errBuf.toString())
    }
}

/** Root(su) 执行后端：App 自己调用 su 获取 root 授权（Magisk / KernelSU 弹窗确认一次即可）。 */
object RootUtil {
    @Volatile
    var available: Boolean = false
        private set

    @Volatile
    var tested: Boolean = false
        private set

    private const val PREF = "permcenter_prefs"
    private const val KEY_PROBED = "root_probed"

    fun wasProbedBefore(ctx: android.content.Context): Boolean =
        ctx.getSharedPreferences(PREF, android.content.Context.MODE_PRIVATE).getBoolean(KEY_PROBED, false)

    private fun markProbed(ctx: android.content.Context) {
        ctx.getSharedPreferences(PREF, android.content.Context.MODE_PRIVATE).edit().putBoolean(KEY_PROBED, true).apply()
    }

    /** 探测 Root 是否可用（会触发 root 管理器的授权弹窗，需在子线程调用） */
    fun probe(ctx: android.content.Context, timeoutSec: Long = 25): Boolean {
        val ok = try {
            Log.i("Root", "probe: su -c id (waiting for root manager prompt)")
            val p = ProcessBuilder("su", "-c", "id").redirectErrorStream(true).start()
            val out = p.inputStream.bufferedReader().use { it.readText() }
            val finished = p.waitFor(timeoutSec, TimeUnit.SECONDS)
            Log.i("Root", "probe result finished=$finished out=${out.trim().take(200)}")
            finished && out.contains("uid=0")
        } catch (t: Throwable) {
            Log.w("Root", "probe failed: $t")
            false
        }
        available = ok
        tested = true
        markProbed(ctx)
        Log.i("Root", "available=$available")
        return ok
    }

    fun startSu(cmd: String): Process = ProcessBuilder("su", "-c", cmd).start()
}
