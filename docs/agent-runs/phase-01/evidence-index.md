# Evidence index (assembled retrospectively)

The four report files in this packet preserve exactly the uploaded text
provided by the human. They include orchestrator commentary and reported
results. They are not reconstructed hidden reasoning or new test results.

1. agent-report-initial.md: original factory report as supplied. Its full
   file-content section was omitted by the orchestrator; do not treat that
   omission as a complete diff. The original saved report path is inside it.
2. repair-01-report.md: Git/path repair report.
3. review-01-request-changes.md: independent review and required repairs.
4. repair-02-and-review.md: bounded settings repair and scoped approval.
5. reviewed-files.sha256: hashes of the 40 files in the human-uploaded
   final-review ZIP before this packet was added. No live probe is implied.

Existing human evidence includes prompt.md, simulation scripts and both
failed and passing simulation logs. The first Stop simulation attempt had
invalid JSON because the assistant-provided harness appended a brace.
Attempt 2 corrected the harness and all 12 checks matched expectations.

This packet does not contain human ratification, accepted Phase 1 commit,
post-restart live probes, or original verbatim repair work orders. Archive
those work orders from the conversation separately, identifying their
source honestly. Do not invent missing evidence or backdate decisions.

Manual interventions: README and simulation harness creation by the human
from assistant guidance; harness correction; report archive assembly.

## Repair 3 and later evidence

The packet description above describes the earlier retrospective packet.
Later additions include human-gate.md, live-probes.md,
agent-type-live-probe.md, Repair 3 baseline/diff/manifest and human gate,
repair-03-runtime/, and repair-03-verification-summary.md.

Use the Repair 3 manifest for the repaired control-plane snapshot.
The original manifest and gate remain historical records.
Later evidence is not fully covered by either 40-entry manifest.
The Repair 3 verification summary is retrospective, not an original
agent report or reviewer transcript.

## 2026-10-31: SubagentStop live probe cross-reference

Added after the statements above, which remain as history.

subagentstop-probe/ holds a LIVE probe record from a disposable environment.
Start with subagentstop-probe/report.md. Its PASS covers one observed
SubagentStop sequence with background-like behavior on the missing-marker
path. Foreground completion behavior remains untested, and the probe does
not verify the complete ScholarChain configuration.

This entry is not a ratification and does not change any human gate or
manifest. The subagentstop-probe/ files are not covered by either 40-entry
manifest. The human-supplied terminal output in the report is archived
retrospectively and is not an original console log.
