#!/usr/bin/env python3
"""Mutation checks for SP-G4-1. Each mutation edits one main source in place, runs the named
tests, records the exit code, and restores the original bytes (verified by SHA-256)."""
import hashlib
import subprocess
import sys
import time

ROOT = "/home/namkhanh/ScholarChain-phase06-integration"
MAIN = ROOT + "/modules/spark/src/main/scala/scholarchain/spark/collab/"
LOG = ROOT + "/modules/spark/target/phase06-int/g4/logs/"

MUTATIONS = [
    ("M1-policy-keep-unresolved-endpoint", "CollabGraph.scala",
     '.when(!bothAccepted, lit(PairUnresolvedEndpoint))',
     '.when(lit(false), lit(PairUnresolvedEndpoint))',
     "scholarchain.spark.collab.G4ResolvedPairsSpec", "A/B/U"),
    ("M2-policy-keep-canonical-self-pair", "CollabGraph.scala",
     '.when(col("researcherIdA") === col("researcherIdB"), lit(PairCanonicalSelfPair))',
     '.when(lit(false), lit(PairCanonicalSelfPair))',
     "scholarchain.spark.collab.G4ResolvedPairsSpec", "w5 (D"),
    ("M3-policy-no-within-work-consolidation", "CollabGraph.scala",
     '.groupBy("workId", "workYear", "canonicalResearcherA", "canonicalResearcherB")',
     '.groupBy("workId", "workYear", "canonicalResearcherA", "canonicalResearcherB", "mentionIdA")',
     "scholarchain.spark.collab.G4ResolvedPairsSpec", "w5 (D"),
    ("M4-verifier-no-weight-check", "CollabEdgeEvidenceVerifier.scala",
     '(!noEvidence && differs(col("weight").cast("long"), col("evidenceWorks"))) ->',
     '(lit(false) && differs(col("weight").cast("long"), col("evidenceWorks"))) ->',
     "scholarchain.spark.collab.EdgeEvidenceVerifierSpec", "tampered weight"),
    ("M5-verifier-no-row-lineage-check", "CollabEdgeEvidenceVerifier.scala",
     'lineageMismatch -> EvidenceLineageMismatch,',
     'lit(false) -> EvidenceLineageMismatch,',
     "scholarchain.spark.collab.EdgeEvidenceVerifierSpec", "wrong run binding"),
    ("M6-verifier-no-j08-pair-check", "CollabEdgeEvidenceVerifier.scala",
     'col("j08PairFound").isNull -> EvidenceJ08PairMissing,',
     'lit(false) -> EvidenceJ08PairMissing,',
     "scholarchain.spark.collab.EdgeEvidenceVerifierSpec", "fabricated evidence"),
    ("M7-verifier-zero-edges-pass", "CollabEdgeEvidenceVerifier.scala",
     'else if (totalEdges == 0L) StatusNoEdges',
     'else if (totalEdges < 0L) StatusNoEdges',
     "scholarchain.spark.collab.EdgeEvidenceVerifierSpec", "zero edges"),
    ("M8-verifier-no-missing-evidence-check", "CollabEdgeEvidenceVerifier.scala",
     'noEvidence -> EdgeWithoutEvidence,',
     'lit(false) -> EdgeWithoutEvidence,',
     "scholarchain.spark.collab.EdgeEvidenceVerifierSpec", "missing evidence"),
    ("M9-verifier-no-window-year-check", "CollabEdgeEvidenceVerifier.scala",
     '(col("j09WorkPresent").isNotNull && differs(col("workYear"), col("j09Year"))) ->',
     '(lit(false) && differs(col("workYear"), col("j09Year"))) ->',
     "scholarchain.spark.collab.EdgeEvidenceVerifierSpec", "wrong window or year"),
]


def sha(path):
    with open(path, "rb") as f:
        return hashlib.sha256(f.read()).hexdigest()


def main(selected):
    results = []
    for name, fname, old, new, suite, test in MUTATIONS:
        if selected and name not in selected:
            continue
        path = MAIN + fname
        original = open(path, "rb").read()
        before = sha(path)
        text = original.decode("utf-8")
        count = text.count(old)
        if count != 1:
            results.append((name, "NOT_APPLIED (anchor count %d)" % count))
            print(name, results[-1][1], flush=True)
            continue
        open(path, "wb").write(text.replace(old, new).encode("utf-8"))
        log = LOG + "mutation-" + name + ".log"
        start = time.time()
        try:
            with open(log, "w") as out:
                code = subprocess.call(
                    ["timeout", "2400", "sbt", "-java-home", "/usr/lib/jvm/java-17-openjdk-amd64",
                     "sparkAnalytics/testOnly %s -- -z \"%s\"" % (suite, test)],
                    cwd=ROOT, stdout=out, stderr=subprocess.STDOUT)
        finally:
            open(path, "wb").write(original)
        after = sha(path)
        failed = sum(1 for l in open(log) if "*** FAILED ***" in l)
        results.append((name, "exit=%d failedTests=%d restored=%s secs=%d" %
                        (code, failed, before == after, time.time() - start)))
        print(name, results[-1][1], flush=True)
    with open(LOG + "mutation-summary.txt", "a") as s:
        for n, r in results:
            s.write(n + " " + r + "\n")


if __name__ == "__main__":
    main(set(sys.argv[1:]))
