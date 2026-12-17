package com.atlassian.prosemirror.model

import com.atlassian.prosemirror.testbuilder.AttributeSpecImpl
import com.atlassian.prosemirror.testbuilder.MarkSpecImpl
import com.atlassian.prosemirror.testbuilder.NodeSpecImpl
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

class JsonAttributeValidationTest {
    private val sourceAttrs = mapOf(
        "sourceType" to AttributeSpecImpl(default = null),
        "sourceAttrs" to AttributeSpecImpl(default = null)
    )

    private val spec = SchemaSpec(
        nodes = mapOf(
            "doc" to NodeSpecImpl(content = "block+"),
            "paragraph" to NodeSpecImpl(content = "inline*", group = "block"),
            "text" to NodeSpecImpl(group = "inline"),
            "card" to NodeSpecImpl(
                content = "paragraph*",
                group = "block",
                attrs = mapOf("key" to AttributeSpecImpl("", validateString = "String"))
            ),
            "badge" to NodeSpecImpl(
                inline = true,
                group = "inline",
                attrs = mapOf("label" to AttributeSpecImpl(null, hasDefault = false, validateString = "String|null"))
            ),
            "unsupportedBlock" to NodeSpecImpl(content = "paragraph*", group = "block", attrs = sourceAttrs),
            "unsupportedInline" to NodeSpecImpl(inline = true, group = "inline", attrs = sourceAttrs),
            "fallbackCard" to NodeSpecImpl(content = "paragraph*", group = "block", attrs = sourceAttrs)
        ),
        marks = mapOf(
            "reference" to MarkSpecImpl(
                attrs = mapOf(
                    "id" to AttributeSpecImpl("", validateString = "String"),
                    "kind" to AttributeSpecImpl(
                        "link",
                        hasDefault = true,
                        validateFunction = { require(it == "link") }
                    ),
                    "target" to AttributeSpecImpl(default = null, validateString = "String|null")
                )
            ),
            "opaque" to MarkSpecImpl(attrs = sourceAttrs)
        ),
        unsupportedMark = "opaque",
        unknownNodeAttrs = { name, attrs -> mapOf("sourceType" to name, "sourceAttrs" to attrs) },
        unknownMarkAttrs = { name, attrs -> mapOf("sourceType" to name, "sourceAttrs" to attrs) }
    )

    private fun json(value: String) = Json.parseToJsonElement(value).jsonObject

    @Test
    fun `missing null and invalid mark attributes use the configured fallback before creation`() {
        val schema = Schema(spec)
        val reference = schema.marks.getValue("reference")
        assertEquals("", reference.create().attrs["id"])
        reference.creator = object : MarkCreator<Mark> {
            override fun create(type: MarkType, attrs: Attrs): Mark = error("Invalid input reached the creator")
        }

        val invalidInputs = listOf(
            """{"type":"reference"}""" to null,
            """{"type":"reference","attrs":{}}""" to emptyMap(),
            """{"type":"reference","attrs":{"kind":"link"}}""" to mapOf("kind" to "link"),
            """{"type":"reference","attrs":{"id":null,"kind":"link"}}""" to mapOf("id" to null, "kind" to "link"),
            """{"type":"reference","attrs":{"id":123,"kind":"link"}}""" to mapOf("id" to 123, "kind" to "link"),
            """{"type":"reference","attrs":{"id":"123"}}""" to mapOf("id" to "123"),
            """{"type":"reference","attrs":{"id":"123","kind":"other"}}""" to
                mapOf("id" to "123", "kind" to "other"),
            """{"type":"reference","attrs":[]}""" to null
        )
        invalidInputs.forEach { (input, attrs) ->
            val mark = schema.markFromJSON(json(input), check = true)
            assertEquals("opaque", mark.type.name)
            assertEquals(mapOf("sourceType" to "reference", "sourceAttrs" to attrs), mark.attrs)
        }
    }

