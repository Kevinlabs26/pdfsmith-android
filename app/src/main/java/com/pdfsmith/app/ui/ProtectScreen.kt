package com.pdfsmith.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.pdfsmith.app.PdfSmithApp
import com.pdfsmith.app.R
import com.pdfsmith.app.ui.components.ToolTopBar
import com.pdfsmith.app.data.TaskEntity
import com.pdfsmith.app.data.TaskStatus
import com.pdfsmith.app.data.TaskType
import com.pdfsmith.app.engine.OutputStore
import com.pdfsmith.app.engine.PdfCompressor
import com.pdfsmith.app.engine.SecurityEngine
import com.pdfsmith.app.engine.UriFiles
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProtectScreen() {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as PdfSmithApp
    val scope = rememberCoroutineScope()

    var uri by remember { mutableStateOf<Uri?>(null) }
    var name by remember { mutableStateOf("") }
    var pageCount by remember { mutableStateOf(0) }
    var locked by remember { mutableStateOf<Boolean?>(null) }

    var lockMode by remember { mutableStateOf(true) }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var ownerPassword by remember { mutableStateOf("") }
    var showPasswords by remember { mutableStateOf(false) }

    var allowPrint by remember { mutableStateOf(true) }
    var allowCopy by remember { mutableStateOf(false) }
    var allowModify by remember { mutableStateOf(false) }
    var allowAnnotate by remember { mutableStateOf(true) }

    var running by remember { mutableStateOf(false) }
    var savedUri by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    fun adopt(picked: Uri) {
        uri = picked
        name = UriFiles.displayName(ctx, picked)
        savedUri = null
        error = null
        message = null
        password = ""
        confirm = ""
        ownerPassword = ""
        scope.launch {
            pageCount = withContext(Dispatchers.IO) { PdfCompressor.pageCount(ctx, picked) }
            val enc = withContext(Dispatchers.IO) { SecurityEngine.isEncrypted(ctx, picked) }
            locked = enc
            lockMode = !enc
        }
    }

    LaunchedEffect(Unit) {
        IncomingShare.take().firstOrNull()?.let { adopt(it) }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { picked ->
        if (picked != null) adopt(picked)
    }

    val strength = remember(password) { SecurityEngine.strengthOf(password) }
    val mismatch = confirm.isNotEmpty() && password != confirm
    val canRun = uri != null && !running && password.isNotBlank() && when {
        lockMode -> !mismatch && confirm.isNotEmpty()
        else -> true
    }

    Scaffold(topBar = { ToolTopBar(stringResource(R.string.protect_title)) }) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 文件
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    if (uri == null) Text(stringResource(R.string.pick_pdf))
                    else {
                        Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 2)
                        Text(
                            stringResource(
                                R.string.file_meta,
                                UriFiles.humanBytes(UriFiles.sizeOf(ctx, uri!!)),
                                pageCount
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        locked?.let { isLocked ->
                            Text(
                                stringResource(
                                    if (isLocked) R.string.protect_already_locked
                                    else R.string.protect_not_locked
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isLocked) MaterialTheme.colorScheme.tertiary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = { picker.launch(arrayOf("application/pdf")) },
                        enabled = !running,
                        modifier = Modifier.padding(top = 10.dp)
                    ) {
                        Text(stringResource(if (uri == null) R.string.pick_pdf else R.string.pick_another))
                    }
                }
            }

            // 模式
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = lockMode,
                    onClick = { lockMode = true },
                    enabled = !running,
                    label = { Text(stringResource(R.string.protect_mode_lock)) }
                )
                FilterChip(
                    selected = !lockMode,
                    onClick = { lockMode = false },
                    enabled = !running,
                    label = { Text(stringResource(R.string.protect_mode_unlock)) }
                )
            }

            // 密码
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = {
                    Text(
                        stringResource(
                            if (lockMode) R.string.protect_password
                            else R.string.protect_unlock_password
                        )
                    )
                },
                singleLine = true,
                enabled = uri != null && !running,
                visualTransformation = if (showPasswords) VisualTransformation.None
                else PasswordVisualTransformation(),
                isError = !lockMode && error != null,
                modifier = Modifier.fillMaxWidth()
            )

            if (lockMode) {
                OutlinedTextField(
                    value = confirm,
                    onValueChange = { confirm = it },
                    label = { Text(stringResource(R.string.protect_password_confirm)) },
                    singleLine = true,
                    enabled = !running,
                    isError = mismatch,
                    visualTransformation = if (showPasswords) VisualTransformation.None
                    else PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                if (mismatch) {
                    Text(
                        stringResource(R.string.protect_password_mismatch),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                // 强度提示
                if (password.isNotEmpty()) {
                    Text(
                        stringResource(R.string.protect_password) + " · " + stringResource(
                            when (strength) {
                                SecurityEngine.Strength.WEAK -> R.string.protect_strength_weak
                                SecurityEngine.Strength.FAIR -> R.string.protect_strength_fair
                                SecurityEngine.Strength.STRONG -> R.string.protect_strength_strong
                                else -> R.string.protect_strength_empty
                            }
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = when (strength) {
                            SecurityEngine.Strength.WEAK -> MaterialTheme.colorScheme.error
                            SecurityEngine.Strength.FAIR -> MaterialTheme.colorScheme.tertiary
                            else -> MaterialTheme.colorScheme.primary
                        }
                    )
                }

                OutlinedTextField(
                    value = ownerPassword,
                    onValueChange = { ownerPassword = it },
                    label = { Text(stringResource(R.string.protect_owner_password)) },
                    singleLine = true,
                    enabled = !running,
                    visualTransformation = if (showPasswords) VisualTransformation.None
                    else PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    stringResource(R.string.protect_owner_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            TextButton(onClick = { showPasswords = !showPasswords }) {
                Text(
                    stringResource(
                        if (showPasswords) R.string.a11y_hide_password
                        else R.string.a11y_show_password
                    )
                )
            }

            // 权限（只在加锁时有意义）
            if (lockMode) {
                HorizontalDivider()
                Text(
                    stringResource(R.string.protect_perms_header),
                    style = MaterialTheme.typography.titleSmall
                )
                PermRow(R.string.protect_allow_print, allowPrint) { allowPrint = it }
                PermRow(R.string.protect_allow_copy, allowCopy) { allowCopy = it }
                PermRow(R.string.protect_allow_modify, allowModify) { allowModify = it }
                PermRow(R.string.protect_allow_annotate, allowAnnotate) { allowAnnotate = it }

                Text(
                    stringResource(R.string.protect_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // 执行
            Button(
                onClick = {
                    val u = uri ?: return@Button
                    running = true
                    error = null
                    message = null
                    savedUri = null

                    scope.launch {
                        try {
                            val outFile = File(ctx.cacheDir, "out").apply { mkdirs() }
                                .resolve("secure_${System.currentTimeMillis()}.pdf")

                            val result = withContext(Dispatchers.IO) {
                                if (lockMode) {
                                    SecurityEngine.encrypt(
                                        ctx, u, password,
                                        ownerPassword.takeIf { it.isNotBlank() },
                                        SecurityEngine.Permissions(
                                            allowPrint, allowCopy, allowModify, allowAnnotate
                                        ),
                                        outFile
                                    )
                                } else {
                                    SecurityEngine.decrypt(ctx, u, password, outFile)
                                }
                            }

                            val displayName = OutputStore.uniqueName(
                                name, if (lockMode) "locked" else "unlocked"
                            )
                            val saved = withContext(Dispatchers.IO) {
                                OutputStore.save(ctx, result.file, displayName)
                            }
                            savedUri = saved.uri.toString()
                            message = ctx.getString(
                                if (lockMode) R.string.protect_done_locked
                                else R.string.protect_done_unlocked
                            )

                            app.db.tasks().upsert(
                                TaskEntity(
                                    id = UUID.randomUUID().toString(),
                                    type = TaskType.PROTECT,
                                    outputUri = saved.uri.toString(),
                                    displayName = displayName,
                                    inputBytes = UriFiles.sizeOf(ctx, u).coerceAtLeast(0),
                                    outputBytes = result.file.length(),
                                    pageCount = result.pageCount,
                                    status = TaskStatus.DONE,
                                    note = if (lockMode) "locked AES-128" else "unlocked",
                                    createdAt = System.currentTimeMillis(),
                                    finishedAt = System.currentTimeMillis()
                                )
                            )
                            result.file.delete()
                        } catch (t: Throwable) {
                            // 解密密码错是最常见的失败
                            error = if (!lockMode) ctx.getString(R.string.protect_unlock_wrong)
                            else (t.message ?: t::class.java.simpleName)
                        } finally {
                            running = false
                        }
                    }
                },
                enabled = canRun,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    stringResource(
                        when {
                            running -> R.string.protect_running
                            lockMode -> R.string.protect_lock_action
                            else -> R.string.protect_unlock_action
                        }
                    )
                )
            }

            message?.let {
                Card(
                    Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text(it, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            savedUri?.let { s ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            stringResource(R.string.result_saved_to),
                            style = MaterialTheme.typography.bodySmall
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                runCatching {
                                    ctx.startActivity(OutputStore.shareIntent(Uri.parse(s), name))
                                }
                            }) { Text(stringResource(R.string.action_share)) }
                            OutlinedButton(onClick = {
                                runCatching { ctx.startActivity(OutputStore.openIntent(Uri.parse(s))) }
                            }) { Text(stringResource(R.string.action_open)) }
                        }
                    }
                }
            }

            error?.let {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            stringResource(R.string.error_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        Text(it, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun PermRow(labelRes: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(stringResource(labelRes), style = MaterialTheme.typography.bodyMedium)
    }
}

