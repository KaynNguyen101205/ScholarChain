package scholarchain.storage.vectors

import java.io.PrintStream
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.attribute.PosixFileAttributeView
import java.nio.file.attribute.PosixFilePermission
import java.nio.file.attribute.PosixFilePermissions

import scala.util.control.NonFatal

import scholarchain.storage.common.*

/** Local render and verify commands for binding v2 files (WO-7C-5), for P13 packaging.
  *
  *   - `render <input.json> <output.json>`: decodes the input with the shared decoder
  *     ([[IndexBinding.decode]]: every rule of the strict reader except canonical bytes, so key
  *     order and whitespace are free), then writes exactly `IndexBindingV2.bytes`, the pretty
  *     canonical JSON of the decoded binding. The output is created only when it does not exist; an
  *     existing file with identical bytes is success and untouched; an existing file with other
  *     bytes is preserved and reported as a conflict. The new file is written to a temporary file
  *     in the output's directory and then hard-linked into place, which fails if the target exists,
  *     so an existing file is never overwritten or partially written. On a POSIX file system the
  *     created file's mode is rw-r--r-- (0644), set explicitly. The temporary file is removed
  *     unless the process is killed; a failed removal is a stderr warning and keeps the exit code.
  *   - `verify <file>`: reads the raw bytes and runs [[IndexBinding.parse]] on them, with no
  *     normalization or repair. Exit 0 only when `parse` succeeds.
  *
  * Both report `bytes=<length>` and `sha256:<64 lowercase hex>` of the actual output or input
  * bytes, on stdout for success and on stderr for failures. Nothing but the binding bytes is ever
  * written into the output file. The tool never touches an object store and never creates an index:
  * provisioning (P12) and binding publication (P14) stay outside it.
  *
  * Exit codes: 0 success; 2 usage; 3 invalid binding (render input fails the decoder, or verify
  * fails `parse`); 4 I/O error; 5 output conflict (an existing file with other bytes, preserved).
  */
object IndexBindingTool {

  val ExitOk = 0
  val ExitUsage = 2
  val ExitInvalid = 3
  val ExitIo = 4
  val ExitConflict = 5

  /** The mode of a CREATED output on POSIX file systems: rw-r--r-- (0644). */
  val OutputPermissions: java.util.Set[PosixFilePermission] =
    PosixFilePermissions.fromString("rw-r--r--")

  val Usage: String =
    "usage: IndexBindingTool render <input.json> <output.json> | verify <binding.json>"

  def main(args: Array[String]): Unit = sys.exit(run(args.toVector, System.out, System.err))

  /** The commands, in process: returns the exit code; writes reports to `out` and `err` only. */
  def run(args: Seq[String], out: PrintStream, err: PrintStream): Int =
    args match {
      case Seq("render", input, output) => render(Paths.get(input), Paths.get(output), out, err)
      case Seq("verify", file)          => verify(Paths.get(file), out, err)
      case _                            =>
        err.println(Usage)
        ExitUsage
    }

  /** `bytes=<n> sha256:<hex>` of exact bytes. */
  def describe(content: ByteContent): String = "bytes=" + content.size + " " + content.checksum

  private def read(path: Path): Either[String, ByteContent] =
    try Right(ByteContent(Files.readAllBytes(path)))
    catch { case NonFatal(e) => Left(e.toString) }

  def verify(path: Path, out: PrintStream, err: PrintStream): Int =
    read(path) match {
      case Left(m) =>
        err.println("verify: IO_ERROR path=" + path + ": " + m)
        ExitIo
      case Right(content) =>
        IndexBinding.parse(content) match {
          case Right(_) =>
            out.println("verify: OK path=" + path + " " + describe(content))
            ExitOk
          case Left(problems) =>
            err.println("verify: INVALID path=" + path + " " + describe(content))
            problems.foreach(p => err.println("  " + p))
            ExitInvalid
        }
    }

  def render(input: Path, output: Path, out: PrintStream, err: PrintStream): Int =
    render(input, output, out, err, p => { Files.deleteIfExists(p); () })

  /** `render` with an injectable removal of the temporary file, for tests of cleanup failure. */
  private[vectors] def render(
      input: Path,
      output: Path,
      out: PrintStream,
      err: PrintStream,
      deleteTemp: Path => Unit
  ): Int =
    read(input) match {
      case Left(m) =>
        err.println("render: IO_ERROR input=" + input + ": " + m)
        ExitIo
      case Right(source) =>
        IndexBinding.decode(source) match {
          case Left(problems) =>
            err.println("render: INVALID input=" + input + " " + describe(source))
            problems.foreach(p => err.println("  " + p))
            ExitInvalid
          case Right(binding) =>
            val rendered = binding.bytes
            // Self-check: the rendered bytes must pass the strict reader.
            IndexBinding.parse(rendered) match {
              case Left(problems) =>
                err.println("render: INVALID rendering of input=" + input)
                problems.foreach(p => err.println("  " + p))
                ExitInvalid
              case Right(_) => place(rendered, output, out, err, deleteTemp)
            }
        }
    }

  /** Creates `output` with `rendered`, or accepts identical bytes, or reports a conflict. */
  private def place(
      rendered: ByteContent,
      output: Path,
      out: PrintStream,
      err: PrintStream,
      deleteTemp: Path => Unit
  ): Int = {
    def existing(): Int =
      read(output) match {
        case Left(m) =>
          err.println("render: IO_ERROR output=" + output + ": " + m)
          ExitIo
        case Right(found) if found == rendered =>
          out.println("render: UNCHANGED output=" + output + " " + describe(found))
          ExitOk
        case Right(found) =>
          err.println(
            "render: CONFLICT output=" + output + " exists with " + describe(found) +
              "; rendered " + describe(rendered) + "; the existing file is preserved"
          )
          ExitConflict
      }
    if (Files.exists(output)) existing()
    else {
      val dir = Option(output.toAbsolutePath.getParent).getOrElse(Paths.get("."))
      var temp: Option[Path] = None
      try {
        val t = Files.createTempFile(dir, ".binding-render-", ".tmp")
        temp = Some(t)
        // createTempFile makes the file owner-only (0600) on POSIX, and the output is a hard link
        // to it, so set rw-r--r-- (0644) explicitly before linking (R10-1). On a file system
        // without POSIX attributes the platform default applies.
        if (Files.getFileStore(t).supportsFileAttributeView(classOf[PosixFileAttributeView]))
          Files.setPosixFilePermissions(t, OutputPermissions)
        Files.write(t, rendered.toArray)
        // A hard link appears complete and fails if the target exists: never an overwrite.
        Files.createLink(output, t)
        out.println("render: CREATED output=" + output + " " + describe(rendered))
        ExitOk
      } catch {
        case _: FileAlreadyExistsException => existing()
        case NonFatal(e)                   =>
          err.println("render: IO_ERROR output=" + output + ": " + e)
          ExitIo
      } finally temp.foreach(t => removeTemp(t, err, deleteTemp))
    }
  }

  /** Removes the temporary file; a failure is a stderr warning and never changes the exit code or
    * escapes `run` (R10-2).
    */
  private def removeTemp(t: Path, err: PrintStream, deleteTemp: Path => Unit): Unit =
    try deleteTemp(t)
    catch {
      case NonFatal(e) =>
        err.println("render: WARNING temporary file " + t + " was not removed: " + e)
    }
}
