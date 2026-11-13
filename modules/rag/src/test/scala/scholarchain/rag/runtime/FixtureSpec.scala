package scholarchain.rag.runtime

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.*

/** The encoded fixture equals record 002 §0-§5, value by value (literals below). */
final class FixtureSpec extends AnyFunSuite with RuntimeTestSupport {
  import Oracle.*

  private def b(run: String, s: Int, e: Int): GraphBinding =
    GraphBinding(RunId.parse(run).toOption.get, TimeWindow.create(s, e).toOption.get)
  private val cur = b(RunCur, 2015, 2024)
  private val wall = b(RunCur, 2012, 2024)
  private val old = b(RunOld, 2015, 2024)

  test("§0 fixture identity, runs, windows and current year") {
    assert(fixture.name == "p9-l1-runtime-fixture-v1")
    assert(fixture.label == "SYNTHETIC_FIXTURE")
    assert(fixture.boundRun.value == RunCur)
    assert(
      fixture.runs.map(r => r.label -> r.runId.value) == Vector(
        "RUN-CUR" -> RunCur,
        "RUN-OLD" -> RunOld
      )
    )
    assert(fixture.defaultWindow.startYear == 2015 && fixture.defaultWindow.endYear == 2024)
    assert(
      fixture.windows.map(w => (w.label, w.window.startYear, w.window.endYear)) == Vector(
        ("W15", 2015, 2024),
        ("WALL", 2012, 2024)
      )
    )
    assert(fixture.currentYear == 2024)
  }

  test("every resource file is labelled with the fixture name and SYNTHETIC_FIXTURE") {
    RuntimeFixture.resourceFiles.foreach { f =>
      val text = RuntimeFixture.readResource(f)
      assert(text.contains("\"fixture\": \"p9-l1-runtime-fixture-v1\""), f)
      assert(text.contains("\"label\": \"SYNTHETIC_FIXTURE\""), f)
    }
  }

  test("§1 researchers, institutions and confidences") {
    val expected = Vector(
      (A, "Alice Nguyen", "Institution X", 0.99),
      (B, "Bao Tran", "Institution X", 0.99),
      (C, "Chen Wei", "Institution X", 0.99),
      (D, "Dana Lopez", "Institution X", 0.99),
      (E, "Elif Kaya", "Institution X", 0.99),
      (F, "Farah Haddad", "Institution X", 0.99),
      (G, "Goran Petrov", "Institution X", 0.99),
      (H1, "Hana Sato", "Institution X", 0.97),
      (H2, "Hana Sato", "Institution Y", 0.95),
      (J, "Jonas Berg", "Institution Y", 0.99),
      (K, "Kofi Mensah", "Institution Y", 0.99)
    )
    assert(
      fixture.researchers.map(r =>
        (r.id.value, r.displayName, r.institution, r.confidence)
      ) == expected
    )
  }

  test("§2 works: years and authors") {
    val expected = Vector(
      (2016, Vector(A, B, C)),
      (2017, Vector(A, B)),
      (2018, Vector(A, C, D)),
      (2019, Vector(D, E)),
      (2020, Vector(E, F, G)),
      (2021, Vector(E, F, H1)),
      (2022, Vector(A, B, C, D)),
      (2023, Vector(F, G, H1)),
      (2012, Vector(A, G)),
      (2019, Vector(J, K)),
      (2020, Vector(H2, J))
    )
    assert(fixture.works.map(w => (w.year, w.authorIds.map(_.value))) == expected)
    assert(fixture.works.map(_.id.value).head == "scw1:00000000000000000000000000000f01")
    assert(fixture.works.map(_.id.value).last == "scw1:00000000000000000000000000000f0b")
  }

