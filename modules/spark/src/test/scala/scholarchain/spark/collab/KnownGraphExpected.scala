package scholarchain.spark.collab

/** The independent acceptance values of records 02 and 08 (docs/agent-runs/phase-06/
  * local-prep-01/02-expected-values.md and 08-expected-values-addendum-w7.md), transcribed by hand
  * in letters. SYNTHETIC FIXTURE EVIDENCE. These are expectations, never computed by the code under
  * test. If an actual value differs, the spec fails; neither side is edited to agree.
  */
object KnownGraphExpected {

  /** (P, C, T, A numerator, A denominator, M, M works, W, coreness). */
  final case class Node(
      p: Long,
      c: Long,
      t: Long,
      aNum: Long,
      aDen: Long,
      m: Long,
      mWorks: Vector[String],
      w: Long,
      coreness: Long
  )

  /** Supplied-partition bridge values. participation None = isolate (stated convention: null). */
  final case class Bridge(cross: Long, external: Long, participation: Option[(Long, Long)])

  final case class Edge(
      a: String,
      b: String,
      weight: Long,
      first: Int,
      last: Int,
      works: Vector[String]
  )

  /** status, hops, path letters, per-hop supporting works. */
  final case class Path(
      source: String,
      target: String,
      status: String,
      hops: Option[Long],
      path: Vector[String],
      hopWorks: Vector[Vector[String]]
  )

  final case class Window(
      id: String,
      nodes: Map[String, Node],
      edges: Vector[Edge],
      edgeCount: Long,
      totalWeight: Long,
      sumC: Long,
      sumW: Long,
      components: Set[Set[String]],
      largestNum: Long,
      largestDen: Long,
      largestTie: Long,
      singletons: Long,
      paths: Vector[Path],
      bridges: Map[String, Bridge],
      inputWorks: Long,
      includedWorks: Long,
      excludedWorks: Long
  )

  private def n(
      p: Long,
      c: Long,
      t: Long,
      an: Long,
      ad: Long,
      m: Long,
      mw: Vector[String],
      w: Long,
      k: Long
  ) =
    Node(p, c, t, an, ad, m, mw, w, k)

  /** Record 02, "Combined window 2020-2021". */
  val Combined: Window = Window(
    id = "2020-2021",
    nodes = Map(
      "A" -> n(2, 2, 3, 3, 2, 2, Vector("w1"), 3, 2),
      "B" -> n(2, 2, 3, 3, 2, 2, Vector("w1"), 3, 2),
      "C" -> n(2, 3, 3, 3, 2, 2, Vector("w1"), 3, 2),
      "D" -> n(3, 3, 4, 4, 3, 2, Vector("w2"), 4, 2),
      "E" -> n(2, 2, 3, 3, 2, 2, Vector("w2"), 3, 2),
      "F" -> n(1, 2, 2, 2, 1, 2, Vector("w2"), 2, 2),
      "G" -> n(1, 0, 0, 0, 1, 0, Vector("w6"), 0, 0)
    ),
    edges = Vector(
      Edge("A", "B", 2, 2020, 2021, Vector("w1", "w4")),
      Edge("A", "C", 1, 2020, 2020, Vector("w1")),
      Edge("B", "C", 1, 2020, 2020, Vector("w1")),
      Edge("C", "D", 1, 2021, 2021, Vector("w3")),
      Edge("D", "E", 2, 2020, 2021, Vector("w2", "w5")),
      Edge("D", "F", 1, 2020, 2020, Vector("w2")),
      Edge("E", "F", 1, 2020, 2020, Vector("w2"))
    ),
    edgeCount = 7,
    totalWeight = 9,
    sumC = 14,
    sumW = 18,
    components = Set(Set("A", "B", "C", "D", "E", "F"), Set("G")),
    largestNum = 6,
    largestDen = 7,
    largestTie = 1,
    singletons = 1,
    paths = Vector(
      Path(
        "A",
        "F",
        "REACHABLE",
        Some(3),
        Vector("A", "C", "D", "F"),
        Vector(Vector("w1"), Vector("w3"), Vector("w2"))
      ),
      Path("A", "G", "UNREACHABLE", None, Vector.empty, Vector.empty),
      // A->C for this window is in oracle/oracle.out.json ("pathAC"), not in record 02's text.
      Path("A", "C", "REACHABLE", Some(1), Vector("A", "C"), Vector(Vector("w1")))
    ),
    bridges = Map(
      "A" -> Bridge(0, 0, Some((0, 1))),
      "B" -> Bridge(0, 0, Some((0, 1))),
      "C" -> Bridge(1, 1, Some((4, 9))),
      "D" -> Bridge(1, 1, Some((4, 9))),
      "E" -> Bridge(0, 0, Some((0, 1))),
      "F" -> Bridge(0, 0, Some((0, 1))),
      "G" -> Bridge(0, 0, None)
    ),
    inputWorks = 6,
    includedWorks = 6,
    excludedWorks = 0
  )

