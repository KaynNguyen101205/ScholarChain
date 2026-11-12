# Record 512: code-reviewer 5A-CR-68 — narrow re-review of record 508 M1, L4, L2, L1 (record 510): APPROVE

Stored by the orchestrator. Order `511`. Read-only. With record 508 (guard delta and tests/datasets retarget accepted) this completes the review of the guard and documentation delta required by human order 502 §1. Open before issuance: the full datasets suite after the human removes the stray bytecode cache (record 508 L3).

## Reviewer report (verbatim)

STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: 5A-CR-68, /home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/511-code-reviewer-b2-docs-order.txt. This is a narrow re-review of the record 508 findings M1, L4, L2 and L1, as delivered in record 510.
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none. I used only Read, Grep and Glob, inside datasets/ and the phase-5a record directory. I did not open the four TestPki PEM files, and I read nothing under the held-out gold directory or datasets/cache.
TEST RESULTS: I ran no tests. The owner reports these results in record 510:
- The L1 test passes against the committed guard.
- The same test fails on the subtest "an unnormalized file operand" when the normpath clause is removed.
- test_egress_guard: 47 OK.
- test_cli_and_offline: 1 failure, the known L3 bytecode cache.
I checked the mutant result by tracing the code (below), not by running it.
VALIDATION RESULTS: I could not compute sha256. The hashes come from record 510 and the orchestrator's verification line: api-capture.md ca3d3a8a…, README.md 6327799c…, test_egress_guard.py 385b5f34…, guard 42b852ed… unchanged. The current text of the files matches 510-b2-docs.diff.

VERDICT: APPROVE

M1, resolved. /home/namkhanh/ScholarChain/datasets/schemas/api-capture.md:172-174
- W5 now reads "none". The finalizer is not a step of the Stage-R-only workflow and needs a separate human order.
- Both citations are correct:
  - record 502, line 50, in section 3: "Stage F, the finalizer, AWS and downstream Hadoop execution require separate orders";
  - record 490 item (7), line 30: "The finalizer does not run under this order".
- The claim "Without that order no `batch-record.json` is written in b2's directory" holds. Grep over the venue-year scripts finds only one writer of batch-record.json: finalize_openalex_venue_year.py:248. Neither the capture nor the builder writes it.
- The BC-R5-6 bullet at :222-224 now relies on W5 correctly. It no longer describes the finalizer as something that runs.
- README.md:40 still points to api-capture.md as "b2's exact issued workflow". That is now consistent.

L4, resolved. api-capture.md:109-115, README.md:37 and api-capture.md:210-211
- Neither file contains "2026-11-10", a b2 id or an order path. I checked with Grep in both files.
- The text says b2 was registered DRAFT and that the issuance change re-derives the order id, batch id, order path and cache directory and replaces the DRAFT order file. It defers b2's current state and ids to the manifest entry. This is true before and after `--fill` on any date.
- The BC-R5-5 sentence now reads "Before b2's Stage R, those records list only b1's 10 credits, on 2026-11-09". That is a dated historical statement and stays true.
- "No batch other than b1 and b2 is registered" is accurate.

L2, resolved. README.md:59
- I checked the text against the guard at /home/namkhanh/ScholarChain/datasets/tests/_egress_guard/__init__.py:189-208 and :270-305. Each claim matches:
  - "four programs" (python, openssl, git, uname);
  - the original `req -x509` shape;
  - the three TestPki commands: a CA `req -x509`, a leaf `req` and the `x509 -req` signing;
  - every operand exactly `<directory>/<fixed name>`, absolute, normalized and not a symlink, all in one directory;
  - the directory is real, not a symlink, and matches `te14-pki-[a-z0-9_]{8}`;
  - the directory sits directly in the temp root captured at installation (:198);
  - the caller sets no cwd;
  - the OPENSSL_* refusal applies to both forms. It runs after the shape match (:302-304).
- No PEM file name appears in the README.

L1, resolved. /home/namkhanh/ScholarChain/datasets/tests/test_egress_guard.py:677-680
- The form now overrides both operands of shape 1 with `f"{GUARD.TEMP_ROOT}//{directory.name}/{name}"`. I traced it through testpki_problem:
  - dirname(operand) is `<root>//te14-pki-xxxxxxxx`;
  - `given == os.path.join(directory, basename)` holds;
  - islink is False;
  - posixpath.dirname of the directory strips the trailing slashes and returns `<root>`, which equals temp_root;
  - the basename matches the pattern, the directory exists, and no cwd is set.
- So the normpath clause at :281 is the only check that refuses this form. With the clause removed, the form is allowed and the subtest's assertTrue fails. This matches the owner's observed mutant failure.
- The `<dir>/./<name>` form was dropped. That form was already refused by the directory branch, so no meaningful coverage is lost.

FINDINGS: none blocking and none at LOW or above.

INFO (no change required)
- I1. api-capture.md:164 still says "the one workflow b2 is to be issued for". After issuance the tense is slightly dated, but no stated fact becomes false, and no id or path is named. Optional rewording in the post-issuance close-out. Owner: dataset-engineer.
- I2. /home/namkhanh/ScholarChain/datasets/schemas/manifest-schema.md:559 still names the 2026-11-10 DRAFT id. It was disclosed in record 510 as outside the order's files. It is not an execution pin and will be stale after issuance. Follow-up order. Owner: dataset-engineer.
- I3. The refusal subtests assert only that a reason is returned, not which branch produced it. For L1 this is enough, because the form is built so that one branch alone can refuse it. No change needed.
- I4. Record 510 discloses that the owner wrote validator output to the session scratchpad, which is outside the repository, and deleted it at once. This is a process deviation and does not affect the reviewed bytes. Noted for the orchestrator's record.

ASSUMPTIONS:
- The sha256 values in record 510 and the orchestrator's verification line are accurate. I could not recompute them.
- TEMP_ROOT is a normalized absolute path that is not "/". tempfile.gettempdir returns an abspath, and the test asserts that TEMP_ROOT equals the parent of a real temporary directory.

RISKS:
- The api-capture.md execution pin changes from d1c33101 to ca3d3a8a. Record 490 item (1)(c) in the resolved issuance record, and any test-engineer pin that cites d1c33101, must be re-pinned.
- Record 508 L3 is still open. The full datasets suite must be observed as OK, with "inventory matches", after the human removes datasets/scripts/__pycache__/ and before issuance.

MANUAL ACTION REQUIRED:
- Human: remove /home/namkhanh/ScholarChain/datasets/scripts/__pycache__/ (record 508 L3).
- Orchestrator:
  - re-pin api-capture.md (ca3d3a8a…) in the resolved issuance record;
  - add the planned Stage F strata to item (7) (record 508 L5);
  - run the full datasets suite once the cache is gone.

BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE:
1. The orchestrator's full datasets suite run shows OK and "inventory matches".
2. The standalone resolved issuance record is stored.
3. The issuance delta goes through the dataset owner and gets its review, as human order 502 section 3 requires.

Relevant paths:
/home/namkhanh/ScholarChain/datasets/schemas/api-capture.md
/home/namkhanh/ScholarChain/datasets/README.md
/home/namkhanh/ScholarChain/datasets/tests/test_egress_guard.py
/home/namkhanh/ScholarChain/datasets/tests/_egress_guard/__init__.py
/home/namkhanh/ScholarChain/datasets/schemas/manifest-schema.md
/home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/510-b2-docs.diff
/home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/510-dataset-b2-docs-report.md
/home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/502-human-order-bc-r4-2-and-b2-stage-r.md
/home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/490-b2-issuance-order-draft.md