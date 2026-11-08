package scholarchain.hadoop

import java.nio.file.{Files, Path}

import scholarchain.domain.{OrcidRedaction, RunId, RunIdAllocator, SourceType}

// Phase 4K (work order 4K-J34-HE-1): shared helpers of the ORCID identifier specs. Every input
// built here is SYNTHETIC. Holder iDs are OrcidTestSupport's synthetic ones (the unissued
// 0000-0000-0000-0xxx block, checksum-valid, never the sentinel). DOIs lie under the test prefix
// `10.5555/sc4k-synthetic.`, which is none of the 29 anchor DOIs and under no anchor's prefix
// (policy orcid-doi-listing-join-v1 §10 S-3). The redacted DOI is used only where exclusion is
// tested. Runs go under modules/hadoop/target only.
object OrcidIdentifierTestSupport {
  import OrcidTestSupport.{body, group, holder, otherHolder, partOf, selfDoi, summary}

  /** A SYNTHETIC DOI under the test prefix. */
  def doi(name: String): String = "10.5555/sc4k-synthetic." + name

  /** A SYNTHETIC redacted DOI, for the exclusion case only. */
  val redacted: String = OrcidRedaction.DoiPrefix + "r1.1"

  val d1: String = doi("d1") // DBLP and OpenAlex: a J04 group; two holders, one holder twice
  val d2: String = doi("d2") // no subject in the run: J-4
  val d4: String = doi("d4") // DBLP only, one subject: the attachment is an observation ID

  /** The SYNTHETIC DBLP works: one carrying d1, one carrying d4. */
  val dblpWorks: Vector[String] = Vector(
    IdentifierTestSupport.dblpWork(
      "conf/sc4k/W1",
      Vector(("Synthetic Author One", None)),
      Vector("https://doi.org/" + d1)
    ),
    IdentifierTestSupport.dblpWork(
      "conf/sc4k/W4",
      Vector(("Synthetic Author Four", None)),
      Vector("https://doi.org/" + d4)
    )
  )

  /** The SYNTHETIC OpenAlex work carrying d1. */
  val openAlexWorks: Vector[String] = Vector(
    IdentifierTestSupport.openAlexWork("W9100001", Some(d1), Vector(("Synthetic A", None, None)))
  )

  /** The holder's SYNTHETIC works: d1 twice (a repeat listing), d2, d4, a NONE with no DOI, a NONE
    * with only a part-of DOI (N-R), a MALFORMED, a CONFLICT and a redacted DOI. Ten claims with the
    * other holder's one.
    */
  def holderLine: String =
    OrcidTestSupport.line(
      body(
        Vector(
          group(
            Vector(
              summary(101, Vector(selfDoi(d1))),
              summary(102, Vector(selfDoi(d1)), year = "{\"value\":\"2019\"}"),
              summary(103, Vector(selfDoi(d2))),
              summary(104, Vector(selfDoi(d4))),
              summary(105),
              summary(106, Vector(partOf("doi", doi("parent")))),
              summary(107, Vector(selfDoi("not-a-doi"))),
              summary(108, Vector(selfDoi(doi("c1")), selfDoi(doi("c2")))),
              summary(109, Vector(selfDoi(redacted)))
            )
          )
        )
      )
    )

  /** The other holder's SYNTHETIC work: d1 (so d1 is a multi-holder key). */
  def otherLine: String =
    OrcidTestSupport.line(
      body(
        Vector(
          group(
            Vector(
              summary(
                201,
                Vector(selfDoi(d1)),
                src = OrcidTestSupport.ownSource(otherHolder),
                id = otherHolder
              )
            )
          )
        ),
        id = otherHolder
      ),
      otherHolder
    )

  def succeededSource(r: SourceRunResult): SourceRunResult = {
    if (r.outcome != RunOutcome.Succeeded)
      throw new AssertionError("the ORCID upstream did not succeed: " + r.detail)
    r
  }

  /** A SYNTHETIC ORCID J02 run over the given lines. */
  def orcidRun(
      name: String,
      lines: Seq[String] = Vector(holderLine, otherLine),
      run: RunId = new RunIdAllocator().allocate()
  ): SourceRunResult = succeededSource(OrcidTestSupport.runLines(name, lines, run = run))

