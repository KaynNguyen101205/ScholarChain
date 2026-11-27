package scholarchain.domain

/** Explicit v2 completion codec. It shares only the field types with v1; v1's supported schema,
  * validation and encoder remain unchanged. A decoded value is not an accepted policy or run.
  * Filesystem verification, accepted-policy lookup and producer provenance remain reader duties.
  */
sealed abstract case class ResolutionRunCompletionV2(
    runId: RunId,
    snapshot: String,
    policyVersion: String,
    policySha256: String,
    evidenceClass: String,
    producer: String,
    decisionGateByteBound: Option[Long],
    jobs: Vector[DcJob],
    upstreams: Vector[RrcUpstream],
    artifacts: Vector[RrcArtifact]
) extends ResolutionCompletion {
  def schemaVersion: String = ResolutionRunCompletionV2.schemaVersion
}

object ResolutionRunCompletionV2 extends WireCodec[ResolutionRunCompletionV2] {
  val typeName = "ResolutionRunCompletionV2"
  val schemaVersion = "resolution-run-completion-v2"

  /** The completion's file name, one segment directly in the resolution run's directory. */
  val FileName: String = "resolution-run-completion.json"

  /** The resolution run's own evidence classes (policy section 7.1: derived, never given). */
  val EvidenceClasses: Vector[String] = Vector("REAL_SAMPLE_DERIVED")

  def create(
      runId: RunId,
      snapshot: String,
      policyVersion: String,
      policySha256: String,
      evidenceClass: String,
      producer: String,
      decisionGateByteBound: Option[Long],
      jobs: Vector[DcJob],
      upstreams: Vector[RrcUpstream],
      artifacts: Vector[RrcArtifact]
  ): Either[Vector[ValidationError], ResolutionRunCompletionV2] =
    Validated.build[ResolutionRunCompletionV2](
      new ResolutionRunCompletionV2(
        runId,
        snapshot,
        policyVersion,
        policySha256,
        evidenceClass,
        producer,
        decisionGateByteBound,
        jobs,
        upstreams,
        artifacts
      ) {}
    )(validate)

  private def checkUpstreams(e: Errors, upstreams: Vector[RrcUpstream]): Unit =
    if (ResolutionLex.hasNull(upstreams)) e.add("upstreams", "must not hold null")
    else {
      e.when(
        upstreams.map(_.role) != ResolutionUpstreamRole.values,
        "upstreams",
        "must list exactly the five roles, sorted: " +
          ResolutionUpstreamRole.values.map(_.wire).mkString(", ")
      )
      upstreams.zipWithIndex.foreach { case (u, i) =>
        val at = "upstreams[" + i + "]"
        e.when(u.runId == null, at + ".runId", "must not be null")
        e.token(at + ".snapshot", u.snapshot)
        ResolutionLex.runDirProblem(u.runDir).foreach(m => e.add(at + ".runDir", m))
        e.textHash(at + ".completionSha256", u.completionSha256)
        e.token(at + ".evidenceClass", u.evidenceClass)
        if (u.role == null) e.add(at + ".role", "must not be null")
        else {
          e.when(
            !ResolutionRulesProfile.V2.permitsEvidence(u.role, u.evidenceClass),
            at + ".evidenceClass",
            "must be the v2 evidence class for " + u.role.wire
          )
        }
        if (u.role != null && ResolutionLex.hasNull(u.labels))
          e.add(at, "labels must not hold null")
        else if (u.role != null) {
          e.when(
            u.labels.size != u.role.labelMembers.size,
            at,
            "must carry exactly the labels " + u.role.labelMembers.mkString(", ")
          )
          u.labels.zip(u.role.labelMembers).foreach { case (l, m) =>
            e.versionLabel(at + "." + m, l)
          }
        }
      }
    }

