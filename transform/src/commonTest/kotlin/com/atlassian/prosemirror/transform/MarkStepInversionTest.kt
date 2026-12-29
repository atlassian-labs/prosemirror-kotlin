package com.atlassian.prosemirror.transform

import com.atlassian.prosemirror.model.Node
import com.atlassian.prosemirror.testbuilder.schema
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlinx.serialization.json.jsonPrimitive

class MarkStepInversionTest {
    private fun paragraphDoc(vararg children: Node): Node {
        return schema.node(
            "doc",
            null,
            schema.node("paragraph", null, children.toList())
        )
    }

    private fun roundTrip(step: Step): Step {
        return assertNotNull(Step.fromJSON(schema, step.toJSON()))
    }

    @Test
    fun `mapped add mark inverse restores an exclusive mark and round trips composite JSON`() {
        val oldLink = schema.mark("link", mapOf("href" to "/old"))
        val newLink = schema.mark("link", mapOf("href" to "/new"))
        val original = paragraphDoc(schema.text("abc", listOf(oldLink)))
        val concurrent = Transform(original).insert(1, schema.text("x"))
        val mapped = assertNotNull(AddMarkStep(1, 4, newLink).map(concurrent.mapping))
        val changed = assertNotNull(mapped.apply(concurrent.doc).doc)

        val inverse = mapped.invert(concurrent.doc)

        assertIs<MarkSetStep>(inverse)
        assertEquals("markSet", inverse.toJSON()["stepType"]?.jsonPrimitive?.content)
        assertEquals(concurrent.doc, inverse.apply(changed).doc)
        assertEquals(concurrent.doc, roundTrip(inverse).apply(changed).doc)
    }

    @Test
    fun `add mark inverse preserves parts that already had the mark`() {
        val strong = schema.mark("strong")
        val original = paragraphDoc(
            schema.text("ab", listOf(strong)),
            schema.text("cd")
        )
        val step = AddMarkStep(1, 5, strong)
        val changed = assertNotNull(step.apply(original).doc)

        assertEquals(original, step.invert(original).apply(changed).doc)
    }

    @Test
    fun `remove mark inverse restores only parts that originally had the mark`() {
        val emphasis = schema.mark("em")
        val original = paragraphDoc(
            schema.text("ab", listOf(emphasis)),
            schema.text("cd")
        )
        val step = RemoveMarkStep(1, 5, emphasis)
        val changed = assertNotNull(step.apply(original).doc)

        assertEquals(original, step.invert(original).apply(changed).doc)
    }

    @Test
    fun `empty mark set inverse round trips as a no-op`() {
        val strong = schema.mark("strong")
        val original = paragraphDoc(schema.text("abc", listOf(strong)))
        val step = AddMarkStep(1, 4, strong)
        val inverse = step.invert(original)

        assertIs<MarkSetStep>(inverse)
        assertEquals(0, inverse.steps.size)
        assertEquals(original, roundTrip(inverse).apply(original).doc)
    }

    @Test
    fun `single mark inverse round trips without a composite wrapper`() {
        val emphasis = schema.mark("em")
        val original = paragraphDoc(schema.text("abc", listOf(emphasis)))
        val step = RemoveMarkStep(1, 4, emphasis)
        val changed = assertNotNull(step.apply(original).doc)
        val inverse = step.invert(original)

        assertIs<AddMarkStep>(inverse)
        assertEquals(original, roundTrip(inverse).apply(changed).doc)
    }
}
