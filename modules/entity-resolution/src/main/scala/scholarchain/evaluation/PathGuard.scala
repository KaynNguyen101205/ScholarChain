package scholarchain.evaluation

import java.nio.file.{Files, LinkOption, Path, Paths}

import scala.util.Try

/** The checked locations of one attempt, every path canonical (symbolic links resolved). */
final case class Locations(
    privateDir: Path,
    reportLocation: Path,
    returnFiles: Vector[(String, Path)],
    goldRoot: Path
)

/** The location rules of EV R7 §5 ("Where private outputs go"; the path checks, part 1) and the
  * return-file path rule of EV §1 and review 605 finding 5.
  *
  *   - A return file is read only from an explicit absolute path outside the repository, a regular
  *     file; in synthetic-label test mode it must also lie inside a synthetic tree (review 629
  *     N12), so a real return file is never opened there.
  *   - The private output directory must be absolute, outside the repository, and neither contain,
  *     lie inside nor equal a return file's directory or the gold-directory root.
  *   - The report location must be absolute, its parent must exist, and it must neither contain,
  *     lie inside nor equal the private output directory, a return file's directory or the gold
  *     root.
  *
  * Every comparison is made after symbolic links are resolved; for the report location, which need
  * not exist, its parent is resolved and its last name appended. Nothing here opens a file, and
  * nothing here lists a directory: what the private output directory holds is checked under the
  * lock (`AttemptLog.checkContents`).
  */
object PathGuard {

  /** The marker file that `SyntheticTree` writes at the root of every synthetic tree. */
  val SyntheticTreeMarker = "SYN-evaluation-tree.txt"

  def canonical(p: Path): Path = {
    val abs = p.toAbsolutePath.normalize
    var existing: Path = abs
    var rest = List.empty[Path]
    while (existing != null && !Files.exists(existing)) {
      rest = existing.getFileName :: rest
      existing = existing.getParent
    }
    if (existing == null) abs
    else {
      val real = Try(existing.toRealPath()).getOrElse(existing)
      rest.foldLeft(real)((acc, seg) => acc.resolve(seg))
    }
  }

  /** True when `a` equals `b` or is inside it, segment-wise. */
  def within(a: Path, b: Path): Boolean = a.startsWith(b)

  private def related(a: Path, b: Path): Boolean = within(a, b) || within(b, a)

  /** The return-file path rule, as a console code. */
  def returnFileProblem(file: Path, repoRoot: Path): Option[String] =
    if (!file.isAbsolute) Some(Codes.ReturnPathNotAbsolute)
    else {
      val c = canonical(file)
      if (within(c, canonical(repoRoot))) Some(Codes.ReturnInRepository)
      else if (!Files.isRegularFile(c)) Some(Codes.ReturnNotRegular)
      else None
    }

  /** Synthetic-label test mode: the tree root is the repository root's parent, and it must hold the
    * marker file; the return file must lie inside it.
    */
  def syntheticTreeProblem(file: Path, repoRoot: Path): Option[String] = {
    val root = canonical(repoRoot).getParent
    if (root == null) Some(Codes.ReturnOutsideSyntheticTree)
    else if (!Files.isRegularFile(root.resolve(SyntheticTreeMarker), LinkOption.NOFOLLOW_LINKS))
      Some(Codes.ReturnOutsideSyntheticTree)
    else if (!within(canonical(file), root)) Some(Codes.ReturnOutsideSyntheticTree)
    else None
  }

  /** The report location as compared: its parent resolved, its last name appended. */
  def reportLocationOf(p: Path): Option[Path] = {
    val abs = p.toAbsolutePath.normalize
    Option(abs.getParent).flatMap { parent =>
      val c = canonical(parent)
      if (!Files.isDirectory(c)) None
      else Option(abs.getFileName).map(n => c.resolve(n.toString))
    }
  }

