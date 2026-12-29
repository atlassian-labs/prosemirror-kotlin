# ProseMirror upstream comparison and task plan

Reviewed 2026-12-18 against this checkout at `24292bf`.

Recommendation: update transformation and collaborative undo correctness first, then add useful APIs. Keep the existing core module boundaries. The strongest expansion candidates are production schema modules, list commands, general editing commands, and an optional changeset module. Separating HTML from the model is a larger Kotlin-specific architectural decision and should start with a design task.

## Scope and evidence

Compared the Kotlin implementations, bundled TypeScript reference files, module READMEs, Gradle dependencies, and tests with current upstream source and tests. Downloaded upstream source at the commit IDs below and compared both the archived GitHub versions and the current canonical versions.

**Upstream moved:** the [original repository](https://github.com/ProseMirror/prosemirror/blob/master/README.md) now points to [code.haverbeke.berlin](https://code.haverbeke.berlin/prosemirror). GitHub was archived in April 2026; using its final commits would miss significant changes from September–December 2026. The canonical host was accessible through its API/raw endpoints during this review.

Versions below are the `package.json` versions at inspected upstream heads, not a claim that every head is an npm release. Local versions are the documented port baselines, not proof of complete parity. Findings are based on source inspection; no new reproductions or tests were executed for this planning change.

| Module | Documented Kotlin baseline | Inspected upstream version | Pinned upstream commit |
| --- | --- | --- | --- |
| model | 1.24.1 | 1.25.13 | `819b9869b1a1257182c9bbdbf908b4e782ae98b7` |
| transform | 1.10.2 | 1.13.0 | `8ca37feb936fedf33426177cf81979425c0a3d77` |
| state | 1.4.3 | 1.4.4 | `57d4a96286ca972125a18a56ecd6d2b00927de30` |
| history | 1.4.1 | 1.5.3 | `89ddb9d2f283f7fc99401be46185f06e70710371` |
| collab | 1.3.0 | 1.3.1 | `01927cc18618b5f3829c2751d14039c866ad5aac` |
| test-builder | 1.1.1 | 1.1.1 | `a76003ea1ed08993d4e523ad990bf39058b0cbe3` |
| commands | No module | 1.7.2 | `8ff0229579f045694cf9be0849e0a396ae0a2610` |
| schema-list | Specs only, inside test-builder | 1.6.1 | `a47ac73607482c8d087ed512a2763d847b9625d7` |
| schema-basic | Embedded inside test-builder | 1.2.5 | `531f1cad1b8059616dbe68407ab4d446b6f882f4` |
| changeset | No module | 2.4.7 | `3fa0b15ec50ad42b02f8a4c3cedd28bdf09c90b4` |

Use `https://code.haverbeke.berlin/prosemirror/prosemirror-<module>/src/commit/<commit>/src/<file>` to inspect a pinned source file. Changelog links below follow the upstream main branch; the table makes this review reproducible.

## What is worth adopting

| Area | Finding in this checkout | Recommendation |
| --- | --- | --- |
| Position mapping | `StepMap._map` assigns deletion flags to pure insertions. Mapping append/invert loops ignore the source mapping's `from`/`to`. | High priority: affects selections, rebasing, and history. |
| Mapping ownership | Constructor copies maps, already avoiding part of upstream 1.10.3's shared-array issue. `mirror` remains a shared mutable list across slices. | Fix/test mirror ownership; do not mechanically port JavaScript copy-on-write. |
| Replacement steps | `ReplaceStep.map` loses `structure`; `ReplaceAroundStep.map` lacks the reversed-gap check. Slice insertion recursion discards parent context. | High priority, with tests for both closed and open slices. |
| Replacement fitting | Kotlin still has older `openMore`, frontier construction, and partial-slice bookkeeping. | Port the 1.12.1/1.12.5 fixes together with their regression cases. |
| Mark inversion | Inverse add/remove mark steps simply flip operation, ignoring preexisting marks. No `markSet` JSON step is registered. | Port the complete upstream 1.12.3–1.12.8 change, including wire format. |
| Collaborative history | `Branch.rebased` clamps the starting index but not `rebasedCount`. History also lacks the recent selection bookkeeping. | High priority: upstream 1.5.1 fixes remote changes corrupting undo history. |
| State | Explicit `insertText` collapses every nonempty selection, including selections elsewhere. | Small, valuable 1.4.4 fix. |
| Unicode diff | Diff functions compare UTF-16 code units without protecting surrogate boundaries. | Port the model 1.25.8 correction and test Kotlin edge cases. |
| HTML import | Parser has old context fitting and newline handling; block tag set needs the `body` fix checked. | Port applicable model 1.25.1/1.25.4/1.25.11 behavior through Ksoup. |
| Attributes | JSON validation/recovery is already customized; direct constructors lack upstream's newer general validation. | Design compatibility deliberately; retain Kotlin fallback and round-trip behavior. |
| Useful APIs | No `Transform.changedRange`, `StepMap.compose`, `isHistoryTransaction`, or `MarkSpec.code`. | Add independently after correctness work. |

Sources: [model changelog](https://code.haverbeke.berlin/prosemirror/prosemirror-model/src/branch/main/CHANGELOG.md), [transform changelog](https://code.haverbeke.berlin/prosemirror/prosemirror-transform/src/branch/main/CHANGELOG.md), [state changelog](https://code.haverbeke.berlin/prosemirror/prosemirror-state/src/branch/main/CHANGELOG.md), [history changelog](https://code.haverbeke.berlin/prosemirror/prosemirror-history/src/branch/main/CHANGELOG.md).

## Proposed backlog

Each numbered item is intended as a separate reviewable task/PR, except explicitly identified design or integration tasks. Sizes are rough engineering effort including focused tests: S = up to 1 day, M = 2–3 days, L = 4–6 days. Larger optional modules should be re-estimated after design. Priorities indicate recommended sequencing, not measured production incident severity.

### Phase 1 — correctness and interoperability

**01. Correct mapping deletion flags, slices, and ownership — P1 / M — completed**

- Files: `transform/.../Map.kt`, `MappingTest.kt`.
- Port 1.12.2 insertion flags and 1.12.7–1.12.8 slice-aware append/invert behavior. Copy mirror data when a derived mapping will mutate it, consistent with Kotlin's existing map copying.
- Done when insertion-only maps report no deletion, sliced append/invert includes only selected maps, internal mirrors are reindexed correctly, external mirrors are excluded, and appending to a slice does not mutate its source.
- Reference: upstream `test/test-mapping.ts`. No dependency.
- Implemented with 12 new common regression tests. Verified all 339 JVM tests across transform,
  state, history, and collab; all 22 mapping tests on an iOS Arm64 simulator; and transform lint.
  Updated upstream documentation links and pinned the bundled mapping TypeScript references.

**02. Preserve replacement safety and validate slice insertion — P1 / M**

- Files: `transform/.../ReplaceStep.kt`, `model/.../Replace.kt`.
- Preserve `structure` through mapping, reject reversed mapped gaps, and carry parent/open-depth information during slice insertion.
- Port the final combined model behavior: 1.25.3 validates closed nodes, while 1.25.5 exempts open nodes. Porting only the older fix would introduce a known regression.
- Done when invalid closed gap insertions fail, valid open-slice insertions succeed, mapped structure steps retain protection, and deleted gaps cause steps to be dropped. Include inverse and JSON checks.
- Reference: upstream `test/test-replace_step.ts`. Depends on 01 for reliable insertion flags.

**03. Fix replacement fitting crashes and nontermination cases — P1 / M**

- Files: `transform/.../Replace.kt`, transform regression tests.
- Port `maxOpen`/`openMore`, frontier extension from fitted nodes, and partial placement depth corrections from 1.12.1/1.12.5.
- Done when upstream leaf-opening and both-ends-open regression inputs complete, produce valid documents or an appropriate failed operation, and do not lose content. Give nontermination regressions bounded execution.
- Depends on 02. Keep this algorithm change separate from deletion heuristics.

**04. Make mapped mark steps exactly invertible, including JSON — P1 / L**

- Files: `transform/.../MarkStep.kt`, `Mark.kt`, `Step.kt`, step/inversion tests, collab interoperability fixtures.
- Port document-aware inverses, the composite `markSet` step and registration, mark mapping changes, and corresponding add/remove mark helper behavior from 1.12.3–1.12.8.
- Account for this port's abstract `Step.from`/`to`: upstream composite steps do not require those properties. Define a compatible representation and audit range consumers before implementation.
- Done when applying a mapped mark step then its inverse restores the exact original marks, including replaced links and partially marked ranges. Empty, single, and composite inverses must round-trip through JSON and apply equivalently in Kotlin and upstream.
- Add seeded versions of upstream `test/test-invert.ts` cases. Gate mixed-version rollout because older Kotlin consumers return `null` for unknown step types. Preserve existing mark attribute validation behavior.
- Depends on 01. Treat parser registration and wire compatibility as part of this task, not later cleanup.

**05. Prevent collaborative undo history corruption — P1 / M**

- File: `history/.../History.kt`, `Branch.rebased`.
- Clamp the effective rebase count to available history items throughout the calculation, as in upstream 1.5.1.
- Done when rebase counts larger than retained history cannot misalign mirrors/events, remote edits survive local undo, and redo restores local changes correctly. Include history truncation/compression and multiple clients.
- Unit work can start independently; run integration after 01 and 04.

**06. Update undo/redo selection behavior — P1 / M**

- File: `history/.../History.kt`, `HistoryState`, transaction application and `histTransaction`.
- Port the combined 1.5.2 and 1.5.3 behavior: use a selection near the change after the user moves away, and preserve the active selection when it has not moved.
- Done when selection-only transactions, mark-only edits, appended transactions, and repeated undo/redo match upstream expectations. Include the upstream “sets the selection near the change when redoing” case.
- Depends on 05; integration also needs 04.

**07. Preserve selections unrelated to explicit text insertion — P1 / S**

- File: `state/.../Transaction.kt`, `insertText`.
- Apply the 1.4.4 condition that limits selection collapsing to the insertion endpoint.
- Done when explicit insertions outside a selection preserve its mapped range, while insertions replacing the selection still collapse appropriately. Include forward/backward selections and supplementary Unicode characters.
- No dependency.

**08. Fix lifting, deletion boundaries, drop points, and newline conversion — P1 / M**

- Files: `transform/.../Structure.kt`, `Replace.kt`.
- Port the `liftTarget` content-before/content-after accounting, start-of-textblock deletion behavior with isolating checks, `dropPoint` trying the other side of a parent, and the current newline replacement behavior.
- Done when upstream structural, deletion, and drop-point regression cases pass, constrained schemas remain valid, isolating nodes are respected, and CR/LF/CRLF conversions have explicit expected results.
- Depends on 02–03 for integration. Split into two PRs if the structural and deletion changes make review unwieldy.

**09. Make document diff boundaries Unicode-safe and terminating — P1 / M**

- File: `model/.../Diff.kt`; add focused Kotlin diff tests.
- Port surrogate-pair boundary handling from 1.25.8. Source inspection also found Kotlin-specific issues to reproduce: the equal-child branch in `findDiffStart` continues without incrementing `i`, and prefix comparisons can index beyond the shorter string.
- Done when equal documents/equal leading children terminate, prefix strings do not throw, and start/end diff positions never split a UTF-16 surrogate pair. Keep ProseMirror's UTF-16 position convention.
- No dependency. The Kotlin-specific observations need reproductions before fixes are finalized.

**10. Harden the basic heading serializer — P1 / S**

- File: `test-builder/.../SchemaBasic.kt`, heading `toDOM`.
- Apply schema-basic 1.2.5's numeric coercion/restriction behavior so an invalid string `level` cannot construct arbitrary tag names. The local serializer currently concatenates the raw attribute into the tag name.
- Done when valid headings serialize correctly and malformed direct-construction attributes cannot produce arbitrary element names. Confirm behavior on JVM and Native; avoid claiming a production exploit without tracing actual consumers.
- No dependency; do before promoting these schemas into production modules.

### Phase 2 — finish model parity and add useful APIs

**11. Port HTML parser recovery and whitespace improvements — P2 / M**

- File: `model/.../FromDom.kt`, `DomTest.kt`.
- Port context fitting that can recover otherwise discarded block nodes, cautious placement for whitespace/breaks, preserved-newline replacement nodes, and `body` handling for `parseSlice`.
- Done when nested block recovery, consecutive newlines, CRLF, full whitespace preservation, and body slice edge whitespace match upstream. Construct malformed DOM trees programmatically when HTML parsing would normalize them before the test.
- Review serializer changes separately: browser CSP style assignment and DOM typing changes need Ksoup-specific applicability checks, not literal translations. Existing element/output-spec variants should retain regression coverage.
- No hard dependency; coordinate with 08 for newline expectations.

**12. Decide and implement construction-time attribute validation — P2 / M design, implementation re-estimated after decision**

- Files: `model/.../Schema.kt`, `JsonAttrs.kt`, node/mark construction and validation tests.
- Evaluate model 1.25.12 against this port's explicit decision not to merge node attributes on creation, raw JSON validation, custom creators, unsupported node/mark recovery, retained unfamiliar attrs, and `withId` round trips.
- Done when an API decision and compatibility matrix cover omitted/null/default/invalid values across direct construction and JSON parsing. Implement validation through a shared path only after determining compatible semantics; update `model/README.md` with the resulting contract.
- Do not replace the recent Kotlin recovery behavior with upstream strict parsing as a side effect. Include the upstream diagnostic variable-shadowing correction where applicable.
- No dependency. This is a compatibility task, not a routine version bump.

**13. Complete smaller model/transform behavior gaps — P2 / S–M**

- Normalize adjacent equivalent text nodes in `Fragment.fromJSON` using the equivalent of upstream `Fragment.fromArray`; check impact on preserved IDs before adopting.
- Fix `Transform.removeNodeMark(pos, MarkType)` to remove every matching instance; make explicit-mark removal a no-op when absent, matching upstream. The recent `MarkType.removeFromSet` fix does not fix this caller's single-match behavior.
- Done when JSON normalization has a documented ID policy and repeated same-type marks with different attrs are all removed without removing other types. Cover undo restoration.
- These are separable small PRs if IDs need a longer design discussion. Depends on 04 for final mark integration.

**14. Add `Transform.changedRange()` — P2 / S**

- Return a nullable range in final-document positions, following upstream 1.11.0.
- Done when no-op and mark-only transforms return null, multiple edits map into the final coordinates, and deletions before earlier edits are handled. Document that this is replacement coverage, not all semantic changes.
- Depends on 01. Useful for incremental validation/rendering consumers.

**15. Add `StepMap.compose()` — P2 / M**

- Port upstream 1.13.0, including inverted maps and the current range cursor implementation.
- Done when identity, overlap, offset, ordering, inverted cases, and seeded range-coherence/length-delta checks pass.
- Document upstream's limitation: composing change ranges does not necessarily preserve the exact positional behavior of sequential maps. Do not replace collaboration/history `Mapping` pipelines with it.
- Depends on 01. This adds a method to the existing transform module, not a new module.

**16. Add `MarkSpec.code` and `isHistoryTransaction` — P2 / S**

- Add a defaulted code flag, update schema implementations and the basic code mark, and expose a history transaction predicate based on the history plugin metadata.
- Done when external mark-spec implementations remain source-compatible where possible, defaults preserve behavior, and the predicate recognizes undo/redo while rejecting normal edits.
- Existing `undoNoScroll`/`redoNoScroll` are already present. Browser `beforeinput` editability checks belong in a future view adapter.
- No dependency; tiny APIs may be separate PRs.

### Phase 3 — meaningful module expansion

**17. Extract production `schema-basic` and `schema-list` modules — P2 / L**

- Move reusable schema/spec implementations out of `test-builder` so applications can depend on schemas without also taking test DSLs or ADF fixtures. The current `NodeSpecImpl`, `MarkSpecImpl`, and `AttributeSpecImpl` live in `AdfSchema.kt`; place shared builders where both production schemas can use them without a test-builder dependency.
- Preserve old imports through a documented compatibility bridge where practical. Keep ADF fixtures and node-building DSLs in test-builder. Ensure production dependencies form no cycle through model's test dependency on test-builder.
- Done when both modules publish for existing JVM/iOS targets, a consumer can build a schema without test-builder, existing tests still use compatible imports, and 10/16 behavior is included.
- Depends on 10 and the code flag in 16. These package boundaries already exist upstream; this is catching up the Kotlin organization, not a new upstream split.

**18. Implement list editing in `schema-list` — P2 / L**

- Port list wrapping/splitting/lifting/sinking, `wrapRangeInList`, and mark-preserving splitting against upstream 1.6.1.
- Include mixed list item types introduced in 1.6.0, custom split attributes, same-type list joining checks, and nested-list edge cases. These commands are absent from the Kotlin schema-only helper file.
- Done when commands support applicability checks without dispatch and upstream list regression tests pass. Match Kotlin's existing state/dispatch `Command` contract.
- Depends on 08 and 17. Does not require a general commands module: upstream schema-list depends on model/transform/state directly.

**19. Add a `commands` module with a native-compatible boundary — P2 / L initial slice**

- Start with view-independent selection deletion, marking, wrapping/lifting, block type changes, and splitting; follow with join/backspace behavior in a separate slice.
- Base behavior on current 1.7.2, including whitespace/atom toggle options and selection-related split fixes. Inventory commands that use optional `EditorView` behavior and decide how native callers provide equivalent information.
- Done when no browser view dependency enters state, null-dispatch applicability checks work, and ported command tests pass for text/node/all selections. Document unsupported view-specific commands instead of silently approximating them.
- Depends on 04, 07–08, and the code flag in 16. Can proceed independently of 18.

**20. Add optional `changeset` support — P3 / design plus two implementation slices**

- Useful if consumers need tracked changes, review diffs, or change summaries with author metadata. `changedRange` alone provides only a bounding range.
- Target current 2.4.7, including JSON, token encoding, and the large-diff performance/crash fixes through December 2026. First slice: spans, changes, mapping, JSON. Second: token diffing, simplification, and bounded large-input behavior.
- Done when upstream fixtures match, incremental updates preserve range invariants, Unicode cases work, and large partial-document changes have measured bounded time/memory.
- Depends on 01 and 09. Product demand should decide whether to fund it; it is not required for core parity.
- Source: [changeset changelog](https://code.haverbeke.berlin/prosemirror/prosemirror-changeset/src/branch/main/CHANGELOG.md).

**21. Design an optional HTML/model separation — P3 / M design only**

- Current `model` publicly exposes Ksoup through `api(libs.ksoup)`; DOM parser/output types also appear in `NodeSpec` and `MarkSpec`. Moving only `FromDom.kt`/`ToDom.kt` cannot remove the dependency.
- Compare keeping the current design against `model-core` plus an HTML adapter and a compatibility facade. Inventory schema callbacks, cached parsers/serializers, platform helpers, Swift exports, and package/binary compatibility. Measure dependency and framework size before committing.
- Done when a concrete dependency graph, migration example, measured benefit, and compatibility/release strategy exist. Implementation needs a separately estimated decision.
- This is a Kotlin-specific optimization proposal; upstream still includes DOM parsing/serialization in model. Keep the current model/transform/state/history/collab boundaries.

### Phase 4 — keep the port current

**22. Record upstream provenance and intentional differences — P2 / S**

- Add per-module canonical URL, reviewed commit, covered release changes, and an explicit accepted/deferred/not-applicable ledger. Update README baselines only after relevant changes are verified.
- Account for bundled `.ts`/`.js` files: move/reference them under a clearly named upstream reference directory or document their snapshots; do not imply they are executable Kotlin tests. Preserve license attribution when adding modules or vendored tests.
- Record collab 1.3.1's packaging-only difference: its inspected implementation matches the bundled reference. Test-builder's latest release changes are mainly TypeScript/package metadata; assess Kotlin DSL behavior independently.
- Can start immediately and be updated by each task.

**23. Add shared cross-language regression fixtures and restore Native coverage — P2 / M–L**

- First capture deterministic documents, step JSON, mapping results, and expected inverses from the pinned upstream versions; run those fixtures in Kotlin common tests. Keep fixture generation tooling outside published production artifacts.
- Cover replacements, markSet JSON, sliced mapping, multi-client rebase/undo, and Unicode. Normalize only documented Kotlin extensions such as IDs; do not normalize away behavioral mismatches.
- Investigate why CI excludes `:history:iosSimulatorArm64Test` and `:transform:iosSimulatorArm64Test`; fix reproducible causes and restore coverage. Until then, JVM success does not establish Native parity.
- Done when pinned fixtures can be regenerated reproducibly and both JVM and relevant Native checks exercise the corrected algorithms. Add a lightweight scheduled canonical-upstream change report after provenance is in place.
- Depends on 22 for pinning; grow fixtures alongside Phase 1 rather than making the harness a prerequisite for every fix.

## Suggested delivery order

1. First batch: 01, 02, 05, 07, 09, 10, and provenance task 22. These isolate concrete correctness gaps and expose existing Kotlin edge cases with regressions.
2. Second batch: 03, 04, 06, 08, and shared integration fixtures from 23. Release only after mixed mark-step compatibility and collaborative undo have been checked together.
3. Third batch: 11–16. Resolve construction validation semantics before changing that contract; useful APIs need not wait for it.
4. Expansion: 17, then 18; 19 can run separately once its core prerequisites land. Fund 20/21 only if their consumer benefit justifies the work.

For each implementation PR, run affected JVM tests and the relevant shared tests on an available iOS simulator, plus lint/build checks used by CI. For mapping/mark/history changes, include collab integration. No need to rerun the full ecosystem test matrix for documentation-only updates.

## Deliberately deferred or inapplicable work

- **V8 substring interning workaround (model 1.25.13):** JVM and iOS are the configured targets. Do not port JavaScript engine detection/interning tricks; reassess if a JS target is added.
- **Browser view, keymap, dropcursor, and browser event plumbing:** require an editor/view integration strategy, not a direct Kotlin core port. Gap cursor selection logic may be useful later, but its complete plugin is view-dependent.
- **Input rules:** potentially useful after commands and native input/composition hooks have a stable contract. Avoid implementing browser event handling inside state/history.
- **Markdown:** a separate feature requiring a parser choice and multiplatform compatibility work. Current upstream 1.14.3 contains many serializer corrections; if prioritized, use that current behavior rather than an old GitHub snapshot.
- **Tables:** substantial separate work involving schema, selections, transforms, and UI behavior. Research core algorithms and native UI integration independently when a consumer needs it; this audit did not establish current tables source parity (the canonical ProseMirror namespace lookup returned 404).
- **Extra core module splits or rope-sequence extraction:** no demonstrated upstream requirement or local consumer benefit in this review. Keep rope-sequence internal to history unless another real consumer appears.
- **Broad dependency upgrades/build refactoring:** evaluate independently; upstream TypeScript package/build metadata changes are not Kotlin feature gaps.