    @Test
    fun `supplied values keep their JSON type and unfamiliar keys survive tolerant parsing`() {
        val schema = Schema(spec)
        val mark = schema.markFromJSON(
            json("""{"type":"reference","attrs":{"id":"123","kind":"link","future":true}}""")
        )
        assertEquals("reference", mark.type.name)
        assertEquals(mapOf("id" to "123", "kind" to "link", "future" to true), mark.attrs)
    }

    @Test
    fun `a required nullable attribute can be null but must be present`() {
        val schema = Schema(spec)
        val omitted = schema.nodeFromJSON(json("""{"type":"badge","attrs":{}}"""))
        val explicitNull = schema.nodeFromJSON(json("""{"type":"badge","attrs":{"label":null}}"""))
        assertEquals("unsupportedInline", omitted.type.name)
        assertEquals("badge", explicitNull.type.name)
        assertEquals(mapOf("label" to null), explicitNull.attrs)
    }

    @Test
    fun `a known block with invalid attributes stays a block and retains its attributes and ID`() {
        val schema = Schema(spec)
        val omitted = schema.nodeFromJSON(json("""{"type":"card"}"""))
        assertEquals("unsupportedBlock", omitted.type.name)
        assertEquals(mapOf("sourceType" to "card", "sourceAttrs" to null), omitted.attrs)

        val node = schema.nodeFromJSON(json("""{"type":"card","id":"card-1","attrs":{"key":false}}"""), withId = true)
        assertEquals("unsupportedBlock", node.type.name)
        assertEquals(mapOf("sourceType" to "card", "sourceAttrs" to mapOf("key" to false)), node.attrs)
        assertEquals(NodeId("card-1"), node.nodeId)
    }

    @Test
    fun `node creator validation uses the per-call fallback with its original content`() {
        val schema = Schema(spec.copy(unknownNodeFallback = { _, _ -> "unsupportedBlock" }))
        schema.nodes.getValue("card").creator = object : NodeCreator<Node> {
            override fun create(type: NodeType, attrs: Attrs, content: Fragment?, marks: List<Mark>): Node {
                if (attrs["key"] == "external") throw InvalidAttributesError("Unsupported source")
                return Node(type, attrs, content, marks)
            }
        }
        val input = json("""{"type":"card","attrs":{"key":"external"},"content":[{"type":"paragraph"}]}""")
        val node = schema.nodeFromJSON(input, unknownNodeFallback = { name, content ->
            assertEquals("card", name)
            assertEquals(1, content?.size)
            "fallbackCard"
        })
        assertEquals("fallbackCard", node.type.name)
        assertEquals("paragraph", node.firstChild?.type?.name)
        assertEquals(mapOf("key" to "external"), node.attrs["sourceAttrs"])
    }

    @Test
    fun `mark creator validates supplied attributes without instantiating a mark with defaults first`() {
        val schema = Schema(spec)
        val type = schema.marks.getValue("reference")
        type.creator = object : MarkCreator<Mark> {
            override fun create(type: MarkType, attrs: Attrs): Mark {
                if (attrs["id"] != attrs["target"]) throw InvalidAttributesError("Reference and target must match")
                return Mark(type, attrs)
            }
        }
        val valid = schema.markFromJSON(
            json("""{"type":"reference","attrs":{"id":"a","kind":"link","target":"a"}}""")
        )
        val invalid = schema.markFromJSON(
            json("""{"type":"reference","id":"mark-1","attrs":{"id":"a","kind":"link"}}"""),
            withId = true
        )
        assertSame(type, valid.type)
        assertEquals("opaque", invalid.type.name)
        assertEquals(MarkId("mark-1"), invalid.markId)
        assertFailsWith<InvalidAttributesError> { type.create(mapOf("id" to "a")) }
    }

    @Test
    fun `fallback creator errors are propagated without attempting recovery again`() {
        val schema = Schema(spec)
        val failure = InvalidAttributesError("Fallback creator rejected attributes")
        schema.marks.getValue("opaque").creator = object : MarkCreator<Mark> {
            override fun create(type: MarkType, attrs: Attrs): Mark = throw failure
        }
        val thrown = assertFailsWith<InvalidAttributesError> {
            schema.markFromJSON(json("""{"type":"reference"}"""))
        }
        assertSame(failure, thrown)
    }
}
