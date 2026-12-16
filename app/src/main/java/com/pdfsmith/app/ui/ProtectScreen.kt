package com.pdfsmith.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.pdfsmith.app.PdfSmithApp
import com.pdfsmith.app.R
import com.pdfsmith.app.data.TaskEntity
import com.pdfsmith.app.data.TaskStatus
import com.pdfsmith.app.data.TaskType
import com.pdfsmith.app.engine.OutputStore
import com.pdfsmith.app.engine.PdfCompressor
import com.pdfsmith.app.engine.SecurityEngine
import com.pdfsmith.app.engine.UriFiles
import com.pdfsmith.app.ui.components.AppCard
import com.pdfsmith.app.ui.components.DetailRow
import com.pdfsmith.app.ui.components.FilePickCard
import com.pdfsmith.app.ui.components.IconBadge
import com.pdfsmith.app.ui.components.NoticeCard
import com.pdfsmith.app.ui.components.NoticeTone
import com.pdfsmith.app.ui.components.ResultCard
import com.pdfsmith.app.ui.components.SectionHeader
import com.pdfsmith.app.ui.components.ToolTopBar
import com.pdfsmith.app.ui.theme.Radii
import com.pdfsmith.app.ui.theme.Space
import com.pdfsmith.app.ui.theme.ToolAccent
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    var savedUri by remember { mutableStateOf<Uri?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    fun adopt(picked: Uri) {
        uri = picked
        name = UriFiles.displayName(ctx, picked)
        savedUri = null; error = null; message = null
        password = ""; confirm = ""; ownerPassword = ""
        scope.launch {
            pageCount = withContext(Dispatchers.IO) { PdfCompressor.pageCount(ctx, picked) }
            val enc = withContext(Dispatchers.IO) { SecurityEngine.isEncrypted(ctx, picked) }
            locked = enc
            lockMode = !enc
        }
    }

    LaunchedEffect(Unit) { IncomingShare.take().firstOrNull()?.let { adopt(it) } }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { picked ->
        if (picked != null) adopt(picked)
    }

    val strength = remember(password) { SecurityEngine.strengthOf(password) }
    val mismatch = confirm.isNotEmpty() && password != confirm
    val canRun = uri != null && !running && password.isNotBlank() && when {
        lockMode -> !mismatch && confirm.isNotEmpty()
        else -> true
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { ToolTopBar(stringResource(R.string.protect_title)) }
    ) { pad ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Space.md),
            verticalArrangement = Arrangement.spacedBy(Space.sm)
        ) {
            FilePickCard(
                uri = uri,
                name = name,
                meta = if (uri != null)
                    stringResource(
                        R.string.file_meta,
                        UriFiles.humanBytes(UriFiles.sizeOf(ctx, uri!!)),
                        pageCount
                    ) else null,
                enabled = !running,
                pickLabel = stringResource(R.string.pick_pdf),
                changeLabel = stringResource(R.string.pick_another)
            ) { picker.launch(arrayOf("application/pdf")) }

            locked?.let { isLocked ->
                NoticeCard(
                    title = stringResource(
                        if (isLocked) R.string.protect_already_locked
                        else R.string.protect_not_locked
                    ),
                    body = if (isLocked) "Switch to Unlock to remove it."
                    else "Switch to Lock to add one.",
                    tone = if (isLocked) NoticeTone.Warning else NoticeTone.Info
                )
            }

            // 模式
            Row(horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                ModeTab(
                    label = stringResource(R.string.protect_mode_lock),
                    selected = lockMode,
                    enabled = !running,
                    icon = Icons.Outlined.Lock,
                    modifier = Modifier.weight(1f)
                ) { lockMode = true }
                ModeTab(
                    label = stringResource(R.string.protect_mode_unlock),
                    selected = !lockMode,
                    enabled = !running,
                    icon = Icons.Outlined.LockOpen,
                    modifier = Modifier.weight(1f)
                ) { lockMode = false }
            }

            SectionHeader(if (lockMode) "New password" else "Current password")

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
                trailingIcon = {
                    IconButton(onClick = { showPasswords = !showPasswords }) {
                        Icon(
                            if (showPasswords) Icons.Outlined.VisibilityOff
                            else Icons.Outlined.Visibility,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                },
                shape = RoundedCornerShape(Radii.sm),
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
                    shape = RoundedCornerShape(Radii.sm),
                    modifier = Modifier.fillMaxWidth()
                )
                if (mismatch) {
                    Text(
                        stringResource(R.string.protect_password_mismatch),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                // 强度指示：三个小段
                if (password.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            repeat(3) { i ->
                                val active = when (strength) {
                                    SecurityEngine.Strength.WEAK -> i == 0
                                    SecurityEngine.Strength.FAIR -> i <= 1
                                    SecurityEngine.Strength.STRONG -> true
                                    else -> false
                                }
                                Box(
                                    Modifier
                                        .width(22.dp)
                                        .height(3.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(
                                            if (active) when (strength) {
                                                SecurityEngine.Strength.WEAK ->
                                                    MaterialTheme.colorScheme.error
                                                SecurityEngine.Strength.FAIR -> ToolAccent.Amber
                                                else -> ToolAccent.Teal
                                            }
                                            else MaterialTheme.colorScheme.outlineVariant
                                        )
                                )
                            }
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(
                            stringResource(
                                when (strength) {
                                    SecurityEngine.Strength.WEAK -> R.string.protect_strength_weak
                                    SecurityEngine.Strength.FAIR -> R.string.protect_strength_fair
                                    SecurityEngine.Strength.STRONG -> R.string.protect_strength_strong
                                    else -> R.string.protect_strength_empty
                                }
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                OutlinedTextField(
                    value = ownerPassword,
                    onValueChange = { ownerPassword = it },
                    label = { Text(stringResource(R.string.protect_owner_password)) },
                    singleLine = true,
                    enabled = !running,
                    visualTransformation = if (showPasswords) VisualTransformation.None
                    else PasswordVisualTransformation(),
                    shape = RoundedCornerShape(Radii.sm),
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    stringResource(R.string.protect_owner_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                HorizontalDivider(
                    Modifier.padding(vertical = Space.xxs),
                    color = MaterialTheme.colorScheme.outlineVariant
                )
                SectionHeader(stringResource(R.string.protect_perms_header))
                PermRow(R.string.protect_allow_print, allowPrint) { allowPrint = it }
                PermRow(R.string.protect_allow_copy, allowCopy) { allowCopy = it }
                PermRow(R.string.protect_allow_modify, allowModify) { allowModify = it }
                PermRow(R.string.protect_allow_annotate, allowAnnotate) { allowAnnotate = it }

                NoticeCard(
                    title = "AES-128",
                    body = stringResource(R.string.protect_note),
                    tone = NoticeTone.Info
                )
            }

            Button(
                onClick = {
                    val u = uri ?: return@Button
                    running = true; error = null; message = null; savedUri = null
                    scope.launch {
                        try {
                            val outFile = File(ctx.cacheDir, "out").apply { mkdirs() }
                                .resolve("secure_${System.currentTimeMillis()}.pdf")
                            val result = withContext(Dispatchers.IO) {
                                if (lockMode) SecurityEngine.encrypt(
                                    ctx, u, password,
                                    ownerPassword.takeIf { it.isNotBlank() },
                                    SecurityEngine.Permissions(
                                        allowPrint, allowCopy, allowModify, allowAnnotate
                                    ),
                                    outFile
                                ) else SecurityEngine.decrypt(ctx, u, password, outFile)
                            }
                            val displayName = OutputStore.uniqueName(
                                name, if (lockMode) "locked" else "unlocked"
                            )
                            val saved = withContext(Dispatchers.IO) {
                                OutputStore.save(ctx, result.file, displayName)
                            }
                            savedUri = saved.uri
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
                            error = if (!lockMode) ctx.getString(R.string.protect_unlock_wrong)
                            else (t.message ?: t::class.java.simpleName)
                        } finally {
                            running = false
                        }
                    }
                },
                enabled = canRun,
                shape = RoundedCornerShape(Radii.sm),
                contentPadding = PaddingValues(vertical = 14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    stringResource(
                        when {
                            running -> R.string.protect_running
                            lockMode -> R.string.protect_lock_action
                            else -> R.string.protect_unlock_action
                        }
                    ),
                    style = MaterialTheme.typography.titleMedium
                )
            }

            if (savedUri != null || error != null) {
                ResultCard(savedUri, name, error, summary = message)
            }
            Spacer(Modifier.height(Space.xl))
        }
    }
}

@Composable
private fun ModeTab(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(Radii.sm))
            .background(if (selected) scheme.primary else scheme.surface)
            .border(
                1.dp,
                if (selected) scheme.primary else scheme.outlineVariant,
                RoundedCornerShape(Radii.sm)
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 11.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            icon, null,
            Modifier.size(15.dp),
            tint = if (selected) scheme.onPrimary else scheme.onSurfaceVariant
        )
        Spacer(Modifier.width(6.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) scheme.onPrimary else scheme.onSurface
        )
    }
}

@Composable
private fun PermRow(labelRes: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(stringResource(labelRes), style = MaterialTheme.typography.bodyMedium)
    }
}
