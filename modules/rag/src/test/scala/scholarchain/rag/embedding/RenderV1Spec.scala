package scholarchain.rag.embedding

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.storage.embedding.{ContentRevision, LogicalIndex}

import RagEmbeddingTestSupport._

/** render-v1: golden texts and hashes, determinism, set-order independence, path-order meaning, no
  * run ID or model in text, and input validation. The golden texts and hashes were computed
  * independently of this code (a separate script over the documented template), then pinned.
  */
class RenderV1Spec extends AnyFunSuite {

  private def z(prefix: String, n: Int) = prefix + ":" + f"$n%032x"
  private def r(n: Int) = "Synthetic Researcher R" + n + " [" + z("scr1", n) + "]"
  private val t1 = "Synthetic Topic T1 [" + z("sct1", 1) + "]"
  private val i1 = "Synthetic Institution I1 [" + z("sci1", 1) + "]"
  private def w(n: Int) = "Synthetic Work W" + n + " [" + z("scw1", n) + "]"

  private val goldenTexts: Map[Int, String] = Map(
    1 -> Vector(
      "Researcher profile",
      "Researcher: " + r(1),
      "Active years: 2015-2020",
      "Topics: " + t1,
      "Institutions: " + i1,
      "Coauthors: " + r(2) + "; " + r(3),
      "Representative works: " + w(1),
      "Description: Fictional researcher invented for fixture p8-l1-fixture-v1. Works on " +
        "Synthetic Topic T1 with the fictional coauthors R2 and R3."
    ).mkString("\n"),
    2 -> Vector(
      "Collaboration community",
      "Community: Synthetic Community C1 [synthetic-community-c1]",
      "Active years: 2015-2020",
      "Members: " + r(1) + "; " + r(2) + "; " + r(3),
      "Topics: " + t1,
      "Institutions: " + i1,
      "Description: Fictional collaboration community invented for fixture p8-l1-fixture-v1. " +
        "Its fictional members share Synthetic Topic T1."
    ).mkString("\n"),
    3 -> Vector(
      "Representative paper",
      "Work: " + w(1),
      "Year: 2018",
      "Authors: " + r(1) + "; " + r(2),
      "Topics: " + t1,
      "Synthetic summary (not a real abstract): Invented summary for fixture p8-l1-fixture-v1. " +
        "This fictional work describes Synthetic Topic T1 and reports no real finding."
    ).mkString("\n"),
    4 -> Vector(
      "Collaboration path",
      "Path: " + r(1) + " -> " + r(2) + " -> " + r(3),
      "Active years: 2015-2020",
      "Hop 1: " + r(1) + " to " + r(2) + " via " + w(1),
      "Hop 2: " + r(2) + " to " + r(3) + " via " + w(2),
      "Description: Fictional coauthor path invented for fixture p8-l1-fixture-v1. Each hop " +
        "names a fictional supporting work."
    ).mkString("\n"),
    5 -> Vector(
      "Topic and institution summary",
      "Topic: " + t1,
      "Institution: " + i1,
      "Active years: 2015-2020",
      "Researchers: " + r(1) + "; " + r(2),
      "Description: Fictional summary invented for fixture p8-l1-fixture-v1. Synthetic Topic T1 " +
        "is studied at Synthetic Institution I1."
    ).mkString("\n")
  )

  /** SHA-256 of the exact UTF-8 bytes of each golden text (computed independently). */
  private val goldenHashes: Map[Int, String] = Map(
    1 -> "sha256:ec915d1df2d1f355b2ce313d4e49fb8de235d70fae695b79514d2428b982c901",
    2 -> "sha256:0134b7e0a4375e8787ef49a563d87851eb4068b08f962c0946775b8e8f78763b",
    3 -> "sha256:f927b009d92d673e77f86451768c4745cb6fde4a286f8593a4aa57d3e1a9a8e7",
    4 -> "sha256:275da49a4539f0a4a560932261cc54a4046ea9c52f1ce11aeae18ee1854b4439",
    5 -> "sha256:f334424581e268b8bc27de06e0225f8d8e7fa022752f8db07fd0990fc0ad292b"
  )