  /** Record 02, "2020-only window [2020, 2020]". */
  val Y2020: Window = Window(
    id = "2020-2020",
    nodes = Map(
      "A" -> n(1, 2, 2, 2, 1, 2, Vector("w1"), 2, 2),
      "B" -> n(1, 2, 2, 2, 1, 2, Vector("w1"), 2, 2),
      "C" -> n(1, 2, 2, 2, 1, 2, Vector("w1"), 2, 2),
      "D" -> n(1, 2, 2, 2, 1, 2, Vector("w2"), 2, 2),
      "E" -> n(1, 2, 2, 2, 1, 2, Vector("w2"), 2, 2),
      "F" -> n(1, 2, 2, 2, 1, 2, Vector("w2"), 2, 2)
    ),
    edges = Vector(
      Edge("A", "B", 1, 2020, 2020, Vector("w1")),
      Edge("A", "C", 1, 2020, 2020, Vector("w1")),
      Edge("B", "C", 1, 2020, 2020, Vector("w1")),
      Edge("D", "E", 1, 2020, 2020, Vector("w2")),
      Edge("D", "F", 1, 2020, 2020, Vector("w2")),
      Edge("E", "F", 1, 2020, 2020, Vector("w2"))
    ),
    edgeCount = 6,
    totalWeight = 6,
    sumC = 12,
    sumW = 12,
    components = Set(Set("A", "B", "C"), Set("D", "E", "F")),
    largestNum = 3,
    largestDen = 6,
    largestTie = 2,
    singletons = 0,
    paths = Vector(
      Path("A", "F", "UNREACHABLE", None, Vector.empty, Vector.empty),
      Path("A", "G", "MISSING_RESEARCHER", None, Vector.empty, Vector.empty),
      // A->C for this window is in oracle/oracle.out.json ("pathAC"), not in record 02's text.
      Path("A", "C", "REACHABLE", Some(1), Vector("A", "C"), Vector(Vector("w1")))
    ),
    bridges = Map(
      "A" -> Bridge(0, 0, Some((0, 1))),
      "B" -> Bridge(0, 0, Some((0, 1))),
      "C" -> Bridge(0, 0, Some((0, 1))),
      "D" -> Bridge(0, 0, Some((0, 1))),
      "E" -> Bridge(0, 0, Some((0, 1))),
      "F" -> Bridge(0, 0, Some((0, 1)))
    ),
    inputWorks = 2,
    includedWorks = 2,
    excludedWorks = 0
  )

  /** Record 02, "2021-only window [2021, 2021]". */
  val Y2021: Window = Window(
    id = "2021-2021",
    nodes = Map(
      "A" -> n(1, 1, 1, 1, 1, 1, Vector("w4"), 1, 1),
      "B" -> n(1, 1, 1, 1, 1, 1, Vector("w4"), 1, 1),
      "C" -> n(1, 1, 1, 1, 1, 1, Vector("w3"), 1, 1),
      "D" -> n(2, 2, 2, 1, 1, 1, Vector("w3", "w5"), 2, 1),
      "E" -> n(1, 1, 1, 1, 1, 1, Vector("w5"), 1, 1),
      "G" -> n(1, 0, 0, 0, 1, 0, Vector("w6"), 0, 0)
    ),
    edges = Vector(
      Edge("A", "B", 1, 2021, 2021, Vector("w4")),
      Edge("C", "D", 1, 2021, 2021, Vector("w3")),
      Edge("D", "E", 1, 2021, 2021, Vector("w5"))
    ),
    edgeCount = 3,
    totalWeight = 3,
    sumC = 6,
    sumW = 6,
    components = Set(Set("C", "D", "E"), Set("A", "B"), Set("G")),
    largestNum = 3,
    largestDen = 6,
    largestTie = 1,
    singletons = 1,
    paths = Vector(
      Path("A", "F", "MISSING_RESEARCHER", None, Vector.empty, Vector.empty),
      Path("A", "G", "UNREACHABLE", None, Vector.empty, Vector.empty),
      Path("A", "C", "UNREACHABLE", None, Vector.empty, Vector.empty)
    ),
    bridges = Map(
      "A" -> Bridge(0, 0, Some((0, 1))),
      "B" -> Bridge(0, 0, Some((0, 1))),
      "C" -> Bridge(1, 1, Some((0, 1))),
      "D" -> Bridge(1, 1, Some((1, 2))),
      "E" -> Bridge(0, 0, Some((0, 1))),
      "G" -> Bridge(0, 0, None)
    ),
    inputWorks = 4,
    includedWorks = 4,
    excludedWorks = 0
  )

  val All: Vector[Window] = Vector(Y2020, Y2021, Combined)

  /** Record 08: work counts with w7 added, per window. (input, included, excluded). */
  val W7WorkCounts: Map[String, (Long, Long, Long)] = Map(
    "2020-2020" -> ((2L, 2L, 0L)),
    "2021-2021" -> ((5L, 4L, 1L)),
    "2020-2021" -> ((7L, 6L, 1L))
  )

  /** Record 08 as corrected by record 13: mention conservation over w1-w7. Record 08 stated 18 and
    * 16; record 13's erratum, from record 08's own per-work list below, gives 16 (w1-w7) and 14
    * (included works w1-w6). Excluded 2 and unresolved 1 are unchanged.
    */
  val W7MentionsTotal: Long = 16L
  val W7MentionsIncluded: Long = 14L
  val W7MentionsExcluded: Long = 2L
  val W7Unresolved: Long = 1L

  /** Record 08: mention rows per work over w1-w7. */
  val W7MentionsPerWork: Map[String, Long] =
    Map("w1" -> 3L, "w2" -> 3L, "w3" -> 2L, "w4" -> 2L, "w5" -> 3L, "w6" -> 1L, "w7" -> 2L)
}
