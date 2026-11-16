#!/usr/bin/env python3
"""Mutation checks for SP-G4-1R (R1-R3). Each mutation edits main sources in place (one or more
exact anchors, each found exactly once), runs the named tests (one sbt per (suite, test)), records
the exit code and failed-test count, and restores the original bytes (verified by SHA-256)."""
import hashlib
import subprocess
import sys
import time

ROOT = "/home/namkhanh/ScholarChain-phase06-integration"
MAIN = ROOT + "/modules/spark/src/main/scala/scholarchain/spark/"
LOG = ROOT + "/modules/spark/target/phase06-int/g4/logs/"
V = "collab/CollabEdgeEvidenceVerifier.scala"
R = "scholarchain.spark.collab.G4RepairSpec"
TE = "scholarchain.spark.adversarial.g4.TeG4R4VerifierSpec"

MUTATIONS = [
    ("M10-r1-policy-ignored", [
        (V, 'val includedWorks = policy.filter(col("policyIncluded")).select("workId")',
            'val includedWorks = policy.select("workId")'),
        (V, 'when(size(col("policyExclusionReasons")) === lit(0), col("validYear")).as("policyYear")',
            'col("validYear").as("policyYear")'),
        (V, '(col("j09WorkPresent").isNotNull && !coalesce(col("policyIncluded"), lit(false))) ->',
            '(lit(false) && !coalesce(col("policyIncluded"), lit(false))) ->'),
     ], [(TE, "R-09"), (R, "R1 negative")]),
    ("M11-r1-no-mention-class", [
        (V, '!mentionIdOk(col("mentionId")) || ok(col("mentionConflict")) ||',
            'lit(false) && !mentionIdOk(col("mentionId")) || lit(false) && ok(col("mentionConflict")) ||'),
        (V, 'ok(col("position") < lit(0)) || col("workValid").isNull ||',
            'lit(false) && ok(col("position") < lit(0)) || lit(false) && col("workValid").isNull ||'),
        (V, '!(col("year") <=> col("validYear"))\n      )',
            'lit(false) && !(col("year") <=> col("validYear"))\n      )'),
     ], [(R, "R1 negative")]),
    ("M12-r1-no-excluded-code", [
        (V, '(col("j09WorkPresent").isNotNull && !coalesce(col("policyIncluded"), lit(false))) ->',
            '(lit(false) && !coalesce(col("policyIncluded"), lit(false))) ->'),
     ], [(R, "R1 negative")]),
    ("M13-r2-failing-table-truncated", [
        (V, '    val failingEvidence = checkedRows\n      .filter(failingRow)\n',
            '    val failingEvidence = checkedRows\n      .filter(failingRow)\n      .limit(MaxRefsPerEdge)\n'),
     ], [(R, "R2:")]),
    ("M14-r3-pin-not-compared", [
        (V, 'val contentOk = contentLineage.forall(_.passed)',
            'val contentOk = true || contentLineage.forall(_.passed)'),
     ], [(R, "R3: the J11")]),
    ("M15-r3-pin-not-recorded", [
        ("collab/G4Manifest.scala", '"resolutionCompletionSha256" -> opt(l.resolutionCompletionSha256)',
            '"resolutionCompletionSha256" -> WNull'),
     ], [(R, "R3: the J11")]),
    ("M16-r3-reader-sha-of-other-bytes", [
        ("ResolutionReader.scala", 'Right((c, "sha256:" + IdHash.hex(IdHash.sha256(bytes))))',
            'Right((c, "sha256:" + IdHash.hex(IdHash.sha256(Array[Byte]()))))'),
     ], [(R, "R3: the J11")]),
]


def sha(path):
    with open(path, "rb") as f:
        return hashlib.sha256(f.read()).hexdigest()


def main(selected):
    results = []
    for name, edits, runs in MUTATIONS:
        if selected and name not in selected:
            continue
        files = sorted(set(MAIN + f for f, _, _ in edits))
        originals = {p: open(p, "rb").read() for p in files}
        before = {p: sha(p) for p in files}
        texts = {p: originals[p].decode("utf-8") for p in files}
        bad = [o for f, o, _ in edits if texts[MAIN + f].count(o) != 1]
        if bad:
            results.append((name, "NOT_APPLIED (anchor count != 1: %r)" % bad))
            print(name, results[-1][1], flush=True)
            continue
        for f, o, n in edits:
            texts[MAIN + f] = texts[MAIN + f].replace(o, n)
        start = time.time()
        outcomes = []
        try:
            for p in files:
                open(p, "wb").write(texts[p].encode("utf-8"))
            for i, (suite, test) in enumerate(runs):
                log = LOG + "mutation-%s-%d.log" % (name, i + 1)
                with open(log, "w") as out:
                    code = subprocess.call(
                        ["timeout", "3000", "sbt", "-java-home", "/usr/lib/jvm/java-17-openjdk-amd64",
                         "sparkAnalytics/testOnly %s -- -z \"%s\"" % (suite, test)],
                        cwd=ROOT, stdout=out, stderr=subprocess.STDOUT)
                failed = sum(1 for l in open(log) if "*** FAILED ***" in l)
                outcomes.append("%s[%s] exit=%d failedTests=%d" % (suite.split(".")[-1], test, code, failed))
        finally:
            for p in files:
                open(p, "wb").write(originals[p])
        restored = all(sha(p) == before[p] for p in files)
        results.append((name, "; ".join(outcomes) + " restored=%s secs=%d" % (restored, time.time() - start)))
        print(name, results[-1][1], flush=True)
    with open(LOG + "mutation-r-summary.txt", "a") as s:
        for n, r in results:
            s.write(n + " " + r + "\n")


if __name__ == "__main__":
    main(set(sys.argv[1:]))
