package com.re.music.data.plugin

/**
 * 一个已安装的脚本插件。
 *
 * 脚本是纯文本 JS，元信息写在文件头注释里：
 * ```
 * // @name 我的源
 * // @version 1.0
 * // @desc 说明
 * ```
 */
data class ScriptPlugin(
    val id: String,
    val name: String,
    val version: String,
    val desc: String,
    val code: String,
    val enabled: Boolean,
    /** 随包内置的脚本（可停用/删除，但「恢复内置」能救回来）。 */
    val builtin: Boolean = false,
) {
    companion object {
        private val nameRegex = Regex("""@name\s+(.+)""")
        private val versionRegex = Regex("""@version\s+(.+)""")
        private val descRegex = Regex("""@(?:desc|description)\s+(.+)""")

        fun parseHeader(code: String): Triple<String, String, String> {
            val head = code.lineSequence().take(24).joinToString("\n")
            val name = nameRegex.find(head)?.groupValues?.get(1)?.trim().orEmpty()
            val version = versionRegex.find(head)?.groupValues?.get(1)?.trim().orEmpty()
            val desc = descRegex.find(head)?.groupValues?.get(1)?.trim().orEmpty()
            return Triple(name, version, desc)
        }
    }
}
