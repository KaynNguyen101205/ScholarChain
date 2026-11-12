# Record 473: entity-resolution-engineer 5A-ER-C15 — consult on hadoop A17 (record 471): no hadoop change required

Stored by the orchestrator. Order `472`. Check-only; no file written; no sbt; disclosed: one `git grep` timed out into the background and was killed by PID (no output).

**Orchestrator verification (observed):** policy 1637cd05…, ResolutionPublication 46b7d458… unchanged after the consult.

**Summary:** Q-3, H-1, W-6 and W-5 implemented as A17/A17b states; NIT-3 classification correct; nothing RR requires to be read strictly is left lenient (X-7 decodes the pre-scanned lines strictly). W-ER-1 (ER's wording): Q-3's first sentence ("every outcome that a rule or reader of this label reads") is broader than intended — narrow to decision-run and resolution-run outcomes; the orchestrator routes it now, because it restores exactly the human's decision ("a repeated J10 outcome job name", record 453 §1). H-ITEM (human): J05 task mappers decode external persisted upstream files with `Text.toString` (CandidateSubjectJobs.scala:545, :577, :597, :849, :919, :979), a candidate-pipeline integrity gap in the same class as N1, outside RR — and whether to harden the candidate and identifier gates' own re-opens against dotted run directories.

## Owner report (verbatim)

STATUS: COMPLETE
OWNER: entity-resolution-engineer
WORK ORDER: 5A-ER-C15, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/472-er-consult-hadoop-a17-order.txt. This was a check-only consult on hadoop order 464 (record 471, diff 471-hadoop-a17.diff).

Bottom line: hadoop implements all five items as A17/A17b says. Hadoop needs no change before review. I have two findings, and neither blocks hadoop:
- one policy wording fix that is mine (W-ER-1, under item 1);
- one integrity gap outside RR that needs a human decision (H-ITEM, under item 5).

Inputs I checked:
- The policy SHA-256 is 1637cd05755e39c633e6b4dbe19ab8bfb592ca9166268859fbd461a8e99582e3 (A17b), as the order states.
- The current hadoop hashes match record 471: JOBS.md c92ed0be…, DecisionRunGate 5676177c…, ResolutionPublication 46b7d458…, ResolutionPipeline 3d211edd…, CandidateSubjectJobs 7624e970….
- A17b's hunks (policy lines 7, 486, 683, 739, plus one at 757) change only the wording of (an) and (ao). The (am) text is byte-identical, so hadoop's b70802e6 pin is stale but no clause it implements has changed.

FINDINGS

(1) Q-3 matches §7.6 :542 and (am) at :739.
- **Where the check sits.** `DecisionRunOutcomeRule.repeatedJob` runs inside "reading strictly", after the exact-member check and before every value check (DecisionRunGate.scala:228-256). So the outcome cannot be read at all; it is never judged by its states. A test pins this order with an outcome that is both FAILED and has a repeated name.
- **Row.** The row is OUTCOME_RULE, which is "the bytes fail the outcome rule".
- **How names are compared.** Only object elements with a string `job` are compared, as equal decoded strings. That is what "(equal strings)" says, and it is the same comparison core's R10 makes (ResolutionRunOutcome.scala:473-475). Other `jobs` shapes are not covered by Q-3. Strict JSON already refuses a repeated `job` member inside one element.
- **Pinned effects.**
  - Gate pass: S2, exactly [X-2] once accepted and [X-2, X-9] while DRAFT. That is the (ac) listing that (am) points to.
  - Copy pass: COPY_PASS_OUTCOME_NOT_ACCEPTED.
  - U3: UPSTREAM_CHANGED with innerReason DECISION_RUN_CHANGED, NOT_STAGED, no X-ID.
  - These match :542 ("operational stop") and :743.
- **No separate R9-style check.** This is correct: :542 says "(1) changes no decision run's binding there".
- **Optional, not a blocker.** No test covers the "or S1 when X-1 holds on the other decision-slot entries" branch. A regression like (ac′) with a repeated-name outcome would cover it. `repeatedJob(f)` is evaluated twice, which is cosmetic only.
- **W-ER-1, a policy wording defect that is mine.** Q-3's first sentence reads "In every outcome that a rule or reader of this label reads". That is broader than the two cases the paragraph then lists (the decision run and the resolution run).
  - The candidate, identifier, J01 and J02 outcomes are read by their own gates during J11's gate pass and `openResolution`'s re-open.
  - `CandidateGate.readOutcome` (CandidatePublication.scala:1310-1340) does not refuse a repeated job name.
  - A17 intended only decision-run and resolution-run outcomes; my record 461 lists only those two.
  - I recommend narrowing the sentence to "every decision-run or resolution-run outcome" in the next policy pass, before code-reviewer, so a literal reading does not ask for changes to the upstream gates. Hadoop needs no change. If the human wants the broader reading, that is a new decision covering the upstream gates.

(2) H-1 matches :528.
- **Order of the check.** In `upstream(u)` (ResolutionPublication.scala:761-777), `Paths.get(u.runDir)` is followed at once by a `hasDotElement` guard that returns UPSTREAM_REFUSED. That guard comes before the HadoopPath is built and before any of the five role branches runs. So nothing is opened, and DECISION's `openDecisionRun` is never reached, which confirms the owner's code-order argument. Earlier upstreams in the fold may already have been opened, which :528 allows ("before it opens that upstream").
- **No normalization.** `Paths.get` does not remove `.` or `..` on Unix, and `hasDotElement` reads only names.
- **Shared rule.** `hasDotElement` is shared with step 6a's `slotRunDirProblem`, so the element rule is identical. A test shows that names which merely contain dots (for example `..x` or `...`) are not dot elements.
- **Tests.** Five roles × four dotted forms, plus the undotted control, plus a recording FileSystem showing that no Hadoop read reaches the copy.
- **Wording.** JOBS.md :1925 calls it a reader result, not a §11 listing, as :528 requires.
- **Owner's scope note.** H-1 does not cover the candidate and identifier gates' own re-opens of the run directories recorded in their completions. That is correct: RR's H-1 governs re-opens of the directories recorded in the RRC, and those other gates follow their own contracts (B-2 :44 cites JOBS.md:1015 and :1322). Hardening them would be a separate human item.

(3) W-6 is correct.
- **Value.** `answer.fold(_ => true, identity)` (ResolutionPipeline.scala:2535-2547) records true.
- **Wording.** The detail reads "threw <class> and gave no answer, so it validated nothing; resolutionPublished is recorded true only because publication is not excluded". It never calls the result an acceptance, and the text "accepts it" appears only in the Right(true) branch. JOBS.md :1821 has the same wording.
- **Tests.** The outcome stays FAILED and (g) refuses it, as :542 requires. The new test throws inside the check after its step (a) reads, which covers "at any step".

(4) W-5: the owner's reading matches B-2 "Operational pre-scan" (:44) and §11 :708.
- In S1 to S3, only rules over the presented inputs, the configuration, this file and B-2 are evaluated, and S3 abstains as S2 does. So pre-scanned lines enter only S4's rules (X-3 to X-5, X-7, X-8, X-11 to X-14).
- `ResolutionRules.binding` reads gate values only.
- The only effects are PRESCAN_LIMIT_EXCEEDED and PRECONDITION_FAILED, which are operational and list no X-ID.
- Nit, no change needed: JOBS.md also maps "the unreachable undecodable published candidate" to PRECONDITION_FAILED. That stop is not in :44's parenthesis, but it falls under §11's "any other failure of the run protocol". It is unreachable because the candidate gate's strict form rule (ID-1 row 16) already decodes the same hash-bound bytes with the same codec.

(5) NIT-3 table and the `Text.toString` observation.
- **NIT-3 table: I agree.**
  - N1 is correctly fixed. Strict decoding gives INTEGRITY UPSTREAM_DECODE_FAILED, nothing is replaced, and valid input is unchanged.
  - N2 to N6 read bytes that this run wrote and bound by SHA-256, or that its own configuration encoded, so "trusted internal-only" is right.
- **Inside RR: nothing that RR requires to be read strictly is left lenient.**
  - These reads are strict: Dc and its codec (:128), the outcome read (o) (:532), decision lines as valid UTF-8 (:245, :256), CFG (:175), and the reader's (a) and (g) (:532).
  - The lines X-7 decodes (mention, work, observation and group lines; :223, :687) are read by J11 through `ResolutionWire.decodeStrict`, on the bytes of the pre-scan after the hash check (ResolutionPipeline.scala:958-1000).
  - So a malformed J01 or J02 `mentions` or `works` line, J03 `observations` line or J04 `groups` line in a bound run raises X-7 in S4, and the run fails closed.
- **H-ITEM, outside RR, for a human decision.** The J05 task mappers decode their main inputs with `Text.toString`, which replaces malformed bytes. Sites include CandidateSubjectJobs.scala:545 (J03 observations), :577 (J04 groups), :597 and :919 (J04 conflicts), :849 (J01 and J02 works) and :979 (J02 associations).
  - These feed `candidate-side` features governed by blocking-key-v2 and candidate-features-v2. Neither policy states an explicit strict-UTF-8 read, so this is not a literal "required strict read". It is the same defect class as N1, though: candidate-features-v2.md:147 requires features "computed from the upstream records", and a malformed line is not a record.
  - For J02 associations and J04 conflicts, which J11 never reads, substituted values can reach a bound candidate run, and from there S4, with no X-ID.
  - Classification: a candidate-pipeline integrity gap. Hadoop owns the code, and ER would consult on semantics and on any explicit policy clause. The human should decide its scope, as was done for D9 and order 458. It does not block this A17 review.

Hadoop must change nothing before review. Still open:
- W-ER-1 is my wording fix.
- The orchestrator decides the re-pin to 1637cd05.
- H-ITEM goes to the human.

FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: Read; cat, sed, grep and awk on input files; `git grep` and `git diff --stat` inside the repository; sha256sum; `python3 -I -c` (read-only). Disclosed deviation: one `git grep -o -E` over the policy hit the 120 s timeout, and the harness moved it to the background against the order's no-background rule. I killed it by PID (2175810 and its shell 2175809) and confirmed both were gone; it had produced no output. No sbt, no writes, no search outside /home/namkhanh/ScholarChain.
TEST RESULTS: none run (check-only, no sbt). Record 471's observed results were not re-run. Precision, recall, F1, coverage and unresolved rate: not applicable, because this consult has no gold-set evaluation.
VALIDATION RESULTS:
- The policy hash and five hadoop production-file hashes match the order and record 471.
- Q-3, H-1, W-6 and W-5 match the policy at :44, :528, :542, :708, :737 (ac), :739 (am) and :743.
- The NIT-3 classification is correct.
ASSUMPTIONS:
- "Policy-governed bytes the policy requires to be read strictly" refers to RR first; the blocking and feature labels are judged by intent (candidate-features-v2.md:147).
- A17's Q-3 was meant to cover only decision-run and resolution-run outcomes (my record 461).
RISKS:
- W-ER-1: a literal reading of Q-3's first sentence could be taken to require the candidate, identifier, J01 and J02 outcome readers to refuse repeated job names.
- H-ITEM: lenient decoding in J05 can let substituted values from J02 associations and J04 conflicts reach a bound candidate run.
- Hadoop's pin literal is still b70802e6 and is never compared with the file.
MANUAL ACTION REQUIRED:
- Human: decide the scope of H-ITEM (strict decoding of J05 task-side reads of external, persisted upstream files), and whether to harden the candidate and identifier gates' own re-opens against dotted run directories.
- Orchestrator: route W-ER-1 to entity-resolution-engineer in the next policy wording pass (before code-reviewer), and decide the hadoop re-pin with the final policy bytes.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: the ER wording pass for W-ER-1 (or the human's choice of the broader reading), then the spark and test-engineer orders, then the combined code-reviewer review.