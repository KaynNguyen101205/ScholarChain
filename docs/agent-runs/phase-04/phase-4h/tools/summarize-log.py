"""Phase 4H (orchestrator): a verified summary of a raw sbt gate log that is excluded from Git (human order phase-4h/11,
log-retention option (b)).

Usage: python3 -I -B summarize-log.py <log> <exit-file> <archive-member> <archive-sha256> <out> [--verify]

The summary holds: the log's full SHA-256, byte and line counts; the exit-file path and its content; the archive member
path from which the full log can be recovered; the count of "*** FAILED" lines; and, verbatim with their 1-based line
numbers, only the test-count and result lines: ScalaTest "Run completed", "Total number of tests run", "Suites:",
"Tests:", "All tests passed", "*** N TESTS FAILED ***", markTestRun lines and sbt "[success]"/"[error] Total time" lines.
--verify re-reads <out> and checks every quoted line against the log at its line number, re-checks the SHA-256, and
checks that the summary contains no ORCID-shaped string. Exits 0 only if every check passes.
"""
import hashlib
import re
import sys

KEEP = re.compile(r"(Run completed in|Total number of tests run|Suites: completed|Tests: succeeded|All tests passed|"
                  r"TESTS FAILED|markTestRun:|\[success\] Total time|\[error\] Total time)")
ORCID = re.compile(r"\b\d{4}-\d{4}-\d{4}-\d{3}[\dX]\b")


def main(argv):
    verify = "--verify" in argv
    log, exitf, member, arch, out = [a for a in argv if a != "--verify"][:5]
    raw = open(log, "rb").read()
    lines = raw.decode("utf-8").split("\n")
    sha = hashlib.sha256(raw).hexdigest()
    if not verify:
        kept = [(i + 1, l) for i, l in enumerate(lines) if KEEP.search(l)]
        failed = sum(1 for l in lines if "*** FAILED" in l)
        with open(exitf, encoding="utf-8") as f:
            exit_text = f.read().strip()
        head = [
            "# Verified summary of an excluded raw gate log (phase-4h/11, log-retention option (b))",
            f"log: {log}",
            f"log-sha256: {sha}",
            f"log-bytes: {len(raw)}",
            f"log-lines: {len(lines) - (1 if raw.endswith(b'\n') else 0)}",
            f"exit-file: {exitf}",
            f"exit-file-content: {exit_text}",
            f"archive: /home/namkhanh/scholarchain-review-archives/ (sha256 {arch})",
            f"archive-member: {member}",
            f"failed-marker-lines: {failed}",
            "quoted-lines (line-number<TAB>verbatim text):",
        ]
        body = [f"{n}\t{t}" for n, t in kept]
        text = "\n".join(head + body) + "\n"
        if ORCID.search(text):
            print("refusing: an ORCID-shaped string would be written")
            return 3
        with open(out, "w", encoding="utf-8") as f:
            f.write(text)
        print(f"wrote {out}: {len(kept)} quoted lines")
        return 0
    s = open(out, encoding="utf-8").read()
    probs = []
    if ORCID.search(s):
        probs.append("ORCID-shaped string present")
    if f"log-sha256: {sha}\n" not in s:
        probs.append("log SHA-256 differs")
    body = s.split("quoted-lines (line-number<TAB>verbatim text):\n", 1)[1].rstrip("\n").split("\n")
    for row in body:
        n, t = row.split("\t", 1)
        if lines[int(n) - 1] != t:
            probs.append(f"line {n} does not match the log")
    kept = [l for l in lines if KEEP.search(l)]
    if len(kept) != len(body):
        probs.append(f"quoted {len(body)} lines but the log has {len(kept)} matching lines")
    for p in probs:
        print("  " + p)
    print(f"verify {out}: quoted={len(body)} problems={len(probs)}")
    return 0 if not probs else 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
