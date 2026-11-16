package scholarchain.spark.collab

/** The src/test local runner of the R4 verifier (Provided Spark is not on the Compile classpath).
  * It runs `CollabEdgeEvidenceVerifier.run` with the PRODUCTION opener (J09 export through
  * `ExportInput.open`, J11 run through `ResolutionMappingSource.openProjected`) on a local[2]
  * session:
  *
  * {{{
  * sbt "sparkAnalytics/Test/runMain scholarchain.spark.collab.CollabEdgeEvidenceVerifierLocalRun \
  *   --graph-run <out>/run=<graphRunId> --export <J09 export root> \
  *   --resolution-run <J11 run dir> --resolution-run-id <run-...> \
  *   --resolution-snapshot <J11 composite snapshot> --out <verifier output dir>"
  * }}}
  * Exit 0 PASS; 1 FAIL or NO_EDGES_NOT_VERIFIED; 2 usage; 3 refusal.
  */
object CollabEdgeEvidenceVerifierLocalRun {

  def main(argv: Array[String]): Unit = {
    val spark = LocalSpark.session("CollabEdgeEvidenceVerifierLocalRun")
    val code =
      try
        CollabEdgeEvidenceVerifier.run(
          spark,
          argv,
          CollabEdgeEvidenceVerifier.ProductionOpener,
          line => System.out.println("CollabEdgeEvidenceVerifierLocalRun: " + line)
        )
      finally spark.stop()
    System.out.println("CollabEdgeEvidenceVerifierLocalRun: exit " + code)
    if (code != 0) sys.exit(code)
  }
}
