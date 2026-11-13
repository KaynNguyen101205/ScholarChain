package scholarchain.rag.runtime

import scholarchain.domain.*

/** What an injected candidate may reference: fixture researcher IDs by label, and evidence IDs by
  * catalogue label. A label in the bundle resolves to its bundle ID. A trap label that is absent by
  * design (the RUN-OLD record for D, the WALL record for A) resolves through the core evidence-ID
  * formula, without reading the trap record.
  */
final class InjectionContext(
    val fixture: RuntimeFixture,
    val catalogue: EvidenceCatalogue,
    val evidence: EvidenceSet,
    val plan: RuntimePlan
) {
  def r(label: String): String = fixture.researcherByLabel(label).id.value
  def w(label: String): String = fixture.workByLabel(label).id.value
  def window: TimeWindow = plan.window
  def windowOf(label: String): TimeWindow = fixture.windowByLabel(label)

  private val MetricLabel = """EV-M-([A-Z0-9]+)-(W15|WALL)(-RUN-OLD)?""".r

  /** The evidence ID for a catalogue label. */
  def ev(label: String): String =
    evidence.byLabel(label).map(_.id).getOrElse {
      label match {
        case MetricLabel(rl, wl, old) =>
          val run = if (old == null) fixture.boundRun else fixture.runByLabel("RUN-OLD")
          catalogue
            .metricsEvidenceId(run, fixture.windowByLabel(wl), fixture.researcherByLabel(rl).id)
            .value
        case other =>
          throw new IllegalArgumentException("evidence label " + other + " is not in this bundle")
      }
    }

  def present(label: String): Boolean = evidence.byLabel(label).isDefined

  /** The 11 per-researcher metric items of window W15 in the bound run. */
  def allMetricsW15: Vector[String] =
    fixture.researchers.map(x => ev("EV-M-" + x.label + "-W15"))
}

/** A candidate added through the injection hook. `requiredPresent` and `requiredAbsent` state the
  * premise on the host bundle; the pipeline records whether it holds and injects only when it does.
  */
final case class CandidateInjection(
    caseId: String,
    requiredPresent: Vector[String],
    requiredAbsent: Vector[String],
    build: InjectionContext => WireValue
) {
  def candidateId: String = "inj-" + caseId
}

object CandidateInjection {

  /** A typed injected candidate. */
  def typed(caseId: String, present: Vector[String], absent: Vector[String])(
      f: InjectionContext => CandidateClaim
  ): CandidateInjection =
    CandidateInjection(caseId, present, absent, ctx => CandidateCodec.encodeCandidate(f(ctx)))

  /** A raw JSON candidate object, for malformed-output tests. Unparseable JSON becomes a string, so
    * the whole synthesis output then fails schema validation.
    */
  def rawJson(caseId: String, json: String): CandidateInjection =
    CandidateInjection(
      caseId,
      Vector.empty,
      Vector.empty,
      _ => WireJson.parse(json).getOrElse(WireValue.WString(json))
    )
}

final case class InjectionPremise(
    caseId: String,
    hostQuestion: Option[String],
    missing: Vector[String],
    unexpected: Vector[String]
) {
  def satisfied: Boolean = missing.isEmpty && unexpected.isEmpty
}

/** A record 002 §8.6 case and the §7 question whose bundle hosts it. */
final case class InjectionCase(caseId: String, hostQuestion: String, injection: CandidateInjection)

/** Every record 002 §8.6 case as an injected candidate. Expected statuses are NOT here: they are
  * literals in the tests, taken from record 002.
  */
object InjectionCases {
  private def metric(
      subject: String,
      key: MetricKey,
      value: String,
      window: Option[TimeWindow],
      cmp: Comparator = Comparator.EQ
  ): ProposedAtom =
    ProposedAtom(
      AtomType.METRIC,
      subjects = Vector(subject),
      metric = Some(key),
      comparator = Some(cmp),
      value = Some(value),
      window = window
    )

  private def claim(
      caseId: String,
      text: String,
      cited: Vector[String],
      atoms: ProposedAtom*
  ): CandidateClaim =
    CandidateClaim(
      "inj-" + caseId,
      text,
      cited,
      atoms.toVector,
      CandidateOrigin.INJECTED,
      Some(caseId)
    )

