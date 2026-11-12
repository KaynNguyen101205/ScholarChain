# Record 407: entity-resolution-engineer 5A-ER-C8 — consult on hadoop I3 choices BC-I3-1..9 (record 404): COMPLETE

Stored by the orchestrator. Order `405`. Check-only; no file written; no sbt; nothing under the held-out gold directory read or enumerated.

**Orchestrator verification (observed):** JOBS.md 045d8269…, ResolutionPipeline.scala 46273bfa…, policy 7c7b8abd… unchanged after the consult.

**Summary:** no rule, invariant, listing or provenance contradiction; all driver obligations (records 380/391/402) met. BC-I3-8 (an exception in F7's in-run check recorded as `resolutionPublished` true) is at variance with the literal §7.6 wording in an unconsidered case; ER recommends keeping true and stating it (W-6) — a D7-delegated ER+hadoop settlement, not a human gate; held with the other wording items because a policy change is outside order 358's single reconciliation pass (orchestrator). O-1 (pre-scan reads gate-accepted but unbound runs) no rule effect. W-1..W-8 for a future policy pass; N-1..N-3 to hadoop-engineer.

## Owner report (verbatim)

STATUS: COMPLETE
OWNER: entity-resolution-engineer
WORK ORDER: 5A-ER-C8, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/405-er-consult-i3-order.txt. Check-only consult on hadoop I3 (record 404), BC-I3-1 to BC-I3-9. Policy 7c7b8abd…eef6 (DRAFT).

## Verdict
The I3 driver contradicts no rule, invariant, listing or provenance member of the policy. Seven of the nine choices are either required by the policy text, permitted by it, or outside its semantics. BC-I3-8 goes against the literal wording in one narrow case that the text never considered. No reader result depends on that case. It needs a decision but does not block code review. Every driver obligation from records 380, 391 and 402 is met.

## Classification
- **BC-I3-6 (computation in the driver, a routing job, `resolution-input/`). Implementation choice the text permits.**
  - Nothing in the T-rules, the provenance members, the listing or the binding depends on where the computation runs.
  - Invariants are checked against what was actually written. X-15 and X-10 are evaluated on the artifact files read back after the job (`ResolutionPipeline.scala:2061-2118`), so a routing error would fail T-7, T-12 or T-14 and the run would end with X-10.
  - Decision lines reach the computation only from the read-back copies, and the driver also checks that they equal the gate pass's records (`:1550-1562`). That is stricter than §2.1, which says "the computation, X-15 and X-10 read the copy" (line 164).
  - The producer value `ResearcherResolutionJob` is a fixed label constant and is still the job's name (§7.6). The `counts` file being written by the driver matches the §7.6 layout.
  - `resolution-input/` sits at the top of the run directory. No completion lists it. Check (e) only inspects directories that hold a listed file, and check (p) only walks `<job>/output/`. §7.6 already states that unlisted files outside listed directories are not detected. This is the same status the staged copy has.
  - Two phrases in §2.1 "Staged copy" (line 121) assume a job reads the copy: "the jobs read only the copy" and "Before any job reads it". In I3 the routing job reads no decision line. This needs wording only (W-1, W-2).
- **BC-I3-3 (pre-scan length or SHA-256 difference gives `PRECONDITION_FAILED`). Implementation choice the text permits.**
  - Under B-2 item 3, binding is decided by the gate result alone, so turning this into X-2 (unbound) or X-7 would change binding in a way the text does not support.
  - §11 "Operational stops" covers it: "any other failure of hadoop-engineer's run protocol", which lists no X-ID "whether or not a rule's condition would hold". It is also analogous to the copy-pass stop in §2.1 "Staged copy" (3).
  - The listing used comes from the job completion that the gate accepted (`:982-991`).
  - The policy's "Supported input" (line 132) covers only the decision run. Wording item W-4.
- **BC-I3-4 (counter reading). Implementation choice the text permits, and both values give the same result.**
  - In core, `RecordedCounter.headerText` and `number` treat `NotRecorded` and `OtherForm` identically (`ResolutionRules.scala:28-40`). In both cases T-3 and T-4 fail (`ResolutionInvariants.scala:614-617`, `:633`) and the header writes `NOT_RECORDED` (`:379`, `:411`, `:448-456`). That is exactly §7.1 F1 and the rule for a header-only counter in another form.
  - Treating two reports of one job as `OtherForm` correctly refuses to pick one, which would infer a value.
  - Counters are read from the same outcome text the gate accepted, and the count form is checked on the raw number token (`:667-672`).
  - Minor: an unparseable outcome text maps to `NotRecorded` (`:682`). That gives the same result and cannot happen once the gate has accepted the text.
- **BC-I3-7 (null `innerReason` at U2/U3). Outside the policy's semantics.** `innerReason` is hadoop's outcome member and the policy never reads it; U2/U3 are operational stops under the §11 catch-all. No ER decision is needed. A token would read better by machine, but that is hadoop's call.
- **BC-I3-8 (exception in F7's check under STAGED_NOT_COMMITTED counts as accepted). Goes against the literal text in a case the text did not consider. Needs a decision.**
  - §7.6 (line 541) says `resolutionPublished` is true "exactly when" the staged bytes are found at the final name "and accepted by the in-run check". Read literally, an exception is not an acceptance, so the value would be false.
  - The code records true (`:2532-2534`), which leans toward "publication possible". That is the same direction as REVOCATION_FAILED and the candidate run's F7.
  - No reader result depends on it, because (g) refuses every outcome that is not SUCCEEDED, and the path is untested (record 404).
  - Decision owner: entity-resolution-engineer in the next policy pass, with hadoop-engineer's agreement, because D7 delegated the field-state settlement to those two owners. My recommendation is to keep true and state it (W-6).
  - Separate hadoop wording problem (N-1): the detail text then says the check "accepts" the file even though it threw.
- **BC-I3-5 (copy pass streamed only). Required by the text.**
  - §2.1 (2) says "streaming each listed file's channel bytes into a copy".
  - The file list and hashes come from the gate pass. The copy pass's Dc must be byte-equal to the gate pass's (`:1431-1441`), and the SHA-256 values come from the gate pass (`:1426`).
  - Each copy is read back and checked before the next file is read (`:1487-1500`).
- **BC-I3-1 (`logDir`), BC-I3-9 (`jobNames`). Outside the policy's semantics.** Hadoop protocol. The public readers still require `ResolutionJobNames.All`.
- **BC-I3-2 (test seams). Implementation choice the text permits.** The production defaults are exactly the core functions (`:339-348`), and the seams are reachable only through `runWith` (F-17). This depends on F-17 regression 4 continuing to hold.

## Driver obligations (records 380, 391, 402)
- **Computation only when the pre-computation listing is empty: met.** `rulesStep` returns Left when the rules refuse (`:1263-1273`). `pipeline` runs only after `beforeDirectory` succeeds (`:2442-2447`). `evaluate` is called only in `afterJob` (`:2118`).
- **S4 throw is an operational stop: met.** The rules seam and the `boundRuns` throw sit inside the `NonFatal` catch of `beforeDirectory` (`:1326-1358`, `:1276-1278`). The result is REFUSED `PRECONDITION_FAILED` with an empty `policyRefusals`, no binding state reported, and no run directory.
- **Repeated-`mentionId` throw is an operational stop: met.** The guard throws `IllegalStateException` (`ResolutionModel.scala:295`). `computeStep` catches it (`:1564-1574`) and gives `RUN_PROTOCOL_FAILED`, `NOT_STAGED`, no X-ID.
- **Encoder refusal is an operational stop: met.** A completion-encoder refusal gives `COMPLETION_ENCODE_REFUSED` only after X-15 (`:2119`) and X-10 (`:2128`) have been ruled out (`:2159-2185`). A refusal by an emitted record's own encoder goes to X-10, as §7.6 requires (`:1593-1600`).
- **Also met (record 380):**
  - Each gate result is used only for its own slot entry, and no gate is called after an unbound run (`:1149-1219`).
  - Decision lines are split at LF by the gate.
  - Two operational stops can override an X-ID listing: the listed-bytes and job-completion bounds are checked before the encoder (`:2140-2157`), and `MAX_OUTPUT_LINE_BYTES` is checked before the job. §11 allows this.

## Observation O-1 (no blocker)
The pre-scan reads the candidate's `candidates` and the identifier's `observations`/`groups` for every run its gate accepted. It does this before the field-by-field binding is decided (`:1149-1175`).
- B-2 ends: "Nothing of an unbound run is read, except what B-2 reads to decide binding…". These reads are outside that exception.
- No rule result changes, because S2 and S3 do not read those lines.
- The only effect: the pre-scan bound or the BC-I3-3 stop can end, operationally, a run that would otherwise be refused with an X-2 listing. §11 allows that.
- Resolve with W-5, or have hadoop pre-scan only after binding is decided.

## Wording items for the next policy pass (proposals only; each needs a work order)
- **W-1** §2.1 "Staged copy" (2)/(3) and line 164: replace "the jobs read only the copy" / "Before any job reads it" with "the computation reads decision lines only from the verified copy; no later step reads a decision line from the decision run's tree".
- **W-2** §2.1 and §0 "Refuse": say generically that any internal file hadoop's protocol writes outside the artifact directories (for example `decision-input/` and `resolution-input/`) is unpublished, never listed in the RRC, and read by no reader, and that §7.6's reader limitation applies to it.
- **W-3** §2.1 line 164 "Two further reads": add U3's re-read of Dc and the outcome, and the U2/U3 gate re-opens. These can only stop a run operationally and never change binding.
- **W-4** "Supported input" and A.11: extend (b) to the four Hadoop-gated upstream runs. State that rule inputs are read with the gate-accepted listing's length and SHA-256, and that a difference is an operational stop, never X-2 or X-7.
- **W-5** B-2 last paragraph: limit "Nothing of an unbound run is read" to rule read sets, and state that the protocol's pre-scan of gate-accepted runs feeds no rule of an unbound run (O-1).
- **W-6** §7.6, meaning of `resolutionPublished`: an in-run check that ends in an exception gives no answer and is recorded true, because publication is not excluded (BC-I3-8). This is a decision item, not wording only.
- **W-7** §7.1 F1: "absent at any level" means not recorded; any other shape, including two reports of one job, is another form; both have the one result.
- **W-8** §11 "Operational stops": name the computation's own throws, the pre-scan stops and `UPSTREAM_CHANGED` explicitly. This extends record 402 W-b (i).

## Non-ER notes for hadoop and code-reviewer
- **N-1:** The F7 detail says "accepts" when the check threw (`:2536-2539`).
- **N-2:** The JOBS.md J11 "Order after the run directory exists" (line 1800) leaves out the computation and the `resolution-input/` write.
- **N-3:** The JOBS.md sentence at line 1786, "Jobs read the staged copy and the gated upstream files", is stale for I3.

FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN:
- `sha256sum` of JOBS.md, ResolutionPipeline.scala and the policy.
- `ls`, `wc`, `grep` and `sed -n` inside the repository: modules/core/src, modules/hadoop/src/main, modules/hadoop/JOBS.md, the policy and the phase-5a records.
- `python3 -I -c` sentence extraction over the policy and JOBS.md, read-only.
- Read tool on the order, records 380, 391, 396, 402 and 404, the diff and ResolutionPipeline.scala.
- No sbt, no redirection, no background command, no search from `/` or `/home`. Nothing under /home/namkhanh/scholarchain-er-gold/, and no gold, packet, label or return file was read.
TEST RESULTS: not run (check-only order, no sbt). I relied on record 404 for test results.
VALIDATION RESULTS:
- Hashes match the order: JOBS.md 045d8269…1c4d, ResolutionPipeline.scala 46273bfa…9d1c, policy 7c7b8abd…eef6.
- Gold-set metrics (precision, recall, F1, coverage, unresolved rate): not applicable. This consult evaluates no match policy or threshold, and no gold set was read.
ASSUMPTIONS:
- `WireJson.parse` (strict, refuses duplicate keys; `Wire.scala:80-89`) accepts every outcome text the candidate and identifier gates accept. I did not verify the gates' parsers.
- I did not verify that `openIdentifier` itself reads the observation and group bytes (O-1).
RISKS:
- BC-I3-8 stays at variance with the literal §7.6 wording until W-6 is decided. That path is untested for J11.
- O-1 can replace an X-2 listing with an operational stop on large or changing unbound upstream runs.
MANUAL ACTION REQUIRED: none. BC-I3-8/W-6 is a decision for entity-resolution-engineer and hadoop-engineer under D7's delegation, not a human gate.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: code-reviewer (order 406) on I3 with this consult. W-1 to W-8 go to the next ER policy pass under a work order. N-1 to N-3 go to hadoop-engineer.