package com.atlassian.prosemirror.transform

import assertk.assertThat
import assertk.assertions.isEqualTo
import kotlin.test.Test

data class Case(val from: Int, val to: Int, val bias: Int = 0, val lossy: Boolean = false)

fun testMapping(mapping: Mapping, vararg cases: Case) {
    val inverted = mapping.invert()
    for (case in cases) {
        with(case) {
            assertThat(mapping.map(from, bias)).isEqualTo(to)
            if (!lossy) {
                assertThat(inverted.map(to, bias)).isEqualTo(from)
            }
        }
    }
}

fun testDel(mapping: Mapping, pos: Int, side: Int, flags: String) {
    val r = mapping.mapResult(pos, side)
    var found = ""
    if (r.deleted) found += "d"
    if (r.deletedBefore) found += "b"
    if (r.deletedAfter) found += "a"
    if (r.deletedAcross) found += "x"
    assertThat(found).isEqualTo(flags)
}

fun mk(vararg args: List<Int>, mirror: Pair<Int, Int>? = null): Mapping {
    val mapping = Mapping()
    args.forEach { arg ->
        mapping.appendMap(StepMap(arg))
    }
    mirror?.let {
        mapping.setMirror(it.first, it.second)
    }
    return mapping
}

class MappingTest {
    @Test
    fun `can map through a single insertion`() = testMapping(
        mk(listOf(2, 0, 4)),
        Case(0, 0),
        Case(2, 6),
        Case(2, 2, -1),
        Case(3, 7)
    )

    @Test
    fun `can map through a single deletion`() = testMapping(
        mk(listOf(2, 4, 0)),
        Case(0, 0),
        Case(2, 2, -1),
        Case(3, 2, 1, true),
        Case(6, 2, 1),
        Case(6, 2, -1, true),
        Case(7, 3)
    )

    @Test
    fun `can map through a single replace`() = testMapping(
        mk(listOf(2, 4, 4)),
        Case(0, 0),
        Case(2, 2, 1),
        Case(4, 6, 1, true),
        Case(4, 2, -1, true),
        Case(6, 6, -1),
        Case(8, 8)
    )

    @Test
    fun `can map through a mirrorred delete-insert`() = testMapping(
        mk(listOf(2, 4, 0), listOf(2, 0, 4), mirror = Pair(0, 1)),
        Case(0, 0),
        Case(2, 2),
        Case(4, 4),
        Case(6, 6),
        Case(7, 7)
    )

    @Test
    fun `cap map through a mirrorred insert-delete`() = testMapping(
        mk(listOf(2, 0, 4), listOf(2, 4, 0), mirror = Pair(0, 1)),
        Case(0, 0),
        Case(2, 2),
        Case(3, 3)
    )

    @Test
    fun `can map through an delete-insert with an insert in between`() = testMapping(
        mk(listOf(2, 4, 0), listOf(1, 0, 1), listOf(3, 0, 4), mirror = Pair(0, 2)),
        Case(0, 0),
        Case(1, 2),
        Case(4, 5),
        Case(6, 7),
        Case(7, 8)
    )

    @Test
    fun `assigns the correct deleted flags when deletions happen before`() {
        testDel(mk(listOf(0, 2, 0)), 2, -1, "db")
        testDel(mk(listOf(0, 2, 0)), 2, 1, "b")
        testDel(mk(listOf(0, 2, 2)), 2, -1, "db")
        testDel(mk(listOf(0, 1, 0), listOf(0, 1, 0)), 2, -1, "db")
        testDel(mk(listOf(0, 1, 0)), 2, -1, "")
    }

    @Test
    fun `assigns the correct deleted flags when deletions happen after`() {
        testDel(mk(listOf(2, 2, 0)), 2, -1, "a")
        testDel(mk(listOf(2, 2, 0)), 2, 1, "da")
        testDel(mk(listOf(2, 2, 2)), 2, 1, "da")
        testDel(mk(listOf(2, 1, 0), listOf(2, 1, 0)), 2, 1, "da")
        testDel(mk(listOf(3, 2, 0)), 2, -1, "")
    }