  private val goldenDocumentIds: Map[Int, String] = Map(
    1 -> ("researcher-profile:" + z("scr1", 1)),
    2 -> "collaboration-community:synthetic-community-c1",
    3 -> ("representative-paper:" + z("scw1", 1)),
    4 -> "collaboration-path:cp1:913c1f280ffc00a372fda8dedea3b92d",
    5 -> "topic-institution-summary:tis1:70a03eac3a23affa9bce6d1db4de2a56"
  )

  private def unitInput(n: Int): RenderInput = fixture.units.find(_.number == n).get.input

  test("the five fixture documents render to the golden texts, hashes and document IDs") {
    (1 to 5).foreach { n =>
      val doc = right(RenderV1.render(unitInput(n)))
      assert(doc.text == goldenTexts(n), "unit " + n)
      assert(ContentRevision.of(doc.text) == goldenHashes(n), "unit " + n)
      assert(goldenHashes(n) == ContentRevision.of(goldenTexts(n)))
      assert(doc.logicalDocumentId == goldenDocumentIds(n), "unit " + n)
      assert(doc.renderPolicyVersion == "render-v1")
    }
  }

  test("each document type maps to its logical index and document type") {
    val expected = Map(
      1 -> (LogicalIndex.ResearcherProfile, "researcher-profile"),
      2 -> (LogicalIndex.CollaborationCommunity, "collaboration-community"),
      3 -> (LogicalIndex.PaperAbstract, "representative-paper"),
      4 -> (LogicalIndex.CollaborationPath, "collaboration-path"),
      5 -> (LogicalIndex.TopicInstitutionSummary, "topic-institution-summary")
    )
    (1 to 5).foreach { n =>
      val doc = right(RenderV1.render(unitInput(n)))
      assert((doc.logicalIndex, doc.documentType) == expected(n))
    }
  }

  test("rendering is deterministic across calls and independent of set input order") {
    val profile = RenderInput.ResearcherProfile(
      researcher(1),
      window,
      Vector(topic(3), topic(1), topic(2)),
      Vector(institution(2), institution(1)),
      Vector(researcher(4), researcher(2), researcher(3)),
      Vector(work(9), work(1)),
      "Fictional researcher used by a test."
    )
    val permuted = profile.copy(
      topics = profile.topics.reverse,
      institutions = profile.institutions.reverse,
      coauthors = Vector(researcher(3), researcher(4), researcher(2)),
      representativeWorks = profile.representativeWorks.reverse
    )
    val a = right(RenderV1.render(profile))
    assert(right(RenderV1.render(profile)) == a)
    assert(right(RenderV1.render(permuted)) == a)
    assert(a.topicIds.map(_.value) == Vector(1, 2, 3).map(z("sct1", _)))
    val community = RenderInput.CollaborationCommunity(
      "synthetic-community-x",
      "Synthetic Community X",
      window,
      Vector(researcher(3), researcher(1), researcher(2)),
      Vector(topic(1)),
      Vector.empty,
      "Fictional community."
    )
    assert(
      right(RenderV1.render(community)) ==
        right(RenderV1.render(community.copy(members = community.members.reverse)))
    )
    val paper = RenderInput.RepresentativePaper(
      work(5),
      Some(2019),
      Vector(researcher(2), researcher(1)),
      Vector(topic(2), topic(1)),
      "Invented summary."
    )
    assert(
      right(RenderV1.render(paper)) ==
        right(
          RenderV1.render(
            paper.copy(authors = paper.authors.reverse, topics = paper.topics.reverse)
          )
        )
    )
  }

  test("a path is ordered: reversing it changes the text and the logical document ID") {
    val path = RenderInput.CollaborationPath(
      Vector(researcher(1), researcher(2), researcher(3)),
      Vector(Vector(work(2), work(1)), Vector(work(3))),
      window,
      "Fictional path."
    )
    val reversed = path.copy(
      researchers = path.researchers.reverse,
      hopWorks = path.hopWorks.reverse
    )
    val a = right(RenderV1.render(path))
    val b = right(RenderV1.render(reversed))
    assert(a.text != b.text)
    assert(a.logicalDocumentId != b.logicalDocumentId)
    // Works inside one hop are a set.
    val swapped = path.copy(hopWorks = Vector(Vector(work(1), work(2)), Vector(work(3))))
    assert(right(RenderV1.render(swapped)) == a)
    assert(a.workIds.map(_.value) == Vector(1, 2, 3).map(z("scw1", _)))
    assert(a.researcherIds.map(_.value) == Vector(1, 2, 3).map(z("scr1", _)))
  }

