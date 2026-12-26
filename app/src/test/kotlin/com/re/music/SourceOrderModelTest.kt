package com.re.music

import com.re.music.data.online.Source
import com.re.music.data.online.SourceOrderModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceOrderModelTest {
    private val base = listOf(Source.KUWO, Source.KUGOU, Source.NETEASE, Source.QQ, Source.MIGU)

    @Test
    fun moveToFrontAndEnd() {
        val movedFront = SourceOrderModel.move(base, 3, 0)
        assertEquals(listOf(Source.QQ, Source.KUWO, Source.KUGOU, Source.NETEASE, Source.MIGU), movedFront)
        assertEquals(Source.QQ, movedFront.first())

        val movedEnd = SourceOrderModel.move(base, 0, 4)
        assertEquals(Source.KUWO, movedEnd.last())
        assertEquals(5, movedEnd.size)
    }

    @Test
    fun moveBySlotDeltaClampsToBounds() {
        assertEquals(Source.KUGOU, SourceOrderModel.moveBySlotDelta(base, 1, -5).first())
        assertEquals(Source.NETEASE, SourceOrderModel.moveBySlotDelta(base, 2, 10).last())
        assertEquals(base, SourceOrderModel.moveBySlotDelta(base, 2, 0))
    }

    @Test
    fun invalidIndicesReturnUnchangedCopy() {
        assertEquals(base, SourceOrderModel.move(base, -1, 2))
        assertEquals(base, SourceOrderModel.move(base, 0, 99))
        val copy = SourceOrderModel.move(base, 2, 2)
        assertTrue(copy !== base)
        assertEquals(base, copy)
    }
}
