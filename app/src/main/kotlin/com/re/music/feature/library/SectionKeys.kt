package com.re.music.feature.library

import java.text.Collator
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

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
 *
 * v-1.0.44：这里原来是纯无状态实现，但调用方把 [of] 放进了排序比较器，
 * 于是同一个首字在一次排序里被重算 O(N log N) 次、每次最多 24 次 Collator 比较。
 * 现在做两件事：首字 → 分组键的结果做有上限的缓存；分组顺序的查表从
 * `order.indexOf`（线性扫 28 项）改成 Map。
 */
object SectionKeys {

    const val DIGIT = "0"
    const val OTHER = "#"

    /** 分组展示顺序：数字 → A..Z → 其它。 */
    val order: List<String> = listOf(DIGIT) + ('A'..'Z').map(Char::toString) + listOf(OTHER)

    /** 分组键 → 展示序号；不在表里的键排到最后（与原 `if (index < 0) order.size` 等价）。 */
    private val rankOf: Map<String, Int> = order.withIndex().associate { it.value to it.index }

    /** 缓存上限：汉字常用首字远不到这个数，满了就整表清空重来，不做逐条淘汰。 */
    private const val PINYIN_CACHE_LIMIT = 4096

    // 拼音首字母的边界字：每个字母取一个「该字母里最小的字」
    private const val BOUNDARY_CHARS = "啊芭擦搭蛾发噶哈击喀垃妈拿哦啪期然撒塌挖昔压匝"
    private const val BOUNDARY_LETTERS = "ABCDEFGHJKLMNOPQRSTWXYZ"

    private val collator: Collator = Collator.getInstance(Locale.CHINA).apply {
        strength = Collator.PRIMARY
    }

    /** 首字 → 分组键。只缓存走拼音分支的字（其余分支是纯字符运算，没有缓存价值）。 */
    private val pinyinCache = ConcurrentHashMap<Char, String>()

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

    /** 分组键在展示顺序里的序号，越小越靠前。 */
    fun rank(key: String): Int = rankOf[key] ?: order.size

    private fun pinyinInitial(char: Char): String {
        pinyinCache[char]?.let { return it }
        val computed = computePinyinInitial(char)
        if (pinyinCache.size >= PINYIN_CACHE_LIMIT) pinyinCache.clear()
        pinyinCache[char] = computed
        return computed
    }

    private fun computePinyinInitial(char: Char): String {
        val text = char.toString()
        return try {
            var result = OTHER
            // Collator 不是线程安全的：扫描、歌词加载、排序可能同时在用同一把实例。
            // 缓存未命中时才进来，锁的争用概率很低，但不能不锁。
            synchronized(collator) {
                for (index in BOUNDARY_CHARS.indices) {
                    if (collator.compare(text, BOUNDARY_CHARS[index].toString()) >= 0) {
                        result = BOUNDARY_LETTERS[index].toString()
                    } else {
                        break
                    }
                }
            }
            result
        } catch (_: Exception) {
            OTHER
        }
    }
}
