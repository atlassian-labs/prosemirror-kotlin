package com.atlassian.prosemirror.state

import assertk.assertThat
import assertk.assertions.isEqualTo
import com.atlassian.prosemirror.testbuilder.PMNodeBuilder
import com.atlassian.prosemirror.testbuilder.PMNodeBuilder.Companion.doc
import com.atlassian.prosemirror.testbuilder.schema
import kotlin.test.BeforeTest
import kotlin.test.Test

class StateTest {
    @BeforeTest
    fun beforeTest() {
        PMNodeBuilder.clean()
    }

    @Test
    fun `creates a default doc`() {
        val state = PMEditorState.create(EditorStateConfigImpl(schema = schema))
        assertThat(state.doc).isEqualTo(doc { p { } })
    }

    @Test
    fun `creates a default selection`() {
        val state = PMEditorState.create(EditorStateConfigImpl(doc = doc { p { +"foo" } }))
        assertThat(state.selection.from).isEqualTo(1)
        assertThat(state.selection.to).isEqualTo(1)
    }

    @Test
    fun `applies transform transactions`() {
        val state = PMEditorState.create(EditorStateConfigImpl(schema = schema))
        val newState = state.apply(state.tr.insertText("hi"))
        assertThat(state.doc).isEqualTo(doc { p {} })
        assertThat(newState.doc).isEqualTo(doc { p { +"hi" } })
        assertThat(newState.selection.from).isEqualTo(3)
    }

    @Test
    fun `applies set doc transaction`() {
        val state = PMEditorState.create(EditorStateConfigImpl(schema = schema))
        val docToReplace = doc { p { +"test content" } }
        val newState = with(state) {
            apply(
                tr.apply {
                    replaceWith(0, this.doc.nodeSize - 2, docToReplace)
                }
            )
        }
        assertThat(newState.doc).isEqualTo(docToReplace)
    }

    @Test
    fun `applies replace doc transaction4`() {
        val state = PMEditorState.create(EditorStateConfigImpl(schema = schema))
        state.doc = doc { p { +"test content" } }
        val docToReplace = doc { p { +"fixed content" } }
        val newState = with(state) {
            apply(
                tr.apply {
                    replaceWith(0, this.doc.nodeSize - 2, docToReplace)
                }
            )
        }
        assertThat(newState.doc).isEqualTo(docToReplace)
    }

    @Test
    fun `removing a stored mark type preserves other explicit marks`() {
        val strong = schema.mark("strong")
        val em = schema.mark("em")
        val state = PMEditorState.create(
            EditorStateConfigImpl(schema = schema, storedMarks = listOf(em, strong))
        )
        val newState = state.apply(state.tr.removeStoredMark(em.type))
        assertThat(newState.storedMarks).isEqualTo(listOf(strong))
        assertThat(newState.apply(newState.tr.insertText("x")).doc).isEqualTo(doc { p { strong { +"x" } } })
    }

    @Test
    fun `removing a stored mark type uses marks at the cursor`() {
        val document = doc { p { strong { em { +"f<a>oo" } } } }
        val state = PMEditorState.create(EditorStateConfigImpl(doc = document, selection = selFor(document)))
        val newState = state.apply(state.tr.removeStoredMark(schema.marks["em"]!!))
        assertThat(newState.storedMarks).isEqualTo(listOf(schema.mark("strong")))
        assertThat(newState.apply(newState.tr.insertText("x")).doc).isEqualTo(
            doc {
                p {
                    strong {
                        em { +"f" }
                        +"x"
                        em { +"oo" }
                    }
                }
            }
        )
    }

    @Test
    fun `supports specifying and persisting storedMarks`() {
        val state = PMEditorState.create(
            EditorStateConfigImpl(
                doc = doc { p { +"ok" } },
                storedMarks = listOf(schema.mark("em"))
            )
        )
        assertThat(state.storedMarks!!.size).isEqualTo(1)
        val copy = PMEditorState.fromJSON(EditorStateConfigImpl(schema = schema), state.toJSON())
        assertThat(copy.storedMarks!!.size).isEqualTo(1)
    }
}