  private def checkArtifacts(e: Errors, artifacts: Vector[RrcArtifact]): Unit =
    if (ResolutionLex.hasNull(artifacts)) e.add("artifacts", "must not hold null")
    else {
      e.when(
        artifacts.map(_.artifact) != ResolutionArtifact.values,
        "artifacts",
        "must list exactly the six artifacts, sorted: " +
          ResolutionArtifact.values.map(_.wire).mkString(", ")
      )
      artifacts.zipWithIndex.foreach { case (a, i) =>
        val at = "artifacts[" + i + "]"
        if (a.artifact == null) e.add(at + ".artifact", "must not be null")
        else
          e.when(
            a.schemaVersion != a.artifact.schemaVersion,
            at + ".schemaVersion",
            "must be " + a.artifact.schemaVersion + " for " + a.artifact.wire
          )
        e.when(a.records < 0L, at + ".records", "must not be negative")
        if (ResolutionLex.hasNull(a.files)) e.add(at + ".files", "must not hold null")
        else {
          e.when(
            a.files.isEmpty != (a.records == 0L),
            at + ".files",
            "must be empty exactly when records is 0"
          )
          a.files.zipWithIndex.foreach { case (f, j) =>
            val p = at + ".files[" + j + "]"
            ResolutionLex.listedPathProblem(f.path, FileName).foreach(m => e.add(p + ".path", m))
            e.when(f.bytes < 0L, p + ".bytes", "must not be negative")
            e.textHash(p + ".sha256", f.sha256)
          }
        }
      }
      val paths =
        artifacts
          .flatMap(a => if (ResolutionLex.hasNull(a.files)) Vector.empty else a.files)
          .map(_.path)
      e.when(
        paths.distinct.size != paths.size,
        "artifacts",
        "must not list a path twice, within or across artifacts"
      )
    }

  def validate(v: ResolutionRunCompletionV2): Vector[ValidationError] = {
    val e = new Errors
    e.when(v.runId == null, "runId", "must not be null")
    e.token("snapshot", v.snapshot)
    e.when(
      v.policyVersion != ResolutionRulesProfile.V2.policyVersion,
      "policyVersion",
      "must be exactly " + ResolutionRulesProfile.V2.policyVersion
    )
    e.textHash("policySha256", v.policySha256)
    e.when(
      !EvidenceClasses.contains(v.evidenceClass),
      "evidenceClass",
      "must be one of " + EvidenceClasses.mkString(", ")
    )
    e.when(
      v.producer != ResolutionRulesProfile.V2.producer,
      "producer",
      "must be exactly " + ResolutionRulesProfile.V2.producer
    )
    if (ResolutionLex.isNullOption(v.decisionGateByteBound))
      ResolutionLex.noNullOption(e, "decisionGateByteBound", v.decisionGateByteBound)
    else
      v.decisionGateByteBound.foreach(b =>
        e.when(b < 0L, "decisionGateByteBound", "must not be negative")
      )
    DcJob.checkJobs(e, "jobs", v.jobs)
    checkUpstreams(e, v.upstreams)
    checkArtifacts(e, v.artifacts)
    e.result
  }

  protected def encodeFields(v: ResolutionRunCompletionV2): Vector[(String, WireValue)] =
    Vector(
      "runId" -> Enc.str(v.runId.value),
      "snapshot" -> Enc.str(v.snapshot),
      "policyVersion" -> Enc.str(v.policyVersion),
      "policySha256" -> Enc.str(v.policySha256),
      "evidenceClass" -> Enc.str(v.evidenceClass),
      "producer" -> Enc.str(v.producer),
      "decisionGateByteBound" -> Enc.optional(v.decisionGateByteBound)(Enc.long),
      "jobs" -> Enc.array(v.jobs)(j =>
        Enc.obj("job" -> Enc.str(j.job), "completionSha256" -> Enc.str(j.completionSha256))
      ),
      "upstreams" -> Enc.array(v.upstreams)(u =>
        WireValue.WObject(
          Vector(
            "role" -> Enc.str(u.role.wire),
            "runId" -> Enc.str(u.runId.value),
            "snapshot" -> Enc.str(u.snapshot),
            "runDir" -> Enc.str(u.runDir),
            "completionSha256" -> Enc.str(u.completionSha256),
            "evidenceClass" -> Enc.str(u.evidenceClass)
          ) ++ u.role.labelMembers.zip(u.labels).map { case (m, l) => m -> Enc.str(l) }
        )
      ),
      "artifacts" -> Enc.array(v.artifacts)(a =>
        Enc.obj(
          "artifact" -> Enc.str(a.artifact.wire),
          "schemaVersion" -> Enc.str(a.schemaVersion),
          "records" -> Enc.long(a.records),
          "files" -> Enc.array(a.files)(f =>
            Enc.obj(
              "path" -> Enc.str(f.path),
              "bytes" -> Enc.long(f.bytes),
              "sha256" -> Enc.str(f.sha256)
            )
          )
        )
      )
    )

