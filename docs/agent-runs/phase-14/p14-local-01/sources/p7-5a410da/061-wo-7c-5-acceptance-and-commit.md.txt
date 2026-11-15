# Record 061: WO-7C-5 owner acceptance, CLI evidence archival, and commit preparation

- Section 1 is the human's decision, verbatim. The orchestrator authored none of it.
- Sections 2 to 4 are the orchestrator's factual records.
- Records 059 and 060 are preserved unchanged. Their SHA-256 values before this record was written:
  - 059: `a822d4fcd2c6240f76d7bc3acfd82b8661cc1e28a9242b96abb58d3f75055823`
  - 060: `4baaff08b1b39880c6da32ae3295a24baf479c217cad8a2b180f9e80d158d0b4`

## 1. The human's decision (verbatim, received 2026-11-14)

> I accept WO-7C-5 locally at the five-file snapshot identified in record 059,
> with the external-JVM evidence in record 060. I authorize evidence archival
> and one local commit on phase-07-storage-local, with expected parent
> 1581466181be4eac23bd164497bdb3dd8c1800d6.
>
> Before staging, preserve the existing CLI evidence outside target/ under:
> docs/agent-runs/phase-07/phase-7c/gates/cli-7c5/
>
> Archive the render input, valid binding, exact extra-LF binding, the three
> process stdout/stderr/exit files, and the command/classpath record.
> Follow the existing file-write rules. Verify archived bytes against the
> originals and record full hashes. Preserve records 059 and 060. If archival
> is denied, report the operation and reason before attempting another route.
>
> Record my acceptance in the next evidence record. It covers the local tool,
> unchanged binding-v2 schema, external-JVM render/verify behavior, and the
> coordinator tests over fake ports. PD-7C-5 remains open. Retain the other
> carried findings and D13 limitations.
>
> Verify the branch, full parent SHA, empty index and exact working-tree scope.
> Reconfirm the five reviewed/tested hashes. Reuse the passing 7,052-test gate
> and R11 approval when they match.
>
> Freeze an in-project inventory of the approved code, tests, documentation
> and WO-7C-5 evidence, including the archived CLI evidence and acceptance
> record. Derive the path count from the actual inventory. Stage literal
> paths and verify every staged blob, checking the inventory's own hash
> separately. Report whitespace findings before committing. Stop on unexpected
> source findings, path/hash discrepancies or a guard denial.
>
> Commit once with subject:
> phase-07 storage-engineer: add binding render and verify tool
>
> Verify committed paths and hashes. Return the full commit and parent SHAs,
> path count, inventory digest, final git status and an English handoff for
> HQ/P13 containing:
> - the main class and actual render/verify argument forms;
> - how to regenerate the local runtime classpath;
> - the archived fixture locator, byte lengths and full digests;
> - successful verification and extra-LF rejection;
> - P7's independently stored bindingSha256;
> - external-JVM evidence versus fake-port coordinator evidence.
>
> Stop after local commit verification. Merge, push, binding publication,
> AWS/provider execution and spending remain separately authorized.

## 2. Archived CLI evidence: `gates/cli-7c5/`

**How it was archived.**
- The files were copied byte-exactly with `cp -p`, as generated evidence. This is the same treatment
  as the other gate logs, and no denial occurred.
- The sources were `modules/storage/target/phase7c-cli-evidence/` and, for the extra-LF fixture,
  `modules/storage/target/adv-index-binding-tool-15881308545325267015/binding-extra-lf.json`.
- `cmp` reports all 13 copies identical to their originals.
- The orchestrator wrote the command record, `commands.md`, with the Write tool.

**Full SHA-256 values:**

| File | SHA-256 |
|---|---|
| `render-input.json` | `3f76b327233a77d06b1b18aa9619cb1794613187db09d299bb6f610a85f9db5c` |
| `binding.json` (898 bytes) | `9e8b2779bfb16e7bee2bd2f1d09ab3da7867e2e6ac0f602fb013336953a10f99` |
| `binding-extra-lf.json` (899 bytes) | `af3ffdd1f682043be31c0e489f448d5d613176704439385a37d07034f4960aea` |
| `render.stdout` | `2c4fec928ff39f91e827429ceac19a5fe569921dbb404ef9504a29df073560b8` |
| `render.stderr` (empty) | `e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855` |
| `render.exit` (`0`) | `9a271f2a916b0b6ee6cecb2426f0b3206ef074578be55d9bc94f6f3fe3ab86aa` |
| `verify.stdout` | `d6caa25ed6b4c0bb6006d5a2cece96ac94e1b9ea8142354f98923fd0bb040a73` |
| `verify.stderr` (empty) | `e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855` |
| `verify.exit` (`0`) | `9a271f2a916b0b6ee6cecb2426f0b3206ef074578be55d9bc94f6f3fe3ab86aa` |
| `verify-extra-lf.stdout` (empty) | `e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855` |
| `verify-extra-lf.stderr` | `0bb5b0cb301c728a1c69c697bcdf556a56a082e17c6e95ff5b53b57085ce8b15` |
| `verify-extra-lf.exit` (`3`) | `1121cfccd5913f0a63fec40a6ffd44ea64f9dc135c66634ba001d10bcf4302a2` |
| `classpath.txt` | `3d3994b0c0370db5021ccbef069635b1ef63e1804f78b06fde9eecee89c2749d` |
| `commands.md` | `8b686568b7b4d683ee56248e0ef516b550483adfc155725a16b1a4269a821018` |

## 3. Acceptance as recorded

**Accepted locally**, at the five-file snapshot in record 059 (`gates/check-7c5/pre-check.sha256`),
with the external-JVM evidence in record 060:

- **The local binding render/verify tool.** `scholarchain.storage.vectors.IndexBindingTool`.
- **The binding-v2 schema, unchanged.** `parse` behavior is identical (record 055 baseline diff).
- **External-JVM behavior.**
  - `render` exits 0 and produces 898 bytes, `sha256:9e8b2779…0f99`.
  - `verify` exits 0 on that file.
  - `verify` exits 3 on the extra-LF file: 899 bytes, `sha256:af3ffdd1…0aea`.
- **The coordinator tests over fake ports** (records 054 and 058):
  - The valid file seeded at the locator was Published, and P7 stored `bindingSha256` =
    `sha256:9e8b2779…0f99`.
  - The extra-LF bytes gave TargetsRefused before dispatch, with B=P=C=0.

**Carried forward:**
- **PD-7C-5:** remains open.
- **Other findings:** R9-1, R7-1, R7-2, R3-3, R4-1, L1–L4 and the guard drift risk.
- **Process findings:** PD-7C-1 to PD-7C-4 (PD-7B-1 to PD-7B-4 are tracked separately).
- **D13:** read isolation remains open.
- **Evidence limits:** the coordinator evidence is fake-only, and AWS was not run.

## 4. Pre-staging verification

- **Repository state:** branch `phase-07-storage-local`, HEAD
  `1581466181be4eac23bd164497bdb3dd8c1800d6`, index empty.
- **Reviewed files:** `sha256sum -c gates/check-7c5/pre-check.sha256` passes 5/5. The 7,052-test gate
  (record 058) and the R11 approval (record 057) are reused.
- **Inventory:** frozen at `gates/commit-7c5/inventory.sha256`, written with Write. Its path count is
  derived from the actual working-tree changes, and its own hash is computed separately.
