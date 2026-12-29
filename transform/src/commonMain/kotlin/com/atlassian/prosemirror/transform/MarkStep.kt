package com.atlassian.prosemirror.transform

import com.atlassian.prosemirror.model.Fragment
import com.atlassian.prosemirror.model.Mark
import com.atlassian.prosemirror.model.Node
import com.atlassian.prosemirror.model.RangeError
import com.atlassian.prosemirror.model.Schema
import com.atlassian.prosemirror.model.Slice
import kotlin.math.max
import kotlin.math.min
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

fun mapFragment(fragment: Fragment, f: (child: Node, parent: Node, i: Int) -> Node, parent: Node): Fragment {
    val mapped = mutableListOf<Node>()
    for (i in 0 until fragment.childCount) {
        var child = fragment.child(i)
        if (child.content.size != 0) child = child.copy(mapFragment(child.content, f, child))
        if (child.isInline) child = f(child, parent, i)
        mapped.add(child)
    }
    return Fragment.fromArray(mapped)
}

// Add a mark to all inline content between two positions.
class AddMarkStep(
    // Create a mark step.
    // The start of the marked range.
    override val from: Int,
    // The end of the marked range.
    override var to: Int,
    // The mark to add.
    val mark: Mark
) : Step() {

    override fun apply(doc: Node): StepResult {
        val oldSlice = doc.slice(this.from, this.to)
        val resolvedFrom = doc.resolve(this.from)
        val nodeParent = resolvedFrom.node(resolvedFrom.sharedDepth(this.to))
        val slice = Slice(
            mapFragment(oldSlice.content, { node: Node, parent: Node, i: Int ->
                if (!node.isAtom || !parent.type.allowsMarkType(this.mark.type)) {
                    node
                } else {
                    node.mark(this.mark.addToSet(node.marks))
                }
            }, nodeParent),
            oldSlice.openStart,
            oldSlice.openEnd
        )
        return StepResult.fromReplace(doc, this.from, this.to, slice)
    }

    override fun invert(doc: Node): Step {
        val steps = mutableListOf<Step>()
        doc.nodesBetween(this.from, this.to, { node, pos, _, _ ->
            if (node.isInline && node.isAtom) {
                val added = this.mark.addToSet(node.marks)
                if (!Mark.sameSet(added, node.marks)) {
                    val from = max(this.from, pos)
                    val to = min(this.to, pos + node.nodeSize)
                    pushMarkStep(false, from, to, this.mark, steps)
                    node.marks.forEach { mark ->
                        if (!mark.isInSet(added)) pushMarkStep(true, from, to, mark, steps)
                    }
                }
            }
            true
        })
        return steps.singleOrNull() ?: MarkSetStep(steps)
    }

    override fun map(mapping: Mappable): Step? {
        val from = mapping.map(this.from, 1)
        val to = mapping.map(this.to, -1)
        if (from >= to) return null
        return AddMarkStep(from, to, this.mark)
    }

    @Suppress("ComplexCondition")
    override fun merge(other: Step): Step? {
        return if (other is AddMarkStep &&
            other.mark == this.mark &&
            this.from <= other.to &&
            this.to >= other.from
        ) {
            AddMarkStep(
                min(this.from, other.from),
                max(this.to, other.to),
                this.mark
            )
        } else {
            null
        }
    }

    override fun toJSON(): JsonObject {
        return buildJsonObject {
            put("stepType", "addMark")
            put("mark", mark.toJSON())
            put("from", from)
            put("to", to)
        }
    }

    companion object : StepJsonParser<AddMarkStep> {
        init {
            MarkSetStep
            jsonID("addMark", this)
        }

        override fun fromJSON(schema: Schema, json: JsonObject): AddMarkStep {
            val from: Int? = json["from"]?.jsonPrimitive?.int
            val to: Int? = json["to"]?.jsonPrimitive?.int
            if (from == null || to == null) {
                throw RangeError("Invalid input for AddMarkStep.fromJSON")
            }
            return AddMarkStep(from, to, schema.markFromJSON(json["mark"]?.jsonObject))
        }
    }
}

