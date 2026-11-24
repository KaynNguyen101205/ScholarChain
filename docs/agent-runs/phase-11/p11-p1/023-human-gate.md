# Record 023: human gate for P11-P1 (orchestrator transcription)

Recorded by the orchestrator on 2026-11-14 from the human's message in this session. The
orchestrator transcribes the decision as written and adds no scope. This record states no commit
SHA: the commit that contains it cannot name itself, and `git log` reports it.

## 1. Human decision (verbatim)

```text
I accept P11-P1 as LOCAL PREPARATION ONLY at baseline
234cc8ccafaa29a6a35791bcc91c0465b687d8df.

Acceptance is pinned to:
docs/agent-runs/phase-11/p11-p1/logs/022-successor-candidate-inventory.sha256

SHA-256:
7cf110bdfd91dae58e4e495d6c7ecce0314b9e68072d86df47e5f63a14e8cabf

This is not acceptance of Phase 11 as a whole or of behavior on newer
producer/integration revisions.

I authorize one local commit as follows:
[steps 1-7: verify the checkout, inventory and test hashes; record this gate in
 docs/agent-runs/phase-11/p11-p1/023-human-gate.md; stage exactly the 68 reviewed paths plus this
 file (69); verify the staged blobs and run git diff --cached --check; create one local commit
 "phase-11 test-engineer: add P1 independent local adversarial tests"]

Do not rerun sbt merely for recording acceptance and committing the
unchanged tested sources. Follow any explicit additional repository gate.

Do not push, merge, rebase, cherry-pick, or touch another checkout.
```

## 2. Acceptance scope

- **Accepted:** P11-P1 as LOCAL PREPARATION ONLY, at baseline
  `234cc8ccafaa29a6a35791bcc91c0465b687d8df`, on the 68 candidate paths: the 67 entries of the pinned
  inventory plus the inventory itself.
  - Covered tests: the mention-level Hadoop tests P11-A04, A10, B01-B04, E06 and F05, with their
    negative controls (`P11GraphFixtureAdversarialSpec`, `P11IdentityAdversarialSpec`, inputs
    `g1.synthetic.xml` = G1 and `g3.synthetic.xml` = G3), and the A07 well-formedness check
    (`P11GraphFixtureRecordContractSpec`).
  - Covered artifact: the G1/G2 fixture-expectation file `g1-expected.independent.json`, labelled
    "FIXTURE EXPECTATION, NOT OBSERVED".
  - Also covered: the `HadoopTestWiringSpec` registry entries.
- **Not accepted:**
  - Phase 11 as a whole.
  - Behavior on any newer producer or integration revision (for example `2304221`, `49a5297`,
    `4519e21`, `aae84ab`, `46f0428`, `632801a`).
  - Researcher-level graph, storage, vector, RAG or API behavior.
  - AS-1..AS-8, which stay UNCONFIRMED.

## 3. Pins

| Item | Value |
|---|---|
| Inventory | `docs/agent-runs/phase-11/p11-p1/logs/022-successor-candidate-inventory.sha256` |
| Inventory SHA-256 | `7cf110bdfd91dae58e4e495d6c7ecce0314b9e68072d86df47e5f63a14e8cabf` |
| Inventory entries | 67, plus the inventory itself: 68 candidate paths |
| Verification at transcription | `sha256sum -c` of all 67 entries OK. The seven test-file hashes equal record 021 §1. Working-tree status equals exactly the 68 candidate paths. Index empty. HEAD `234cc8c` |

## 4. Last green gate and reviews

- `sbt -batch -java-home /usr/lib/jvm/java-17-openjdk-amd64 check`: exit 0, 6478 run, 6478 passed,
  0 failed, aborted, canceled, ignored or pending.
  - Log: `logs/019-t3-32-check.log`, SHA-256
    `209f01f1d6f4e152bc1225c686a6dd8b4345c500904f678c6d26ad0e2bf00816`.
  - Marker refreshed at 2026-11-14 02:10:30 -0600.
- No source changed after that gate. Per the human's order, sbt is not rerun for this recording and
  commit.
