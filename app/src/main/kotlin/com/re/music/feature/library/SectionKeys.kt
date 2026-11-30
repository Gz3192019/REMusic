package com.re.music.feature.library

import java.text.Collator
import java.util.Locale

/**
 * 曲库分组键（lab27）。
 *
 * Melox 走 TinyPinyin（`data/library/MusicSortKeys.kt`），本项目没有引入那个依赖，
 * 这里用 ICU 的 zh_CN Collator（按拼音排序）+ 26 个边界字做二分归属：
 * 一个字落在哪两个边界字之间，它的拼音首字母就是哪个。
 *
 * 规则与 Melox 保持一致：
 * - 数字开头 → "0"；英文字母开头 → 大写字母本身；其余按拼音首字母；
 * - 判不出来（符号、生僻字）→ "#"。
 */
object SectionKeys {

    const val DIGIT = "0"
    const val OTHER = "#"

    /** 分组展示顺序：数字 → A..Z → 其它。 */
    val order: List<String> = listOf(DIGIT) + ('A'..'Z').map(Char::toString) + listOf(OTHER)

    // 拼音首字母的边界字：每个字母取一个「该字母里最小的字」
    private const val BOUNDARY_CHARS = "啊芭擦搭蛾发噶哈击喀垃妈拿哦啪期然撒塌挖昔压匝"
    private const val BOUNDARY_LETTERS = "ABCDEFGHJKLMNOPQRSTWXYZ"

    private val collator: Collator = Collator.getInstance(Locale.CHINA).apply {
        strength = Collator.PRIMARY
    }

    fun of(title: String): String {
        val raw = title.trim()
        if (raw.isEmpty()) return OTHER
        val first = raw.first()
        return when {
            first.isDigit() -> DIGIT
            first in 'A'..'Z' -> first.toString()
            first in 'a'..'z' -> first.uppercaseChar().toString()
            // 全角数字 / 字母
            first in '０'..'９' -> DIGIT
            first in 'Ａ'..'Ｚ' -> ((first.code - 0xFF21) + 'A'.code).toChar().toString()
            first in 'ａ'..'ｚ' -> ((first.code - 0xFF41) + 'A'.code).toChar().toString()
            else -> pinyinInitial(first)
        }
    }

    private fun pinyinInitial(char: Char): String {
        val text = char.toString()
        return try {
            var result = OTHER
            for (index in BOUNDARY_CHARS.indices) {
                if (collator.compare(text, BOUNDARY_CHARS[index].toString()) >= 0) {
                    result = BOUNDARY_LETTERS[index].toString()
                } else {
                    break
                }
            }
            result
        } catch (_: Exception) {
            OTHER
        }
    }
}
