# Record 137: code-reviewer 5A-CR-14 — A7 confirmation (record 135): REQUEST_CHANGES (vector wording)

Stored by the orchestrator. Order `136`. Read-only (Read, Grep). Policy sha256 `e4582ccdc4ab7857808d7c65831e8676bdabc02630c32cd492f70a7ef62d1ea7`. The rule text is sound; one §11 vector is underspecified.

## Confirmed

1. Record 133 finding 1 closed: year rule at :293, WL :97, §2 :54, §2.2 :144; false sentence gone (0 occurrences). SourceRecords.scala:241-251 (`year: Option[Int]`), :641 and :309 (both `e.optYear`, so copying cannot break the wire), DblpJobs.scala:318-323, JOBS.md:1463, :37, :532 verified.
2. Finding 2 closed (:84 identity rule, referenced :38, :92). 3. Finding 3 closed (:84 no-follow segment check, regular file; JOBS.md:1493). 4. Finding 5 recorded at :82 (JOBS.md:1552).
5. (e), (e′), (f) each exactly one list: S2 [X-2, X-9] / [X-2]. 6. (d), (d′): S4 [X-9] / not refused (2023, or null). 7. Earlier listings unchanged (X-7 evaluated only in S4, :515-:518). 8. §2/§2.2 read sets close (:148), including the :54 edit. 9. No silent merge in the 10 hunks.
10. **No T-invariant for the authorship year: acceptable** — :293 fixes it as a function of bound bytes; X-7 (:501) refuses zero/many; `workId`, `position`, `resolution` also have no recomputing invariant (T-10 :364 checks `researcherId` only); feature tests with (d), (d′) cover the implementation risk; a T-11 would be a later rule change.

## Findings

1. **MINOR, blocking (vector not reproducible). :528 (d″) "or none".** If no decoding `works` line carries `dW1`: (i) `dW1` was J01's only work → J01 has no own label, unbound (:78; candidate run refuses it anyway, JOBS.md:1155, :1159) → S2 [X-2, X-9]; (ii) J01 has another work and the candidate run is consistent with this J01 → no published candidate contains `d1` (J05 builds from J01 `works`, :1151) → if (d)'s ACCEPTED decision on `d1` is kept it cites no candidate → [X-3, X-7, X-9]; (iii) as (ii) with no decision on `d1` → [X-7, X-9]. Stated: [X-7, X-9] only. Fix: state the premises fully (another decoding works line exists; no candidate contains `d1`; no decision on `d1`) → S4 [X-7, X-9] / [X-7], or list each variant; for "two lines", say the candidate run is taken as given (J05 behaviour on duplicate works lines unspecified).
2. MINOR, non-blocking (since A4/RC-14). X-5 (:499, :518) universe is "the `workId` of a `works` line", while RC-40 and the year lookup use decoding `works` lines. Input: WORK–WORK endpoint `wY` whose only works line parses but fails `work-v1` validation (e.g. SourceRecords.scala:343) → X-7 holds, X-5 ambiguous. Also the record 117 :28 reference divergence remains. Fix: "decoding `works` line" in X-5; test-engineer pins "mention `workId` with no works line, cited by a WORK–WORK record".
3. OBSERVATION: check-then-open race on links (:84, :82): extend the RC-25 codec/gate requirement to open each listed file without following links and check "regular file" on the opened handle (domain-engineer, hadoop-engineer).
4. OBSERVATION: RC-42 is file-system-dependent; restate in Hadoop FileSystem terms if runs move to S3 (JOBS.md:1469 local only).

**Manual action (reviewer):** the human confirms or overrides RC-39 before acceptance.

**Orchestrator disposition:** findings 1-3 to entity-resolution-engineer as A8 (order `138`), together with a premise sweep of every §11 failure input so the re-pin cannot pick a different list for any of them.
