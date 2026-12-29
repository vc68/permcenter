package com.vc68.permcenter

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton

class LogActivity : AppCompatActivity() {

    private lateinit var tvLog: TextView
    private lateinit var tvLogPath: TextView
    private lateinit var scrollLog: ScrollView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Repo.init(this)
        Log.init(this)
        setContentView(R.layout.activity_log)

        val toolbar: MaterialToolbar = findViewById(R.id.toolbar)
        setSupportActionBar(toolbar)
        toolbar.setNavigationOnClickListener { finish() }

        tvLog = findViewById(R.id.tvLog)
        tvLogPath = findViewById(R.id.tvLogPath)
        scrollLog = findViewById(R.id.scrollLog)

        findViewById<MaterialButton>(R.id.btnRefresh).setOnClickListener { load() }
        findViewById<MaterialButton>(R.id.btnCopy).setOnClickListener { copyLog() }
        findViewById<MaterialButton>(R.id.btnShare).setOnClickListener { shareLog() }
        findViewById<MaterialButton>(R.id.btnClear).setOnClickListener { confirmClear() }
        load()
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        val text = Log.readAll()
        tvLog.text = text
        val f = Log.logDir?.let { java.io.File(it, "permcenter.log") }
        val size = f?.let { if (it.exists()) it.length() else 0L } ?: 0L
        tvLogPath.text = "文件：${Log.logPath}（${size / 1024} KB，共 ${text.count { it == '\n' }} 行）"
        scrollLog.post { scrollLog.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    private fun copyLog() {
        try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("permcenter-log", Log.readAll()))
            Toast.makeText(this, "日志已复制到剪贴板", Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            Toast.makeText(this, "复制失败：$t", Toast.LENGTH_SHORT).show()
        }
    }

    private fun shareLog() {
        try {
            val file = Log.exportCopy(this)
            if (file == null) {
                Toast.makeText(this, "暂无可分享的日志", Toast.LENGTH_SHORT).show()
                return
            }
            val uri = FileProvider.getUriForFile(this, "$packageName.files", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "权限中心运行日志")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "分享日志"))
        } catch (t: Throwable) {
            Log.e("LogActivity", "shareLog failed: $t")
            Toast.makeText(this, "分享失败：${t.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun confirmClear() {
        AlertDialog.Builder(this)
            .setTitle("清空日志")
            .setMessage("确定要清空当前运行日志吗？")
            .setPositiveButton("清空") { _, _ ->
                Log.clear()
                load()
            }
            .setNegativeButton("取消", null)
            .show()
    }
}
