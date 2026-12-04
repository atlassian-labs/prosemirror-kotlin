package com.atlassian.prosemirror.model

import com.atlassian.prosemirror.model.parser.JSON
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement

internal fun readJsonAttrs(raw: JsonElement?): Attrs? = (raw as? JsonObject)?.let {
    JSON.decodeFromJsonElement(it)
}

internal fun checkJsonAttrs(typeName: String, declared: Map<String, Attribute>, raw: JsonElement?, decoded: Attrs?) {
    val supplied = raw as? JsonObject
    if (raw != null && supplied == null) {
        throw InvalidAttributesError("Expected an attrs object for '$typeName'")
    }

    declared.forEach { (name, attribute) ->
        if (attribute.isRequired && supplied?.containsKey(name) != true) {
            throw InvalidAttributesError("Missing attribute '$name' for '$typeName'")
        }
        try {
            attribute.validate?.invoke(decoded?.get(name))
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            throw InvalidAttributesError("Invalid attribute '$name' for '$typeName'", error)
        }
    }
}