  test("§3 semantic corpus texts and fixed scores") {
    val docs = fixture.semanticDocs.map(d => (d.label, d.index, d.subjectId, d.score))
    assert(
      docs == Vector(
        ("SEM-1", "researcher-profile-v1", D, 0.91),
        ("SEM-2", "researcher-profile-v1", E, 0.88),
        ("SEM-3", "collaboration-community-v1", "com-fixture-1", 0.84),
        ("SEM-4", "collaboration-community-v1", "com-fixture-2", 0.83),
        ("SEM-5", "researcher-profile-v1", A, 0.95),
        ("SEM-6", "researcher-profile-v1", H1, 0.80),
        ("SEM-7", "researcher-profile-v1", H2, 0.79)
      )
    )
    assert(fixture.semanticDocs.find(_.label == "SEM-5").get.text == Sem5Text)
    assert(
      fixture.semanticDocs.find(_.label == "SEM-1").get.text ==
        "Dana Lopez studies distributed scheduling and works with both the storage group and the stream-processing group."
    )
    assert(
      fixture.semanticDocs
        .find(_.label == "SEM-6")
        .get
        .text == "Hana Sato (Institution X) studies stream processing."
    )
  }

  test("§4 W15 edges: 15 edges, total weight 25, and the listed weights and years") {
    val es = fixture.edges(cur)
    assert(es.size == 15)
    assert(es.map(_.jointPublicationCount).sum == 25L)
    def edge(x: String, y: String) =
      es.find(e => Set(e.researcherA.value, e.researcherB.value) == Set(x, y)).get
    assert(
      edge(A, D).jointPublicationCount == 2L && edge(A, D).firstCollaborationYear == 2018 && edge(
        A,
        D
      ).lastCollaborationYear == 2022
    )
    assert(edge(A, D).representativeWorkIds.map(_.value) == Vector(W3, W7))
    assert(
      edge(D, E).jointPublicationCount == 1L && edge(D, E).representativeWorkIds.map(
        _.value
      ) == Vector(W4)
    )
    assert(edge(E, G).jointPublicationCount == 1L && edge(E, G).firstCollaborationYear == 2020)
    assert(edge(F, H1).jointPublicationCount == 2L && edge(F, H1).lastCollaborationYear == 2023)
    assert(!es.exists(e => Set(e.researcherA.value, e.researcherB.value) == Set(A, G)))
    val wallEdges = fixture.edges(wall)
    assert(wallEdges.size == 16)
    val ag = wallEdges.find(e => Set(e.researcherA.value, e.researcherB.value) == Set(A, G)).get
    assert(
      ag.jointPublicationCount == 1L && ag.firstCollaborationYear == 2012 && ag.lastCollaborationYear == 2012
    )
  }

