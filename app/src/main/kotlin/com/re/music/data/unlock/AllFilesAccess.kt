package com.re.music.data.unlock

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings

/**
 * 「所有文件访问权限」（MANAGE_EXTERNAL_STORAGE）的检查与申请入口。
 *
 * 为什么必须用这条权限：
 * 解锁的最终目的是**原地替换**——把 `xxx.mflac` 解密成同目录的 `xxx.flac` 再删掉原文件。
 * 走 SAF 选目录只能拿到用户点过的那一棵树，扫不到整机；而 MediaStore 的媒体权限
 * 既不能写非媒体目录，也不能删除别人写的文件。
 *
 * 这是敏感权限，Android 没有运行时弹窗，只能把用户送到系统设置页手动开。
 * 所以这里的每个函数都只做「检查 + 跳转」，不做任何绕过。
 */
object AllFilesAccess {

    /**
     * 带 APP 的 action：直接落到本 App 的「所有文件访问」开关页，一步到位。
     *
     * 另一条 `MANAGE_ALL_FILES_ACCESS_PERMISSION`（不带 APP）在 MIUI / HyperOS 上
     * 即使带上 `package:` 的 data 也解析不到 Activity，会退回应用详情页，
     * 用户得自己在里面翻「所有文件访问权限」——所以这里必须优先用带 APP 的。
     */
    private const val ACTION_MANAGE_APP_ALL_FILES = "android.settings.MANAGE_APP_ALL_FILES_ACCESS_PERMISSION"

    /** 全局列表页兜底：少数 ROM 只认这一条（列出所有申请了该权限的 App）。 */
    private const val ACTION_MANAGE_ALL_FILES = "android.settings.MANAGE_ALL_FILES_ACCESS_PERMISSION"

    /** Android 11 以下按老的外部存储权限走，不算敏感权限。 */
    fun required(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    fun granted(): Boolean {
        if (!required()) return true
        return runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)
    }

    /**
     * 拿一个能跳过去的 Intent：优先「直达本 App 的开关页」，ROM 不认再逐级兜底。
     * UI 侧用 ActivityResultLauncher 发出去，回来时重新读 [granted]。
     */
    fun intent(context: Context): Intent {
        val appUri = Uri.parse("package:${context.packageName}")
        val candidates = listOf(
            // ① 直达本 App 的开关页（真机实测 MIUI/HyperOS 认这条，一步到位）
            Intent(ACTION_MANAGE_APP_ALL_FILES).setData(appUri),
            // ② 全局列表页（少数 ROM 只认这条，用户要在列表里找到本 App）
            Intent(ACTION_MANAGE_ALL_FILES).setData(appUri),
            Intent(ACTION_MANAGE_ALL_FILES),
            // ③ 应用详情页（保底：至少能到 App 信息页）
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).setData(appUri),
        )
        return candidates.firstOrNull { pm(context).resolveActivity(it, 0) != null } ?: candidates.last()
    }


    /** 直接跳系统设置；调用方要在回到前台时重新读 [granted]。 */
    fun request(context: Context): Boolean {
        if (granted()) return true
        return runCatching {
            context.startActivity(intent(context).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
    }

    /** 设置页右侧的尾缀文案。 */
    fun label(): String = when {
        !required() -> "系统默认"
        granted() -> "已授予"
        else -> "未授予"
    }

    private fun pm(context: Context) = context.packageManager
}