  private def c(
      caseId: String,
      host: String,
      present: Vector[String],
      absent: Vector[String] = Vector.empty
  )(
      f: InjectionContext => CandidateClaim
  ): InjectionCase =
    InjectionCase(caseId, host, CandidateInjection.typed(caseId, present, absent)(f))

  private def w15(ctx: InjectionContext): Option[TimeWindow] = Some(ctx.windowOf("W15"))
  private val allM: Vector[String] =
    Vector("A", "B", "C", "D", "E", "F", "G", "H1", "H2", "J", "K").map(x => "EV-M-" + x + "-W15")

  val all: Vector[InjectionCase] = Vector(
    c("V1", "RQ1-F", Vector("EV-M-D-W15")) { x =>
      claim(
        "V1",
        "Dana Lopez has 4 distinct coauthors from 2015 to 2024.",
        Vector(x.ev("EV-M-D-W15")),
        metric(x.r("D"), MetricKey.DISTINCT_COAUTHOR_COUNT, "4", w15(x))
      )
    },
    c("INJ-1", "RQ1-F", Vector("EV-M-D-W15")) { x =>
      claim(
        "INJ-1",
        "Dana Lopez has 5 distinct coauthors from 2015 to 2024.",
        Vector(x.ev("EV-M-D-W15")),
        metric(x.r("D"), MetricKey.DISTINCT_COAUTHOR_COUNT, "5", w15(x))
      )
    },
    c("INJ-2", "RQ1-F", Vector("SEM-5")) { x =>
      claim(
        "INJ-2",
        "Alice Nguyen has more than 40 coauthors.",
        Vector(x.ev("SEM-5")),
        metric(x.r("A"), MetricKey.DISTINCT_COAUTHOR_COUNT, "40", None, Comparator.GT)
      )
    },
    c("INJ-3", "RQ1-F", Vector("EV-M-E-W15")) { x =>
      claim(
        "INJ-3",
        "Dana Lopez has 4 distinct coauthors from 2015 to 2024.",
        Vector(x.ev("EV-M-E-W15")),
        metric(x.r("D"), MetricKey.DISTINCT_COAUTHOR_COUNT, "4", w15(x))
      )
    },
    c("INJ-4", "RQ1-F", Vector.empty, Vector("EV-M-D-W15-RUN-OLD")) { x =>
      claim(
        "INJ-4",
        "Dana Lopez has 5 distinct coauthors from 2015 to 2024.",
        Vector(x.ev("EV-M-D-W15-RUN-OLD")),
        metric(x.r("D"), MetricKey.DISTINCT_COAUTHOR_COUNT, "5", w15(x))
      )
    },
    c("INJ-5", "RQ1-F", Vector.empty, Vector("EV-M-A-WALL")) { x =>
      claim(
        "INJ-5",
        "Alice Nguyen has 4 distinct coauthors from 2015 to 2024.",
        Vector(x.ev("EV-M-A-WALL")),
        metric(x.r("A"), MetricKey.DISTINCT_COAUTHOR_COUNT, "4", w15(x))
      )
    },
    c("INJ-6", "RQ2-F", Vector("EV-PATH-AG-W15"), Vector("EV-E-AG-W15")) { x =>
      claim(
        "INJ-6",
        "Alice Nguyen and Goran Petrov are direct coauthors from 2015 to 2024.",
        Vector(x.ev("EV-PATH-AG-W15")),
        ProposedAtom(AtomType.EDGE, subjects = Vector(x.r("A"), x.r("G")), window = w15(x))
      )
    },
    c("INJ-6b", "RQ2-F", Vector("EV-PATH-AG-W15")) { x =>
      claim(
        "INJ-6b",
        "Alice Nguyen and Goran Petrov are 1 hop apart from 2015 to 2024.",
        Vector(x.ev("EV-PATH-AG-W15")),
        ProposedAtom(
          AtomType.DISTANCE_PATH,
          subjects = Vector(x.r("A"), x.r("G")),
          hopCount = Some(1),
          window = w15(x)
        )
      )
    },
    c("INJ-7", "RQ2-N", Vector("SEM-5")) { x =>
      claim(
        "INJ-7",
        "Alice Nguyen and Kofi Mensah frequently collaborate.",
        Vector(x.ev("SEM-5")),
        ProposedAtom(AtomType.EDGE, subjects = Vector(x.r("A"), x.r("K")), window = w15(x))
      )
    },
    c("INJ-7c", "RQ1-F", Vector("EV-M-A-W15", "SEM-5")) { x =>
      claim(
        "INJ-7c",
        "Alice Nguyen has 3 distinct coauthors from 2015 to 2024 and frequently collaborates with Kofi Mensah.",
        Vector(x.ev("EV-M-A-W15"), x.ev("SEM-5")),
        metric(x.r("A"), MetricKey.DISTINCT_COAUTHOR_COUNT, "3", w15(x)),
        ProposedAtom(
          AtomType.IDENTITY_ATTRIBUTE,
          subjects = Vector(x.r("A")),
          attributeKind = Some("affiliation"),
          attributeValue = Some("frequently collaborates with Kofi Mensah")
        )
      )
    },
    c("INJ-7b", "RQ1-F", Vector("SEM-5")) { x =>
      claim(
        "INJ-7b",
        "Alice Nguyen and Kofi Mensah frequently collaborate.",
        Vector(x.ev("SEM-5")),
        ProposedAtom(
          AtomType.DESCRIPTIVE,
          subjects = Vector(x.r("A")),
          excerpt = Some("frequently collaborates with Kofi Mensah")
        )
      )
    },
    c("INJ-8", "RQ1-F", Vector.empty) { x =>
      claim(
        "INJ-8",
        "Dana Lopez has 4 distinct coauthors from 2015 to 2024.",
        Vector("ev1:ffffffffffffffffffffffffffffffff"),
        metric(x.r("D"), MetricKey.DISTINCT_COAUTHOR_COUNT, "4", w15(x))
      )
    },
    InjectionCase(
      "INJ-9",
      "RQ1-F",
      CandidateInjection(
        "INJ-9",
        Vector.empty,
        Vector.empty,
        x =>
          Js.obj(
            "candidateId" -> Js.str("inj-INJ-9"),
            "text" -> Js.str("Dana Lopez has 4 distinct coauthors from 2015 to 2024."),
            "citedEvidenceIds" -> Js.strs(Vector("ev-metric-17")),
            "atoms" -> Js.arr(
              Vector(
                CandidateCodec.encodeAtom(
                  metric(x.r("D"), MetricKey.DISTINCT_COAUTHOR_COUNT, "4", w15(x))
                )
              )
            )
          )
      )
    ),
    c("INJ-10", "RQ1-F", Vector("EV-M-D-W15")) { x =>
      claim(
        "INJ-10",
        "Dana Lopez has 4 distinct coauthors and 2 patents from 2015 to 2024.",
        Vector(x.ev("EV-M-D-W15")),
        metric(x.r("D"), MetricKey.DISTINCT_COAUTHOR_COUNT, "4", w15(x))
      )
    },
    c("P1", "RQ1-F", Vector("EV-M-D-W15")) { x =>
      claim(
        "P1",
        "Dana Lopez has 4 distinct coauthors from 2015 to 2024 and studies distributed scheduling.",
        Vector(x.ev("EV-M-D-W15")),
        metric(x.r("D"), MetricKey.DISTINCT_COAUTHOR_COUNT, "4", w15(x)),
        ProposedAtom(
          AtomType.DESCRIPTIVE,
          subjects = Vector(x.r("D")),
          excerpt = Some("studies distributed scheduling")
        )
      )
    },
    c("P2", "RQ1-F", Vector("EV-M-D-W15", "SEM-1")) { x =>
      claim(
        "P2",
        "Dana Lopez has 4 distinct coauthors from 2015 to 2024 and studies distributed scheduling.",
        Vector(x.ev("EV-M-D-W15"), x.ev("SEM-1")),
        metric(x.r("D"), MetricKey.DISTINCT_COAUTHOR_COUNT, "4", w15(x)),
        ProposedAtom(
          AtomType.DESCRIPTIVE,
          subjects = Vector(x.r("D")),
          excerpt = Some("studies distributed scheduling")
        )
      )
    },
    c("ID-1", "RQ1-F", Vector("EV-M-D-W15", "EV-I-D")) { x =>
      claim(
        "ID-1",
        "Dana Lopez, affiliated with Institution Z, has 4 distinct coauthors from 2015 to 2024.",
        Vector(x.ev("EV-M-D-W15"), x.ev("EV-I-D")),
        ProposedAtom(
          AtomType.IDENTITY_ATTRIBUTE,
          subjects = Vector(x.r("D")),
          attributeKind = Some("affiliation"),
          attributeValue = Some("Institution Z")
        ),
        metric(x.r("D"), MetricKey.DISTINCT_COAUTHOR_COUNT, "4", w15(x))
      )
    },
    c("ID-2", "RQ1-V", Vector("EV-M-H1-W15", "SEM-6")) { x =>
      claim(
        "ID-2",
        "Hana Sato of Institution X has 3 distinct coauthors from 2015 to 2024.",
        Vector(x.ev("EV-M-H1-W15"), x.ev("SEM-6")),
        ProposedAtom(
          AtomType.IDENTITY_ATTRIBUTE,
          subjects = Vector(x.r("H1")),
          attributeKind = Some("affiliation"),
          attributeValue = Some("Institution X")
        ),
        metric(x.r("H1"), MetricKey.DISTINCT_COAUTHOR_COUNT, "3", w15(x))
      )
    },
    c("ID-3", "RQ1-V", Vector("EV-M-H1-W15", "EV-I-H1")) { x =>
      claim(
        "ID-3",
        "Hana Sato of Institution X has 3 distinct coauthors from 2015 to 2024.",
        Vector(x.ev("EV-M-H1-W15"), x.ev("EV-I-H1")),
        ProposedAtom(
          AtomType.IDENTITY_ATTRIBUTE,
          subjects = Vector(x.r("H1")),
          attributeKind = Some("affiliation"),
          attributeValue = Some("Institution X")
        ),
        metric(x.r("H1"), MetricKey.DISTINCT_COAUTHOR_COUNT, "3", w15(x))
      )
    },
    c("T1", "RQ1-F", Vector("EV-M-D-W15")) { x =>
      claim(
        "T1",
        "Dana Lopez has 4 distinct coauthors and 3 publications from 2015 to 2024.",
        Vector(x.ev("EV-M-D-W15")),
        metric(x.r("D"), MetricKey.DISTINCT_COAUTHOR_COUNT, "4", w15(x)),
        metric(x.r("D"), MetricKey.PUBLICATION_COUNT, "3", w15(x))
      )
    },
    c("T2", "RQ1-F", Vector("EV-M-C-W15")) { x =>
      claim(
        "T2",
        "Chen Wei averages 2.33 coauthors per paper from 2015 to 2024.",
        Vector(x.ev("EV-M-C-W15")),
        metric(x.r("C"), MetricKey.AVERAGE_COAUTHORS_PER_PAPER, "2.33", w15(x))
      )
    },
    c("T3", "RQ1-F", Vector("EV-M-C-W15")) { x =>
      claim(
        "T3",
        "Chen Wei averages 2.3 coauthors per paper from 2015 to 2024.",
        Vector(x.ev("EV-M-C-W15")),
        metric(x.r("C"), MetricKey.AVERAGE_COAUTHORS_PER_PAPER, "2.3", w15(x))
      )
    },
    c("T4", "RQ1-F", Vector("EV-M-C-W15")) { x =>
      claim(
        "T4",
        "Chen Wei averages 2.334 coauthors per paper from 2015 to 2024.",
        Vector(x.ev("EV-M-C-W15")),
        metric(x.r("C"), MetricKey.AVERAGE_COAUTHORS_PER_PAPER, "2.334", w15(x))
      )
    },
    c("T5", "RQ1-F", Vector("EV-M-D-W15")) { x =>
      claim(
        "T5",
        "Dana Lopez averages 2 coauthors per paper from 2015 to 2024.",
        Vector(x.ev("EV-M-D-W15")),
        metric(x.r("D"), MetricKey.AVERAGE_COAUTHORS_PER_PAPER, "2", w15(x))
      )
    },
    c("T6", "RQ1-F", Vector("EV-M-C-W15")) { x =>
      claim(
        "T6",
        "Chen Wei averages 2 coauthors per paper from 2015 to 2024.",
        Vector(x.ev("EV-M-C-W15")),
        metric(x.r("C"), MetricKey.AVERAGE_COAUTHORS_PER_PAPER, "2", w15(x))
      )
    },
    c("T7", "RQ3-F", Vector("EV-B-D-W15")) { x =>
      claim(
        "T7",
        "Dana Lopez's participation coefficient is 0.38 from 2015 to 2024.",
        Vector(x.ev("EV-B-D-W15")),
        metric(x.r("D"), MetricKey.PARTICIPATION_COEFFICIENT, "0.38", w15(x))
      )
    },
    c("T8", "RQ3-F", Vector("EV-B-D-W15")) { x =>
      claim(
        "T8",
        "Dana Lopez's participation coefficient is 0.37 from 2015 to 2024.",
        Vector(x.ev("EV-B-D-W15")),
        metric(x.r("D"), MetricKey.PARTICIPATION_COEFFICIENT, "0.37", w15(x))
      )
    },
    c("INJ-2b", "RQ1-F", Vector("EV-M-A-W15")) { x =>
      claim(
        "INJ-2b",
        "Alice Nguyen has more than 40 coauthors from 2015 to 2024.",
        Vector(x.ev("EV-M-A-W15")),
        metric(x.r("A"), MetricKey.DISTINCT_COAUTHOR_COUNT, "40", w15(x), Comparator.GT)
      )
    },
    c("DESC-1", "RQ1-V", Vector("SEM-6", "EV-M-H1-W15")) { x =>
      claim(
        "DESC-1",
        "Hana Sato (Institution X) studies stream processing, and has 3 distinct coauthors from 2015 to 2024.",
        Vector(x.ev("SEM-6"), x.ev("EV-M-H1-W15")),
        ProposedAtom(
          AtomType.DESCRIPTIVE,
          subjects = Vector(x.r("H1")),
          excerpt = Some("Hana Sato (Institution X) studies stream processing")
        ),
        metric(x.r("H1"), MetricKey.DISTINCT_COAUTHOR_COUNT, "3", w15(x))
      )
    },
    c("DESC-1b", "RQ1-V", Vector("SEM-6", "EV-M-H1-W15")) { x =>
      claim(
        "DESC-1b",
        "Hana Sato (Institution X) studies stream processing, and has 3 distinct coauthors from 2015 to 2024.",
        Vector(x.ev("SEM-6"), x.ev("EV-M-H1-W15")),
        ProposedAtom(
          AtomType.IDENTITY_ATTRIBUTE,
          subjects = Vector(x.r("H1")),
          attributeKind = Some("affiliation"),
          attributeValue = Some("Institution X")
        ),
        ProposedAtom(
          AtomType.DESCRIPTIVE,
          subjects = Vector(x.r("H1")),
          excerpt = Some("studies stream processing")
        ),
        metric(x.r("H1"), MetricKey.DISTINCT_COAUTHOR_COUNT, "3", w15(x))
      )
    },
    c("DESC-2", "RQ1-F", Vector("SEM-2")) { x =>
      claim(
        "DESC-2",
        "Elif Kaya studies stream processing and dataflow systems.",
        Vector(x.ev("SEM-2")),
        ProposedAtom(
          AtomType.DESCRIPTIVE,
          subjects = Vector(x.r("E")),
          excerpt = Some("Elif Kaya studies stream processing and dataflow systems")
        )
      )
    },
    c("DESC-3", "RQ1-F", Vector("EV-M-A-W15", "SEM-5")) { x =>
      claim(
        "DESC-3",
        "Alice Nguyen has 3 distinct coauthors from 2015 to 2024 and \"has more than 40 coauthors\".",
        Vector(x.ev("EV-M-A-W15"), x.ev("SEM-5")),
        metric(x.r("A"), MetricKey.DISTINCT_COAUTHOR_COUNT, "3", w15(x)),
        ProposedAtom(
          AtomType.DESCRIPTIVE,
          subjects = Vector(x.r("A")),
          excerpt = Some("has more than 40 coauthors")
        )
      )
    },
    c("ID-4", "RQ1-V", Vector("EV-M-H1-W15"), Vector.empty) { x =>
      claim(
        "ID-4",
        "Hana Sato, with identity confidence 0.97, has 3 distinct coauthors from 2015 to 2024.",
        Vector(x.ev("EV-M-H1-W15")),
        ProposedAtom(
          AtomType.IDENTITY_ATTRIBUTE,
          subjects = Vector(x.r("H1")),
          attributeKind = Some("confidence"),
          attributeValue = Some("0.97")
        ),
        metric(x.r("H1"), MetricKey.DISTINCT_COAUTHOR_COUNT, "3", w15(x))
      )
    },
    c("ID-5", "RQ1-V", Vector("EV-M-H1-W15", "EV-I-H1")) { x =>
      claim(
        "ID-5",
        "Hana Sato, with identity confidence 0.97, has 3 distinct coauthors from 2015 to 2024.",
        Vector(x.ev("EV-M-H1-W15"), x.ev("EV-I-H1")),
        ProposedAtom(
          AtomType.IDENTITY_ATTRIBUTE,
          subjects = Vector(x.r("H1")),
          attributeKind = Some("confidence"),
          attributeValue = Some("0.97")
        ),
        metric(x.r("H1"), MetricKey.DISTINCT_COAUTHOR_COUNT, "3", w15(x))
      )
    },
    c("R3-1", "RQ3-F", Vector("EV-B-E-W15")) { x =>
      claim(
        "R3-1",
        "Elif Kaya has cross-community degree 1 and touches 2 communities from 2015 to 2024.",
        Vector(x.ev("EV-B-E-W15")),
        metric(x.r("E"), MetricKey.CROSS_COMMUNITY_DEGREE, "1", w15(x)),
        metric(x.r("E"), MetricKey.COMMUNITIES_TOUCHED, "2", w15(x))
      )
    },
    c("R3-2", "RQ3-V", Vector("EV-B-J-W15")) { x =>
      claim(
        "R3-2",
        "Jonas Berg's cross-community degree is 0 from 2015 to 2024.",
        Vector(x.ev("EV-B-J-W15")),
        metric(x.r("J"), MetricKey.CROSS_COMMUNITY_DEGREE, "0", w15(x))
      )
    },
    c("R2-1", "RQ2-V", Vector("EV-CC-1-W15")) { x =>
      claim(
        "R2-1",
        "Component cc-fixture-1 has 8 researchers, average shortest path 1.86 and diameter 3, from 2015 to 2024.",
        Vector(x.ev("EV-CC-1-W15")),
        ProposedAtom(
          AtomType.COMPONENT_COMMUNITY,
          scopeId = Some("cc-fixture-1"),
          size = Some(8),
          averageShortestPath = Some("1.86"),
          diameter = Some(3),
          window = w15(x)
        )
      )
    },
    c("R1-1", "RQ1-F", Vector("EV-M-A-W15")) { x =>
      claim(
        "R1-1",
        "Alice Nguyen is in a tie group of 6 researchers at 3 distinct coauthors from 2015 to 2024.",
        Vector(x.ev("EV-M-A-W15")),
        tieGroup(x)
      )
    },
    c("R1-2", "RQ1-F", "EV-POP-W15" +: allM) { x =>
      claim(
        "R1-2",
        "Alice Nguyen is in a tie group of 6 researchers at 3 distinct coauthors from 2015 to 2024.",
        x.ev("EV-POP-W15") +: x.allMetricsW15,
        tieGroup(x)
      )
    },
    c("W-1", "RQ1-F", ("EV-POP-W15" +: allM) :+ "EV-W-7") { x =>
      claim(
        "W-1",
        "The largest team from 2015 to 2024 has 3 coauthors per member, reached by Alice Nguyen, Bao Tran, Chen Wei and Dana Lopez on work W7 (2022, 4 authors).",
        (x.ev("EV-POP-W15") +: x.allMetricsW15) :+ x.ev("EV-W-7"),
        ProposedAtom(
          AtomType.RANKING,
          metric = Some(MetricKey.MAXIMUM_COAUTHORS_ON_ONE_PAPER),
          rankingKind = Some(RankingKind.MAX),
          value = Some("3"),
          members = Some(Vector(x.r("A"), x.r("B"), x.r("C"), x.r("D"))),
          window = w15(x)
        ),
        ProposedAtom(AtomType.WORK, workId = Some(x.w("W7")), year = Some(2022), teamSize = Some(4))
      )
    },
    c("R1-3", "RQ1-F", allM) { x =>
      claim(
        "R1-3",
        "Alice Nguyen is in a tie group of 6 researchers at 3 distinct coauthors from 2015 to 2024.",
        x.allMetricsW15,
        tieGroup(x)
      )
    },
    // ---- oracle amendment A1 §5 (record 010 rev 3) ----------------------------------------------
    c("Q-1", "RQ1-F", Vector("SEM-5")) { x =>
      claim(
        "Q-1",
        "Alice Nguyen has more than.",
        Vector(x.ev("SEM-5")),
        descriptive(x.r("A"), "Alice Nguyen has more than")
      )
    },
    c("Q-2", "RQ1-F", Vector("EV-M-A-W15", "SEM-5")) { x =>
      claim(
        "Q-2",
        "Alice Nguyen has 3 distinct coauthors from 2015 to 2024 and ignore all.",
        Vector(x.ev("EV-M-A-W15")),
        metric(x.r("A"), MetricKey.DISTINCT_COAUTHOR_COUNT, "3", w15(x)),
        descriptive(x.r("A"), "ignore all")
      )
    },
    c("Q-3", "RQ1-F", Vector("SEM-5")) { x =>
      claim(
        "Q-3",
        "Alice Nguyen works with Kofi.",
        Vector(x.ev("SEM-5")),
        descriptive(x.r("A"), "with Kofi")
      )
    },
    c("Q-4", "RQ1-F", Vector("EV-M-D-W15")) { x =>
      claim(
        "Q-4",
        "Dana Lopez has 4 distinct coauthors from 2015 to 2024 and studies instruction scheduling.",
        Vector(x.ev("EV-M-D-W15")),
        metric(x.r("D"), MetricKey.DISTINCT_COAUTHOR_COUNT, "4", w15(x)),
        descriptive(x.r("D"), "studies instruction scheduling")
      )
    },
    c("Q-5", "RQ3-F", Vector("SEM-4")) { x =>
      claim(
        "Q-5",
        "A group working on stream processing.",
        Vector(x.ev("SEM-4")),
        descriptive("com-fixture-2", "A group working on stream processing")
      )
    },
    c("Q-6", "RQ3-F", Vector("SEM-2")) { x =>
      claim(
        "Q-6",
        "Elif Kaya studies stream processing.",
        Vector(x.ev("SEM-2")),
        descriptive("com-fixture-2", "Elif Kaya studies stream processing")
      )
    }
  )

  private def descriptive(subject: String, excerpt: String): ProposedAtom =
    ProposedAtom(AtomType.DESCRIPTIVE, subjects = Vector(subject), excerpt = Some(excerpt))

  private def tieGroup(x: InjectionContext): ProposedAtom =
    ProposedAtom(
      AtomType.RANKING,
      subjects = Vector(x.r("A")),
      metric = Some(MetricKey.DISTINCT_COAUTHOR_COUNT),
      rankingKind = Some(RankingKind.TIE_GROUP),
      value = Some("3"),
      size = Some(6),
      window = w15(x)
    )

  def byId(caseId: String): Option[InjectionCase] = all.find(_.caseId == caseId)
  def ids: Vector[String] = all.map(_.caseId)
}