// Remove a mark from all inline content between two positions.
class RemoveMarkStep(
    // Create a mark-removing step.
    // The start of the unmarked range.
    override val from: Int,
    // The end of the unmarked range.
    override var to: Int,
    // The mark to remove.
    val mark: Mark
) : Step() {

    override fun apply(doc: Node): StepResult {
        val oldSlice = doc.slice(this.from, this.to)
        val slice = Slice(
            mapFragment(oldSlice.content, { node: Node, parent: Node, i: Int ->
                node.mark(this.mark.removeFromSet(node.marks))
            }, doc),
            oldSlice.openStart,
            oldSlice.openEnd
        )
        return StepResult.fromReplace(doc, this.from, this.to, slice)
    }

    override fun invert(doc: Node): Step {
        val steps = mutableListOf<Step>()
        doc.nodesBetween(this.from, this.to, { node, pos, _, _ ->
            if (node.isInline && node.isAtom && this.mark.isInSet(node.marks)) {
                pushMarkStep(
                    true,
                    max(this.from, pos),
                    min(this.to, pos + node.nodeSize),
                    this.mark,
                    steps
                )
            }
            true
        })
        return steps.singleOrNull() ?: MarkSetStep(steps)
    }

    override fun map(mapping: Mappable): Step? {
        val from = mapping.map(this.from, 1)
        val to = mapping.map(this.to, -1)
        if (from >= to) return null
        return RemoveMarkStep(from, to, this.mark)
    }

    @Suppress("ComplexCondition")
    override fun merge(other: Step): Step? {
        return if (other is RemoveMarkStep &&
            other.mark == this.mark &&
            this.from <= other.to && this.to >= other.from
        ) {
            RemoveMarkStep(min(this.from, other.from), max(this.to, other.to), this.mark)
        } else {
            null
        }
    }

    override fun toJSON() = buildJsonObject {
        put("stepType", "removeMark")
        put("mark", mark.toJSON())
        put("from", from)
        put("to", to)
    }

    companion object : StepJsonParser<RemoveMarkStep> {
        init {
            MarkSetStep
            jsonID("removeMark", this)
        }

        override fun fromJSON(schema: Schema, json: JsonObject): RemoveMarkStep {
            val from = json.get("from")?.jsonPrimitive?.intOrNull
            val to = json.get("to")?.jsonPrimitive?.intOrNull
            if (from == null || to == null) {
                throw RangeError("Invalid input for RemoveMarkStep.fromJSON")
            }
            return RemoveMarkStep(from, to, schema.markFromJSON(json["mark"]?.jsonObject))
        }
    }
}

internal fun pushMarkStep(add: Boolean, from: Int, to: Int, mark: Mark, target: MutableList<Step>) {
    val last = target.lastOrNull()
    val canMerge = last != null &&
        last.to == from &&
        when {
            add && last is AddMarkStep -> last.mark == mark
            !add && last is RemoveMarkStep -> last.mark == mark
            else -> false
        }
    if (canMerge) {
        val previous = checkNotNull(last)
        target[target.lastIndex] = if (add) {
            AddMarkStep(previous.from, to, mark)
        } else {
            RemoveMarkStep(previous.from, to, mark)
        }
    } else {
        target.add(if (add) AddMarkStep(from, to, mark) else RemoveMarkStep(from, to, mark))
    }
}

internal class MarkSetStep(val steps: List<Step>) : Step() {
    init {
        require(steps.all { it is AddMarkStep || it is RemoveMarkStep })
    }

    // The JavaScript Step API has no range properties. Use the bounding range so Kotlin consumers
    // that inspect generic steps still receive meaningful positions. An empty set is a no-op at 0.
    override val from: Int = steps.minOfOrNull { it.from } ?: 0
    override val to: Int = steps.maxOfOrNull { it.to } ?: 0

    override fun apply(doc: Node): StepResult {
        var current = doc
        steps.forEach { step ->
            val result = step.apply(current)
            current = result.doc ?: return result
        }
        return StepResult.ok(current)
    }

    override fun invert(doc: Node): Step {
        val inverted = mutableListOf<Step>()
        steps.forEach { step ->
            val inverse = step.invert(doc)
            if (inverse is MarkSetStep) {
                inverted.addAll(inverse.steps)
            } else {
                inverted.add(inverse)
            }
        }
        return MarkSetStep(inverted)
    }

    override fun map(mapping: Mappable): Step? {
        val mapped = steps.mapNotNull { it.map(mapping) }
        return if (mapped.isEmpty()) null else MarkSetStep(mapped)
    }

    override fun toJSON() = buildJsonObject {
        put("stepType", "markSet")
        put("steps", buildJsonArray { steps.forEach { add(it.toJSON()) } })
    }

