package scholarchain.evaluation

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}

/** Test helpers. Every directory a test writes is under this project's own `target/` tree, inside
  * the repository; the path-rule tests use a fake repository root there.
  */
object TestSupport {

  lazy val base: Path = {
    val classes = Paths.get(getClass.getProtectionDomain.getCodeSource.getLocation.toURI)
    val target = classes.getParent.getParent
    val dir = target.resolve("er-eval-test")
    Files.createDirectories(dir)
    dir
  }

  def freshDir(prefix: String): Path = Files.createTempDirectory(base, prefix)

  def utf8(s: String): Array[Byte] = s.getBytes(StandardCharsets.UTF_8)

  def write(p: Path, bytes: Array[Byte]): Path = {
    Files.createDirectories(p.getParent)
    Files.write(p, bytes)
  }

  /** True when `num/den` of `f` equals `n/d` as a rational. */
  def ratio(f: Frac, n: Long, d: Long): Boolean = f.den > 0 && f.num * d == n * f.den
}