  test("§5.1 W15 RUN-CUR metrics, value by value") {
    val ms = fixture.metrics(cur).map(m => m.researcherId.value -> m).toMap
    // (P, C, T, M, W, component, componentSize, community, betweenness, coreness)
    val expected = Map(
      A -> (4, 3, 8, 3, 8, "cc-fixture-1", 8, "com-fixture-1", 0.0, 3),
      B -> (3, 3, 6, 3, 6, "cc-fixture-1", 8, "com-fixture-1", 0.0, 3),
      C -> (3, 3, 7, 3, 7, "cc-fixture-1", 8, "com-fixture-1", 0.0, 3),
      D -> (3, 4, 6, 3, 6, "cc-fixture-1", 8, "com-fixture-1", 12.0, 3),
      E -> (3, 4, 5, 2, 5, "cc-fixture-1", 8, "com-fixture-2", 12.0, 3),
      F -> (3, 3, 6, 2, 6, "cc-fixture-1", 8, "com-fixture-2", 0.0, 3),
      G -> (2, 3, 4, 2, 4, "cc-fixture-1", 8, "com-fixture-2", 0.0, 3),
      H1 -> (2, 3, 4, 2, 4, "cc-fixture-1", 8, "com-fixture-2", 0.0, 3),
      H2 -> (1, 1, 1, 1, 1, "cc-fixture-2", 3, "com-fixture-3", 0.0, 1),
      J -> (2, 2, 2, 1, 2, "cc-fixture-2", 3, "com-fixture-3", 1.0, 1),
      K -> (1, 1, 1, 1, 1, "cc-fixture-2", 3, "com-fixture-3", 0.0, 1)
    )
    expected.foreach { case (id, (p, c, t, m, w, cc, ccs, com, bet, core)) =>
      val r = ms(id)
      assert(
        (
          r.publicationCount,
          r.distinctCoauthorCount,
          r.totalCoauthorOccurrences,
          r.maximumCoauthorsOnOnePaper,
          r.weightedDegree
        ) ==
          (p.toLong, c.toLong, t.toLong, m.toLong, w.toLong),
        id
      )
      assert(
        (r.componentId, r.componentSize, r.communityId, r.bridgeScore, r.coreness) == (
          cc,
          ccs.toLong,
          Some(com),
          Some(bet),
          Some(core)
        ),
        id
      )
      assert(r.bridgeMeasureName.contains("betweenness-exact-unnormalized-fixture-v1"))
    }
    assert(java.lang.Double.toString(ms(C).averageCoauthorsPerPaper) == "2.3333333333333335")
    assert(java.lang.Double.toString(ms(E).averageCoauthorsPerPaper) == "1.6666666666666667")
    assert(ms(A).averageCoauthorsPerPaper == 2.0 && ms(H2).averageCoauthorsPerPaper == 1.0)
    assert(ms(A).maximumTeamWorkIds.map(_.value) == Vector(W7))
    assert(ms(E).maximumTeamWorkIds.map(_.value) == Vector(W5, W6))
    assert(ms.values.map(_.totalCoauthorOccurrences).sum == 50L)
  }

  test("§5.2 WALL rows for A and G; community, bridge and coreness absent") {
    val ms = fixture.metrics(wall).map(m => m.researcherId.value -> m).toMap
    val a = ms(A)
    assert(
      (
        a.publicationCount,
        a.distinctCoauthorCount,
        a.totalCoauthorOccurrences,
        a.maximumCoauthorsOnOnePaper,
        a.weightedDegree
      ) == (5L, 4L, 9L, 3L, 9L)
    )
    assert(java.lang.Double.toString(a.averageCoauthorsPerPaper) == "1.8")
    val g = ms(G)
    assert(
      (
        g.publicationCount,
        g.distinctCoauthorCount,
        g.totalCoauthorOccurrences,
        g.maximumCoauthorsOnOnePaper,
        g.weightedDegree
      ) == (3L, 4L, 5L, 2L, 5L)
    )
    assert(
      ms.values.forall(m => m.communityId.isEmpty && m.bridgeScore.isEmpty && m.coreness.isEmpty)
    )
    assert(ms(D).distinctCoauthorCount == 4L)
    assert(
      fixture.bridgeProfiles.get(wall).isEmpty && fixture.communities
        .get(wall)
        .isEmpty && fixture.components.get(wall).isEmpty
    )
  }

  test("§5.3 RUN-OLD trap: identical except D has distinctCoauthorCount 5; no WALL records") {
    val o = fixture.metrics(old).map(m => m.researcherId.value -> m.distinctCoauthorCount).toMap
    val c = fixture.metrics(cur).map(m => m.researcherId.value -> m.distinctCoauthorCount).toMap
    assert(o(D) == 5L)
    assert((o - D) == (c - D))
    assert(fixture.metrics.get(b(RunOld, 2012, 2024)).isEmpty)
  }

