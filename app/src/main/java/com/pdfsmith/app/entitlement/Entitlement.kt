package com.pdfsmith.app.entitlement

import android.content.Context
import com.pdfsmith.app.BuildConfig

/**
 * 收费闸门。第一版 BILLING_ENABLED=false / LIMITS_ENABLED=false，
 * 因此整个 App 全部功能免费，UI 层调用 isPro() 恒为 true。
 *
 * 以后开收费：只改 build.gradle.kts 里的两个 BuildConfig 字段 + 这里接 Billing，
 * 所有界面代码不动。
 */
object Entitlement {

    private const val PREF = "entitlement"
    private const val KEY_PRO = "is_pro"
    private const val KEY_FOUNDER = "is_founder"
    private const val KEY_FIRST_INSTALL = "first_install_at"

    /** 每月免费次数。第一版不限额；以后改成 3。 */
    const val FREE_OPS_PER_MONTH = Int.MAX_VALUE

    /**
     * 创始人分界点（epoch millis）。设为 0 表示创始人计划未启动。
     * 启动后，凡在此之前首次安装的用户永久免费用全部功能。
     */
    private const val FOUNDER_CUTOFF: Long = 0L

    fun isPro(ctx: Context): Boolean {
        if (!BuildConfig.BILLING_ENABLED) return true
        val p = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        return p.getBoolean(KEY_PRO, false) || p.getBoolean(KEY_FOUNDER, false)
    }

    fun isFounder(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean(KEY_FOUNDER, false)

    /**
     * 首次安装时间只写一次。不要用 PackageManager.firstInstallTime：
     * 备份恢复和侧载会让它失真。
     */
    fun markFirstInstallIfNeeded(ctx: Context) {
        val p = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        if (p.contains(KEY_FIRST_INSTALL)) return
        p.edit().putLong(KEY_FIRST_INSTALL, System.currentTimeMillis()).apply()
    }

    fun grantFounderIfEligible(ctx: Context) {
        if (FOUNDER_CUTOFF <= 0L) return
        val p = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        if (p.getBoolean(KEY_FOUNDER, false)) return
        val first = p.getLong(KEY_FIRST_INSTALL, 0L)
        if (first in 1 until FOUNDER_CUTOFF) {
            p.edit().putBoolean(KEY_FOUNDER, true).apply()
        }
    }

    /** Billing 成功后调用 */
    fun setPro(ctx: Context, value: Boolean) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_PRO, value).apply()
    }
}
