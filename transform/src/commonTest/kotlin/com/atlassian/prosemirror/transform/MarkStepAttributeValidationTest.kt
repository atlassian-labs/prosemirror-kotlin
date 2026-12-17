package com.atlassian.prosemirror.transform

import com.atlassian.prosemirror.model.Schema
import com.atlassian.prosemirror.model.SchemaSpec
import com.atlassian.prosemirror.testbuilder.AttributeSpecImpl
import com.atlassian.prosemirror.testbuilder.MarkSpecImpl
import com.atlassian.prosemirror.testbuilder.NodeSpecImpl
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

class MarkStepAttributeValidationTest {
    @Test
    fun `recovered marks match across document parsing and add and remove steps`() {
        val schema = Schema(
            SchemaSpec(
                nodes = mapOf(
                    "doc" to NodeSpecImpl(content = "paragraph+"),
                    "paragraph" to NodeSpecImpl(content = "text*"),
                    "text" to NodeSpecImpl()
                ),
                marks = mapOf(
                    "reference" to MarkSpecImpl(attrs = mapOf("key" to AttributeSpecImpl())),
                    "unsupportedMark" to MarkSpecImpl()
                ),
                unknownMarkAttrs = { name, attrs -> attrs.orEmpty() + ("originalType" to name) }
            )
        )
        val mark = """{"type":"reference"}"""
        val original = schema.nodeFromJSON(
            json(
                """
                {"type":"doc","content":[
                    {"type":"paragraph","content":[{"type":"text","text":"x","marks":[$mark]}]}
                ]}
                """
            )
        )

        AddMarkStep
        RemoveMarkStep
        fun parseStep(type: String): Step {
            val input = json("""{"stepType":"$type","from":1,"to":2,"mark":$mark}""")
            return assertNotNull(Step.fromJSON(schema, input))
        }

        val parsedMark = original.firstChild!!.firstChild!!.marks.single()
        assertEquals("unsupportedMark", parsedMark.type.name)
        val removed = assertNotNull(parseStep("removeMark").apply(original).doc)
        assertEquals(emptyList(), removed.firstChild!!.firstChild!!.marks)
        assertEquals(original, parseStep("addMark").apply(removed).doc)
    }

    private fun json(value: String) = Json.parseToJsonElement(value).jsonObject
}
