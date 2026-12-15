package com.pdfsmith.app

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import android.net.Uri
import com.pdfsmith.app.ui.AppRoot
import com.pdfsmith.app.ui.IncomingShare
import com.pdfsmith.app.ui.theme.PdfSmithTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // 旋转/进程恢复时不要重复投递同一个分享 Intent
        if (savedInstanceState == null) {
            IncomingShare.push(extractUris(intent))
        }
        askNotificationPermission()

        setContent {
            PdfSmithTheme {
                AppRoot()
            }
        }
    }

    /**
     * Android 13+ 的前台服务进度通知需要用户授权。
     * 拒绝也不影响压缩，只是没进度条，所以只问一次、不问第二次。
     */
    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val prefs = getSharedPreferences("entitlement", MODE_PRIVATE)
        if (prefs.getBoolean("asked_notifications", false)) return
        prefs.edit().putBoolean("asked_notifications", true).apply()

        val launcher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
        launcher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        IncomingShare.push(extractUris(intent))
    }

    private fun extractUris(intent: Intent?): List<Uri> {
        if (intent == null) return emptyList()
        @Suppress("DEPRECATION")
        val raw: List<String> = when (intent.action) {
            Intent.ACTION_SEND -> {
                val stream: android.os.Parcelable? = intent.getParcelableExtra(Intent.EXTRA_STREAM)
                listOfNotNull(stream?.toString())
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val list: ArrayList<android.os.Parcelable>? =
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                list?.map { it.toString() }.orEmpty()
            }
            Intent.ACTION_VIEW -> listOfNotNull(intent.data?.toString())
            else -> emptyList()
        }
        return raw
            .filter { it.startsWith("content://") || it.startsWith("file://") }
            .mapNotNull { runCatching { Uri.parse(it) }.getOrNull() }
    }
}
