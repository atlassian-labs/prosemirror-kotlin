import ist from "ist"
import {Mapping, StepMap} from "prosemirror-transform"

function testMapping(mapping: Mapping, ...cases: [number, number, number?, boolean?][]) {
  let inverted = mapping.invert()
  for (let i = 0; i < cases.length; i++) {
    let [from, to, bias = 1, lossy] = cases[i]
    ist(mapping.map(from, bias), to)
    if (!lossy) ist(inverted.map(to, bias), from)
  }
}

function testDel(mapping: Mapping, pos: number, side: number, flags: string) {
  let r = mapping.mapResult(pos, side), found = ""
  if (r.deleted) found += "d"
  if (r.deletedBefore) found += "b"
  if (r.deletedAfter) found += "a"
  if (r.deletedAcross) found += "x"
  ist(found, flags)
}

function mk(...args: (number[] | {[from: number]: number})[]) {
  let mapping = new Mapping
  args.forEach(arg => {
    if (Array.isArray(arg)) mapping.appendMap(new StepMap(arg))
    else for (let from in arg) mapping.setMirror(+from, arg[from])
  })
  return mapping
}

describe("Mapping", () => {
  it("can map through a single insertion", () => {
    testMapping(mk([2, 0, 4]), [0, 0], [2, 6], [2, 2, -1], [3, 7])
  })

  it("can map through a single deletion", () => {
    testMapping(mk([2, 4, 0]), [0, 0], [2, 2, -1], [3, 2, 1, true], [6, 2, 1], [6, 2, -1, true], [7, 3])
  })

  it("can map through a single replace", () => {
    testMapping(mk([2, 4, 4]), [0, 0], [2, 2, 1], [4, 6, 1, true], [4, 2, -1, true], [6, 6, -1], [8, 8])
  })

  it("can map through a mirrorred delete-insert", () => {
    testMapping(mk([2, 4, 0], [2, 0, 4], {0: 1}), [0, 0], [2, 2], [4, 4], [6, 6], [7, 7])
  })

  it("cap map through a mirrorred insert-delete", () => {
    testMapping(mk([2, 0, 4], [2, 4, 0], {0: 1}), [0, 0], [2, 2], [3, 3])
  })

  it("can map through an delete-insert with an insert in between", () => {
    testMapping(mk([2, 4, 0], [1, 0, 1], [3, 0, 4], {0: 2}), [0, 0], [1, 2], [4, 5], [6, 7], [7, 8])
  })

  it("assigns the correct deleted flags when deletions happen before", () => {
    testDel(mk([0, 2, 0]), 2, -1, "db")
    testDel(mk([0, 2, 0]), 2, 1, "b")
    testDel(mk([0, 2, 2]), 2, -1, "db")
    testDel(mk([0, 1, 0], [0, 1, 0]), 2, -1, "db")
    testDel(mk([0, 1, 0]), 2, -1, "")
  })

  it("assigns the correct deleted flags when deletions happen after", () => {
    testDel(mk([2, 2, 0]), 2, -1, "a")
    testDel(mk([2, 2, 0]), 2, 1, "da")
    testDel(mk([2, 2, 2]), 2, 1, "da")
    testDel(mk([2, 1, 0], [2, 1, 0]), 2, 1, "da")
    testDel(mk([3, 2, 0]), 2, -1, "")
  })

  it("assigns the correct deleted flags when deletions happen across", () => {
    testDel(mk([0, 4, 0]), 2, -1, "dbax")
    testDel(mk([0, 4, 0]), 2, 1, "dbax")
    testDel(mk([0, 4, 0]), 2, 1, "dbax")
    testDel(mk([0, 1, 0], [4, 1, 0], [0, 3, 0]), 2, 1, "dbax")
  })

  it("assigns the correct deleted flags when deletions happen around", () => {
    testDel(mk([4, 1, 0], [0, 1, 0]), 2, -1, "")
    testDel(mk([2, 1, 0], [0, 2, 0]), 2, -1, "dba")
    testDel(mk([2, 1, 0], [0, 1, 0]), 2, -1, "a")
    testDel(mk([3, 1, 0], [0, 2, 0]), 2, -1, "db")
  })

  it("doesn't assign deleted flags for insertions", () => {
    let map = mk([4, 0, 2])
    ist(map.mapResult(4, -1).delInfo, 0)
    ist(map.mapResult(4, 1).delInfo, 0)
  })

  it("can slice a mapping", () => {
    let map = mk([0, 0, 1], [5, 2, 0], [1, 0, 4])
    ist(map.slice(1, 2).map(2), 2)
    ist(map.slice(0, 2).map(7), 6)
    ist(map.slice(1, 3).map(10), 12)
  })

  it("can append a sliced mapping", () => {
    let map = mk([3, 1, 2])
    map.appendMapping(mk([0, 0, 1], [5, 2, 0], [1, 0, 4]).slice(1, 2))
    ist(map.maps.length, 2)
    ist(map.map(7), 6)
  })

  it("preserves mirror information when appending sliced mappings", () => {
    let map = mk([3, 1, 2], [10, 1, 0])
    map.appendMapping(mk([0, 0, 1], [0, 1, 0], [3, 1, 0], [3, 0, 1], {0: 1, 2: 3}).slice(1))
    ist(map.getMirror(2), undefined)
    ist(map.getMirror(3), 4)
  })

  it("can invert a sliced mapping", () => {
    let map = mk([0, 0, 1], [5, 2, 0], [1, 0, 4])
    ist(map.slice(1, 2).invert().map(10), 12)
    ist(map.slice(0, 2).invert().map(10), 11)
    ist(map.slice(1, 3).invert().map(10), 8)
  })

  it("preserves mirror information when inverting sliced mappings", () => {
    let map = mk([0, 0, 5], [10, 0, 3], [10, 3, 0], [20, 0, 1], {1: 2})
    let inverted = map.slice(1, 3).invert()
    ist(inverted.getMirror(0), 1)
    ist(inverted.getMirror(1), 0)
    let appended = mk([0, 0, 2])
    appended.appendMappingInverted(map.slice(1, 3))
    ist(appended.getMirror(1), 2)
  })
})