    @Test
    fun `assigns the correct deleted flags when deletions happen across`() {
        testDel(mk(listOf(0, 4, 0)), 2, -1, "dbax")
        testDel(mk(listOf(0, 4, 0)), 2, 1, "dbax")
        testDel(mk(listOf(0, 4, 0)), 2, 1, "dbax")
        testDel(mk(listOf(0, 1, 0), listOf(4, 1, 0), listOf(0, 3, 0)), 2, 1, "dbax")
    }

    @Test
    fun `assigns the correct deleted flags when deletions happen around`() {
        testDel(mk(listOf(4, 1, 0), listOf(0, 1, 0)), 2, -1, "")
        testDel(mk(listOf(2, 1, 0), listOf(0, 2, 0)), 2, -1, "dba")
        testDel(mk(listOf(2, 1, 0), listOf(0, 1, 0)), 2, -1, "a")
        testDel(mk(listOf(3, 1, 0), listOf(0, 2, 0)), 2, -1, "db")
    }

    @Test
    fun `does not assign deleted flags for insertions`() {
        val insertion = StepMap(listOf(4, 0, 2))
        val invertedDeletion = StepMap(listOf(4, 2, 0)).invert()
        for (map in listOf(insertion, invertedDeletion)) {
            for (assoc in listOf(-1, 1)) {
                val result = map.mapResult(4, assoc)
                assertThat(result.pos).isEqualTo(if (assoc < 0) 4 else 6)
                assertThat(result.delInfo).isEqualTo(0)
                testDel(Mapping(listOf(map)), 4, assoc, "")
            }
        }
    }

    @Test
    fun `can slice a mapping`() {
        val mapping = mk(listOf(0, 0, 1), listOf(5, 2, 0), listOf(1, 0, 4))
        assertThat(mapping.slice(1, 2).map(2)).isEqualTo(2)
        assertThat(mapping.slice(0, 2).map(7)).isEqualTo(6)
        assertThat(mapping.slice(1, 3).map(10)).isEqualTo(12)
    }

    @Test
    fun `can append a sliced mapping`() {
        val mapping = mk(listOf(3, 1, 2))
        mapping.appendMapping(mk(listOf(0, 0, 1), listOf(5, 2, 0), listOf(1, 0, 4)).slice(1, 2))
        assertThat(mapping.maps.size).isEqualTo(2)
        assertThat(mapping.map(7)).isEqualTo(6)
    }

    @Test
    fun `preserves only internal mirrors when appending a sliced mapping`() {
        val source = mk(listOf(0, 0, 1), listOf(0, 1, 0), listOf(3, 2, 0), listOf(3, 0, 2))
        source.setMirror(0, 1)
        source.setMirror(2, 3)
        val mapping = mk(listOf(0, 0, 2), listOf(20, 1, 0))
        mapping.appendMapping(source.slice(1))
        assertThat(mapping.maps.size).isEqualTo(5)
        assertThat(mapping.getMirror(2)).isEqualTo(null)
        assertThat(mapping.getMirror(3)).isEqualTo(4)
        assertThat(mapping.getMirror(4)).isEqualTo(3)
        assertThat(mapping.map(2)).isEqualTo(3)
        testDel(mapping, 2, 1, "")
    }

    @Test
    fun `can invert a sliced mapping`() {
        val mapping = mk(listOf(0, 0, 1), listOf(5, 2, 0), listOf(1, 0, 4))
        assertThat(mapping.slice(1, 2).invert().map(10)).isEqualTo(12)
        assertThat(mapping.slice(0, 2).invert().map(10)).isEqualTo(11)
        assertThat(mapping.slice(1, 3).invert().map(10)).isEqualTo(8)
    }

    @Test
    fun `can append an inverted sliced mapping`() {
        val mapping = mk(listOf(0, 0, 2))
        mapping.appendMappingInverted(mk(listOf(0, 0, 1), listOf(5, 2, 0), listOf(1, 0, 4)).slice(1, 2))
        assertThat(mapping.maps.size).isEqualTo(2)
        assertThat(mapping.map(10)).isEqualTo(14)
    }

