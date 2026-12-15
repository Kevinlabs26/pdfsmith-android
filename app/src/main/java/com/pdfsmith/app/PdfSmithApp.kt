package com.pdfsmith.app

import android.app.Application
import android.util.Log
import androidx.work.Configuration
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.pdfsmith.app.data.AppDatabase
import com.pdfsmith.app.entitlement.Entitlement
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class PdfSmithApp : Application(), Configuration.Provider {

    val db: AppDatabase by lazy { AppDatabase.get(this) }

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setMinimumLoggingLevel(Log.INFO)
            .build()

    override fun onCreate() {
        super.onCreate()
        // PDFBox-Android 必须初始化资源加载器，否则表单字体/CMap 全部失效
        PDFBoxResourceLoader.init(applicationContext)

        Entitlement.markFirstInstallIfNeeded(this)
        Entitlement.grantFounderIfEligible(this)

        // 清理上次被系统杀死的任务：Worker 来不及写结果，那条 RUNNING 会一直挂着。
        // 标成 INTERRUPTED 而不是删掉，这样 History 里能如实告诉用户"没做完"。
        appScope.launch {
            runCatching {
                db.tasks().stuckTasks().forEach { t ->
                    db.tasks().markInterrupted(t.id)
                }
            }
        }
    }
}