  test("no run ID, model or fingerprint enters the text, document ID or vector key") {
    val a = fixtureUnits(runId(0xa))
    val d = fixtureUnits(runId(0xd))
    assert(a.map(_.workUnit.text) == d.map(_.workUnit.text))
    assert(a.map(_.workUnit.contentRevision) == d.map(_.workUnit.contentRevision))
    assert(a.map(_.workUnit.logicalDocumentId) == d.map(_.workUnit.logicalDocumentId))
    assert(a.map(_.workUnit.vectorKey) == d.map(_.workUnit.vectorKey))
    assert(a.map(_.workUnit.provenance.runId) != d.map(_.workUnit.provenance.runId))
    a.foreach { u =>
      val t = u.workUnit.text
      Vector("run-", "fake-hash", "efp1-", "fake", "model", "render-v1", "chunk-v1").foreach { s =>
        assert(!t.contains(s), "text of unit " + u.unitNumber + " contains " + s)
      }
      assert(!u.workUnit.logicalDocumentId.contains("run-"))
    }
  }

  test("the representative paper is labeled as a synthetic summary, not a real abstract") {
    val doc = right(RenderV1.render(unitInput(3)))
    assert(doc.text.contains("Synthetic summary (not a real abstract): "))
  }

  test("invalid inputs are refused with a reason") {
    val base = RenderInput.ResearcherProfile(
      researcher(1),
      window,
      Vector(topic(1)),
      Vector.empty,
      Vector(researcher(2)),
      Vector.empty,
      "Fictional researcher."
    )
    def refused(i: RenderInput, fragment: String): Unit = {
      val problems = left(RenderV1.render(i))
      assert(problems.exists(_.contains(fragment)), problems.toString)
    }
    refused(base.copy(description = " "), "must not be blank")
    refused(base.copy(description = "two\nlines"), "control character")
    refused(base.copy(description = "a\tb"), "control character")
    refused(base.copy(description = "double  space"), "repeated spaces")
    refused(base.copy(description = " leading"), "leading")
    refused(base.copy(description = "Café"), "NFC")
    refused(base.copy(description = "x" * (RenderV1.MaxDescriptionChars + 1)), "longer than")
    refused(base.copy(researcher = researcher(1).copy(label = "R [1]")), "[ or ]")
    refused(base.copy(topics = Vector(topic(1), topic(1))), "must not repeat an ID")
    refused(base.copy(coauthors = Vector(researcher(1))), "profiled researcher")
    refused(
      RenderInput.CollaborationPath(Vector(researcher(1)), Vector.empty, window, "x"),
      "at least 2"
    )
    refused(
      RenderInput
        .CollaborationPath(Vector(researcher(1), researcher(2)), Vector.empty, window, "x"),
      "one entry per hop"
    )
    refused(
      RenderInput.CollaborationPath(
        Vector(researcher(1), researcher(2)),
        Vector(Vector.empty),
        window,
        "x"
      ),
      "must not be empty"
    )
    refused(
      RenderInput.CollaborationPath(
        Vector(researcher(1), researcher(2), researcher(3)),
        Vector(Vector(work(1)), Vector(work(1).copy(label = "Other label"))),
        window,
        "x"
      ),
      "one label"
    )
    refused(
      RenderInput.TopicInstitutionSummary(None, None, window, Vector.empty, "x"),
      "at least one"
    )
    refused(
      RenderInput.CollaborationCommunity(
        "has space",
        "C",
        window,
        Vector(researcher(1)),
        Vector.empty,
        Vector.empty,
        "x"
      ),
      "communityId"
    )
    refused(
      RenderInput.RepresentativePaper(work(1), Some(-5), Vector.empty, Vector.empty, "x"),
      "not a valid year"
    )
  }

  test("optional lines are omitted when empty, never rendered blank") {
    val doc = right(
      RenderV1.render(
        RenderInput.TopicInstitutionSummary(
          None,
          Some(institution(1)),
          None,
          Vector.empty,
          "Only an institution."
        )
      )
    )
    assert(
      doc.text == "Topic and institution summary\nInstitution: " + i1 + "\nDescription: Only an institution."
    )
    assert(!doc.text.split("\n", -1).exists(_.isEmpty))
  }
}
