This is a core module of ProseMirror. ProseMirror is a well-behaved rich semantic content editor based on contentEditable, 
with support for collaborative editing and custom document schemas.

## Versioning
This module is a port of version [1.24.1](https://code.haverbeke.berlin/prosemirror/prosemirror-model/src/tag/1.24.1)
  of prosemirror-model

## Recovering invalid attributes during JSON parsing

JSON parsing requires a key for each attribute without a default. It runs `validateString` or
`validateFunction` on the input values before calling the typed node or mark creator. Both an
omitted attribute with a default and an explicit JSON `null` reach the validator as `null`. An
attribute with `validateString = "String"` therefore requires a string in JSON even when it has a
construction default. Unfamiliar attributes are retained during tolerant parsing.

`NodeCreator` and `MarkCreator` implementations can throw `InvalidAttributesError` for rules that
involve multiple attributes. The parser handles these failures through the same unsupported node or
mark construction used for unknown types. For nodes, `unknownNodeFallback` can select a type. By
default, the parser uses the known node's inline or block kind when recovering invalid attributes.
For marks, `SchemaSpec.unsupportedMark` selects the fallback. The corresponding `unknownNodeAttrs`
or `unknownMarkAttrs` adapter receives the original name and decoded attributes.

`check = true` checks the resulting node or mark. Direct calls to `NodeType.create` and
`MarkType.create` propagate errors from their creators.
