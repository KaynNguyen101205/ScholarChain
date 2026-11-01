// The ledger is read here directly because project/*.scala is not compiled yet when this
// file is evaluated. baseDirectory of the meta-build is the project/ directory, so the path
// does not depend on the JVM working directory. A missing key stops the build at load.
def pluginVersion(base: File, key: String): String = {
  val ledger = new java.util.Properties
  val in = new java.io.FileInputStream(base / "versions.properties")
  try ledger.load(in)
  finally in.close()
  Option(ledger.getProperty(key)).map(_.trim).filter(_.nonEmpty).getOrElse {
    sys.error(s"key '$key' is missing from ${base / "versions.properties"}")
  }
}

// This is what addSbtPlugin expands to. addSbtPlugin itself takes a plain value, so it cannot
// use a version that is read through baseDirectory.value.
libraryDependencies ++= {
  val base = baseDirectory.value
  val sbtBinary = (pluginCrossBuild / sbtBinaryVersion).value
  val scalaBinary = (update / scalaBinaryVersion).value
  Seq(
    "org.scalameta" % "sbt-scalafmt" % pluginVersion(base, "sbtScalafmt"),
    "com.eed3si9n" % "sbt-assembly" % pluginVersion(base, "sbtAssembly"),
    "com.github.sbt" % "sbt-native-packager" % pluginVersion(base, "sbtNativePackager")
  ).map(Defaults.sbtPluginExtra(_, sbtBinary, scalaBinary))
}
