# Record 015 — WO-P14-T2 and WO-P14-CR4 on the D2 bytes; orchestrator correction to records 013 §5 and 014 (orchestrator)

Both reviews ran read-only and in parallel, on the record 014 hashes. Neither agent wrote a file.

## 1. WO-P14-T2 (test-engineer): 9 PASS / 1 FAIL

**Integrity**

| Check | Result |
|---|---|
| Artifact hashes | 5 of 5 match |
| Manifests | 17 OK, 1 OK and 22 OK |
| Citations | 157 checked: 157 verified, 0 offset, 0 unsupported |
| Not checkable here | README L1447 and L1460, which are relayed from another repository |

**Checklist results**
- PASS: T-1 (lock statements), T-2 (pre-lock refusals), T-3 (route reframing; `git ls-files scripts` shows only `.gitkeep`), T-4 (delta note; 898/899 bytes re-hashed; `cmp` shows one 0x0a byte), T-5 (pin preserved), T-6 (dependency table, with P13 rows marked "not re-observed"), T-8 (commands), T-9 (consistency), T-10 (citations).
- **FAIL: T-7, MEDIUM.**
  - **Where:** the DP-13 brief, `phase-14-local-report.md` L78-79.
  - **Problem:** the brief leaves out that at `3fba7b0` the fingerprint type, its encoding and the `GenerationId` seam are **defined in `modules/storage`**, and that `modules/rag` imports them. The rows as written favour rag-engineer.
  - **Owners:** deploy-engineer for the report; the orchestrator for the record 013 §5 relay and the record 014 fact-check note.

**Low observations**

| ID | Observation |
|---|---|
| O-1 | Design L119 says "neither leaks by construction…". This overclaims; it is the same issue as CR4 F1. |
| O-2 | The DP-08 readiness cell has no "as last observed" qualifier. |
| O-3 | §2b L79 overstates C12: the commit changed 6 of the 12 main files. |
| O-4 | Report L6 lists only L-1 and L-2, but §6c also covers L-3 to L-5. |

`IndexBinding` diff check: test-engineer confirmed that `parse` behavior is unchanged between the two copies.

## 2. WO-P14-CR4 (code-reviewer): VERDICT REQUEST_CHANGES

**Blocking finding**
- **F1 (minor).** Design L119 says "The code therefore neither leaks by construction nor guarantees release."
  - This is a positive no-leak claim, which D2 item 1 forbids.
  - It contradicts F28c (L50) and X-10 (L104).
  - The sources do not support it: `RetainedUncertain` (LoadLocks L199-200 and L611), `possiblyHeldByRun` recovery deferred out of the pack (L250-251), locks kept after a stop (GuardedRun L742, L885-886, L894-902), "There is no lease or expiry" (LoadLocks L325), and F30.
  - The report's §6c row for CR3 P1 (L152) is therefore also inaccurate.
- The orchestrator confirmed that the text is present at design L119.

**Verified correct**
- All other lock statements: F28a-F28e, F28b-U, F28d-U, F29 and F30.
- The delta note, including fixture-only labelling, PD-7C-5, evidence classes, and "tool available ≠ P13 integrated".
- Pin preservation and the route reframing (conditional, no bypass, option (b) with DP-20).
- P13 status is not inferred.
- DP-13 quote and owner.
- No regressions of M1-M3, m1-m7 or N1-N4.

**CR3 P1-P6 disposition**
- P1: partially resolved, because of F1.
- P2-P6: resolved.

**Non-blocking**

| ID | Observation |
|---|---|
| O1 | Design L118 should say "until abandoned **and an `execute` call releases**". |
| O2 | Report §2b L89 and §7 L184 add a "reviewed owner proposal" prerequisite. It should be labelled PROPOSED or dropped. |
| O3 | Delta §9 L114 wording: "as a P7 command; P13 integration PENDING". |
| O4 | The R1-R12 invariance cannot be checked byte for byte, because the D1R2 bytes are not on disk. |

## 3. Orchestrator correction to record 013 §5 and record 014 (records are not rewritten; this record supersedes those statements)

Record 013 §5 relayed only the `modules/rag` fingerprint paths. Record 014 called the brief's framing "accurate". **That relay was incomplete.**

A read-only `git show` at `3fba7b012be5c8cd7f4ec4578511fa4d8d397a36` shows the following.

**Defined in `modules/storage`:**
- `modules/storage/src/main/scala/scholarchain/storage/embedding/EmbeddingModel.scala`:
  - L107 `final case class EmbeddingFingerprint(`
  - L144 `val IdPrefix = "efp1-"`
  - L171 `def canonicalEncoding(f: EmbeddingFingerprint): Array[Byte]`
  - L177 `def idOf(f: EmbeddingFingerprint): String`
- `…/storage/embedding/LocalGenerationStore.scala` L11 `final case class GenerationId(logicalIndex: LogicalIndex, fingerprintId: String)`. This is the seam that P7 `IndexBinding` says it mirrors.

**Imported by `modules/rag`:**
- `modules/rag/src/main/scala/scholarchain/rag/embedding/ModelConfigurations.scala` L9 `import scholarchain.storage.embedding.{EmbeddingFingerprint, LogicalIndex}`
- `…/rag/embedding/FakeEmbedder.scala` L12 `import scholarchain.storage.embedding.{`

**What this means:** rag produces fingerprint values, and storage defines the type, the encoding, the ID scheme and `GenerationId`. This is evidence for the ownership question, not a decision.

### Source-pack addendum 03

- `sources/MANIFEST-addendum-03.sha256`, SHA-256 `85b5074fb22813f6b25df5ff36d059b09ef9ef6523f9e5ebaf32fe8eac0e36fc`; 4 of 4 OK.
- All four copies are under `sources/p8-3fba7b0/`. Each is blob-verified against `3fba7b0`.

| Copy | Blob |
|---|---|
| `EmbeddingModel.scala.txt` | `4a754db7bd012e770934481d43253ade9e4f8c83` |
| `LocalGenerationStore.scala.txt` | `21cc49b2ec2c1cc0a1810c5d930db947f4595fc3` |
| `ModelConfigurations.scala.txt` | `e158151df4bd32c4b188fd6bd24ec327774c2637` |
| `FakeEmbedder.scala.txt` | `b57ac6c1899f0113e625b0d28c0c3659ace042df` |

## 4. Next

WO-P14-D2R1 goes to deploy-engineer. It covers:
- CR4 F1 and T2 O-1;
- T2 T-7;
- CR4 O1, O2 and O3;
- T2 O-2, O-3 and O-4.

After the repair, T2 and CR4 run a focused re-check of the changed lines.
