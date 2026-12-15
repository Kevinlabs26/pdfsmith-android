package com.pdfsmith.app.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * 任务记录。
 *
 * 字段设计参考了 Folio 的做法（见 recon 报告）：**用户意图与实际产出分开存**。
 * `requestedTargetBytes` 是用户当时点下的目标，`outputBytes` 是实际结果，
 * `metTarget` 是独立落库的判定结果 —— 不现算，因为用户之后可能改设置，
 * 现算会让历史记录自相矛盾。
 */
@Entity(tableName = "task")
data class TaskEntity(
    @PrimaryKey val id: String,
    val type: String,
    val outputUri: String,
    val displayName: String,
    val inputBytes: Long,
    val outputBytes: Long,
    val pageCount: Int,
    val status: String,
    val note: String = "",

    /** 用户设定的体积上限；null = 不限 */
    val requestedTargetBytes: Long? = null,
    /** 实际是否达标。null = 该项不适用（合并/拆分等） */
    val metTarget: Boolean? = null,
    /** 任务被系统杀死或用户取消时为 true，用于"上次没做完"提示 */
    val interrupted: Boolean = false,

    val createdAt: Long,
    val finishedAt: Long? = null
) {
    /** 压缩率，负数表示反而变大 */
    val savedPercent: Int
        get() = if (inputBytes <= 0) 0
        else (((inputBytes - outputBytes).toDouble() / inputBytes) * 100).toInt()
}

object TaskType {
    const val COMPRESS = "COMPRESS"
    const val MERGE = "MERGE"
    const val SPLIT = "SPLIT"
    const val ORGANIZE = "ORGANIZE"
    const val OCR = "OCR"
    const val FILL = "FILL"
    const val REDACT = "REDACT"
    const val PROTECT = "PROTECT"
    const val STAMP = "STAMP"
}

object TaskStatus {
    const val RUNNING = "RUNNING"
    const val DONE = "DONE"
    const val FAILED = "FAILED"
    const val INTERRUPTED = "INTERRUPTED"
}

@Dao
interface TaskDao {
    @Query("SELECT * FROM task ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM task ORDER BY createdAt DESC LIMIT :n")
    fun observeRecent(n: Int): Flow<List<TaskEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(task: TaskEntity)

    @Query("DELETE FROM task WHERE id = :id")
    suspend fun delete(id: String)

    @Query("UPDATE task SET displayName = :name WHERE id = :id")
    suspend fun rename(id: String, name: String)

    /** 上次没做完的任务：App 被杀、崩溃、用户强退 */
    @Query("SELECT * FROM task WHERE status = :running ORDER BY createdAt DESC")
    suspend fun stuckTasks(running: String = TaskStatus.RUNNING): List<TaskEntity>

    @Query("UPDATE task SET status = :status, interrupted = 1 WHERE id = :id")
    suspend fun markInterrupted(id: String, status: String = TaskStatus.INTERRUPTED)

    @Query("SELECT COUNT(*) FROM task")
    suspend fun count(): Int

    @Query("DELETE FROM task WHERE status = :status")
    suspend fun deleteByStatus(status: String)
}
