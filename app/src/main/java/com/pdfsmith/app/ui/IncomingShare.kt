package com.pdfsmith.app.ui

import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * 跨界面传递"进来的文件"。
 *
 * 两个来源：
 *  1. 其他 App 分享进来的 PDF（Activity 写入）
 *  2. 压缩未达标时，用户点"先删几页"→ 直接带着文件跳到 Organize
 *
 * 用单例而不是回调，避免 NavHost 重组时丢事件。
 */
object IncomingShare {

    /**
     * 让工具页的返回按钮能回到首页。
     * 各工具页原本各自 rememberNavController，拿不到全局导航，
     * 用一个单例回调桥接。
     */
    @Volatile
    private var homeAction: (() -> Unit)? = null

    fun registerHome(action: () -> Unit) {
        homeAction = action
    }

    fun goHome() {
        homeAction?.invoke()
    }

    private val _uris = MutableStateFlow<List<Uri>>(emptyList())
    val uris: StateFlow<List<Uri>> = _uris

    private val _organize = MutableStateFlow<Uri?>(null)
    val organizeRequest: StateFlow<Uri?> = _organize

    fun push(list: List<Uri>) {
        if (list.isEmpty()) return
        _uris.value = _uris.value + list
    }

    fun take(): List<Uri> {
        val current = _uris.value
        _uris.value = emptyList()
        return current
    }

    /** 压缩未达标 → 带着文件去 Organize 删页 */
    fun requestOrganize(uri: Uri?) {
        _organize.value = uri
    }

    fun takeOrganize(): Uri? {
        val v = _organize.value
        _organize.value = null
        return v
    }

    fun clear() {
        _uris.value = emptyList()
        _organize.value = null
    }
}
