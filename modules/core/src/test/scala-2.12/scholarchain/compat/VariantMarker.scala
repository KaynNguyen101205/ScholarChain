package scholarchain.compat

// Wired only into `core212`. The symbol literal is Scala 2 syntax, so `core` cannot compile this
// file.
object VariantMarker {
  val root: String = 'scala.name + "-2.12"
}
