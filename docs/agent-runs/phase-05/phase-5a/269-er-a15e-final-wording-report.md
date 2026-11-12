# Record 269: entity-resolution-engineer 5A-ER-P2-A15e — final wording pass (records 264, 265, 266)

Stored by the orchestrator. Order `267` (issued after record 268). **DRAFT. Not effective.** Edit tool only (9 edits); read-only commands; no sbt, scratchpad scripts or redirection; nothing denied; no gold, packet, label or return file read (owner; the owner grepped the test-engineer reference tool, not a gold file, to confirm RC-144).

**Orchestrator verification (observed):** pre `6b798b6c…79d13` (snapshot `scratchpad/orch-a15c/policy.a15d.md`); after `aaf3c621a68e7154af72764f4642442cf18c192b6d7442344f6278c6c8e5265e`, 934 lines; "DRAFT. Not effective." once; "mechanism of (c)" 0 occurrences. The ordered "exactly [...]" sequence is identical to the 6b798b6c snapshot (orchestrator `grep -o` comparison; sequence digest `88fa967c…05a1`, matching the owner's). Diff `269-researcher-resolution-a15e.diff` (sha256 `11a02bdc7c0b9b84a31e8ba6d735cf85d34cc254ba546eb96db5abfa0849cdc8`, 73 lines, 8 hunks). `git status -- modules tests` unchanged. No new scratchpad file. Snapshot of the result: `scratchpad/orch-a15c/policy.a15e.md`.

## Changes (owner; new line numbers)

- **RC-143 R-A** (§7.6 :529): reader checks (a) and (g) read "from the bytes of that one read as strict UTF-8 (malformed input refused, never replaced) and strict JSON"; (g) "through the shared codec".
- **RC-144 single outcome** (§7.6 :512; X-10 row :673; §11 :722): "every input has exactly one result": operational stop only when the completion's encoder refuses while T-1..T-14 hold, no other emitted record's encoder refuses and X-15 does not hold; X-15 when it holds, whatever any encoder does; otherwise an invariant failure or another emitted record's encoder refusal (a T-9..T-14 failure by the design rule) → X-10 whatever the completion's encoder does (X-10 evaluated only when no other rule holds). No pinned outcome changes (the reference models only a completion-encoder refusal; the other-record case is unreachable under the design rule and was already X-10 at :673).
- **RC-145 bound and mechanism** (§7.6 :529 (a) and (g); A.9 :900 — extra edit, same ambiguity): "by the mechanism of §2.1 (step (i), then steps (iii) to (v) on that one name)"; "a read of more bytes than that bound fails (a)/(g)".
- **RC-146** (:88): "in the gate pass" leaves the decision run unbound; in the copy pass these rows decide no binding ("Staged copy" states their results).
- **RC-147** (:162): the copy pass also stops when one of its reads, a copy or a copy's verification fails; :121 governs.
- **RC-148** (§7.6 :529): the run's own pre-commit reads of its written, unpublished files (computation, X-15, X-10/T-14) are not readers; (a)–(g) do not apply.
- **RC-149** (§12 :735): A15e entry; no rule outcome or listing change; ACC empty; F-17 open; record 265 finding 11 left as a human acceptance item.

**Owner assumptions:** A1 the §2.1 mechanism applied to the resolution run directory and one segment equals the completion read; A2 an over-bound read failing matches §2.1's exact-length acceptance; A3 the :88 pointer adds no rule. **Risks:** bytes changed (re-pin and review); hadoop/domain reconfirmation optional (their own suggested text adopted).

NEXT (orchestrator): test-engineer hash re-pin (order `270`); then one code-reviewer review of the A15e delta and the re-pinned reference files (order `271`); then the return to the human.
