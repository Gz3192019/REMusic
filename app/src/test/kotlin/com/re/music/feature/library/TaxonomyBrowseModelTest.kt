package com.re.music.feature.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TaxonomyBrowseModelTest {

    private data class Entry(val name: String, val id: Int)

    @Test
    fun planGroupsWithPinnedFavoritesAndExactHeaderIndices() {
        val input = listOf(
            Entry("banana", 1),
            Entry("Apple", 2),
            Entry("2cool", 3),
            Entry("Cherry", 4),
            Entry("amy", 5),
            Entry("!!!", 6),
        )
        val plan = buildTaxonomyPlan(
            items = input,
            nameOf = { it.name },
            favoriteKeys = setOf("banana", "amy"),
            pinFavorites = true,
            sectionKeyOf = { name ->
                when (name.first().uppercaseChar()) {
                    in 'A'..'Z' -> name.first().uppercase()
                    in '0'..'9' -> "0"
                    else -> "#"
                }
            },
        )
        val labels = plan.sections.map { it.label }
        assertEquals(listOf("★", "0", "A", "C", "#"), labels)
        // 每个 anchor.cellIndex 必须精确等于对应 Header 在 cells 里的下标（grid scrollToItem 下标）
        for (anchor in plan.sections) {
            val header = plan.cells[anchor.cellIndex] as TaxonomyCell.Header
            assertEquals(anchor.label, header.label)
            val itemsOfSection = plan.cells.drop(anchor.cellIndex + 1)
                .takeWhile { it is TaxonomyCell.Item && it.label == anchor.label }
            assertEquals(anchor.itemCount, itemsOfSection.size)
        }
        val favHeader = plan.cells.first() as TaxonomyCell.Header
        assertEquals("★", favHeader.label)
        val favNames = (plan.cells[1] as TaxonomyCell.Item<Entry>).value.name
        assertEquals("amy", favNames)
    }

    @Test
    fun emptyAndSingleSectionPlan() {
        val empty = buildTaxonomyPlan(emptyList<Entry>(), { it.name })
        assertTrue(empty.cells.isEmpty() && empty.sections.isEmpty())
        val one = buildTaxonomyPlan(listOf(Entry("zzz", 1)), { it.name }, sectionKeyOf = { "Z" })
        assertEquals(2, one.cells.size) // 1 header + 1 item
        assertEquals(0, one.sections.single().cellIndex)
    }

    @Test
    fun columnCountRespectsPreferenceAndWidensOnLargeScreens() {
        assertEquals(2, taxonomyColumnCount(2, 390f))
        assertEquals(3, taxonomyColumnCount(3, 390f))
        assertEquals(4, taxonomyColumnCount(4, 390f))
        val wide = taxonomyColumnCount(2, 1200f)
        assertTrue(wide > 2 && wide <= 8)
        assertEquals(2, taxonomyColumnCount(0, 390f)) // 偏好夹取下限 2
    }

    @Test
    fun favoriteToggleRoundTripAndCap() {
        val raw = ""
        var list = decodeArtistFavorites(raw)
        val (l1, on1) = toggledArtistFavorites(list, " 周杰伦 ", 100L)
        assertTrue(on1)
        val (l2, on2) = toggledArtistFavorites(l1, "周杰伦", 200L)
        assertFalse(on2)
        assertTrue(l2.isEmpty())

        // 编码/解码对含特殊空白、换行的名字做清洗且键唯一
        val (withTricky, added) = toggledArtistFavorites(emptyList(), "AC/DC", 12345L)
        assertTrue(added)
        val encoded = encodeArtistFavorites(withTricky)
        val decoded = decodeArtistFavorites(encoded)
        assertEquals(1, decoded.size)
        assertEquals("ac/dc", decoded[0].key)
        assertEquals("AC/DC", decoded[0].displayName)
        assertEquals(12345L, decoded[0].addedAtMs)

        // 上限淘汰最旧项
        var capped = listOf(ArtistFavoriteRecord("old", "Old", 1L))
        repeat(5) { i ->
            capped = toggledArtistFavorites(capped, "artist$i", (i + 2).toLong(), maxEntries = 5).first
        }
        assertEquals(5, capped.size)
        assertFalse(capped.any { it.key == "old" })
    }
}
