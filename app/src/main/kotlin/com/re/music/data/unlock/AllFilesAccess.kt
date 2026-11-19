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

    /** 系统设置里那一页的名字各 ROM 不一样，跳转失败时退回本应用详情页。 */
    private const val ACTION_MANAGE_ALL_FILES = "android.settings.MANAGE_ALL_FILES_ACCESS_PERMISSION"

    /** Android 11 以下按老的外部存储权限走，不算敏感权限。 */
    fun required(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    fun granted(): Boolean {
        if (!required()) return true
        return runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)
    }

    /**
     * 拿一个能跳过去的 Intent：优先「所有文件访问」页，ROM 不认就退到应用详情页。
     * UI 侧用 ActivityResultLauncher 发出去，回来时重新读 [granted]。
     */
    fun intent(context: Context): Intent {
        val appUri = Uri.parse("package:${context.packageName}")
        val candidates = listOf(
            Intent(ACTION_MANAGE_ALL_FILES).setData(appUri),
            Intent(ACTION_MANAGE_ALL_FILES),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).setData(appUri),
        )
        return candidates.firstOrNull { pm(context).resolveActivity(it, 0) != null } ?: candidates.last()
    }

    private fun pm(context: Context) = context.packageManager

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
}
