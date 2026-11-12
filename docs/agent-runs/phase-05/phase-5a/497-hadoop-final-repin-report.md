# Record 497: hadoop-engineer — final re-pin to the A17d DRAFT (order 496, hadoop part): COMPLETE

Stored by the orchestrator. modules/hadoop/** only.

**Orchestrator verification (observed):** JOBS.md 69569a52… (was 46008fd7…), ResolutionAcceptanceSpec 5f386f33… (was 2c775f68…); main sources unchanged (DecisionRunGate 5676177c…, ResolutionPublication 46b7d458…, ResolutionPipeline 3d211edd…); policy cf75487f… unchanged; marker 2026-11-10 19:18:19 local (owner's `sbt check` exit 0: contractTests 2206, core 2526, core212 2526, hadoop 2212, sparkAnalytics 178 per owner). Spark part running.

## Owner report (verbatim)

Hadoop is now pinned to the final A17d DRAFT, cf75487fbc92c6638bee98ea2652699ae85020d7cb30a57121afcd3b1c18e627, and `sbt check` exited 0. The `DraftSha256` literal in `ResolutionAcceptanceSpec` and every JOBS.md mention of the current policy were moved from e59ddbe5… to cf75487f…. Older hashes are kept as history, and no behaviour changed. The spark-engineer half of order 496 has not run yet.

Hashing `modules/entity-resolution/policy/researcher-resolution-v1.md` before and after the run gave cf75487f… both times. The A17d diff (record 488) replaces lines one for one and keeps the file at 963 lines, so JOBS.md references to policy line numbers still point at the right lines. Nothing in modules/hadoop restates the group-counting wording that A17d clarified.

STATUS: COMPLETE
OWNER: hadoop-engineer
WORK ORDER: 5A-HE/SE-PIN-FINAL (`docs/agent-runs/phase-05/phase-5a/496-hadoop-spark-final-repin-order.txt`), hadoop part only, `modules/hadoop/**`. Build: `hadoop` on `core` (Scala 3).
FILES CREATED: none
FILES MODIFIED:
- /home/namkhanh/ScholarChain/modules/hadoop/src/test/scala/scholarchain/hadoop/ResolutionAcceptanceSpec.scala — sha256 5f386f336073111c68820e66b639ccca9492bf3c13915c5cec32a0f4e1a94739 (was 2c775f68…, the record 483 value).
  - `DraftSha256` is now `"sha256:cf75487fbc92c6638bee98ea2652699ae85020d7cb30a57121afcd3b1c18e627"`.
  - Its scaladoc now names the A17d revision (records 488, 493, 495) and the pin history: cf75487f (order 496) ← e59ddbe5 (482) ← b70802e6 (464) ← 7c7b8abd (383) ← aaf3c621 (276).
- /home/namkhanh/ScholarChain/modules/hadoop/JOBS.md — sha256 69569a529b84af9b9e2a88da9eb17dbe7d2016eda8207f7fc93deb03a83124e2 (was 46008fd7…, the record 483 value).
  - :1613: the current policy is now cf75487f…, the A17d revision. It is described as the A17b and A17c wording passes plus the A17d clarification and wording pass (order 487, record 488), which change no clause this module implements (records 473, 493, 495), pinned by 5A-HE/SE-PIN-FINAL (order 496), DRAFT, not effective. e59ddbe5… moves into the history as the A17c revision pinned by order 482, and the existing history entries are unchanged. The "Regression 1" sentence now names `cf75487f…e627`, with e59ddbe5 listed as coming from 5A-HE-A17-PIN.
  - :1943: cf75487f… is added to the DRAFT hashes the test-only set never holds.
  - :1947: the F-17 `Production` statement now names `sha256:cf75487f…`, with e59ddbe5 added to the history.
  - :1953: both lists of what the spec names now start with `cf75487f…e627` (since PIN-FINAL), followed by e59ddbe5 (from A17-PIN).
- Main sources are unchanged: before and after hashes of all 190 tracked and untracked files under modules/hadoop differ only in the two files above. `git diff --stat -- modules/hadoop` against HEAD is the same 10 files as before, now +547/−71.
COMMANDS RUN:
- `git grep` for e59ddbe5, cf75487f, A17c and A17-PIN, and for the group-counting wording, over modules/hadoop (target directories excluded).
- `sha256sum` before and after over the modules/hadoop file list and the policy file.
- Two scripted string replacements, each checked for an exact match count.
- `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "hadoop/testOnly scholarchain.hadoop.ResolutionAcceptanceSpec"`: exit 0.
- `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check`: exit 0, 746 s by wall clock (sbt reported 729 s), no outer timeout.
TEST RESULTS:
- Targeted: ResolutionAcceptanceSpec 12/12 passed.
- `sbt check` exit 0, with 0 `[error]` lines. markTestRun: contractTests 2206, core 2526, core212 2526, hadoop 2212, sparkAnalytics 178 (entityResolution, rag, services and storage 0), all Passed.
- Marker `.claude/.last-test-run` written 2026-11-10 19:18:19 local.
VALIDATION RESULTS: The policy file hash is cf75487f… and was not modified. The only e59ddbe5 mentions left in modules/hadoop are history. No new tests, so the JOBS.md test count (38) is unchanged. No local or EMR job sample was run, because no job logic or output changed. No new counters or reject formats.
ASSUMPTIONS:
- The JOBS.md wording "A17d clarification and wording pass" follows the policy's own A17d history note ("Clarification and wording"). Order 496 calls it "wording only". Both state that no clause this module implements changed.
- The order is called "5A-HE/SE-PIN-FINAL" as in the order file.
RISKS:
- The pin literal is still never compared with the hash of the policy file read at test time (record 465). It goes stale without failing after any further policy pass.
- At the moment the literal happens to equal the file-read hash. No test asserts that they differ, so this is harmless.
MANUAL ACTION REQUIRED: none from hadoop-engineer.
- The spark-engineer half of order 496 still needs to run next (ResolutionReader.scala scaladoc pin, sparkAnalytics on core212 only).
- No sbt process is left running. The command that waited for sbt to finish was moved to the background and has completed.
- Scratch hash lists are at /tmp/claude-1000/-home-namkhanh-ScholarChain/d6ab4403-e83d-4c7d-9854-0dd4121e5fc7/scratchpad/before.sha and /tmp/claude-1000/-home-namkhanh-ScholarChain/d6ab4403-e83d-4c7d-9854-0dd4121e5fc7/scratchpad/after.sha.
- Full check output: /tmp/claude-1000/-home-namkhanh-ScholarChain/d6ab4403-e83d-4c7d-9854-0dd4121e5fc7/scratchpad/check.out.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: spark-engineer's part of order 496, then code-reviewer on the combined re-pin.