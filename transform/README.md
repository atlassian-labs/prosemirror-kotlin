This module defines a way of modifying documents that allows changes
to be recorded, replayed, and reordered. You can read more about
transformations in [the guide](/docs/guide/#transform).

### Steps

Transforming happens in `Step`s, which are atomic, well-defined
modifications to a document. [Applying](#transform.Step.apply) a step
produces a new document.

Each step provides a [change map](#transform.StepMap) that maps
positions in the old document to position in the transformed document.
Steps can be [inverted](#transform.Step.invert) to create a step that
undoes their effect, and chained together in a convenience object
called a [`Transform`](#transform.Transform).

@Step
@StepResult
@ReplaceStep
@ReplaceAroundStep
@AddMarkStep
@RemoveMarkStep

### Position Mapping

Mapping positions from one document to another by running through the
[step maps](#transform.StepMap) produced by steps is an important
operation in ProseMirror. It is used, for example, for updating the
selection when the document changes.

@Mappable
@MapResult
@StepMap
@Mapping

### Document transforms

Because you often need to collect a number of steps together to effect
a composite change, ProseMirror provides an abstraction to make this
easy. [State transactions](#state.Transaction) are a subclass of
transforms.

@Transform

The following helper functions can be useful when creating
transformations or determining whether they are even possible.

@replaceStep
@liftTarget
@findWrapping
@canSplit
@canJoin
@joinPoint
@insertPoint
@dropPoint

## Versioning
This module is a port of version [1.10.2](https://code.haverbeke.berlin/prosemirror/prosemirror-transform/src/tag/1.10.2)
of prosemirror-transform

### Mapping updates beyond the baseline

The Kotlin mapping implementation also includes these upstream fixes through 1.12.8:

- Pure insertions do not report deletion flags.
- Appending or inverting a sliced mapping uses only its selected maps, reindexes internal mirrors,
  and excludes mirrors outside the slice.
- Each Kotlin mapping owns copies of its map and mirror lists, so modifying a slice does not
  modify its source and later source changes do not modify the slice.

The bundled `map.ts` and `test-mapping.ts` are unmodified upstream reference snapshots from
commit [`8ca37feb936fedf33426177cf81979425c0a3d77`](https://code.haverbeke.berlin/prosemirror/prosemirror-transform/src/commit/8ca37feb936fedf33426177cf81979425c0a3d77)
(2026-12-17, package version 1.13.0). They are not compiled or run by Gradle. The snapshot also
includes `StepMap.compose`, which has not yet been ported to Kotlin; it does not imply full
1.13.0 parity. Kotlin-specific ownership regressions are covered in `MappingTest.kt`.