  test("§5.4 bridge profiles") {
    val ps = fixture.bridgeProfiles(cur).map(p => p.researcherId.value -> p).toMap
    assert(ps(D).degree == 4 && ps(D).crossCommunityDegree == 1 && ps(D).communitiesTouched == 2)
    assert(ps(D).participationCoefficient == 0.375 && ps(E).participationCoefficient == 0.375)
    assert(
      java.lang.Double.toString(ps(D).normalizedBetweenness) == java.lang.Double.toString(
        12.0 / 21.0
      )
    )
    assert(
      ps(J).degree == 2 && ps(J).normalizedBetweenness == 1.0 && ps(
        J
      ).crossCommunityDegree == 0 && ps(J).communitiesTouched == 1
    )
    Vector(A, B, C, F, G, H1).foreach(x =>
      assert(
        ps(x).degree == 3 && ps(x).crossCommunityDegree == 0 && ps(
          x
        ).participationCoefficient == 0.0
      )
    )
    Vector(H2, K).foreach(x => assert(ps(x).degree == 1))
  }

  test("§5.5 components, communities, population and paths") {
    val cs = fixture.components(cur).map(c => c.componentId -> c).toMap
    val cc1 = cs("cc-fixture-1")
    assert(cc1.size == 8 && cc1.pairCount == 28 && cc1.distanceSum == 52 && cc1.diameter == 3)
    assert(cc1.histogram.map(h => h.distance -> h.pairs) == Vector(1 -> 13, 2 -> 6, 3 -> 9))
    assert(java.lang.Double.toString(cc1.averageShortestPath) == "1.8571428571428572")
    val cc2 = cs("cc-fixture-2")
    assert(cc2.size == 3 && cc2.pairCount == 3 && cc2.distanceSum == 4 && cc2.diameter == 2)
    assert(cc2.histogram.map(h => h.distance -> h.pairs) == Vector(1 -> 2, 2 -> 1))
    assert(
      fixture.communities(cur).map(c => c.communityId -> c.size) == Vector(
        "com-fixture-1" -> 4,
        "com-fixture-2" -> 4,
        "com-fixture-3" -> 3
      )
    )
    val pop = fixture.populations(cur)
    assert(pop.size == 11 && pop.componentCount == 2 && pop.communityCount == 3)
    val ps = fixture.paths(cur)
    assert(
      ps.find(p => p.from.value == A && p.to.value == G).get.nodes.map(_.value) == Vector(
        A,
        D,
        E,
        G
      )
    )
    assert(ps.find(p => p.from.value == A && p.to.value == E).get.hopCount.contains(2))
    assert(ps.find(p => p.from.value == B && p.to.value == G).get.hopCount.contains(3))
    assert(
      ps.find(p => p.from.value == H1 && p.to.value == A).get.nodes.map(_.value) == Vector(
        H1,
        E,
        D,
        A
      )
    )
    assert(
      ps.find(p => p.from.value == A && p.to.value == K)
        .get
        .outcome == PathOutcome.NO_PATH_DIFFERENT_COMPONENTS
    )
  }

  // ---- CR1-9: complete literal tables -------------------------------------------------------------

  test("CR1-9 §3: every semantic text and score, verbatim") {
    val expected = Vector(
      (
        "SEM-1",
        0.91,
        "Dana Lopez studies distributed scheduling and works with both the storage group and the stream-processing group."
      ),
      ("SEM-2", 0.88, "Elif Kaya studies stream processing and dataflow systems."),
      ("SEM-3", 0.84, "A group working on replicated storage and consensus."),
      ("SEM-4", 0.83, "A group working on stream processing."),
      ("SEM-5", 0.95, Sem5Text),
      ("SEM-6", 0.80, "Hana Sato (Institution X) studies stream processing."),
      ("SEM-7", 0.79, "Hana Sato (Institution Y) studies compiler testing.")
    )
    assert(fixture.semanticDocs.map(d => (d.label, d.score, d.text)) == expected)
  }

  private val W1 = "scw1:00000000000000000000000000000f01"
  private val W2 = "scw1:00000000000000000000000000000f02"
  private val W8 = "scw1:00000000000000000000000000000f08"
  private val W9 = "scw1:00000000000000000000000000000f09"
  private val W10 = "scw1:00000000000000000000000000000f0a"
  private val W11 = "scw1:00000000000000000000000000000f0b"