    @Test
    fun `preserves mirror positions when inverting a sliced mapping`() {
        val mapping = mk(listOf(0, 0, 5), listOf(10, 0, 3), listOf(10, 3, 0), listOf(20, 0, 1), mirror = 1 to 2)
        val inverted = mapping.slice(1, 3).invert()
        assertThat(inverted.maps.size).isEqualTo(2)
        assertThat(inverted.getMirror(0)).isEqualTo(1)
        assertThat(inverted.getMirror(1)).isEqualTo(0)
        assertThat(inverted.map(11)).isEqualTo(11)
        testDel(inverted, 11, 1, "")

        val appended = mk(listOf(0, 0, 2))
        appended.appendMappingInverted(mapping.slice(1, 3))
        assertThat(appended.getMirror(1)).isEqualTo(2)
        assertThat(appended.getMirror(2)).isEqualTo(1)
        assertThat(appended.map(9)).isEqualTo(11)
        testDel(appended, 9, 1, "")
    }

    @Test
    fun `excludes mirrors outside a slice when inverting`() {
        val mapping = mk(listOf(0, 0, 1), listOf(0, 1, 0), listOf(3, 1, 0), listOf(3, 0, 1))
        mapping.setMirror(0, 1)
        mapping.setMirror(2, 3)
        val inverted = mapping.slice(1, 3).invert()
        assertThat(inverted.maps.size).isEqualTo(2)
        assertThat(inverted.getMirror(0)).isEqualTo(null)
        assertThat(inverted.getMirror(1)).isEqualTo(null)
    }

    @Test
    fun `appending an empty slice does not change a mapping`() {
        val source = mk(listOf(0, 0, 1), listOf(5, 2, 0))
        val mapping = mk(listOf(3, 1, 2))
        mapping.appendMapping(source.slice(1, 1))
        mapping.appendMappingInverted(source.slice(1, 1))
        assertThat(mapping.maps.size).isEqualTo(1)
        assertThat(mapping.map(7)).isEqualTo(8)
        assertThat(source.slice(1, 1).invert().maps.size).isEqualTo(0)
    }

    @Test
    fun `appending to a slice does not mutate source maps or mirrors`() {
        val source = mk(listOf(2, 4, 0), listOf(2, 0, 4), listOf(8, 2, 0), mirror = 0 to 1)
        val slice = source.slice()
        slice.appendMap(StepMap(listOf(8, 0, 2)), 2)
        assertThat(source.maps.size).isEqualTo(3)
        assertThat(source.to).isEqualTo(3)
        assertThat(source.getMirror(2)).isEqualTo(null)
        assertThat(source.map(9)).isEqualTo(8)
        testDel(source, 9, 1, "dbax")
        assertThat(slice.getMirror(2)).isEqualTo(3)
        assertThat(slice.map(9)).isEqualTo(9)
        testDel(slice, 9, 1, "")
    }

    @Test
    fun `source mirror changes do not mutate an existing slice`() {
        val source = mk(listOf(2, 4, 0), listOf(2, 0, 4), listOf(8, 2, 0), listOf(8, 0, 2), mirror = 0 to 1)
        val slice = source.slice()
        source.setMirror(2, 3)
        assertThat(slice.getMirror(2)).isEqualTo(null)
        assertThat(slice.map(9)).isEqualTo(10)
        testDel(slice, 9, 1, "dbax")
        assertThat(source.map(9)).isEqualTo(9)
        testDel(source, 9, 1, "")
    }

    @Test
    fun `constructor owns its maps and mirror data`() {
        val maps = mutableListOf(StepMap(listOf(2, 4, 0)), StepMap(listOf(2, 0, 4)))
        val mirrors = mutableListOf(0, 1)
        val mapping = Mapping(maps, mirrors)
        maps.clear()
        mirrors.clear()
        assertThat(mapping.maps.size).isEqualTo(2)
        assertThat(mapping.getMirror(0)).isEqualTo(1)
        assertThat(mapping.map(4)).isEqualTo(4)
        testDel(mapping, 4, 1, "")
    }
}
