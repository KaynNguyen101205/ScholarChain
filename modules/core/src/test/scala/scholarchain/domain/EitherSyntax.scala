package scholarchain.domain

/** `.errs` reads the errors of a Left and fails the test with the unexpected value otherwise. */
object EitherSyntax {
  implicit class ErrsOps[A, B](val result: Either[A, B]) {
    def errs: A =
      result match {
        case Left(a)  => a
        case Right(b) => throw new AssertionError("expected a failure, got " + b)
      }
  }
}
