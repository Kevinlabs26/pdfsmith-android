package com.pdfsmith.app.work

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.ListenableWorker.Result as WorkerResult
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.pdfsmith.app.PdfSmithApp
import com.pdfsmith.app.R
import com.pdfsmith.app.data.TaskEntity
import com.pdfsmith.app.data.TaskStatus
import com.pdfsmith.app.data.TaskType
import com.pdfsmith.app.engine.OutputStore
import com.pdfsmith.app.engine.PdfCompressor
import com.pdfsmith.app.engine.UriFiles
import java.io.File
import java.util.UUID
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/**
 * 压缩放在 Worker 里：退出 App、锁屏、切后台都不会中断。
 *
 * 上一轮的一个疏漏已修：任务开始时先写一条 RUNNING 记录，
 * 这样 App 被系统杀死后，下次启动能发现"上次没做完"。
 */
class CompressWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        const val KEY_SRC = "src"
        const val KEY_TIER = "tier"
        /** -1 表示不限制体积 */
        const val KEY_TARGET = "targetBytes"
        const val KEY_NAME = "displayName"
        const val KEY_TASK_ID = "taskId"

        const val KEY_PROGRESS = "progress"
        const val KEY_OUT_URI = "outUri"
        const val KEY_OUT_BYTES = "outBytes"
        const val KEY_OUT_PAGES = "outPages"
        const val KEY_OUT_NAME = "outName"
        const val KEY_MET_TARGET = "metTarget"
        const val KEY_ALREADY_OPTIMAL = "alreadyOptimal"

        private const val CHANNEL = "compress"
        private const val NOTIF_ID = 1001
    }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        ensureChannel()
        val notif = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_pdf)
            .setContentTitle(applicationContext.getString(R.string.compress_running))
            .setProgress(100, 0, true)
            .setOngoing(true)
            .setSilent(true)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                NOTIF_ID, notif,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(NOTIF_ID, notif)
        }
    }

    override suspend fun doWork(): WorkerResult {
        val srcStr = inputData.getString(KEY_SRC) ?: return WorkerResult.failure()
        val tierName = inputData.getString(KEY_TIER) ?: PdfCompressor.Tier.BALANCED.name
        val rawTarget = inputData.getLong(KEY_TARGET, -1L)
        val targetBytes: Long? = if (rawTarget <= 0L) null else rawTarget
        val displayNameHint = inputData.getString(KEY_NAME) ?: "document.pdf"
        val taskId = inputData.getString(KEY_TASK_ID) ?: UUID.randomUUID().toString()

        runCatching { setForeground(getForegroundInfo()) }

        val ctx = applicationContext
        val app = ctx as PdfSmithApp
        val startedAt = System.currentTimeMillis()

        // 先落一条 RUNNING，App 被杀时这条会留下来，下次启动能识别为"未完成"
        runCatching {
            app.db.tasks().upsert(
                TaskEntity(
                    id = taskId,
                    type = TaskType.COMPRESS,
                    outputUri = "",
                    displayName = displayNameHint,
                    inputBytes = UriFiles.sizeOf(ctx, Uri.parse(srcStr)).coerceAtLeast(0),
                    outputBytes = 0,
                    pageCount = 0,
                    status = TaskStatus.RUNNING,
                    requestedTargetBytes = targetBytes,
                    createdAt = startedAt
                )
            )
        }

        return try {
            val src = Uri.parse(srcStr)
            val inputBytes = UriFiles.sizeOf(ctx, src).coerceAtLeast(0)
            val outDir = File(ctx.cacheDir, "out").apply { mkdirs() }
            val tmp = outDir.resolve("c_$startedAt.pdf")

            // PdfCompressor 的回调是同步的，setProgress 是 suspend，
            // 用 CONFLATED channel 把进度转交给协程。
            // 注意：必须用 coroutineScope { } 给 launch 提供作用域，
            // doWork() 本身不是 CoroutineScope，直接 launch 会报
            // "Suspension functions can only be called within coroutine body"。
            val result = kotlinx.coroutines.coroutineScope {
                val progressCh = Channel<Float>(Channel.CONFLATED)
                val pump = launch {
                    for (p in progressCh) setProgress(workDataOf(KEY_PROGRESS to p))
                }

                val r = PdfCompressor.compress(
                    context = ctx,
                    src = src,
                    tier = PdfCompressor.Tier.valueOf(tierName),
                    targetBytes = targetBytes,
                    outFile = tmp
                ) { p -> progressCh.trySend(p) }

                progressCh.close()
                pump.join()
                r
            }

            val name = OutputStore.uniqueName(displayNameHint, "compressed")
            val saved = OutputStore.save(ctx, result.file, name)
            result.file.delete()

            app.db.tasks().upsert(
                TaskEntity(
                    id = taskId,
                    type = TaskType.COMPRESS,
                    outputUri = saved.uri.toString(),
                    displayName = name,
                    inputBytes = inputBytes,
                    outputBytes = result.bytes,
                    pageCount = result.pageCount,
                    status = TaskStatus.DONE,
                    note = result.config.toString(),
                    requestedTargetBytes = targetBytes,
                    metTarget = result.metTarget,
                    interrupted = false,
                    createdAt = startedAt,
                    finishedAt = System.currentTimeMillis()
                )
            )

            // metTarget 是 Boolean?；Data 只支持基本类型。
            // 没有上限时不放这个 key，UI 用 hasKeyWithValueOfType 判断是否存在
            // （Data 没有 containsKey —— 这个用 javap 核对过真实 AAR）。
            val out = workDataOf(
                KEY_OUT_URI to saved.uri.toString(),
                KEY_OUT_BYTES to result.bytes,
                KEY_OUT_PAGES to result.pageCount,
                KEY_OUT_NAME to name,
                KEY_ALREADY_OPTIMAL to result.alreadyOptimal
            )
            // workDataOf() 返回的是不可变的 Data，没有 putBoolean。
            // 用 Data.Builder 才能追加。
            val builder = androidx.work.Data.Builder()
                .putString(KEY_OUT_URI, saved.uri.toString())
                .putLong(KEY_OUT_BYTES, result.bytes)
                .putInt(KEY_OUT_PAGES, result.pageCount)
                .putString(KEY_OUT_NAME, name)
                .putBoolean(KEY_ALREADY_OPTIMAL, result.alreadyOptimal)
            result.metTarget?.let { builder.putBoolean(KEY_MET_TARGET, it) }
            WorkerResult.success(builder.build())
        } catch (t: Throwable) {
            runCatching {
                app.db.tasks().upsert(
                    TaskEntity(
                        id = taskId,
                        type = TaskType.COMPRESS,
                        outputUri = "",
                        displayName = displayNameHint,
                        inputBytes = UriFiles.sizeOf(ctx, Uri.parse(srcStr)).coerceAtLeast(0),
                        outputBytes = 0,
                        pageCount = 0,
                        status = TaskStatus.FAILED,
                        note = t.message ?: t::class.java.simpleName,
                        requestedTargetBytes = targetBytes,
                        createdAt = startedAt,
                        finishedAt = System.currentTimeMillis()
                    )
                )
            }
            WorkerResult.failure(workDataOf("error" to (t.message ?: t::class.java.simpleName)))
        }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = applicationContext.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL) != null) return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Compression", NotificationManager.IMPORTANCE_LOW).apply {
                setShowBadge(false)
                enableVibration(false)
            }
        )
    }
}
