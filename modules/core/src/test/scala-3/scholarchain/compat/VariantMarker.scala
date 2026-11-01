package scholarchain.compat

// Wired only into `core`. The enum is Scala 3 syntax, so core212 cannot compile this file.
private enum MarkerRoot(val rootName: String):
  case Scala3 extends MarkerRoot("scala-3")

object VariantMarker:
  val root: String = MarkerRoot.Scala3.rootName