  def orcidUpstream(r: SourceRunResult, label: String = OrcidTestSupport.snapshot): UpstreamRun =
    UpstreamRun(UpstreamRole.OrcidClaims, r.runDir, r.runId, label)

  /** The shared SYNTHETIC upstreams, built once per test JVM. */
  final case class Fixture(dblp: PipelineResult, openAlex: SourceRunResult, orcid: SourceRunResult)

  lazy val fixture: Fixture =
    Fixture(
      IdentifierTestSupport.dblpRun("sc4k-dblp", dblpWorks*),
      IdentifierTestSupport.sourceRun("sc4k-openalex", openAlexWorks*),
      orcidRun("sc4k-orcid")
    )

  def withOrcid(f: Fixture = fixture): Vector[UpstreamRun] =
    Vector(
      IdentifierTestSupport.upstream(f.dblp),
      IdentifierTestSupport.upstream(f.openAlex),
      orcidUpstream(f.orcid)
    )

  def withoutOrcid(f: Fixture = fixture): Vector[UpstreamRun] =
    Vector(IdentifierTestSupport.upstream(f.dblp), IdentifierTestSupport.upstream(f.openAlex))

  def succeeded(r: IdentifierRunResult): IdentifierRunResult = {
    if (r.outcome != RunOutcome.Succeeded)
      throw new AssertionError("the identifier run did not succeed: " + r.detail)
    r
  }

  /** An identifier run with the given SOURCE_NORMALIZE source type, under a fresh root. */
  def identifier(
      name: String,
      upstreams: Vector[UpstreamRun],
      bounds: IdentifierBounds = IdentifierTestSupport.testBounds,
      run: RunId = new RunIdAllocator().allocate(),
      reducers: Int = 2,
      sourceType: SourceType = SourceType.OpenAlex,
      root: Option[Path] = None
  ): IdentifierRunResult =
    IdentifierPipeline.run(
      IdentifierTestSupport
        .params(
          root.getOrElse(PipelineTestSupport.freshRoot(name)),
          upstreams,
          bounds,
          run,
          reducers = reducers
        )
        .copy(sourceType = sourceType)
    )

  def indexLines(r: IdentifierRunResult): Vector[String] =
    IdentifierTestSupport.lines(r, IdentifierJobNames.Index, IdentifierOutputs.OrcidDoiIndex)

  def indexRecords(r: IdentifierRunResult): Vector[OrcidDoiIndexRecord] =
    indexLines(r).map(l =>
      OrcidDoiIndexRecord.read(l).fold(m => throw new AssertionError(m), identity)
    )

  def listingLines(r: IdentifierRunResult): Vector[String] =
    IdentifierTestSupport.lines(r, IdentifierJobNames.Join, IdentifierOutputs.OrcidDoiListings)

  def listings(r: IdentifierRunResult): Vector[OrcidDoiListingRecord] =
    listingLines(r).map(l =>
      OrcidDoiListingRecord.read(l).fold(m => throw new AssertionError(m), identity)
    )

  /** The listing record of one SYNTHETIC key. */
  def listingOf(r: IdentifierRunResult, value: String): OrcidDoiListingRecord =
    listings(r).find(_.normalizedValue == value).getOrElse(throw new AssertionError("no listing"))

  /** Whether a named output directory of a job exists. One `exists` call; no walk. */
  def outputExists(r: IdentifierRunResult, job: String, output: NamedOutput): Boolean =
    Files.exists(IdentifierTestSupport.outputDir(r, job).resolve(output.directory))

  /** The C5 part files of both jobs, as `(job/path, bytes)`, sorted. */
  def c5PartFiles(r: IdentifierRunResult): Vector[(String, Vector[Byte])] = {
    val c5 = (IdentifierOutputs.Index ++ IdentifierOutputs.Join).map(_.directory + "/").toSet
    IdentifierTestSupport.partFiles(r).filter { case (path, _) =>
      c5.exists(dir => path.drop(path.indexOf('/') + 1).startsWith(dir))
    }
  }
}