  private object JobCodec extends ValueCodec[DcJob] {
    val typeName = "DcJob"
    protected def encodeFields(v: DcJob): Vector[(String, WireValue)] = Vector.empty
    protected def decodeFields(r: ObjReader): DcJob = {
      val job = r.string("job")
      val sha = r.string("completionSha256")
      r.finish()
      DcJob(job, sha)
    }
  }

  private object UpstreamCodec extends ValueCodec[RrcUpstream] {
    val typeName = "RrcUpstream"
    protected def encodeFields(v: RrcUpstream): Vector[(String, WireValue)] = Vector.empty
    protected def decodeFields(r: ObjReader): RrcUpstream = {
      val role = r.enumValue("role", ResolutionUpstreamRole)
      val runId = r.id("runId", RunId)
      val snapshot = r.string("snapshot")
      val dir = r.string("runDir")
      val sha = r.string("completionSha256")
      val evidence = r.string("evidenceClass")
      // Only the role's own labels are read, so a label of another role fails at finish().
      val labels = role.labelMembers.map(m => r.string(m))
      r.finish()
      RrcUpstream(role, runId, snapshot, dir, sha, evidence, labels)
    }
  }

  private object FileCodec extends ValueCodec[RrcListedFile] {
    val typeName = "RrcListedFile"
    protected def encodeFields(v: RrcListedFile): Vector[(String, WireValue)] = Vector.empty
    protected def decodeFields(r: ObjReader): RrcListedFile = {
      val path = r.string("path")
      val bytes = ResolutionLex.count(r, "bytes")
      val sha = r.string("sha256")
      r.finish()
      RrcListedFile(path, bytes, sha)
    }
  }

  private object ArtifactCodec extends ValueCodec[RrcArtifact] {
    val typeName = "RrcArtifact"
    protected def encodeFields(v: RrcArtifact): Vector[(String, WireValue)] = Vector.empty
    protected def decodeFields(r: ObjReader): RrcArtifact = {
      val artifact = r.enumValue("artifact", ResolutionArtifact)
      val schema = r.string("schemaVersion")
      val records = ResolutionLex.count(r, "records")
      val files = r.recordVector("files", FileCodec)
      r.finish()
      RrcArtifact(artifact, schema, records, files)
    }
  }

  protected def decodeFields(r: ObjReader): ResolutionRunCompletionV2 = {
    val runId = r.id("runId", RunId)
    val snapshot = r.string("snapshot")
    val policyVersion = r.string("policyVersion")
    val policySha256 = r.string("policySha256")
    val evidenceClass = r.string("evidenceClass")
    val producer = r.string("producer")
    val bound = ResolutionLex.optCount(r, "decisionGateByteBound")
    val jobs = r.recordVector("jobs", JobCodec)
    val upstreams = r.recordVector("upstreams", UpstreamCodec)
    val artifacts = r.recordVector("artifacts", ArtifactCodec)
    r.finish()
    built(r)(
      create(
        runId,
        snapshot,
        policyVersion,
        policySha256,
        evidenceClass,
        producer,
        bound,
        jobs,
        upstreams,
        artifacts
      )
    )
  }

  /** The codec's strict reading of the bytes of a reader's completion read (a): strict UTF-8,
    * strict JSON and every lexical rule. Right exactly when RRC reads strictly as far as the codec
    * decides; the readers' file-system checks are separate.
    */
  def readBytes(bytes: Array[Byte]): Either[Vector[ValidationError], ResolutionRunCompletionV2] =
    ResolutionWire.decodeStrict(this, bytes)
}