- Reviews:
  - CR-1 APPROVE (012), CR-2 APPROVE (016), CR-3 APPROVE with N-1 CLOSED (020).
  - **CR-4 APPROVE with M-1 CLOSED and M-2 CLOSED (022)**, scoped to local preparation.
  - No open review finding.

## 5. Remaining limitations

- Results are valid at `234cc8c` only. `origin/main` = `2304221` changes the code that P11-A04/A10
  call (`BlockingPolicy`, `CandidateFeatures`, `TextNormalization`) and rewrites `JOBS.md`, which
  the specs cite by line. On any integration, rerun the P11 suites and recheck the citations.
- Fixtures are synthetic. A04 covers Latin against Cyrillic only. B02 cannot separate signed from
  unsigned order with ASCII IDs.
- CO-1 (metric invariants) and CO-2 (dangling evidence IDs) are contract observations awaiting
  owner decisions.
- Blocked rows (records 015 §4, 016 §2, 018 §3): researcher-level graph (D-P6 accepted only as local
  producer work), resolution (D-P5), storage (D-P7), vectors (D-P8), the verifier and the negative
  claim CL-2 (D-P9), API (D-P10), Spark test wiring at this baseline (D-WIRE-SPARK), and the
  integrated snapshot (D-SNAP).
- The full Phase 11 verdict requires one integrated committed snapshot through Phase 10 (record 004
  §2). This gate does not establish it.

## 6. Authorized action

One local commit of exactly 69 paths: the 68 candidate paths plus this record. Message:
"phase-11 test-engineer: add P1 independent local adversarial tests". Not authorized: push, merge,
rebase, cherry-pick, or any change to another checkout.

## 7. Human-authorized whitespace exception (appended 2026-11-14)

The first commit attempt stopped. With the 69 paths staged, `git diff --cached --check` exited 2,
reporting trailing whitespace only in six raw evidence files under
`docs/agent-runs/phase-11/p11-p1/`. The same check on the test files and the records alone exited 0.
The human then authorized the following, in their words:

```text
I authorize the narrow whitespace exception below and completion of the
previously authorized P11-P1 local commit.

The exception covers only these paths under
docs/agent-runs/phase-11/p11-p1/:

- logs/006-baseline-check.log:3605
- logs/010-t1-04-check.log:3605
- logs/010-t1a-12-check.log:3605
- logs/013-t2-23-check.log:3605
- logs/019-t3-32-check.log:3605
- logs/014-t2-delta.patch:16

Preserve these six raw evidence files byte-for-byte.
This is not a general waiver of whitespace checks or repository gates.
```

The number after each path is the count of trailing-whitespace lines `git diff --cached --check`
reported in that file:

| File | Lines flagged | SHA-256 (unchanged; equals the pinned inventory) |
|---|---|---|
| `logs/006-baseline-check.log` | 3605 | `3458dcd0a059e2efe651acedf8924b0610ec6ec0f33f5c2bafd3f9319ab282c3` |
| `logs/010-t1-04-check.log` | 3605 | `7678f8dc7c2e59a91d851130b4292e2b01d576dda60ec6da4b19ea8d381656a8` |
| `logs/010-t1a-12-check.log` | 3605 | `67988dc8b29945fa4b3a9828dc86ab4284e8654ed038bacc98e24a4da46f4242` |
| `logs/013-t2-23-check.log` | 3605 | `42db9f54b39205d5cb28c94a1a28a0513b36026cddc5a01bf6a85fca95db335d` |
| `logs/019-t3-32-check.log` | 3605 | `209f01f1d6f4e152bc1225c686a6dd8b4345c500904f678c6d26ad0e2bf00816` |
| `logs/014-t2-delta.patch` | 16 | `3b2517158dc7b9f73a7a1e580d56517ddca904225fe722471464662e30cb3802` |

- The original bytes of all six files are retained. Nothing was stripped, rewritten or renormalized.
- No whitespace configuration, attribute or hook was changed.
- The exception covers these six files only. It is not a general waiver of the whitespace check or
  of any repository gate.
- The previous version of this record, before this section was appended, had SHA-256
  `c01556411b5c2fc5a6a21dba22f81c90632611a199ed0dd330b60b0b8cdd30e0`.