  /** Part 1 of the path checks (EV R7 §5). Left holds every refusal found. `reportFlag` is the CLI
    * `--report-dir`, which must name the authorization's report location.
    */
  def locations(
      mode: Mode,
      auth: Authorization,
      repoRoot: Path,
      reportFlag: Path
  ): Either[Vector[Refusal], Locations] = {
    val out = Vector.newBuilder[Refusal]
    def bad(code: String, detail: String): Unit = out += Refusal(code, detail)
    val repo = canonical(repoRoot)
    val gold = Paths.get(auth.goldRoot)
    if (!gold.isAbsolute) bad(Codes.GoldRootNotAbsolute, "the gold root must be an absolute path")
    val goldC = canonical(gold)
    // Return files.
    val returns = auth.sets.map { s =>
      val f = Paths.get(s.returnFile)
      returnFileProblem(f, repoRoot) match {
        case Some(code) => bad(code, "set " + s.set + ": the return-file path rule")
        case None       =>
          if (mode == Mode.Synthetic)
            syntheticTreeProblem(f, repoRoot).foreach(
              bad(_, "set " + s.set + ": the return file is outside the synthetic tree")
            )
      }
      s.set -> (if (f.isAbsolute) canonical(f) else f)
    }
    val returnDirs = returns.map(_._2).filter(_.isAbsolute).flatMap(f => Option(f.getParent))
    // The private output directory.
    val priv = Paths.get(auth.privateOutputDir)
    val privC = canonical(priv)
    if (!priv.isAbsolute)
      bad(Codes.PrivateNotAbsolute, "the private output directory must be an absolute path")
    else {
      if (within(privC, repo))
        bad(Codes.PrivateInRepository, "the private output directory is inside the repository")
      if (returnDirs.exists(related(privC, _)))
        bad(
          Codes.PrivateNearReturn,
          "the private output directory is equal to, inside or contains a return file's directory"
        )
      if (gold.isAbsolute && related(privC, goldC))
        bad(
          Codes.PrivateNearGold,
          "the private output directory is equal to, inside or contains the gold root"
        )
      if (Files.exists(privC, LinkOption.NOFOLLOW_LINKS) && !Files.isDirectory(privC))
        bad(Codes.PrivateNotDirectory, "the private output path is not a directory")
    }
    // The report location.
    val rep = Paths.get(auth.reportLocation)
    val repC: Option[Path] =
      if (!rep.isAbsolute) {
        bad(Codes.ReportNotAbsolute, "the report location must be an absolute path")
        None
      } else
        reportLocationOf(rep) match {
          case None =>
            bad(Codes.ReportParentMissing, "the report location's parent does not exist")
            None
          case Some(r) =>
            if (priv.isAbsolute && related(r, privC))
              bad(
                Codes.ReportNearPrivate,
                "the report location is equal to, inside or contains the private output directory"
              )
            if (returnDirs.exists(related(r, _)))
              bad(
                Codes.ReportNearReturn,
                "the report location is equal to, inside or contains a return file's directory"
              )
            if (gold.isAbsolute && related(r, goldC))
              bad(
                Codes.ReportNearGold,
                "the report location is equal to, inside or contains the gold root"
              )
            Some(r)
        }
    if (repC.isDefined && !(reportFlag.isAbsolute && reportLocationOf(reportFlag) == repC))
      bad(
        Codes.ReportLocationFlagMismatch,
        "--report-dir does not name the authorization's report location"
      )
    val found = out.result()
    if (found.nonEmpty) Left(found)
    else Right(Locations(privC, repC.get, returns, goldC))
  }

  /** The output rule of the in-memory `synthetic` command's report directory: absolute, and neither
    * containing, inside nor equal to a return file's directory or the gold root. Returns console
    * codes only (order 681 item 2), each at most once.
    */
  def outputProblems(dir: Path, returnFiles: Vector[Path], goldRoot: Path): Vector[String] =
    if (!dir.isAbsolute) Vector(Codes.ReportDirNotAbsolute)
    else {
      val d = canonical(dir)
      val out = Vector.newBuilder[String]
      returnFiles.foreach { f =>
        val parent = canonical(f).getParent
        if (parent != null && related(d, parent)) out += Codes.ReportDirNearReturn
      }
      if (related(d, canonical(goldRoot))) out += Codes.ReportDirNearGold
      if (Files.exists(d) && !Files.isDirectory(d)) out += Codes.ReportDirNotDirectory
      out.result().distinct
    }
}