  /** Record 002 §4: (endpoints, weight, works, first year, last year). */
  private val edgesW15 = Vector(
    (A, B, 3L, Vector(W1, W2, W7), 2016, 2022),
    (A, C, 3L, Vector(W1, W3, W7), 2016, 2022),
    (A, D, 2L, Vector(W3, W7), 2018, 2022),
    (B, C, 2L, Vector(W1, W7), 2016, 2022),
    (B, D, 1L, Vector(W7), 2022, 2022),
    (C, D, 2L, Vector(W3, W7), 2018, 2022),
    (D, E, 1L, Vector(W4), 2019, 2019),
    (E, F, 2L, Vector(W5, W6), 2020, 2021),
    (E, G, 1L, Vector(W5), 2020, 2020),
    (E, H1, 1L, Vector(W6), 2021, 2021),
    (F, G, 2L, Vector(W5, W8), 2020, 2023),
    (F, H1, 2L, Vector(W6, W8), 2021, 2023),
    (G, H1, 1L, Vector(W8), 2023, 2023),
    (J, K, 1L, Vector(W10), 2019, 2019),
    (H2, J, 1L, Vector(W11), 2020, 2020)
  )

  private def edgeRows(b: GraphBinding) =
    fixture
      .edges(b)
      .map(e =>
        (
          e.researcherA.value,
          e.researcherB.value,
          e.jointPublicationCount,
          e.representativeWorkIds.map(_.value),
          e.firstCollaborationYear,
          e.lastCollaborationYear
        )
      )

  test("CR1-9 §4: all 15 W15 edges, and WALL = those plus A-G, with weights, works and years") {
    assert(edgeRows(cur) == edgesW15)
    assert(edgeRows(wall) == edgesW15 :+ ((A, G, 1L, Vector(W9), 2012, 2012)))
  }

  test("CR1-9 §5.4: the complete bridge, community and core table") {
    // (degree, betweenness, normalized as fraction, cross-community degree, communities touched,
    //  participation coefficient, coreness)
    val expected = Map(
      A -> (3, 0.0, (0, 1), 0, 1, 0.0, 3),
      B -> (3, 0.0, (0, 1), 0, 1, 0.0, 3),
      C -> (3, 0.0, (0, 1), 0, 1, 0.0, 3),
      D -> (4, 12.0, (12, 21), 1, 2, 0.375, 3),
      E -> (4, 12.0, (12, 21), 1, 2, 0.375, 3),
      F -> (3, 0.0, (0, 1), 0, 1, 0.0, 3),
      G -> (3, 0.0, (0, 1), 0, 1, 0.0, 3),
      H1 -> (3, 0.0, (0, 1), 0, 1, 0.0, 3),
      H2 -> (1, 0.0, (0, 1), 0, 1, 0.0, 1),
      J -> (2, 1.0, (1, 1), 0, 1, 0.0, 1),
      K -> (1, 0.0, (0, 1), 0, 1, 0.0, 1)
    )
    val ps = fixture.bridgeProfiles(cur).map(p => p.researcherId.value -> p).toMap
    val ms = fixture.metrics(cur).map(m => m.researcherId.value -> m).toMap
    assert(ps.keySet == expected.keySet)
    expected.foreach { case (id, (deg, bet, (n, d), ccd, touched, pc, core)) =>
      val p = ps(id)
      assert(
        p.degree == deg && p.crossCommunityDegree == ccd && p.communitiesTouched == touched,
        id
      )
      assert(
        p.normalizedBetweenness == n.toDouble / d.toDouble && p.participationCoefficient == pc,
        id
      )
      assert(ms(id).bridgeScore.contains(bet) && ms(id).coreness.contains(core), id)
    }
  }
}