    companion object : StepJsonParser<MarkSetStep> {
        init {
            jsonID("markSet", this)
        }

        override fun fromJSON(schema: Schema, json: JsonObject): MarkSetStep {
            val stepJson = json["steps"]?.jsonArray
                ?: throw RangeError("Invalid JSON for MarkSetStep")
            val steps = stepJson.map { element ->
                val objectValue = element.jsonObject
                val stepType = objectValue["stepType"]?.jsonPrimitive?.contentOrNull
                if (stepType != "addMark" && stepType != "removeMark") {
                    throw RangeError("Invalid JSON for MarkSetStep")
                }
                val step = Step.fromJSON(schema, objectValue)
                if (step !is AddMarkStep && step !is RemoveMarkStep) {
                    throw RangeError("Invalid JSON for MarkSetStep")
                }
                step
            }
            return MarkSetStep(steps)
        }
    }
}

// Add a mark to a specific node.
class AddNodeMarkStep(
    // The position of the target node.
    val pos: Int,
    // The mark to add.
    val mark: Mark
) : Step() {
    override val from: Int
        get() = 0
    override val to: Int
        get() = 0

    override fun apply(doc: Node): StepResult {
        val node = doc.nodeAt(pos) ?: return StepResult.fail("No node at mark step's position")
        val updated = node.type.create(node.attrs, null as Fragment?, mark.addToSet(node.marks))
        return StepResult.fromReplace(
            doc,
            pos,
            pos + 1,
            Slice(Fragment.from(updated), 0, if (node.isLeaf) 0 else 1)
        )
    }

    override fun invert(doc: Node): Step {
        val node = doc.nodeAt(pos)
        if (node != null) {
            val newSet = mark.addToSet(node.marks)
            if (newSet.size == node.marks.size) {
                for (i in node.marks.indices) {
                    if (!node.marks[i].isInSet(newSet)) {
                        return AddNodeMarkStep(pos, node.marks[i])
                    }
                }
                return AddNodeMarkStep(pos, mark)
            }
        }
        return RemoveNodeMarkStep(pos, mark)
    }

    override fun map(mapping: Mappable): Step? {
        val pos = mapping.mapResult(this.pos, 1)
        return if (pos.deletedAfter) null else AddNodeMarkStep(pos.pos, this.mark)
    }

    override fun toJSON() = buildJsonObject {
        put("stepType", "addNodeMark")
        put("pos", pos)
        put("mark", mark.toJSON())
    }

    companion object : StepJsonParser<AddNodeMarkStep> {
        init {
            jsonID("addNodeMark", this)
        }

        override fun fromJSON(schema: Schema, json: JsonObject): AddNodeMarkStep {
            val pos = json.get("pos")?.jsonPrimitive?.intOrNull
                ?: throw RangeError("Invalid input for AddNodeMarkStep.fromJSON")
            return AddNodeMarkStep(pos, schema.markFromJSON(json["mark"]?.jsonObject))
        }
    }
}

// Remove a mark from a specific node.
class RemoveNodeMarkStep(
    // The position of the target node.
    val pos: Int,
    // The mark to remove.
    val mark: Mark
) : Step() {
    override val from: Int
        get() = 0
    override val to: Int
        get() = 0

    override fun apply(doc: Node): StepResult {
        val node = doc.nodeAt(pos) ?: return StepResult.fail("No node at mark step's position")
        val updated = node.type.create(node.attrs, null as Fragment?, mark.removeFromSet(node.marks))
        return StepResult.fromReplace(
            doc,
            pos,
            pos + 1,
            Slice(Fragment.from(updated), 0, if (node.isLeaf) 0 else 1)
        )
    }

    override fun invert(doc: Node): Step {
        val node = doc.nodeAt(pos)
        if (node == null || !mark.isInSet(node.marks)) return this
        return AddNodeMarkStep(pos, mark)
    }

    override fun map(mapping: Mappable): Step? {
        val pos = mapping.mapResult(this.pos, 1)
        return if (pos.deletedAfter) null else RemoveNodeMarkStep(pos.pos, this.mark)
    }

    override fun toJSON() = buildJsonObject {
        put("stepType", "removeNodeMark")
        put("pos", pos)
        put("mark", mark.toJSON())
    }

    companion object : StepJsonParser<RemoveNodeMarkStep> {
        init {
            jsonID("removeNodeMark", this)
        }

        override fun fromJSON(schema: Schema, json: JsonObject): RemoveNodeMarkStep {
            val pos = json.get("pos")?.jsonPrimitive?.intOrNull
                ?: throw RangeError("Invalid input for RemoveNodeMarkStep.fromJSON")
            return RemoveNodeMarkStep(pos, schema.markFromJSON(json["mark"]?.jsonObject))
        }
    }
}
