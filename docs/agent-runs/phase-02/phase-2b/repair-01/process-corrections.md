# Process corrections

This record states what happened. It does not retroactively authorize anything.
Scratchpad permissions and constitutional files were not changed.

## Out-of-scope temporary writes

`docs/agents.md` blocks subagent writes outside the project. That control covers
file tools, so Bash writes passed it. `logs/scratchpad-census-deduplicated.txt` was
built from the subagent transcripts and is the authoritative count.
`logs/scratchpad-write-census.txt` is kept as a first attempt. Its broad counts are
doubled because each call appears twice in the transcripts, as re-review N7 found.

The review reported four agents. The transcripts and scratchpad contents show six
in Phases 2A and 2B: `build-engineer`, `domain-engineer`, `spark-engineer`,
`test-engineer`, `hadoop-engineer`, `dependency-updater`. The census counts distinct
Bash calls that name the path, not confirmed writes. Those calls cover probe source,
backups for fail proofs, lookup scripts, and parsers.

| Agent | Phase | Distinct Bash calls naming the scratchpad | What the files were |
|---|---|---|---|
| `build-engineer` | 2A, 2B | 8 | Probe copies and POM downloads. A file-tool Write there was blocked in 2B. The 2A use was missing from its 2A report and was disclosed in 2B |
| `domain-engineer` | 2A | 2 | Backups for fail proofs |
| `spark-engineer` | 2A | 1 | Spec backup for a fail proof |
| `test-engineer` | 2A, 2B | 3 | Spec backups. The only surviving copy of the deleted `AwsFreeContractSpec` came from this |
| `hadoop-engineer` | 2B | 3 | `Probe.java`, compiled and run with the JDK directly |
| `dependency-updater` | 2B | 8 | Lookup scripts and parsers, under an order reading "WRITE ONLY one file" |

Root `target/**` has the same gap. It is not in the ownership map, yet it held
harnesses and raw evidence by work order.

### Effect on results

No result depends on a scratchpad file. The fail-proof restores were verified by
checksum in the active files. No project source or test result was produced there.
The one evidentiary dependency was ephemeral storage: the small artifacts that
existed only there are now in `process/scratchpad-artifacts/`.

### Repair 01

The new rules held. `dependency-updater` wrote only under `reports/dependencies/`
and the one ledger value. `build-engineer` wrote probes under `project/target/`.
`test-engineer` wrote under `tests/`. No Repair 01 agent named the scratchpad in a
Bash call. Two distinct calls named harness task files, one each from
`build-engineer` and `test-engineer`, both reads of their own background output. The
session harness wrote those two background commands' stdout to its own task files
(`bdutvi6gl.output`, `bu7osqjft.output`). No agent chose those paths.

## Guard rejections

`logs/guard-denials.txt` holds the Repair 01 denials. Earlier blocks are in
`../logs/verification/06-guard-blocks.txt`.

- Repair 01: three denials, all to `build-engineer`, all secret-path text rules
  during the F3 check. It kept them and did not retry another way. The orchestrator
  did not attempt them either. They are left to the human.
- Phase 2B: after two false-positive marker denials, `build-engineer` passed the
  path as a script argument. That was a workaround of a text match, disclosed
  afterward. The human has since forbidden this pattern, and no case of it occurred
  in Repair 01.
- Phase 2B: the orchestrator's compound command that read the marker was also
  denied. It was rerun as stand-alone reads, with no change of target or concealment.

`build-engineer`'s Phase 2B report said five blocks and listed three. The transcript
shows seven.

## Earlier reports

- The Phase 2A report omitted the scratchpad use and described a print-only
  classifier as the boundary evidence. Corrected in `../evidence-index.md`.
- Owners ran read-only commands naming the marker under orders that said not to
  touch it: `hadoop-engineer` in 2B, and `dependency-updater` listed `.claude` with
  a filter in Repair 01. Nothing was written.
- The Phase 2B code review reported four agents for F5. This record supersedes that
  count.
