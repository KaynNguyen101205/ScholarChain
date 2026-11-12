#!/usr/bin/env python3
"""Independent reference and SYNTHETIC vectors for policy researcher-resolution-v1 (ACCEPTED).

Owner: test-engineer. Work order 5A-TE-7
(docs/agent-runs/phase-05/phase-5a/98-test-engineer-resolution-reference-order.txt); re-pinned and
extended under 5A-TE-8 (103-test-engineer-resolution-repin-order.txt) to the A2 pass of the policy
(record 102): X-13 SAME_SOURCE_PAIR, the s11 refusal-listing rule, and the rules that pinned the
former assumptions A-2..A-5 (s11 listing, D-4, s7.3 histograms, s7.3 breakdowns); re-pinned again
under 5A-TE-9 (113-test-engineer-resolution-repin-2-order.txt) to the A3 pass (record 112): RC-1
(when X-1 holds, exactly X-1, X-6 and X-9 are evaluated), RC-3 (a mention's source is its run of
origin, never a line field), RC-4 (X-7 for a mention line whose provenance.sources does not have
exactly one entry), RC-5 (refusals per record, independently), RC-6 (X-11 pair records only), RC-7
(X-13 only between B-3 mention lines) and RC-8 (a same-source WORK-WORK record is not refused);
re-pinned again under 5A-TE-10 (120-test-engineer-resolution-repin-3-order.txt, as issued by
addendum 165-test-engineer-repin-3-issuance-addendum.txt) to the A12 text (diff chain 117, 125,
131, 135, 141, 147, 151, 158, 162): RC-9..RC-44 (B-2 binding of the five slots, the s2.1 field
sources and observed labels, the listed-path rule and the file-handle mechanism modelled as
ABSTRACT file states, the s2.2 read sets, the S1-S4 evaluation scope, decision lines and their
canonical encoding, X-5..X-9 and X-13 refinements, the authorship-v1 year, and every s11 failure
input of records 105, 115, 121, 129, 133 and 137); refreshed under 5A-TE-11
(178-test-engineer-a13-refresh-order.txt) against the A13 delta (record 176, diff 176, RC-45..RC-56):
T-11 and T-12 as independent recomputations, X-14 (ACCEPTED with matchPath LLM_ADJUDICATED), the
RC-53 classification table of every read and open (abstract states), the RC-55 hash form
(`sha256:` + 64 lowercase hex only), the RC-56 numeric forms (maxClusterMembers as the JSON token
`1024` only; counters as digit-only integer tokens), the RC-52 empty completion, the RC-47
ORCID_SPLIT_ACROSS_RESEARCHERS review item, the required matchPath member of every decision record,
and every s11 failure input (h)-(n) of record 170; refreshed under 5A-TE-12
(211-test-engineer-a14-refresh-order.txt) against the A14 delta (record 209, diff 209,
RC-57..RC-67): T-12 as an independent recomputation of every authorship-v1 line of every class
(missing, duplicate, extra, differing), T-13 as an independent recomputation of the complete
review-item set, the completion read (c) as abstract completion states read relative to the
run-directory handle after step (i), the pinned header form of the decision run's own completion
SHA-256, header-only counters in another form written NOT_RECORDED, the CO-counter branch, an
out-of-enum matchPath, the dedicated MatchDecisionV2Id check, the self-pair rule, and every s11
failure input (o)-(u) of record 204; refreshed under 5A-TE-15
(245-test-engineer-a15-refresh-order.txt) against the combined A15 delta (records 228 and 243, diff
243, RC-68..RC-120): every input reshaped to the s3.1 types (24 members in their order, wire kind
tokens, the md2 formula under the pinned tag, 64-hex inputDigest, mc1/eio1/eig1 IDs, provenance-v1,
token snapshots), the exact-member Dc with its lexical codec checks, the decision run's outcome read
(o) and the gate byte bound as abstract states, the s7.6 outputs (derived MENTION_RESEARCHER
records, membership, the all-string count table, authorship-v1 with null confidence and
provenance, review items with the s4.4 rqi1 IDs and members, researcher-v1 rows and the
resolution-run-completion-v1 value), T-10 as a full recomputation of the derived set, T-12/T-13
with provenance, T-14 over membership, researcher rows, the table and the completion's own members,
X-9 as the machine check of P's SHA-256 against ACC, X-15, and every s11 input (v)-(ah); re-pinned
under 5A-TE-16 (263-test-engineer-a15d-repin-order.txt) to the A15c and A15d deltas (records 249
and 259, diffs 249 and 259, RC-121..RC-142): the corrected A14 annotations audited through an A14-form
reading of s3.1 cases (1)-(5) against this reference's A14-era vectors, the gate pass and the copy
pass of s2.1 'Staged copy' (copy-pass stops as abstract states, never a refusal; only the gate pass
decides binding), D-3 (a completion-encoder refusal is an operational stop only while T-1..T-14 all
hold and X-15 does not; X-10 whenever an invariant fails; X-15 first), a Dc that lists
run-outcome.json (N5), and s3.1's list order, distinctness and CandidateFeature grammar; re-pinned
under 5A-TE-17 (270-test-engineer-a15e-repin-order.txt) to the A15e wording pass (record 269, diff
269, RC-143..RC-149): no rule outcome changes in this model. RC-144 (one result per input: X-15
whenever it holds; else an invariant failure, or another emitted record's encoder refusal, which
the design rule makes a T-9..T-14 failure, gives X-10; else a completion-encoder refusal is a stop)
is the order derive() already applies; RC-146/RC-147 (copy-pass rows decide no binding; a failed
copy-pass read, copy or verification is a stop) are copy_pass_stop() as it stands; RC-143, RC-145
and RC-148 concern the readers (a)-(g) and the run's own pre-commit reads, not modelled (A-39);
re-pinned under 5A-TE-18 (408-test-engineer-reference-binding-order.txt) to the A16 pass (record
364, diff 364, RC-150..RC-175) and its A16b wording pass (record 369, diff 369, RC-176, RC-177),
derived from that text alone: D1 R-W3 (B-2 'Run paths': a slot run directory that is not a
string, not absolute or has a '.' or '..' segment is the operational stop UNSAFE_RUN_PATH, decided
after CFG is read and before the gate pass, so no rule is evaluated or listed, DRAFT included) and
D2 (s2.2 CFG: the pinned list of when the configuration cannot be read, the 64-level nesting count
of A16b included, an operational stop decided first) are modelled as pre-gate stops, with the two
s11 'Operational stops' examples as vectors (pre_gate_stop()); D3's run-directory pre-read adds
the run-directory state 'not-directory' (the pre-read reports a file that is not a directory after
following any link: never opened, not strict by row (i)), whose one vector (a link to a FIFO at the
run directory, which hung before A16) is now an S2 binding result; D7's outcome-codec requirements
(R9, R10), Q-1 option (a) and Q-2's per-state values are SYNTHETIC resolution-run-outcome-v1 cases
(outcomeCodecCases, A-40). The A15 vector r115-e-prime-two-j01 presented a J01 entry with no run
directory, which CFG makes unreadable; its second entry now presents one (input repair, the expected
listing is unchanged). D4, D5, D6, D8 and the readers are not modelled (A-39); W-6 (a score decodes
as its nearest binary64 value) is what score_ok() already applies.
Repaired under 5A-TE-19 (422-test-engineer-reference-binding-repair-order.txt; records 415, 418 and
421), policy unchanged: (1) record 415: the DBLP and OPENALEX rows state `mentionsUncoveredByReason`
as the three-entry breakdown NO_CROSS_SOURCE_PARTNER, OVER_CAP, ALL_PARTNERS_WITHHELD, each `N/A`
(s7.3 :473 "one column has one type" and the record layout; A.5 :864), and T-3 requires exactly
that; (2) record 421: a mention line decodes only when author-mention-v1 accepts it, its nested
provenance-v1 included (s11 X-7 :684, 'Per record' :738), so a line whose provenance the frozen
provenance-v1 validator refuses (no source and no sourcesPointer, a repeated source, no version,
a version that is not a version label) is no mention line for X-5, the shared-slot clause or any
other rule (mention_decodes()); (3) record 412 FINDING-3: every provenance-v1 value the reference
writes (decision lines and every emitted record, A.10) carries the nested schemaVersion first and
meets the frozen validator (a pair record's provenance names a sourcesPointer; a version is
supplied where the decision-policy text is not a version label), provenance_ok() is as strict as
that validator, and the Dc `jobs` holds J10's one job (JOBS.md "The `jobs` member of both
completions"); (4) record 418 M-3: the policy's empty homonym suffix is presented as null (s2
"Homonym suffixes" :64, s11 :712 (d)), and a works line lists one author per position, in
position order (work-v1: position equals index), so a second mention line at a taken slot is a
mentions line only; adv-c1-and-c3's d2 moves from position 3 to 1 for the same reason; (5) record
418 L-1: STATED items taken from a citation (s0 :32) state only that the rule is in the listing;
(6) record 418 L-5: JOBS.md R7 is cited as hadoop-engineer's codec rule outside this label; (7)
record 418 M-2: each outputFailureInputs entry carries outputChange, the records it removes and
adds and the table or completion it replaces, so a binding can apply it.
Corrected under 5A-TE-20 (432-test-engineer-failed-invariants-order.txt; records 428 and 430),
policy unchanged: (1) record 428 A/D: in check_invariants, T-1, T-6, T-8 and T-9 take researchers
from the membership rows only, a researcher being a researcherId that membership rows carry and its
members the rows that carry it (closed read sets :239; researcher-v1 has no member list, A.8
:898-910); researcher-v1 rows are read by T-14 and X-15 only, so the failure inputs that change only
researcher-v1 rows fail exactly [T-14] (the refused reading is the control t_reads_researcher_rows);
(2) record 426 owner risk: every STATED full-listing item is audited against s0 :32 (LISTING_BASIS,
LISTING_CONVERTED, LISTING_RECITED and selftest section 3b).
Re-pinned under 5A-TE-22 (479-test-engineer-a17-order.txt; human order 453 s1; records 461, 470
and 475) to the A17 pass with its A17b and A17c wording passes, derived from that text alone:
(1) s11 X-3 literal reading (record 380 choice 4): a record cites a candidate only when it is the
unique published candidate line of its kind and canonical pair, so two or more lines on one pair
(byte-identical lines included) are cited by no record (X-3 for every record on the pair, X-4 for
every such line); (2) s7.4 'Researchers and written members': T-1 compares each researcher's
distinct written member mentionIds with the minted components (never the IDs) and checks the
class of every written row of a mention of B-3; T-3, T-6 and T-8 count rows with multiplicity;
T-7 is the exact one-to-one correspondence with B-3; (3) s7.4 T-9: it reads only the rows that
carry a researcherId and the emitted decisions whose leftId is a written member, checks each such
decision's rightId (record 433 W-e6), and, when two or more family-G openalex-author groups carry
the anchor value (record 380 choice 2), selects no group: no anchorGroupId is then the
recomputation, in T-9, T-10 and T-14 alike; (4) s7.6 Q-3: a decision-run outcome whose jobs repeat
a job value fails the outcome read (o) (s11 (am)); (5) the new s11 failure inputs (g''), (ai) to
(ao), (an') and the byte-identical variant of (an); #77 is (aj), fully determined.
Aligned under 5A-TE-23 (489-test-engineer-a17d-order.txt) to the A17d pass (record 488, diff 488),
derived from that text alone: (1) s2.2 GRP (record 486 F-1): a group is identified by its group ID,
so family-G GRP lines that carry one group ID are one group, byte-identical lines included, and
every rule that asks whether a group exists for an anchor value, or how many (s6.3, s7.5, s7.4
T-9), counts distinct group IDs, never lines (group_counts; the refused reading is the control
grp_counts_lines); the new s11 input (ao') is X8 with its family-G line repeated byte for byte:
one group, X8's outputs, exactly [X-9] while DRAFT and not refused once accepted; (2) record 486
F-3: for (ao) the producer of this reference selects no group (it picks no winner), and the
vector stores only what the text states, the listing [X-10] once accepted and [X-9] while DRAFT,
with no failedInvariants and no failureMessages, because s7.4 T-9 states that X-10's condition
holds whatever a producer writes for that component and pins no exact failing set (derive()).
Re-pinned under 5A-TE-ACC (574-test-engineer-reference-repin-order.txt; human order 556 s2) to the
accepted bytes, SHA-256 d537eacd... (human acceptance record
docs/agent-runs/phase-05/phase-5a/acceptance-researcher-resolution-v1.md; record 562): the policy
file is now ACCEPTED, and its bytes are the final DRAFT cf75487f... with exactly two lines changed,
the Status row (line 7) and s12's opening sentence (line 749). No rule reads the Status row (s2.2,
s11), so no rule, listing or output of this reference changes: POLICY_SHA256 (the live policy
file, the runs modelled as accepted, and every policySha256 they write) is the accepted value, and
the DRAFT state (the vectors that set DRAFT and every `expectedDraft`) presents the exact DRAFT
bytes of the pinned fixture DRAFT_FIXTURE_PATH (SHA-256 DRAFT_SHA256, checked when read) with ACC
empty. selftest also presents every vector's input with the DRAFT bytes against ACC holding the
accepted SHA-256 (the unaccepted-hash regression: X-9, the DRAFT listing).
Standard library only. Never import this file. One file, because `python3 -I` drops the script
directory from sys.path.

Run as (from the repository root):

  python3 -I -B tests/contracts/tools/researcher_resolution_expected.py
      Write tests/contracts/src/test/resources/contracts/
      researcher-resolution-v1-vectors.synthetic.independent.json (every input SYNTHETIC).
  python3 -I -B tests/contracts/tools/researcher_resolution_expected.py --check
      Regenerate in memory and exit 1 if the committed vectors file differs.
  python3 -I -B tests/contracts/tools/researcher_resolution_expected.py selftest
      Check the policy pin, the IdHash framing against the frozen id vectors, every transcribed
      statement of the policy (s10, s4.4, s2, s7.4, s8) and of record 96 (examples (a)-(g)) against
      this derivation, the refusal vectors, the rule mutations (each key rule must change at least
      one vector), the output mutations (each invariant T-1..T-13 must catch its broken output),
      the OC-5 inputDigest framing, and the committed vectors file. Prints one line per check and
      the exact totals. Exit 0 only when every check passes.
  python3 -I -B tests/contracts/tools/researcher_resolution_expected.py selftest --control NAME
  python3 -I -B tests/contracts/tools/researcher_resolution_expected.py --check --control NAME
      Negative control: the same gate with the rule NAME of CONTROLS set to its wrong reading.
      Writes nothing. Each control must make the gate exit 1.

Exit status: 0 success; 1 --check difference or a selftest failure; 2 usage error.

INDEPENDENCE. Every rule below is derived from the rules of
  modules/entity-resolution/policy/researcher-resolution-v1.md  (ACCEPTED; sha256 in POLICY_SHA256)
sections 0-9 and 11 only. No number of the policy's s10 examples or of record 96 was copied into
the reference: those numbers live only in STATED (selftest), where they are compared against what
the reference computes, and every disagreement is printed as FINDING and counted as a failure.
Framing of stable IDs is re-implemented from the doc comment of
  modules/core/src/main/scala/scholarchain/domain/IdHash.scala:5-16 (scheme v1, length-prefixed
  fields `<utf8ByteLength>:<utf8 bytes>,`), mnt1 from StableIds.scala:79-95 (fields workId,
  position, rawName; tag scholarchain.author-mention) and scr1 from StableIds.scala:110-116 (fields
  source wire OPENALEX, bare author token; tag scholarchain.researcher).
The frozen tests/contracts/src/test/resources/contracts/id-vectors.independent.json is read as DATA
only, to confirm the framing.

SYNTHETIC ONLY. Every mention, work, ORCID, OpenAlex author ID, observation, group, candidate and
decision here is synthetic. Since A15 the decision IDs follow the pinned md2 formula (s9 #3: tag
scholarchain.match-decision-v2, scheme v1, the kind wire token, leftId, rightId, both snapshots,
decisionPolicyVersion, inputDigest) and the review-item IDs the pinned rqi1 formula (s4.4).
Observation IDs (`eio1:`), group IDs (`eig1:`) and candidate IDs (`mc1:`) have their core grammars
but test-local preimages (their formulas belong to the identifier and candidate contracts, which
this reference does not re-derive). ORCID values are checksum-valid synthetic iDs whose first group
is 9999, outside the 0000-000x block from which ORCID iDs are taken to be issued (A-28, an
assumption); OpenAlex author values are bare `A<digits>`.

POLICY STATUS. The policy is ACCEPTED (human acceptance record
docs/agent-runs/phase-05/phase-5a/acceptance-researcher-resolution-v1.md, SHA-256 in
POLICY_SHA256). X-9 is a machine check of P's SHA-256 against ACC and never reads the Status row.
Every vector's `expected` sets config.policyStatus = "ACCEPTED", modelled as "P's SHA-256 is in
ACC" (the outputs an example states are those of its run once the file is accepted, s0 Examples,
s11 item 3), except the vectors that set DRAFT themselves; every vector also carries
`expectedDraft`, the listing of the same input while DRAFT. The DRAFT state presents the pinned
DRAFT bytes (DRAFT_FIXTURE_PATH, SHA-256 DRAFT_SHA256) with ACC empty, never the live file.

NEGATIVE CONTROLS. `selftest --control NAME` and `--check --control NAME` run the whole gate with
one pinned rule replaced by a deliberately wrong reading (CONTROLS below); each must exit 1.

FILE SYSTEM. No real file, link or FIFO is created. The s2.1 mechanism is modelled by abstract
per-file states (addendum 165): present (regular, determined), absent (missing name, link at the
first read of the file or of a directory segment), not strict (every other row of the RC-53
classification table: a segment that is not a directory or fails to open, a file that is not a
regular file with a non-null fileKey, a failed open, a failed or disagreeing second read, a failed
channel read), run-directory states (secure, not-secure, no-open), and, from A14 (RC-59), abstract
completion states for the completion read (c), made only after step (i) opened the run directory:
present (regular), absent (missing: no file of that name) and not strict (every other (c) row: a
symbolic link, directory, FIFO or other file at the completion's name, a failed first read, a null
fileKey, a failed open, a failed or disagreeing second read, a failed channel read).
"""
import copy
import hashlib
import json
import math
import os
import re
import sys

POLICY_PATH = "modules/entity-resolution/policy/researcher-resolution-v1.md"
# The live policy file: the accepted bytes (human order 556 s2; order 574).
POLICY_SHA256 = "d537eacdb6ce12a20fde78641c1ed4e344361cffc95a3cbdfa6168d78debfe53"
ACCEPTANCE_RECORD_PATH = "docs/agent-runs/phase-05/phase-5a/acceptance-researcher-resolution-v1.md"
ACCEPTED_STATUS_ROW = ("| Status | **ACCEPTED.** Accepted by human acceptance record "
                       "`docs/agent-runs/phase-05/phase-5a/acceptance-researcher-resolution-v1.md`")
# The final DRAFT, pinned as a fixture (order 574): the DRAFT state and the unaccepted-hash
# regression present these exact bytes, never the live file. Its SHA-256 is checked when read.
DRAFT_FIXTURE_PATH = ("tests/contracts/src/test/resources/contracts/"
                      "researcher-resolution-v1.draft-cf75487f.md")
DRAFT_SHA256 = "cf75487fbc92c6638bee98ea2652699ae85020d7cb30a57121afcd3b1c18e627"
DRAFT_STATUS_ROW = "| Status | **DRAFT. Not effective.**"
ACCEPTANCE_CHANGED_LINES = [7, 749]     # 1-based lines the acceptance changed (acceptance record)
# Run key of the SHA-256 of the policy bytes a modelled run reads (P, s2.2). Absent: the live file.
# Never written to a vector's input (presented()).
P_KEY = "presentedPolicySha256"
RECORD96_PATH = "docs/agent-runs/phase-05/phase-5a/96-er-researcher-resolution-amendment-report.md"
ID_VECTORS_PATH = "tests/contracts/src/test/resources/contracts/id-vectors.independent.json"
VECTORS_PATH = ("tests/contracts/src/test/resources/contracts/"
                "researcher-resolution-v1-vectors.synthetic.independent.json")
WORK_ORDER = ("5A-TE-ACC docs/agent-runs/phase-05/phase-5a/"
              "574-test-engineer-reference-repin-order.txt (human order 556 s2: re-pinned to the "
              "accepted bytes, acceptance record "
              "docs/agent-runs/phase-05/phase-5a/acceptance-researcher-resolution-v1.md; the DRAFT "
              "state on the pinned DRAFT fixture; no rule changed); "
              "5A-TE-23 docs/agent-runs/phase-05/phase-5a/489-test-engineer-a17d-order.txt "
              "(the A17d pass, record 488: s2.2 GRP counts distinct group IDs, s11 (ao'); "
              "record 486 F-3: no producer winner and no stored failing set for (ao)); "
              "5A-TE-22 docs/agent-runs/phase-05/phase-5a/479-test-engineer-a17-order.txt "
              "(human order 453 s1: the A17, A17b and A17c passes, records 461, 470 and 475; "
              "earlier 5A-TE-21, order 442, record 441 F-1 and F-4); "
              "5A-TE-20 docs/agent-runs/phase-05/phase-5a/"
              "432-test-engineer-failed-invariants-order.txt "
              "(record 428 D: T-1, T-6, T-8 and T-9 read membership rows only; the STATED "
              "listing audit; earlier 5A-TE-19, order 422, the reference repairs of records 415, "
              "418 and 421; 5A-TE-18, order 408, the "
              "re-pin to the A16 and A16b passes, records 364 and 369; 5A-TE-17, order "
              "270, the A15e wording pass, record 269; 5A-TE-16, order 263, "
              "the A15c and A15d deltas, records 249 and 259; 5A-TE-15, order "
              "245, the combined A15 delta, records 228 and 243; 5A-TE-12, "
              "order 211; 5A-TE-11, order 178; 5A-TE-10, order 120 as issued by addendum 165; "
              "5A-TE-9, order 113; 5A-TE-8, order 103; 5A-TE-7, order 98)")
BASELINE = "62fb992f99f510092292014d5237bf2a62145321"

LABEL = "researcher-resolution-v1"
OPTIONS_IN_FORCE = ["E5-A", "E6.1-A", "E6.2-A", "E7-B"]          # s5.2, s7.1
MAX_CLUSTER_MEMBERS = 1024                                       # C-6, OC-1
NS_ORCID = "orcid"
NS_OA = "openalex-author"
CLASSES = ["MAPPED", "CONFLICT", "UNRESOLVED", "COVERED_ALL_REJECTED", "UNCOVERED"]   # s6.1 order
UNCOVERED_MARKER = "UNCOVERED_REASON_RUN_LEVEL_ONLY"
CHECK_IDS = ["C-1", "C-2", "C-3", "C-4", "C-5", "C-6", "C-7", "C-8"]
CONFLICT_TOKENS = ["COMPONENT_CONTRADICTION(%s)" % c for c in CHECK_IDS] + [
    "DUPLICATE_DISAGREES", "PAIR_CONFLICT"]
UNRESOLVED_TOKENS = ["DECISION_UNRESOLVED", "UNANCHORED_COMPONENT"]
RUNG2 = ["researcher-resolution-v1/S-4.2", "SOURCE_AUTHOR_KEY"]       # s7.5
RUNG1_INACTIVE = ["researcher-resolution-v1/S-4.1", "EXTERNAL_IDENTIFIER"]
RUNG3_INACTIVE = ["researcher-resolution-v1/S-4.3", "RESOLVED_CLUSTER"]
MAPPING_TAG = "scholarchain.researcher-mapping-input"            # s6.3 OC-5
NR = "NOT_RECORDED"                                              # s7.1 F1
NA = "N/A"
J06_REASONS = ["NO_CROSS_SOURCE_PARTNER", "OVER_CAP", "ALL_PARTNERS_WITHHELD"]
HEADER_ONLY_COUNTERS = ["NOT_NORMALIZED_ORCID", "NOT_NORMALIZED_OPENALEX_AUTHOR",
                        "PARTNERS_WITH_WITHHELD"]
ROWS = ["DBLP", "OPENALEX", "ALL"]
DENOMINATOR = ("`author-mention-v1` lines of the bound J01 and J02 runs; "
               "the unit is the author slot.")
DECISION_POLICY = "synthetic-decision-policy-v0"
SNAP_DBLP = "SYNTHETIC-DBLP-SNAPSHOT"
SNAP_OA = "SYNTHETIC-OPENALEX-SNAPSHOT"
LARGE = 64   # vectors above this many mentions store hashes of the bulky outputs


def j06_counter(reason):
    return "RECORDS_WITHOUT_CANDIDATE_%s_MENTION" % reason


# ---------------------------------------------------------------- bytes, order and framing

def u8(s):
    return s.encode("utf-8")


def usort(xs):
    """Distinct, sorted under UnsignedUtf8 (byte order of the UTF-8 encoding)."""
    return sorted(set(xs), key=u8)


def field(value):
    """IdHash.field: `<utf8ByteLength>:<utf8 bytes>,` (IdHash.scala:7-12, 21-29)."""
    body = u8(value)
    return u8(str(len(body)) + ":") + body + b","


def preimage(tag, scheme, fields):
    """IdHash.preimage: tag, scheme version, then the fields (IdHash.scala:32-41)."""
    return b"".join(field(x) for x in [tag, scheme] + list(fields))


def sha256hex(b):
    return hashlib.sha256(b).hexdigest()


_DRAFT_SHA = []


def draft_policy_sha():
    """SHA-256 of the pinned DRAFT fixture's bytes (order 574), read once and checked against
    DRAFT_SHA256: the DRAFT state presents exactly these bytes, never the live policy file."""
    if not _DRAFT_SHA:
        with open(os.path.join(os.getcwd(), DRAFT_FIXTURE_PATH), "rb") as fh:
            got = sha256hex(fh.read())
        if got != DRAFT_SHA256:
            raise SystemExit("DRAFT fixture %s hashes to %s, not the pinned %s"
                             % (DRAFT_FIXTURE_PATH, got, DRAFT_SHA256))
        _DRAFT_SHA.append(got)
    return _DRAFT_SHA[0]


def presented_policy_sha(run):
    """P (s2.2): the SHA-256 of the policy bytes the modelled run reads; the live (accepted) file
    unless the run presents the pinned DRAFT bytes."""
    return run.get(P_KEY, POLICY_SHA256)


def accepts(run):
    """s2.2 ACC, s11 X-9: P's SHA-256, in the sha256: form, is in ACC."""
    return sha_form(presented_policy_sha(run)) in run.get("acc", [])


def presented(run):
    """The run as a vector's input: the modelled P is not an input member."""
    return {k: v for k, v in run.items() if k != P_KEY}


def hid(prefix, tag, fields):
    """IdHash.id: `<prefix>:` + first 128 bits of SHA-256 as 32 lowercase hex."""
    return prefix + ":" + sha256hex(preimage(tag, "v1", fields))[:32]


def mention_id(work_id, position, raw_name):
    return hid("mnt1", "scholarchain.author-mention", [work_id, str(position), raw_name])


def researcher_id_openalex(author):
    return hid("scr1", "scholarchain.researcher", ["OPENALEX", author])


def component_digest(members):
    """s7.5: SHA-256 hex of each distinct sorted member ID followed by one LF byte."""
    return sha256hex(b"".join(u8(m) + b"\n" for m in usort(members)))


def mapping_preimage(comp_digest, cited, rules, obs_ids, group, rid, counts=True):
    cited = usort(cited)
    obs_ids = usort(obs_ids)
    fields = [comp_digest]
    fields += ([str(len(cited))] if counts else []) + cited
    fields += list(rules)
    fields += ([str(len(obs_ids))] if counts else []) + obs_ids
    fields += [group if group is not None else "", rid]
    return preimage(MAPPING_TAG, "v1", fields)


def mapping_input_digest(comp_digest, cited, rules, obs_ids, group, rid, counts=True):
    """s6.3 OC-5: full SHA-256 (64 lowercase hex, no prefix) of the v1 framed preimage."""
    return sha256hex(mapping_preimage(comp_digest, cited, rules, obs_ids, group, rid, counts))


def dec(n):
    if isinstance(n, bool) or not isinstance(n, int) or n < 0:
        raise ValueError("not a count: %r" % (n,))
    return str(n)


def ratio(num, den):
    return ("N/A (%s/0)" % dec(num)) if den == 0 else "%s/%s" % (dec(num), dec(den))


def copy_counter(counters, name, R=None):
    """s7.1 'Unrecorded counters (F1)' and 'Header-only counter in another form' (A14 RC-61): a
    counter is copied only when it is recorded in the one form of s2.2 'Numeric forms' (2), as its
    digits; a counter not recorded at all, or recorded in any other form, is written NOT_RECORDED.
    For a header-only counter that is the one result and the run proceeds. For a counter that T-3
    or T-4 compares, the invariant itself fails on such a value (X-10), so no table that carries
    it is written. The mutation header_counter_verbatim copies a header-only counter's other form
    as its token text (the A13 reading of this function), for the negative control only."""
    v = counters.get(name, NR)
    if v == NR:
        return NR
    if count_ok(v):
        return dec(v)
    if R is not None and R.get("header_counter_verbatim") and name in HEADER_ONLY_COUNTERS:
        return token_text(v)
    return NR


def canon(obj):
    """Sorted-key compact JSON, UTF-8 (a lone surrogate, which only a negative input holds, is
    passed through so that such an input can still be hashed and compared)."""
    return json.dumps(obj, sort_keys=True, separators=(",", ":"),
                      ensure_ascii=False).encode("utf-8", "surrogatepass")


# ---------------------------------------------------------------- lexical types (A15 s3.1, A)

def well_formed(v):
    """Every JSON string inside v is well-formed UTF-16 after JSON decoding (record 239, 'Every new
    codec'): no lone surrogate. Python holds a decoded lone surrogate as a code point in
    U+D800..U+DFFF (a paired one is decoded to its supplementary code point)."""
    if isinstance(v, str):
        return not any(0xD800 <= ord(c) <= 0xDFFF for c in v)
    if isinstance(v, list):
        return all(well_formed(x) for x in v)
    if isinstance(v, dict):
        return all(well_formed(k) and well_formed(x) for k, x in v.items())
    return True


def is_str(v):
    return isinstance(v, str)


def is_token(v):
    """Text.isToken (Validation.scala:84-85): non-empty, at most 512 chars, well-formed, no
    whitespace or control character."""
    return is_str(v) and 0 < len(v) <= 512 and well_formed(v) and not any(
        c.isspace() or ord(c) < 0x20 or 0x7F <= ord(c) <= 0x9F for c in v)


def is_version_label(v):
    """Text.isVersionLabel (Validation.scala:88-92)."""
    if not is_str(v) or not (0 < len(v) <= 128):
        return False
    lead = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
    return v[0] in lead and all(c in lead + "._-" for c in v)


def is_hashed(prefix, v):
    """IdGrammar.isHashed (Ids.scala): `<prefix>:` + 32 lowercase hex."""
    return is_str(v) and len(v) == len(prefix) + 33 and v.startswith(prefix + ":") \
        and all(c in "0123456789abcdef" for c in v[len(prefix) + 1:])


def is_hex64(v):
    return is_str(v) and len(v) == 64 and all(c in "0123456789abcdef" for c in v)


def orcid_ok(v):
    """The ORCID iD shape and ISO 7064 MOD 11-2 check character (as Orcid.scala checks them)."""
    if not is_str(v) or len(v) != 19 or [v[4], v[9], v[14]] != ["-", "-", "-"]:
        return False
    d = v.replace("-", "")
    if not d[:15].isdigit() or not (d[15].isdigit() or d[15] == "X"):
        return False
    total = 0
    for ch in d[:15]:
        total = (total + int(ch)) * 2
    res = (12 - total % 11) % 11
    return d[15] == ("X" if res == 10 else str(res))


def is_mention_id(v):
    return is_hashed("mnt1", v)


WORK_NAMESPACES = ["dblp", "openalex", "crossref"]   # stand-in for SourceType.withNamespace


def is_work_id(v):
    """WorkId (Ids.scala:142-152): scw1:<32 hex>, or <source namespace>:<source record ID>."""
    if is_hashed("scw1", v):
        return True
    if not is_str(v) or ":" not in v:
        return False
    ns, rest = v.split(":", 1)
    return ns in WORK_NAMESPACES and rest != "" and is_token(v)


def is_researcher_id(v):
    """ResearcherId (Ids.scala:161-173): scr1:<32 hex> or orcid:<validated ORCID iD>."""
    return is_hashed("scr1", v) or (is_str(v) and v.startswith("orcid:") and orcid_ok(v[6:]))


def is_run_id(v):
    """RunId (Ids.scala:281-290): run- + 32 lowercase hex."""
    return is_str(v) and len(v) == 36 and v.startswith("run-") \
        and all(c in "0123456789abcdef" for c in v[4:])


def is_count(v):
    """s2.2 'Numeric forms' (2) as a decoded JSON value: an integer token of digits, no sign,
    within a signed 64-bit integer (a Python int that is not a bool)."""
    return isinstance(v, int) and not isinstance(v, bool) and 0 <= v < 2 ** 63


def sorted_distinct(xs, pred):
    return isinstance(xs, list) and all(pred(x) for x in xs) and xs == usort(xs)


def md2_of(kind, left, right, dblp_snap, oa_snap, policy, input_digest):
    """s9 #3 (A15 RC-70, A15b RC-112): IdHash.id("md2", "scholarchain.match-decision-v2", "v1",
    [kind wire token, leftId, rightId (stored order), dblpSnapshot, openalexSnapshot,
    decisionPolicyVersion, inputDigest])."""
    return hid("md2", MD2_TAG, [kind, left, right, dblp_snap, oa_snap, policy, input_digest])


def md2_of_record(rec):
    return md2_of(rec["subjectKind"], rec["leftId"], rec["rightId"], rec["dblpSnapshot"],
                  rec["openalexSnapshot"], rec["decisionPolicyVersion"], rec["inputDigest"])


def ordered(obj, members):
    return dict((k, obj[k]) for k in members if k in obj)


def encode_record(rec):
    """The stand-in match-decision-v2 encoder (s3: one encoder, a function of the decoded record
    alone, no LF): compact JSON, every member in the s3.1 order, provenance in the provenance-v1
    order and each source entry in the SourceRef order, UTF-8 with no escaping beyond JSON's own.
    The real encoder is domain-engineer's (A-7)."""
    r = ordered(rec, MD2_MEMBERS)
    for k in rec:
        if k not in r:
            r[k] = rec[k]          # an added member (s11 (ae)) is written after the 24
    if isinstance(r.get("features"), list):
        # CandidateFeature.encodeFields order (MatchCandidates.scala:1144-1149): name, status, value
        r["features"] = [dict(ordered(x, CANDIDATE_FEATURE_MEMBERS),
                              **dict((k, x[k]) for k in x if k not in CANDIDATE_FEATURE_MEMBERS))
                         if isinstance(x, dict) else x for x in r["features"]]
    if isinstance(r.get("provenance"), dict):
        # the frozen provenance-v1 codec writes its nested schemaVersion first (A.10, record 301
        # W-4), then the members in SourceRecords.scala's order
        p = ordered(r["provenance"], PROV_ORDER)
        for k in r["provenance"]:
            if k not in p:
                p[k] = r["provenance"][k]
        if isinstance(p.get("sources"), list):
            p["sources"] = [ordered(s, SOURCE_REF_MEMBERS) if isinstance(s, dict) else s
                            for s in p["sources"]]
        r["provenance"] = p
    return json.dumps(r, separators=(",", ":"), ensure_ascii=False).encode("utf-8",
                                                                         "surrogatepass")


def provenance_ok(p, nested=True, R=None):
    """provenance-v1 as the frozen codec decodes it (s3.1 cites provenance-v1; s9 #13 withdrawn:
    structure only; the rules transcribed from the frozen validator, SourceRecords.scala:62-81, as
    record 421 and record 412 FINDING-3 read them): exactly its members, the nested schemaVersion
    `provenance-v1` first when `nested` (a JSON text: decision lines and emitted records, A.10;
    the abstract mention-line model of the input carries the members only), producer a token,
    sources SourceRef entries (sourceType of the four, snapshot and recordId tokens) with no entry
    twice, at least one source or a sourcesPointer, sourcesPointer null or a token, runId a RunId,
    policyVersion, modelVersion and promptVersion each null or a version label with at least one
    of the three present, textHash null or the hash form. Mutation: provenance_lenient (the A16
    reading: no distinctness, no source-or-pointer, no version requirement, model and prompt
    versions as tokens)."""
    lenient = R is not None and R.get("provenance_lenient")
    want = set(PROV_ORDER) if nested else set(PROV_MEMBERS)
    if not isinstance(p, dict) or set(p) != want:
        return False
    if nested and p["schemaVersion"] != PROV_SCHEMA:
        return False
    if not is_token(p["producer"]) or not is_run_id(p["runId"]):
        return False
    if not isinstance(p["sources"], list):
        return False
    for s in p["sources"]:
        if not isinstance(s, dict) or set(s) != set(SOURCE_REF_MEMBERS) \
                or s["sourceType"] not in SOURCE_TYPES or not is_token(s["snapshot"]) \
                or not is_token(s["recordId"]):
            return False
    if p["sourcesPointer"] is not None and not is_token(p["sourcesPointer"]):
        return False
    if not lenient:
        if not p["sources"] and p["sourcesPointer"] is None:
            return False
        if len(set(canon(s) for s in p["sources"])) != len(p["sources"]):
            return False
        if all(p[k] is None for k in ("policyVersion", "modelVersion", "promptVersion")):
            return False
    for k in ("policyVersion", "modelVersion", "promptVersion"):
        if p[k] is None:
            continue
        if not (is_version_label(p[k]) if (k == "policyVersion" or not lenient) else is_token(p[k])):
            return False
    return p["textHash"] is None or hash_form_ok(p["textHash"])


def homonym_suffix_ok(v):
    """author-mention-v1's homonymSuffix (SourceRecords.scala:180, Validation.scala:117-123, as
    policy s2 'Homonym suffixes' :64 cites it): null, or text that is well formed and not blank
    (the zero-length string is blank; s2 lists it only so that C-8 is total)."""
    if v is None:
        return True
    return is_str(v) and well_formed(v) and not all(c.isspace() for c in v)


def mention_decodes(m, R=None):
    """Whether a mention line decodes under author-mention-v1 (s11 X-7 :684; record 421): it is
    not presented as undecodable (`decodes` false), its provenance meets the frozen provenance-v1
    validator, and its homonymSuffix is null or non-blank text. A line that does not decode is not
    a mention line for any rule (s11 'Per record' :738): not in B-3, not an X-5 endpoint, not in
    the shared-slot clause, and it raises X-7. Mutation: mention_decodes_flag_only (only the
    `decodes` flag is read, as before 5A-TE-19)."""
    if not m.get("decodes", True):
        return False
    if R is not None and R.get("mention_decodes_flag_only"):
        return True
    return provenance_ok(m.get("provenance"), nested=False, R=R) \
        and homonym_suffix_ok(m.get("homonymSuffix"))


def md2_id_ok(v, R=None):
    """s9 'ID type, no reserved prefix' (A14 RC-64): a MatchDecisionV2Id is exactly `md2:`
    followed by 32 lowercase hexadecimal characters, validated by that type alone (no reserved
    prefix list is consulted). Mutations: md2_id_unchecked (no dedicated check: any string is
    accepted, as when md2 is left to the generic ID grammar) and md2_prefix_only (a reserved-prefix
    style check of the `md2:` prefix alone)."""
    if not isinstance(v, str):
        return False
    if R is not None and R.get("md2_id_unchecked"):
        return True
    if R is not None and R.get("md2_prefix_only"):
        return v.startswith(MD2_PREFIX)
    return len(v) == len(MD2_PREFIX) + 32 and v.startswith(MD2_PREFIX) \
        and all(c in HEX_LOWER for c in v[len(MD2_PREFIX):])


def review_item_preimage(kind, key):
    """s4.4 'Review-item ID' (A15 RC-73): the scheme v1 preimage of the item's key, COMPONENT_BLOCKED
    [kind, componentDigest] or ORCID_SPLIT_ACROSS_RESEARCHERS [kind, n, researcher IDs sorted]."""
    if kind == "COMPONENT_BLOCKED":
        fields = [kind, key]
    else:
        fields = [kind, str(len(key))] + usort(key)
    return preimage(REVIEW_ITEM_TAG, "v1", fields)


def review_item_id(kind, key):
    """IdHash.id("rqi1", "scholarchain.review-queue-item", "v1", fields) (s4.4; replaces the A-25
    stand-in of 5A-TE-12)."""
    return "rqi1:" + sha256hex(review_item_preimage(kind, key))[:32]


def orcid_value(placeholder):
    """A checksum-valid synthetic ORCID iD for a placeholder letter (ISO 7064 MOD 11-2). Its first
    group is 9999 (A-28, record 190 NIT 4): ORCID iDs are issued from a block that starts with
    0000-000 (an ASSUMPTION from recollection, not verified here: no network), so no issued iD has
    this form, while the syntax and check character still normalize (s2; Orcid.scala checks the
    shape and the check character only)."""
    n = int(sha256hex(u8("syn-orcid:" + placeholder))[:12], 16) % 10 ** 11
    base = "9999" + "%011d" % n
    total = 0
    for ch in base:
        total = (total + int(ch)) * 2
    res = (12 - total % 11) % 11
    d = base + ("X" if res == 10 else str(res))
    return "%s-%s-%s-%s" % (d[0:4], d[4:8], d[8:12], d[12:16])


def work_id(work_key, source):
    if source == "DBLP":
        return "dblp:synthetic/" + work_key
    return "openalex:W" + str(int(sha256hex(u8("syn-work:" + work_key))[:12], 16))


def source_of_key(key):
    return "DBLP" if key[0] == "d" else "OPENALEX"


# s2 :47 (A3, RC-3): a mention's source is its run of origin, DBLP for a line of the bound J01 run
# and OpenAlex for a line of the bound J02 run. `author-mention-v1` has no `source` field. In this
# file every mention line carries the reserved key `runOfOrigin` ("J01" or "J02"), which is NOT a
# field of the line: it records which bound run the line was read from. `provenance.sources` is
# never read for the source (only its entry count, X-7, RC-4).
RUN_OF_ORIGIN = {"DBLP": "J01", "OPENALEX": "J02"}
SOURCE_OF_RUN = {"J01": "DBLP", "J02": "OPENALEX"}


def mention_source(line, R=None):
    if R is not None and R.get("source_from_provenance"):
        srcs = line.get("provenance", {}).get("sources", [])
        if len(srcs) == 1:          # mutation: read the entry instead of the run of origin
            return srcs[0]["sourceType"]
    return SOURCE_OF_RUN[line["runOfOrigin"]]


# ---------------------------------------------------------------- the presented input (A4-A12)
#
# s1 B-2, s2.1, s2.2 (A4-A12). The input is the run configuration plus five slots (decision,
# candidate, identifier, J01, J02). Every slot entry is one presented run. A non-decision entry is
# a descriptor of the run its gate opens: its own values of s2.1 (`runId`, `snapshot`,
# `evidenceClass`, `completionSha256`, and for the candidate run its two labels and its
# `candidate-run-completion-v1` role entries `upstreams`), `gateOpens` (whether the run's gate
# opens it) and, for J01 and J02, `manifestPolicyVersion` (present so that a rule reading it is
# caught; no rule reads it). J01 and J02 own policy values are OBSERVED from their lines (s2.1).
# A decision entry holds its run directory state `runDir` (s2.1 mechanism (i): "secure" = opens
# and gives a SecureDirectoryStream; "not-secure"; "no-open"), its completion `dc` (null = absent;
# `decodes` false = does not read under its codec) and its run tree `tree`: every listed or
# unlisted file as an ABSTRACT state of the s2.1 mechanism (no real file is created; addendum 165).
# The bound J01/J02 lines, J03/J04 lines and the candidate run's published candidates and
# counters are the global `mentions`, `works`, `observations`, `groups`, `candidates`, `counters`.

LABEL_J01 = "dblp-slice-v1"
LABEL_J02 = "openalex-slice-v1"
J01_ACCEPTED = ["dblp-slice-v1", "dblp-slice-v2"]                 # s2.1 observed label
J02_ACCEPTED = ["openalex-slice-v1", "openalex-slice-v2"]
BLOCKING_LABEL = "blocking-key-v1"
FEATURE_LABEL = "candidate-features-v1"
IDENTIFIER_LABEL = "synthetic-identifier-label-v0"   # Cc IDENTIFIER entry policyVersion (s7.1 only)
P2 = "synthetic-decision-policy-v0-other"            # a second decision-policy version (X-1)
DEFAULT_YEAR = 2020
DECISION_FILE = "decisions/part-0"
SLOTS = ["decision", "candidate", "identifier", "j01", "j02"]
ROLE_OF = {"identifier": "IDENTIFIER", "j01": "DBLP_EXTRACT", "j02": "SOURCE_NORMALIZE"}
ORIGIN_OF_SLOT = {"j01": "J01", "j02": "J02"}
SNAPSHOTS = {"decision": "SYNTHETIC-DECISION-SNAPSHOT", "candidate": "SYNTHETIC-CANDIDATE-SNAPSHOT",
             "identifier": "SYNTHETIC-IDENTIFIER-SNAPSHOT", "j01": SNAP_DBLP, "j02": SNAP_OA}
OUTCOMES = ["ACCEPTED", "REJECTED", "UNRESOLVED", "CONFLICT"]
# s3.1 (A15b RC-100, RC-112): the subject-kind wire tokens of match-decision-v2. Published
# candidates keep their own kind tokens (MENTION, WORK; candidate contract); a pair record cites
# the candidate of the corresponding kind (X-3), CAND_KIND_OF below.
MM, WW, MR = "MENTION_MENTION", "WORK_WORK", "MENTION_RESEARCHER"
KINDS = [MM, WW, MR]
PAIR_KINDS = [MM, WW]
CAND_KIND_OF = {MM: "MENTION", WW: "WORK"}
# s9 #6 (A13 RC-48, A15 RC-68): matchPath is required on every pair record and null on every
# MENTION_RESEARCHER record
MATCH_PATHS = ["EXACT_ID", "DETERMINISTIC_BIBLIOGRAPHIC", "PROBABILISTIC", "LLM_ADJUDICATED"]
DEFAULT_MATCH_PATH = "PROBABILISTIC"      # s11 baseline (5): any matchPath but LLM_ADJUDICATED
# s3.1 'Members and their order' (A15b RC-100): every record carries all 24 members, in this order
MD2_MEMBERS = ["schemaVersion", "decisionId", "subjectKind", "leftId", "rightId", "outcome",
               "matchPath", "candidateId", "decisionPolicyVersion", "dblpSnapshot",
               "openalexSnapshot", "inputDigest", "rulesFired", "reasonCodes", "features", "score",
               "thresholdSetVersion", "adjudicationRef", "exactGroupIds", "exactConflictIds",
               "citedDecisionIds", "anchorObservationIds", "anchorGroupId", "provenance"]
MD2_SCHEMA = "match-decision-v2"
MD2_TAG = "scholarchain.match-decision-v2"             # s9 #3 (A15b RC-112)
# provenance-v1 (SourceRecords.scala:88-98) and SourceRef (Values.scala:28-33) member orders: the
# stand-in encoder writes nested objects in these orders (the real encoder is domain-engineer's)
PROV_MEMBERS = ["producer", "sources", "sourcesPointer", "runId", "policyVersion", "modelVersion",
                "promptVersion", "textHash"]
PROV_SCHEMA = "provenance-v1"                          # A.10 (record 301 W-4): the nested member
PROV_ORDER = ["schemaVersion"] + PROV_MEMBERS          # as the frozen codec writes it
PAIR_SOURCES_POINTER = "synthetic-decision-sources"    # test-local (A-7): read by no rule
PAIR_MODEL_VERSION = "synthetic-model-v0"              # test-local: read by no rule
DC_JOB = "MatchDecisionJob"                            # JOBS.md: J10's one `jobs` element
SOURCE_REF_MEMBERS = ["sourceType", "snapshot", "recordId"]
SOURCE_TYPES = ["DBLP", "OPENALEX", "CROSSREF", "ORCID"]
DJ_PRODUCER = "MatchDecisionJob"                       # s2.1 Dc producer (A15b RC-90)
PRD = "ResearcherResolutionJob"                        # s2.2 PRD (A15b RC-98, RC-109)
GB = 67108864                                          # s2.2 GB, s2.1 'Byte bound' (RC-94)
DC_SCHEMA = "decision-run-completion-v1"
DC_NAME = "decision-run-completion.json"
RRC_SCHEMA = "resolution-run-completion-v1"
RRC_NAME = "resolution-run-completion.json"
# s7.6 artifacts (A15 RC-74): token -> (contract, layout directory, record 237 H-3)
ARTIFACTS = [("AUTHORSHIPS", "authorship-v1", "authorships"),
             ("COUNTS", "researcher-count-v1", "counts"),
             ("DERIVED_DECISIONS", MD2_SCHEMA, "derived-decisions"),
             ("MEMBERSHIP", "researcher-membership-v1", "membership"),
             ("RESEARCHERS", "researcher-v1", "researchers"),
             ("REVIEW_ITEMS", "review-queue-item-v1", "review-items")]
UPSTREAM_ROLES = ["CANDIDATE", "DBLP_EXTRACT", "DECISION", "IDENTIFIER", "SOURCE_NORMALIZE"]
REVIEW_ITEM_MEMBERS = ["schemaVersion", "reviewItemId", "kind", "componentDigest",
                       "memberMentionIds", "acceptedDecisionIds", "firedChecks", "facts",
                       "researcherIds", "orcidObservationIds", "provenance"]      # s4.4 (RC-103)
# s2.1 mechanism (i)-(v) and its classification table (A13 RC-50, RC-53): abstract tree-node
# states, each the FIRST row of the table that applies to the listed file, and its result.
PRESENT_STATES = ["regular"]                       # (iv), (v): both reads agree, channel read to end
SEGMENT_ABSENT = ["segment-missing", "segment-symlink"]          # (ii) relative read: absent rows
FILE_ABSENT = ["missing", "symlink"]                             # (iii) first read: absent rows
ABSENT_STATES = SEGMENT_ABSENT + FILE_ABSENT
SEGMENT_NOT_STRICT = ["segment-read-error", "segment-regular", "segment-fifo", "segment-other",
                      "segment-open-fails"]                       # (ii): every other row
FIRST_READ_NOT_STRICT = ["directory", "fifo", "other", "first-read-error", "null-filekey"]
OPEN_NOT_STRICT = ["open-fails"]                                 # (iii) open: not strict (A13)
SECOND_READ_NOT_STRICT = ["second-read-differs", "second-read-fails", "second-read-missing",
                          "second-read-not-regular", "second-read-symlink",
                          "second-read-null-filekey"]
CHANNEL_NOT_STRICT = ["channel-read-fails"]                      # (v)
NOT_STRICT_STATES = (SEGMENT_NOT_STRICT + FIRST_READ_NOT_STRICT + OPEN_NOT_STRICT
                     + SECOND_READ_NOT_STRICT + CHANNEL_NOT_STRICT)
SHA_PREFIX = "sha256:"                       # s2.1 'Hash forms' (A13 RC-55)
HEX_LOWER = "0123456789abcdef"
MAX_TOKEN = "1024"                           # s2.2 'Numeric forms' (1) (A13 RC-56)
# s2.1 completion read (c) and its rows of the classification table (A14 RC-59): abstract states of
# the completion, each the FIRST (c) row that applies. They are reached only after step (i) opened
# the run directory and gave a SecureDirectoryStream.
COMPLETION_PRESENT = ["regular"]             # both reads agree, channel read to its end
COMPLETION_ABSENT = ["missing"]              # first read: NoSuchFileException (no file of that name)
COMPLETION_FIRST_READ_NOT_STRICT = ["symlink", "directory", "fifo", "other", "first-read-error",
                                    "null-filekey"]     # never opened (a symbolic link included)
COMPLETION_OPEN_NOT_STRICT = ["open-fails"]
COMPLETION_SECOND_READ_NOT_STRICT = ["second-read-fails", "second-read-missing",
                                     "second-read-not-regular", "second-read-symlink",
                                     "second-read-null-filekey", "second-read-differs"]
COMPLETION_CHANNEL_NOT_STRICT = ["channel-read-fails"]
COMPLETION_NOT_STRICT = (COMPLETION_FIRST_READ_NOT_STRICT + COMPLETION_OPEN_NOT_STRICT
                         + COMPLETION_SECOND_READ_NOT_STRICT + COMPLETION_CHANNEL_NOT_STRICT)
# s9 'ID type, no reserved prefix' (A14 RC-64): MatchDecisionV2Id is `md2:` + 32 lowercase hex
MD2_PREFIX = "md2:"
# s4.4 'Review-item ID' (A15 RC-73): rqi1 under the pinned tag; s6.3 (A14 RC-57, A15 RC-76)
REVIEW_ITEM_TAG = "scholarchain.review-queue-item"
AUTHORSHIP_FIELDS = ["mentionId", "workId", "position", "year", "resolution", "researcherId",
                     "confidence", "provenance"]


def run_id(tag):
    return "run-5a7e" + tag.rjust(28, "0")


RUN_IDS = {"decision": run_id("dec"), "candidate": run_id("c01"), "identifier": run_id("d03"),
           "j01": run_id("d01"), "j02": run_id("d02")}
RESOLUTION_RUN_ID = run_id("e11")                    # RID (s2.2): the resolution run's own RunId


def sha_form(hexdigest):
    """s2.1 'Hash forms': the one accepted written form of a compared or listed SHA-256."""
    return SHA_PREFIX + hexdigest


def completion_sha(rid):
    return sha_form(sha256hex(u8("syn-completion:" + rid)))


def hash_form_ok(v, R=None):
    """s2.1 'Hash forms' (A13 RC-55): a JSON string of exactly 71 bytes, `sha256:` followed by 64
    lowercase hex. Mutations widen it (upper-case hex, bare digest) for the negative controls."""
    if not isinstance(v, str):
        return False
    if R is not None and R.get("bare_hex_ok") and len(v) == 64:
        v = SHA_PREFIX + v
    if R is not None and R.get("hex_case_insensitive"):
        v = v[:7] + v[7:].lower()
    return len(v) == 71 and v.startswith(SHA_PREFIX) and all(c in HEX_LOWER for c in v[7:])


def count_ok(v, R=None):
    """s2.2 'Numeric forms' (2): a JSON number token of ASCII digits only, no sign, fraction,
    exponent or leading zero, not a string, within a signed 64-bit integer. In this model a JSON
    integer is a Python int; any other value (float, string, {"token": text}, bool) is another
    form. The mutation count_lenient accepts a float or digit string of an integral value."""
    if isinstance(v, int) and not isinstance(v, bool):
        return 0 <= v < 2 ** 63
    if R is not None and R.get("count_lenient"):
        try:
            return float(v) == int(float(v)) and int(float(v)) >= 0
        except (TypeError, ValueError):
            return False
    return False


def token_text(v):
    """The token as written, for a value that is not a digit-only count (internal; such a value
    is never written by a run this reference accepts, s2.2 'Numeric forms' (2))."""
    if isinstance(v, dict) and "token" in v:
        return v["token"]
    return json.dumps(v)


def default_config():
    # legacy authoring keys (5A-TE-7..9) are translated into slots by build_run; the presented
    # configuration itself holds only what CFG holds besides the slots (s2.2). maxClusterMembers is
    # held as its JSON number token AS WRITTEN (s2.2 'Numeric forms' (1); X-9 reads the token).
    return {"options": list(OPTIONS_IN_FORCE), "maxClusterMembers": MAX_TOKEN,
            "outsideInputs": []}


def obs_record(subject, ns, value, origin):
    oid = hid("eio1", "test-engineer.synthetic-observation", [subject, ns, value, origin])
    return {"observationId": oid, "namespace": ns, "subjectMentionId": subject, "value": value}


# s3 "Decision lines" and s3.1 (A15 RC-69, A15b RC-100): a line is a decision record exactly when
# it is valid UTF-8 and strict JSON, meets every structural rule of s3.1 for its declared subject
# kind, and is the canonical encoding of the record it decodes to. The stand-in codec checks the
# s3.1 types, nullness, list order and the md2 formula; its one encoder is encode_record() (every
# member in the s3.1 order, compact, UTF-8), which has no LF.
def line_bytes(line):
    return bytes.fromhex(line["hex"]) if isinstance(line, dict) else u8(line)


def _strict_pairs(pairs):
    keys = [k for k, _ in pairs]
    if len(keys) != len(set(keys)):
        raise ValueError("duplicate member")
    return dict(pairs)


def _no_constant(name):
    raise ValueError("not strict JSON: " + name)


def strict_json(b):
    """Strict UTF-8 and strict JSON (no duplicate member, no NaN or Infinity), or None."""
    try:
        return json.loads(b.decode("utf-8"), object_pairs_hook=_strict_pairs,
                          parse_constant=_no_constant)
    except (UnicodeDecodeError, ValueError):
        return None


def score_ok(v):
    if v is None:
        return True
    if isinstance(v, bool) or not isinstance(v, (int, float)):
        return False
    return v == v and 0 <= v <= 1 and not (v == 0 and math.copysign(1.0, v) < 0)


# s3.1 'List order, distinctness and cited grammars' (A15d RC-141, record 257 (1)): the grammars
# s3.1 cites by reference are part of the structure "as shared modules/core defines them when this
# file is accepted". CandidateFeature (MatchCandidates.scala:1103-1160, read as DATA): exactly the
# members name (a token), status (a FeatureStatus wire token) and value, which is present exactly
# when the status is PRESENT and is then a count from 0 to 2^53 (Errors.count, Validation.scala
# :161-164); the canonical member order is name, status, value (encodeFields). A-36.
FEATURE_STATUSES = ["PRESENT", "MISSING_LEFT", "MISSING_RIGHT", "MISSING_BOTH", "NOT_APPLICABLE"]
CANDIDATE_FEATURE_MEMBERS = ["name", "status", "value"]
MAX_COUNT = 2 ** 53


def candidate_feature_ok(x, R):
    if not isinstance(x, dict) or set(x) != set(CANDIDATE_FEATURE_MEMBERS):
        return False
    if not is_token(x["name"]) or x["status"] not in FEATURE_STATUSES:
        return False
    v = x["value"]
    if x["status"] != "PRESENT":
        return v is None
    if R.get("feature_value_any"):
        # wrong reading (mutation only): any JSON number is a feature value
        return isinstance(v, (int, float)) and not isinstance(v, bool)
    return isinstance(v, int) and not isinstance(v, bool) and 0 <= v <= MAX_COUNT


def list_order_ok(xs, R):
    """s3.1 (A15d RC-141): no structural rule constrains the order or the distinctness of
    rulesFired, reasonCodes and features; the wrong reading list_sorted_distinct requires both."""
    if not R.get("list_sorted_distinct"):
        return True
    keys = [canon(x).decode("utf-8", "surrogatepass") if isinstance(x, dict) else x for x in xs]
    return all(isinstance(k, str) for k in keys) and keys == usort(keys)


def structure_problem(v, R):
    """The s3.1 structural rules for the record's declared subject kind (None when they hold).

    R["a14_form"] (the A14-annotation audit only, never a vector's expectation): the reading of
    s11 'Reading an A14 annotation' and s3.1 cases (1)-(5) (A15c RC-122, RC-123; A15d RC-139):
    A14 required a non-null matchPath of the four values on every record (case (5)), stated no
    endpoint order for MENTION_RESEARCHER (case (1)) and no endpoint type by pair kind (case (2)),
    did not require a pair record's candidateId (case (3)) or the md2 formula (case (4)), had no
    citedDecisionIds and fixed no anchor nullness by kind."""
    if not isinstance(v, dict):
        return "not an object"
    if set(v) != set(MD2_MEMBERS):
        return "member set is not the 24 members of s3.1"
    if not R.get("record_strings_unchecked") and not well_formed(v):
        return "a string member holds a lone surrogate"
    if v["schemaVersion"] != MD2_SCHEMA:
        return "schemaVersion"
    kind = v["subjectKind"]
    if kind not in KINDS:
        return "subjectKind is not a wire token"
    if v["outcome"] not in OUTCOMES:
        return "outcome"
    if not is_version_label(v["decisionPolicyVersion"]):
        return "decisionPolicyVersion is not a version label"
    tok = is_str if R.get("record_strings_unchecked") else is_token
    if not tok(v["dblpSnapshot"]) or not tok(v["openalexSnapshot"]):
        return "a snapshot is not a token"
    if not is_hex64(v["inputDigest"]):
        return "inputDigest is not 64 lowercase hex"
    if not (isinstance(v["rulesFired"], list) and all(is_token(x) for x in v["rulesFired"])
            and list_order_ok(v["rulesFired"], R)):
        return "rulesFired"
    if not provenance_ok(v["provenance"]):
        return "provenance is not a valid provenance-v1"
    a14 = R.get("a14_form")
    if kind in PAIR_KINDS:
        idp = is_mention_id if kind == MM else is_work_id
        if a14:
            idp = lambda x: is_mention_id(x) or is_work_id(x)       # case (2)
        if not idp(v["leftId"]) or not idp(v["rightId"]):
            return "an endpoint is not of its kind's ID type"
        if u8(v["leftId"]) == u8(v["rightId"]) and not R.get("self_pair_decodes"):
            return "self-pair"
        if not is_hashed("mc1", v["candidateId"]) and not (a14 and v["candidateId"] is None):
            return "candidateId is not a MatchCandidateId"
        mp = v["matchPath"]
        if R.get("matchpath_any_string"):
            if not is_str(mp):
                return "matchPath"
        elif not is_str(mp) or mp not in MATCH_PATHS:
            return "matchPath outside the four values"
        for k in ("citedDecisionIds", "anchorObservationIds", "anchorGroupId"):
            if v[k] is not None:
                return k + " is not null on a pair record"
        if not (isinstance(v["reasonCodes"], list) and all(is_token(x) for x in v["reasonCodes"])
                and list_order_ok(v["reasonCodes"], R)):
            return "reasonCodes"
        if not isinstance(v["features"], list) or not all(candidate_feature_ok(x, R)
                                                          for x in v["features"]) \
                or not list_order_ok(v["features"], R):
            return "features"
        if not score_ok(v["score"]):
            return "score"
        if v["thresholdSetVersion"] is not None and not is_version_label(v["thresholdSetVersion"]):
            return "thresholdSetVersion"
        if v["adjudicationRef"] is not None and not is_token(v["adjudicationRef"]):
            return "adjudicationRef"
        if not sorted_distinct(v["exactGroupIds"], lambda x: is_hashed("eig1", x)) or \
                not sorted_distinct(v["exactConflictIds"], lambda x: is_hashed("exc1", x)):
            return "exactGroupIds or exactConflictIds"
    else:
        # MENTION_RESEARCHER (derived kind): the mention first, the researcher second, fixed by type
        if not is_mention_id(v["leftId"]) or not is_researcher_id(v["rightId"]):
            if not (a14 and is_researcher_id(v["leftId"]) and is_mention_id(v["rightId"])):
                return "endpoints are not (MentionId, ResearcherId)"           # case (1)
        if a14:
            # case (5): A14 required a matchPath of the four values on every record
            if not is_str(v["matchPath"]) or v["matchPath"] not in MATCH_PATHS:
                return "matchPath (A14 form: required on every record)"
            if v["candidateId"] is not None and not is_hashed("mc1", v["candidateId"]):
                return "candidateId"
        elif not R.get("mr_matchpath_any"):
            if v["matchPath"] is not None:
                return "matchPath is not null on a MENTION_RESEARCHER record"
            if v["candidateId"] is not None:
                return "candidateId is not null on a MENTION_RESEARCHER record"
        if not a14 and not (isinstance(v["citedDecisionIds"], list) and v["citedDecisionIds"]
                            and sorted_distinct(v["citedDecisionIds"],
                                                lambda x: md2_id_ok(x, R))):
            return "citedDecisionIds"
        if a14 and v["anchorObservationIds"] is None:
            pass                                   # A14 fixed no anchor nullness by kind
        elif not (isinstance(v["anchorObservationIds"], list) and v["anchorObservationIds"]
                  and sorted_distinct(v["anchorObservationIds"],
                                      lambda x: is_hashed("eio1", x))):
            return "anchorObservationIds"
        if v["anchorGroupId"] is not None and not is_hashed("eig1", v["anchorGroupId"]):
            return "anchorGroupId"
        if v["score"] is not None or v["thresholdSetVersion"] is not None \
                or v["adjudicationRef"] is not None:
            return "a scoring member is not null on a MENTION_RESEARCHER record"
        for k in ("reasonCodes", "features", "exactGroupIds", "exactConflictIds"):
            if v[k] != []:
                return k + " is not empty on a MENTION_RESEARCHER record"
    if not md2_id_ok(v["decisionId"], R):
        return "decisionId is not a MatchDecisionV2Id"
    if not R.get("md2_formula_unchecked") and not R.get("md2_id_unchecked") \
            and not R.get("md2_prefix_only") and not a14 and v["decisionId"] != md2_of_record(v):
        return "decisionId is not the md2 function of the record's members"
    return None


def decode_decision(b, R=None):
    """The match-decision-v2 stand-in decoder (s3.1 structure before semantics): None when the line
    does not decode. A reversed pair decodes and keeps its stored order (X-11 judges it); a
    self-pair does not decode (s3 'Producer and decoder')."""
    R = R or {}
    v = strict_json(b)
    if v is None or structure_problem(v, R) is not None:
        return None
    return v


def decision_record(b, lenient=False, R=None):
    """The record a decision line is, or None (s3). The `lenient` flag (mutation
    x1_reads_noncanonical only) drops the canonical-encoding test."""
    rec = decode_decision(b, R)
    if rec is None or (encode_record(rec) != b and not lenient):
        return None
    return rec


def file_bytes(node):
    b = b"".join(line_bytes(x) + b"\n" for x in node.get("lines", []))
    return b[:-1] if node.get("finalLF") is False and b.endswith(b"\n") else b


def split_lines(b):
    """s3: byte sequences ending before each LF, LF excluded; bytes after the last LF, if any, form
    one further line."""
    parts = b.split(b"\n")
    if parts and parts[-1] == b"":
        parts = parts[:-1]
    return parts


def noncanonical_text(rec):
    """The same record, members in reverse order with insignificant whitespace (decodes equal)."""
    return "{" + ", ".join("%s: %s" % (json.dumps(k), json.dumps(rec[k]))
                           for k in sorted(rec, reverse=True)) + "}"


def resolve(obj, path):
    for p in path:
        obj = obj[p]
    return obj


def apply_patch(run, ops):
    for op in ops:
        kind, path = op[0], op[1]
        if kind == "set":
            resolve(run, path[:-1])[path[-1]] = copy.deepcopy(op[2])
        elif kind == "del":
            del resolve(run, path[:-1])[path[-1]]
        elif kind == "append":
            resolve(run, path).append(copy.deepcopy(op[2]))
        elif kind == "copy":
            resolve(run, op[2][:-1])[op[2][-1]] = copy.deepcopy(resolve(run, path))
        elif kind == "appendCopy":
            resolve(run, op[2]).append(copy.deepcopy(resolve(run, path)))
        else:
            raise ValueError(op)


def build_slots():
    """The s11 baseline items (1)-(4): one entry per slot, every run bound, all SYNTHETIC."""
    own = {}
    for s in SLOTS:
        own[s] = {"runId": RUN_IDS[s], "snapshot": SNAPSHOTS[s], "evidenceClass": "SYNTHETIC",
                  "completionSha256": completion_sha(RUN_IDS[s])}
    labels = {"j01": LABEL_J01, "j02": LABEL_J02}
    cand = dict(own["candidate"], gateOpens=True, blockingPolicyVersion=BLOCKING_LABEL,
                featureSetVersion=FEATURE_LABEL, upstreams={})
    dc_up = {}
    for s in ("identifier", "j01", "j02"):
        role = ROLE_OF[s]
        cand["upstreams"][role] = {"role": role, "runId": own[s]["runId"],
                                   "snapshot": own[s]["snapshot"],
                                   "evidenceClass": own[s]["evidenceClass"],
                                   "runCompletionSha256": own[s]["completionSha256"],
                                   "policyVersion": labels.get(s, IDENTIFIER_LABEL)}
        dc_up[role] = {"role": role, "runId": own[s]["runId"], "snapshot": own[s]["snapshot"],
                       "evidenceClass": own[s]["evidenceClass"],
                       "completionSha256": own[s]["completionSha256"],
                       "runDir": run_dir_path(s, own[s]["runId"])}
        if s in labels:
            dc_up[role]["policyVersion"] = labels[s]
    # s2.1 Dc exact member set (A15b RC-90, record 239 A.3): the members B-2 and X-1 read plus the
    # members J10 writes for its own protocol (runDir, bytes, records, producer, jobs). During
    # authoring `upstreams` is keyed by role; wire_dc() turns it into the list sorted by role.
    dc = {"schemaVersion": DC_SCHEMA, "decodes": True, "runId": RUN_IDS["decision"],
          "snapshot": SNAPSHOTS["decision"], "decisionPolicyVersion": DECISION_POLICY,
          "evidenceClass": "SYNTHETIC", "files": [],
          "candidate": {k: cand[k] for k in ("runId", "snapshot", "blockingPolicyVersion",
                                             "featureSetVersion", "evidenceClass")},
          "upstreams": dc_up, "records": 0, "producer": DJ_PRODUCER,
          # 5A-TE-19 (record 412 FINDING-3): JOBS.md "The `jobs` member of both completions":
          # at least one element; J10's is exactly one, MatchDecisionJob, with its job
          # completion's SHA-256 (a test-local value; no rule of this label reads `jobs`, A-16)
          "jobs": [{"job": DC_JOB, "completionSha256": sha_form(sha256hex(
              u8("syn-job-completion:" + DC_JOB)))}]}
    dc["candidate"]["completionSha256"] = cand["completionSha256"]
    dc["candidate"]["runDir"] = run_dir_path("candidate", cand["runId"])
    return {"decision": [{"runId": RUN_IDS["decision"], "snapshot": SNAPSHOTS["decision"],
                          "dir": run_dir_path("decision", RUN_IDS["decision"]),
                          "runDir": "secure", "dc": dc, "tree": {},
                          "outcome": default_outcome(RUN_IDS["decision"],
                                                     SNAPSHOTS["decision"])}],
            "candidate": [dict(cand, dir=run_dir_path("candidate", cand["runId"]))],
            "identifier": [dict(own["identifier"], gateOpens=True, rejectedRecords=0,
                                dir=run_dir_path("identifier", own["identifier"]["runId"]))],
            "j01": [dict(own["j01"], gateOpens=True, manifestPolicyVersion=LABEL_J01,
                         dir=run_dir_path("j01", own["j01"]["runId"]))],
            "j02": [dict(own["j02"], gateOpens=True, manifestPolicyVersion=LABEL_J02,
                         dir=run_dir_path("j02", own["j02"]["runId"]))]}


def run_dir_path(slot, rid):
    """The absolute run directory of a slot entry (CFG; record 237 H-4): read by no rule, recorded
    in Dc and in resolution-run-completion-v1 as `runDir`."""
    return "/synthetic/runs/%s/run=%s" % (slot, rid)


# s2.1 outcome read (o) (A15b RC-89): the decision run's own run-outcome.json, an abstract state
# plus the members the outcome rule reads (record 237 F-5; J10's outcome contract is
# hadoop-engineer's, so the member names here are stand-ins, A-29).
OUTCOME_ACCEPTED = {"outcome": "SUCCEEDED", "completionState": "COMMITTED", "published": True}


def default_outcome(rid, snap):
    """The baseline outcome (s11 baseline item (2)): a regular file, read to its end, meeting the
    outcome rule. It names the run and snapshot of the Dc it sits beside unless a vector states
    `runId` or `snapshot` (another run or snapshot); rid and snap are not stored for that reason."""
    return {"state": "regular", "decodes": True, "outcome": "SUCCEEDED",
            "completionState": "COMMITTED", "published": True}


def set_class(slots, slot, cls):
    """Change one run's own evidence class and every recorded copy of it (binding unchanged)."""
    if slot == "decision":
        for e in slots["decision"]:
            if e.get("dc"):
                e["dc"]["evidenceClass"] = cls
        return
    for r in slots[slot]:
        r["evidenceClass"] = cls
    for c in slots["candidate"]:
        if slot != "candidate":
            c["upstreams"][ROLE_OF[slot]]["evidenceClass"] = cls
    for e in slots["decision"]:
        if not e.get("dc"):
            continue
        if slot == "candidate":
            e["dc"]["candidate"]["evidenceClass"] = cls
        else:
            e["dc"]["upstreams"][ROLE_OF[slot]]["evidenceClass"] = cls


def resolve_shas(run):
    for e in run["slots"]["decision"]:
        dc = e.get("dc")
        if not dc:
            continue
        for f in dc["files"]:
            src = f.pop("sha256From", None)
            if src is not None:
                f["sha256"] = sha_form(sha256hex(file_bytes(e["tree"].get(src, {}))))
            if "bytes" not in f and not f.pop("noBytes", False):
                # Dc `bytes` (J10's member, record 237 H-8): the listed file's length; read by no
                # rule (s11 (ad')), so a file that is absent gets 0
                f["bytes"] = len(file_bytes(e["tree"].get(src or f["path"], {})))
            form = f.pop("sha256Form", None)
            if form == "bare":
                f["sha256"] = f["sha256"][len(SHA_PREFIX):]
            elif form == "upper":
                f["sha256"] = SHA_PREFIX + f["sha256"][len(SHA_PREFIX):].upper()
        if "records" not in dc.get("_set", []):
            dc["records"] = sum(len(split_lines(file_bytes(e["tree"].get(f["path"], {}))))
                                for f in dc["files"] if e["tree"].get(f["path"], {}).get(
                                    "state") == "regular")
        dc.pop("_set", None)


def wire_dc(run):
    """The authoring form of each Dc to its presented form (s2.1, record 239 A.3): `upstreams` as
    the list of the three role entries sorted by role under UnsignedUtf8; `decodes` false (the
    completion's bytes are not strict JSON, for example truncated) becomes the entry flag
    dcBytesNotJson, because it is a property of the bytes, not a member."""
    for e in run["slots"]["decision"]:
        dc = e.get("dc")
        if not isinstance(dc, dict):
            continue
        if not dc.pop("decodes", True):
            e["dcBytesNotJson"] = True
        if isinstance(dc.get("upstreams"), dict):
            dc["upstreams"] = [dc["upstreams"][r] for r in usort(dc["upstreams"])]


def dc_role(dc, role):
    """The Dc role entry of `role`, or None (read only from a Dc that reads strictly)."""
    ups = dc.get("upstreams")
    if isinstance(ups, dict):
        return ups.get(role)
    for u in ups or []:
        if isinstance(u, dict) and u.get("role") == role:
            return u
    return None


def input_digest(text):
    """A pair record's inputDigest (s3.1: 64 lowercase hex; its preimage is the scoring label's,
    s9.1 item 1, so the reference uses a test-local stand-in: SHA-256 of an authoring tag)."""
    return sha256hex(u8("syn-input-digest:" + text))


def pair_provenance(run_of_record, policy):
    """A pair record's provenance-v1 (s9.1 item 4: it names its own run; values are the scoring
    label's and are read by no rule). 5A-TE-19 (record 412 FINDING-3): a value the frozen
    provenance-v1 validator accepts, so that the line's decoding is decided by s3.1 alone: the
    nested schemaVersion (A.10), a test-local sourcesPointer in place of the scoring label's
    source list (A-7), and, where the record's decision-policy text is not a version label, a
    test-local modelVersion so that one version is present."""
    label = policy if is_version_label(policy) else None
    return {"schemaVersion": PROV_SCHEMA, "producer": DJ_PRODUCER, "sources": [],
            "sourcesPointer": PAIR_SOURCES_POINTER, "runId": run_of_record, "policyVersion": label,
            "modelVersion": None if label else PAIR_MODEL_VERSION, "promptVersion": None,
            "textHash": None}


def new_record(kind, left, right, outcome, match_path, cand, policy, digest, prov_run):
    """A match-decision-v2 record value with all 24 members (s3.1) and its md2 ID by s9 #3."""
    rec = {"schemaVersion": MD2_SCHEMA, "decisionId": None, "subjectKind": kind, "leftId": left,
           "rightId": right, "outcome": outcome, "matchPath": match_path, "candidateId": cand,
           "decisionPolicyVersion": policy, "dblpSnapshot": SNAP_DBLP,
           "openalexSnapshot": SNAP_OA, "inputDigest": digest, "rulesFired": [],
           "reasonCodes": [], "features": [], "score": None, "thresholdSetVersion": None,
           "adjudicationRef": None, "exactGroupIds": [], "exactConflictIds": [],
           "citedDecisionIds": None, "anchorObservationIds": None, "anchorGroupId": None,
           "provenance": pair_provenance(prov_run, policy)}
    return rec


def build_run(spec):
    """Expand an authoring spec into the presented input the reference reads."""
    keymap = {}
    mentions = []
    labels = {"J01": LABEL_J01, "J02": LABEL_J02}
    labels.update(spec.get("labels", {}))
    for key, wkey, pos in spec["mentions"]:
        src = source_of_key(key)
        origin = RUN_OF_ORIGIN[src]
        wid = spec.get("workIdOverride", {}).get(wkey) or work_id(wkey, src)
        name = spec.get("names", {}).get(key, "Synthetic Author " + key)
        mid = mention_id(wid, pos, name)
        if mid in keymap.values():
            raise ValueError("spec mention ID collision at " + key)
        psrc = spec.get("provenanceSources", {}).get(key, [src])
        # provenance-v1 of the mention line (its producer and runId are J01's or J02's; only the
        # sources entry count and sourceType (X-7) and policyVersion (B-2 label) are read, and the
        # one sources entry is copied into the output provenance, s7.6)
        line = {"mentionId": mid, "workId": wid, "position": pos, "rawName": name,
                "runOfOrigin": origin,
                "provenance": {"producer": "SyntheticSourceJob",
                               "sources": [{"sourceType": ps, "snapshot":
                                            SNAP_DBLP if ps == "DBLP" else SNAP_OA,
                                            "recordId": "syn-record/" + wkey} for ps in psrc],
                               "sourcesPointer": None,
                               "runId": RUN_IDS["j01" if origin == "J01" else "j02"],
                               "policyVersion": spec.get("mentionLabels", {}).get(
                                   key, labels[origin]),
                               "modelVersion": None, "promptVersion": None, "textHash": None}}
        if src == "DBLP" or key in spec.get("suffix", {}):
            line["homonymSuffix"] = spec.get("suffix", {}).get(key)
        if key in spec.get("undecodableMentions", []):
            line["decodes"] = False
        mentions.append(line)
        keymap[key] = mid
    for key, origin in spec.get("alsoInRun", []):
        # RC-19: the same mention line content also read from the other run (taken as given)
        m = copy.deepcopy([x for x in mentions if x["mentionId"] == keymap[key]][0])
        m["runOfOrigin"] = origin
        m["provenance"]["sources"] = [dict(m["provenance"]["sources"][0],
                                           sourceType=SOURCE_OF_RUN[origin])]
        m["provenance"]["policyVersion"] = labels[origin]
        if origin == "J02":
            m.pop("homonymSuffix", None)
        mentions.append(m)
    # works: s11 example rule item 2(a): each named work has exactly one works line whose authors
    # are its named mentions in position order; a run left with no works line holds one works line
    # of a work with no author
    works = {}
    order = []
    for m in mentions:
        key = [k for k, v in keymap.items() if v == m["mentionId"]][0]
        wkey = [w for k2, w, _ in spec["mentions"] if k2 == key][0]
        if (wkey, m["runOfOrigin"]) not in order:
            works.setdefault(wkey, m["workId"])
            order.append((wkey, m["runOfOrigin"]))
    for wkey in spec.get("extraWorks", []):
        if wkey not in works:
            works[wkey] = work_id(wkey, source_of_key(wkey))
            order.append((wkey, RUN_OF_ORIGIN[source_of_key(wkey)]))
    work_lines = []
    for wkey, origin in order:
        if wkey in spec.get("dropWorks", []):
            continue
        authors = sorted([m for m in mentions if m["workId"] == works[wkey]
                          and m["runOfOrigin"] == origin and m.get("decodes", True)],
                         key=lambda m: m["position"])
        # 5A-TE-19 (record 418 M-3): a work-v1 line holds one author per position, its index
        # (SourceRecords.scala WorkRecord.validate), so of two mention lines sharing one slot
        # (s11 X-7) the works line embeds the first presented; the second is a mentions line only
        one_per_slot = []
        for m in authors:
            if all(x["position"] != m["position"] for x in one_per_slot):
                one_per_slot.append(m)
        authors = one_per_slot
        wl = {"workId": works[wkey], "runOfOrigin": origin,
              "year": spec.get("years", {}).get(wkey, DEFAULT_YEAR),
              "authors": [m["mentionId"] for m in authors],
              "authorPolicyVersions": [m["provenance"]["policyVersion"] for m in authors],
              "provenance": {"policyVersion": spec.get("workLabels", {}).get(wkey,
                                                                              labels[origin])}}
        if wkey in spec.get("undecodableWorks", []):
            wl["decodes"] = False
        work_lines.append(wl)
        for _ in range(spec.get("duplicateWorks", {}).get(wkey, 0)):
            work_lines.append(copy.deepcopy(wl))
        if wkey in spec.get("duplicateWorksOtherYear", []):
            w2 = copy.deepcopy(wl)
            w2["year"] = (wl["year"] or 0) + 1
            work_lines.append(w2)
    for origin, ekey in (("J01", "dW-empty"), ("J02", "oW-empty")):
        if origin in spec.get("noAutoWork", []):
            continue
        if not any(w["runOfOrigin"] == origin for w in work_lines):
            work_lines.append({"workId": work_id(ekey, SOURCE_OF_RUN[origin]),
                               "runOfOrigin": origin, "year": DEFAULT_YEAR, "authors": [],
                               "authorPolicyVersions": [],
                               "provenance": {"policyVersion": labels[origin]}})
    obs = []
    for key, vals in sorted(spec.get("orcid", {}).items()):
        for v in vals:
            obs.append(obs_record(keymap[key], NS_ORCID, orcid_value(v), "primary"))
    for key, vals in sorted(spec.get("openalex", {}).items()):
        for v in vals:
            obs.append(obs_record(keymap[key], NS_OA, v, "primary"))
    for key, ns, v, origin in spec.get("extraObservations", []):
        subj = keymap.get(key, "mnt1:" + "f" * 32)
        obs.append(obs_record(subj, ns, orcid_value(v) if ns == NS_ORCID else v, origin))
    subjects = {}
    for o in obs:
        subjects.setdefault((o["namespace"], o["value"]), set()).add(o["subjectMentionId"])
    groups = []
    for (ns, v), subs in sorted(subjects.items()):
        if len(subs) >= 2:   # JOBS.md:943 as the policy cites it: a key of one subject has no group
            groups.append({"groupId": hid("eig1", "test-engineer.synthetic-group", [ns, v]),
                           "family": "G", "namespace": ns, "value": v, "subjects": usort(subs)})

    def endpoint(kind, k):
        if kind == "MENTION":
            return keymap[k]
        return works[k]

    def cand_id(kind, a, b):
        # MatchCandidateId grammar (mc1:<32 hex>, Ids.scala:403-408); test-local preimage
        return hid("mc1", "test-engineer.synthetic-candidate", [kind, a, b])

    def canonical(a, b):
        return (a, b) if u8(a) < u8(b) else (b, a)

    files = {}          # (entry index, path) -> lines
    pairs = []
    raw = [(d if isinstance(d, dict) else {"pair": [d[0], d[1]], "outcome": d[2]})
           for d in spec.get("decisions", [])]
    for wd in spec.get("workDecisions", []):
        raw.append({"pair": [wd[0], wd[1]], "outcome": wd[2], "kind": "WORK"})
    kind_tok = {"MENTION": MM, "WORK": WW, "AUTHOR_MENTION_RESEARCHER": MR}
    built = []          # the records built so far, so that a later record can cite them
    for d in raw:
        kind = kind_tok.get(d.get("kind", "MENTION"), d.get("kind"))
        if kind == MR:
            left = keymap[d["pair"][0]]
            if d["pair"][1] in ("X", "Y"):
                right = "orcid:" + orcid_value(d["pair"][1])
            else:
                right = researcher_id_openalex(d["pair"][1])
            cid = cand_id("AUTHOR_MENTION_RESEARCHER", left, right)
            if d.get("reversed"):
                left, right = right, left
        else:
            ck = CAND_KIND_OF.get(kind, "MENTION")
            a = endpoint(ck, d["pair"][0]) if d["pair"][0] in keymap or ck == "WORK" \
                else "mnt1:" + "e" * 32
            b = endpoint(ck, d["pair"][1])
            left, right = canonical(a, b)
            cid = cand_id(ck, left, right)
            if (ck, left, right) not in pairs and not d.get("noCandidate"):
                pairs.append((ck, left, right))
            if d.get("reversed"):
                left, right = right, left
        # s3.1: inputDigest is 64 lowercase hex. Records that A14 forced to one md2 ID are
        # re-formed under the A15 formula (s9 #3) by giving them one inputDigest (same pair, same
        # policy, so one md2 ID; different outcome, so different bytes: X-12).
        dtext = ("syn-force:" + d["forceId"]) if "forceId" in d else d.get(
            "digest", "syn-input:" + d["outcome"])
        digest = input_digest(dtext)
        policy = d.get("policy", DECISION_POLICY)
        if kind == MR and d.get("structural"):
            # s3.1 MENTION_RESEARCHER members (s11 (v)): null matchPath and candidateId, cited
            # accepted decisions, anchor observations, the rung 2 tokens
            rec = new_record(kind, left, right, d["outcome"], None, None, policy, digest,
                             d.get("run", RUN_IDS["decision"]))
            rec["citedDecisionIds"] = []          # filled from the records built before it
            rec["_cite"] = True
            rec["anchorObservationIds"] = []      # filled after the observations are built
            rec["rulesFired"] = list(RUNG2)
            rec["_anchorFor"] = d.get("anchor", d["pair"][1])
        else:
            # pair kinds; and the A14-era MENTION_RESEARCHER input records (adv-e5c, x14, rc6),
            # which keep their A14 members (matchPath and candidateId set): s3.1 refuses them (X-7)
            rec = new_record(kind, left, right, d["outcome"],
                             d.get("matchPath", DEFAULT_MATCH_PATH),
                             d["candidateIdOverride"] if "candidateIdOverride" in d else cid,
                             policy, digest, d.get("run", RUN_IDS["decision"]))
        for k, v in sorted(d.get("set", {}).items()):
            rec[k] = copy.deepcopy(v)              # a member stated by the input (s11 (x), (ae))
        if d.get("omitMatchPath"):
            del rec["matchPath"]          # s3.1: every member is required, so it does not decode
        for k in d.get("drop", []):
            del rec[k]
        rec["_d"] = d
        rec["_where"] = (d.get("entry", 0), d.get("file", DECISION_FILE))
        built.append(rec)
    done = []
    for rec in built:
        d = rec.pop("_d")
        where = rec.pop("_where")
        if rec.pop("_cite", False) and "citedDecisionIds" not in d.get("set", {}):
            rec["citedDecisionIds"] = usort(x["decisionId"] for x in done
                                            if x.get("subjectKind") == MM
                                            and x.get("outcome") == "ACCEPTED")
        done.append(rec)
        if "_anchorFor" in rec:
            a = rec.pop("_anchorFor")
            rec["anchorObservationIds"] = usort(o["observationId"] for o in obs
                                                if o["namespace"] == NS_OA and o["value"] == a)
        if "decisionIdOverride" in d:
            rec["decisionId"] = d["decisionIdOverride"]    # s11 (u), (w''') : an ID in another
        elif all(is_str(rec.get(k)) for k in ("subjectKind", "leftId", "rightId", "dblpSnapshot",
                                               "openalexSnapshot", "decisionPolicyVersion",
                                               "inputDigest")):
            rec["decisionId"] = md2_of_record(rec)         # form, or not the s9 #3 function
        elif "decisionId" in rec and rec["decisionId"] is None:
            rec["decisionId"] = hid("md2", MD2_TAG, ["incomplete"])
        form = d.get("form", "canonical")
        if form == "canonical":
            text = encode_record(rec).decode("utf-8", "surrogatepass")
        elif form == "noncanonical":
            text = noncanonical_text(rec)
        elif form == "reordered":
            # every member present, compact, but two members swapped (s11 (ae): not canonical)
            keys = [k for k in MD2_MEMBERS if k in rec]
            keys[0], keys[1] = keys[1], keys[0]
            text = json.dumps(dict((k, rec[k]) for k in keys), separators=(",", ":"),
                              ensure_ascii=False)
        elif form == "undecodable":
            text = encode_record(rec).decode("utf-8")[:-1]          # truncated JSON
        elif form == "invalid-utf8":
            text = {"hex": (encode_record(rec)[:-1] + b"\xff}").hex()}
        else:
            raise ValueError(form)
        if "escape" in d:
            # s11 (ae), s9 #6: a JSON escape written into the line's text (for example an escaped
            # lone surrogate, or an escaped spelling of a valid value)
            old, new = d["escape"]
            if old not in text:
                raise ValueError("escape target not in line")
            text = text.replace(old, new, 1)
        where = (d.get("entry", 0), d.get("file", DECISION_FILE))
        for _ in range(1 + d.get("repeat", 0)):
            files.setdefault(where, []).append(text)
    for ent, path, extra in spec.get("extraLines", []):
        files.setdefault((ent, path), []).extend(extra)
    omit = set()
    for a, b in spec.get("omitCandidates", []):
        omit.add(("MENTION",) + canonical(keymap[a], keymap[b]))
    candidates = []
    for p in pairs:
        if p not in omit:
            candidates.append({"candidateId": cand_id(*p), "subjectKind": p[0],
                               "leftId": p[1], "rightId": p[2]})
    for c in spec.get("extraCandidates", []):
        kind, a, b = (c[0], c[1], c[2]) if len(c) == 3 else ("MENTION", c[0], c[1])
        l, r = canonical(endpoint(kind, a), endpoint(kind, b))
        candidates.append({"candidateId": cand_id(kind, l, r), "subjectKind": kind,
                           "leftId": l, "rightId": r})
    covered = set()
    for c in candidates:
        if c["subjectKind"] == "MENTION":
            covered.update([c["leftId"], c["rightId"]])
    counters = {"SIDES_MENTION": len(mentions),
                j06_counter("NO_CROSS_SOURCE_PARTNER"):
                    sum(1 for m in mentions if m["mentionId"] not in covered),
                j06_counter("OVER_CAP"): 0, j06_counter("ALL_PARTNERS_WITHHELD"): 0,
                "PARTNERS_WITH_WITHHELD": 0, "NOT_NORMALIZED_ORCID": 0,
                "NOT_NORMALIZED_OPENALEX_AUTHOR": 0}
    for k, v in spec.get("counters", {}).items():
        if v is None:
            counters.pop(k, None)   # not recorded at all
        else:
            counters[k] = v
    # slots: baseline, then the legacy configuration keys, then explicit patches
    lc = spec.get("config", {})
    n_entries = max([1] + [k[0] + 1 for k in files])
    ids = lc.get("decisionRunIds")
    if ids is None:
        ids = [RUN_IDS["decision"]] + [run_id("de%d" % i) for i in range(1, n_entries)]
    slots = build_slots()
    base_entry = slots["decision"][0]
    entries = []
    for i, rid in enumerate(ids):
        fl = sorted(((p, v) for (ent, p), v in files.items() if ent == i), key=lambda x: u8(x[0]))
        if not fl:
            fl = [(DECISION_FILE, [])]
        e = copy.deepcopy(base_entry)
        e["runId"] = rid
        e["dir"] = run_dir_path("decision", rid)
        e["dc"]["runId"] = rid
        e["outcome"] = default_outcome(rid, e["snapshot"])
        e["dc"]["files"] = [{"path": p, "sha256From": p} for p, _ in fl]
        e["tree"] = dict((p, {"state": "regular", "fileKey": "fk:" + rid + "/" + p, "lines": v})
                         for p, v in fl)
        rc = lc.get("recordedCandidateRunIds")
        if rc is not None and i < len(rc):
            e["dc"]["candidate"]["runId"] = rc[i]
        entries.append(e)
    slots["decision"] = entries
    if lc.get("decisionRunBound") is False:
        slots["decision"] = []
    if lc.get("candidateRunBound") is False:
        slots["candidate"] = []
    if lc.get("upstreamsMatchFieldByField") is False:
        for c in slots["candidate"]:
            c["upstreams"]["DBLP_EXTRACT"]["snapshot"] = "SYNTHETIC-OTHER-SNAPSHOT"
    if "identifierRejectedRecords" in lc:
        slots["identifier"][0]["rejectedRecords"] = lc["identifierRejectedRecords"]
    for name, cls in sorted(lc.get("evidenceClasses", {}).items()):
        set_class(slots, {"dblp": "j01", "openalex": "j02"}.get(name, name), cls)
    config = default_config()
    for k in ("options",):
        if k in lc:
            config[k] = lc[k]
    # s2.2 ACC, s11 X-9 (A15b RC-98, RC-115): the accepted set of policy SHA-256 values pinned in
    # modules/hadoop. The authoring key policyStatus ACCEPTED is the hypothesis "ACC holds exactly
    # this file's SHA-256" (the accepted bytes, order 574); DRAFT presents the pinned DRAFT bytes
    # with ACC empty (draft_of). A vector may state ACC directly.
    status = lc.get("policyStatus", "ACCEPTED")
    acc = [sha_form(POLICY_SHA256)] if status == "ACCEPTED" else []
    if "acc" in lc:
        acc = list(lc["acc"])
    if "maxClusterMembers" in lc:
        # legacy authoring value -> its JSON token as written: an int is its digits, a string is
        # a JSON string token (quotes included)
        v = lc["maxClusterMembers"]
        config["maxClusterMembers"] = str(v) if isinstance(v, int) else json.dumps(v)
    if "maxClusterMembersToken" in lc:
        config["maxClusterMembers"] = lc["maxClusterMembersToken"]
    config["outsideInputs"] = list(lc.get("forbiddenInputs", []))
    # RID and GB (s2.2, A15b RC-98): the resolution run's own RunId, a parameter of the runner, and
    # the decision-run gate's declared byte bound; neither is read from OUT
    run = {"config": config, "acc": acc,
           "resolution": {"runId": RESOLUTION_RUN_ID, "gateByteBound": GB},
           "slots": slots, "mentions": mentions, "works": work_lines,
           "observations": obs, "groups": groups, "candidates": candidates,
           "counters": counters}
    for ent, path in spec.get("unlisted", []):
        dcu = slots["decision"][ent]["dc"]
        dcu["files"] = [f for f in dcu["files"] if f["path"] != path]
    apply_patch(run, spec.get("patch", []))
    resolve_shas(run)
    wire_dc(run)
    if status == "DRAFT" and "acc" not in lc:
        run[P_KEY] = draft_policy_sha()      # order 574: the DRAFT state reads the DRAFT bytes
    return run, keymap, works


# ---------------------------------------------------------------- rules (derived from the policy)

DEFAULT_RULES = {
    "c1": True, "c2": True, "c3": True, "c4": True, "c5": True, "c6": True, "c7": True,
    "c8": True,
    "c6_ge": False, "c7_all_components": False, "c7_orcid_in_force": False,
    "c8_compare_empty": False, "c8_read_openalex": False,
    "d4_later_wins": False, "d3_count_repeats": True,
    "rung1_orcid": False, "rung3_scc1": False, "unresolved_blocks": False,
    "group_always_null": False, "obs_first_only": False,
    # s7.3 (A2 pass, R4 and R5): source-row histograms and breakdown completeness
    "hist_per_source": False, "breakdown_all_only": False, "breakdown_omit_zero": False,
    # s11 X-13 and the refusal-listing rule (A2 pass, R1 and R2)
    "x13": True, "x13_accepted_only": False, "x13_dblp_only": False, "x13_any_kind": False,
    "refusal_first_only": False, "refusal_lexical_order": False, "x3_skip_on_x5": False,
    "x1_zero_runs": False,
    # s11 and s2 (A3 pass, record 112): RC-1 X-1 scope, RC-3 run of origin, RC-4, RC-6
    "x1_scope_all": False, "x1_scope_reviewer": False, "x1_scope_keep": "", "x1_scope_drop": "",
    "source_from_provenance": False, "x7_provenance": True, "x11_all_kinds": False,
    # A4-A12 (records 117-162): RC-9 .. RC-44. Each non-default value is a deliberately wrong
    # reading of the pinned text, used only by the mutation checks of selftest.
    "s2_evaluate_records": False,      # RC-11: S2/S3 also evaluate the record rules (former A-13)
    "x2_in_s1": False,                 # RC-11: the alternative not adopted (X-2 listed in S1)
    "slot_first_entry": False,         # RC-9: a slot of two entries binds its first
    "ignore_gate": False,              # RC-9: a run its gate refuses still binds
    "compare_skip": "",                # RC-9/RC-23: one field left out of field-by-field
    "compare_identifier_policy": False,  # RC-23: compare the identifier run's policy version
    "j_policy_from_manifest": False,   # RC-23 (F2): own label from the run manifest
    "label_from_cc": False,            # RC-35: Cc SOURCE_NORMALIZE fallback for an unlabelled J02
    "label_include_undecodable": False,  # RC-24: an undecodable line contributes its label
    "label_any": False,                # RC-24: a single label outside the role's accepted set
    "x1_distinct_runs": False,         # RC-12: X-1 counts distinct runs, not entries
    "x1_dc_version_only": False,       # RC-12/RC-21: versions from the completion only
    "x1_records_only": False,          # RC-12/RC-21: versions from the records only
    "x1_read_tree": False,             # RC-21: X-1 reads unlisted files of the tree
    "x1_require_sha": False,           # RC-21: X-1 reads only files of their listed SHA-256
    "x1_reads_noncanonical": False,    # RC-26: X-1 reads a non-canonical decision line
    "x3_by_candidate_id": False,       # RC-13: a record cites the candidate its candidateId names
    "x5_work_universe_from_mentions": False,  # RC-14: work universe includes mention workIds
    "x5_any_works_line": False,        # RC-43: an undecodable works line is in the work universe
    "x6_forbidden_kind_in_slot": False,  # RC-15: a forbidden-kind run in a slot also raises X-6
    "x7_source_type": True,            # RC-16 (NIT 3): sourceType equals the run of origin
    "x7_slot_per_run": False,          # RC-16: duplicate slots checked inside each run only
    "x7_decision_lines": True,         # RC-16/RC-26: a decision line that is not a record
    "x7_identifier_lines": True,       # RC-29: every J03 and J04 line decoded
    "x7_works_per_mention": True,      # RC-40: exactly one decoding works line per mention workId
    "x8_any_difference": False,        # RC-17: two different REAL classes also raise X-8
    "x8_skip_decision": False,         # RC-30: the decision run's class is not read
    "x9_set_compare": False,           # RC-18: options compared as a set (repeats pass)
    "x9_int_lenient": False,           # RC-18: maxClusterMembers "1024" accepted
    "x13_first_origin": False,         # RC-19: an endpoint in both J01 and J02 takes J01's source
    "dc_ignore_entry_ids": False,      # RC-22: Dc may name another RunId or snapshot
    "ignore_listed_sha": False,        # RC-22: a listed file of another SHA-256 still binds
    "absent_ok": False,                # RC-22: an absent listed file does not unbind
    "path_rule_off": False,            # RC-36: no segment and listed-once checks
    "follow_links": False,             # RC-41: a symbolic link inside the tree is followed
    "identity_off": False,             # RC-42: two present paths of one file allowed
    "insecure_dir_ok": False,          # RC-44 (i): no SecureDirectoryStream still reads strictly
    "nonregular_absent": False,        # RC-44 (ii): a non-regular first read makes the file absent
    "second_read_skip": False,         # RC-44 (iv): status and identity from the first read only
    "year_null": False,                # RC-39: the authorship year is never copied
    # A13 (record 176, RC-45..RC-56). Each value below is the pinned reading; a flipped value is a
    # deliberately wrong reading used by the mutation checks and the negative controls.
    "open_fail_absent": False,         # RC-53 (iii): a failed open makes the file absent (A12 form)
    "segment_nondir_absent": False,    # RC-53 (ii): a non-directory segment is absent, not strict
    "segment_open_fail_absent": False,  # RC-53 (ii): a failed segment open makes the file absent
    "channel_fail_absent": False,      # RC-53 (v): a failed channel read makes the file absent
    "rundir_only_with_files": False,   # RC-52: run directory opened only when Dc lists a file
    "hex_case_insensitive": False,     # RC-55: upper- or mixed-case hex accepted
    "bare_hex_ok": False,              # RC-55: a bare 64-hex digest accepted
    "dc_hash_form_off": False,         # RC-55: a Dc SHA-256 member in another form keeps Dc strict
    "x9_numeric_value": False,         # RC-56 (1): any token of numeric value 1024 accepted
    "count_lenient": False,            # RC-56 (2): a counter of integral value in another form
    "x14": True,                       # RC-48: X-14 (ACCEPTED with matchPath LLM_ADJUDICATED)
    "x14_any_outcome": False,          # RC-48: X-14 on every outcome
    "x14_mention_only": False,         # RC-48: X-14 on MENTION-MENTION records only
    "t11": True,                       # RC-46: T-11 checked
    "t12": True,                       # RC-49: T-12 checked
    "split_items": True,               # RC-47: ORCID_SPLIT_ACROSS_RESEARCHERS review items
    # A14 (record 209, RC-57..RC-65). Each value below is the pinned reading; a flipped value is a
    # deliberately wrong reading used by the mutation checks and the negative controls.
    "t12_year_only": False,            # RC-57: T-12 checks only the year of existing lines (A13)
    "t13": True,                       # RC-58: T-13 checked
    "completion_open_fifo": False,     # RC-59: a FIFO at the completion's name is opened (blocks)
    "completion_by_path": False,       # RC-59: the completion is read by path (follows a link,
                                       # opens a FIFO, makes no attribute read)
    "completion_symlink_absent": False,  # RC-59: a link at the completion's name is absent
    "completion_before_rundir": False,   # RC-59: an absent completion is found before step (i)
    "header_counter_verbatim": False,  # RC-61: a header-only counter in another form copied as is
    "matchpath_any_string": False,     # RC-63: any string decodes as matchPath
    "md2_id_unchecked": False,         # RC-64: no dedicated MatchDecisionV2Id check
    "md2_prefix_only": False,          # RC-64: only the `md2:` prefix is checked
    "self_pair_decodes": False,        # RC-65: a self-pair decodes (then X-3/X-11/X-13 apply)
    # A15 / A15b (records 228, 243; RC-68..RC-120). Each value is the pinned reading; a flipped
    # value is a deliberately wrong reading (mutation checks and the CONTROLS negative controls).
    "dc_extra_member_ok": False,       # RC-90: a Dc member outside the exact set is admitted
    "outcome_read_skipped": False,     # RC-89: the decision run's outcome is not read
    "byte_bound_off": False,           # RC-80/RC-94: no byte bound is applied to a channel read
    "path_nul_ok": False,              # RC-79: a NUL in a listed path's segment is admitted
    "path_own_name_ok": False,         # RC-79: the path decision-run-completion.json is admitted
    "path_surrogate_ok": False,        # RC-95: a lone surrogate in a Dc string is admitted
    "mr_matchpath_any": False,         # RC-68: a MENTION_RESEARCHER line with a non-null matchPath
                                       # (or candidateId) decodes
    "md2_formula_unchecked": False,    # RC-70: a grammatical md2 that is not the formula decodes
    "record_strings_unchecked": False,   # RC-100/RC-95: lone surrogates and non-token snapshots
    "x15": True,                       # RC-75: X-15 evaluated
    "x15_on_computed": False,          # RC-108: X-15 decided on the computed rows, not recomputed
    "t10_full": True,                  # RC-77: T-10 recomputes every member of every derived record
    "t14": True,                       # RC-77: T-14 checked
    "t14_completion": True,            # RC-106: T-14 checks the completion's own members
    "t14_lenient_cells": False,        # RC-105: a count-table cell compared as text (a JSON number
                                       # 3 then equals the string "3")
    "t12_provenance": True,            # RC-76: T-12 checks confidence and provenance
    "t13_provenance": True,            # RC-73: T-13 checks the item's provenance
    # A15c / A15d (records 249, 259; RC-121..RC-142). Each value is the pinned reading; a flipped
    # value is a deliberately wrong reading (mutation checks and the CONTROLS negative controls).
    "encoder_refusal_x10": False,      # RC-126/RC-132: a completion encoder refusal while every
                                       # invariant holds is listed as X-10 (not an operational stop)
    "encoder_suppresses_x10": False,   # RC-132: the encoder is asked before the invariants, so an
                                       # encoder refusal hides a failing invariant (X-10)
    "encoder_suppresses_x15": False,   # RC-132: the encoder is asked before X-15
    "copy_trusts_own_dc": False,       # RC-133: the copy pass copies what its own read of Dc lists,
                                       # verified against its own Dc, and does not compare the
                                       # completion bytes with the gate pass's
    "copy_stop_refuses": False,        # RC-124/RC-133: a copy-pass stop is reported as a refusal
                                       # (X-2) instead of an operational stop
    "list_sorted_distinct": False,     # RC-141: rulesFired, reasonCodes, features must be sorted
                                       # and distinct
    "feature_value_any": False,        # RC-141: a CandidateFeature value may be any JSON number
    "a14_form": False,                 # the A14-annotation audit reading only (RC-122, RC-123,
                                       # RC-139); never a control and never a vector expectation
    # A16 / A16b (records 364, 369; RC-150..RC-177). Each value is the pinned reading; a flipped
    # value is a deliberately wrong reading (the CONTROLS negative controls).
    "run_path_unchecked": False,       # RC-150 (D1): a slot run directory is not checked, so a
                                       # relative or dot-segment one is gated and listed
    "cfg_missing_member_readable": False,  # RC-151 (D2): a missing or added CFG member is read as
                                       # if absent or ignored, so X-6/X-9 decide it
    "cfg_nesting_unbounded": False,    # RC-152/RC-176 (D2): no 64-level nesting limit
    "rundir_preread_off": False,       # RC-154 (D3): no run-directory pre-read, so a run directory
                                       # that is a link to a FIFO is opened and the open blocks
    "outcome_r9_off": False,           # RC-159 (D7) (1): NOT_STAGED with resolutionPublished true
                                       # decodes
    "outcome_r10_off": False,          # RC-159 (D7) (2): a repeated jobs[].job decodes
    "outcome_q1_refuses": False,       # Q-1 option (b), not adopted: STAGED_NOT_COMMITTED with
                                       # resolutionPublished true refused
    # order 422 (5A-TE-19; records 412, 418, 421): the frozen provenance-v1 validator and a mention
    # line that does not decode
    "provenance_lenient": False,       # the pre-5A-TE-19 provenance_ok: no source-or-pointer, no
                                       # distinctness, no version requirement
    "mention_decodes_flag_only": False,  # only the `decodes` flag decides a mention line
    "t3_source_split_scalar": False,   # record 415 refused reading: T-3 wants the scalar N/A
    # order 432 (5A-TE-20; record 428 A/D): T-1, T-6, T-8 and T-9 read researchers from the
    # membership rows only
    "t_reads_researcher_rows": False,  # refused reading: they iterate the researcher-v1 rows
    # order 479 (5A-TE-22; A17, A17b, A17c; human order 453 s1). Each value is the pinned reading;
    # a flipped value is a deliberately wrong reading (the CONTROLS negative controls).
    "x3_duplicates_collapse": False,  # record 380 choice 4 refused: candidate lines of one kind
                                       # and pair collapse into one (the last line's ID), which a
                                       # record can cite
    "t9_group_winner": False,         # record 380 choice 2 refused: of two or more family-G
                                       # groups for one anchor value, one (the last) is selected
    "t9_no_rightid": False,           # record 433 W-e6 refused: T-9 does not check a decision's
                                       # rightId
    "dc_outcome_jobs_repeat_ok": False,  # Q-3 refused: a decision-run outcome whose jobs repeat a
                                       # job value reads strictly
    "t6_distinct_members": False,     # W-e2 refused: T-6 counts distinct member mentionIds
    "t7_ignores_duplicates": False,   # W-e3 refused: T-7 compares the set of row mentionIds, so a
                                       # duplicate row passes
    # order 489 (5A-TE-23; A17d, record 486 F-1)
    "grp_counts_lines": False,        # s2.2 GRP refused: groups for an anchor value are counted
                                       # as lines, so a byte-identical repeated line is two groups
}

# Negative controls (order 245): `selftest --control NAME` / `--check --control NAME` run the
# whole gate with DEFAULT_RULES[NAME] flipped; each must make the gate exit 1.
CONTROLS = ["x15", "t14_completion", "outcome_read_skipped", "dc_extra_member_ok",
            "t14_lenient_cells", "mr_matchpath_any", "t10_full", "md2_formula_unchecked",
            # order 263 (A15c/A15d): D-3, the copy pass and the s3.1 list rule
            "encoder_refusal_x10", "encoder_suppresses_x10", "encoder_suppresses_x15",
            "copy_trusts_own_dc", "copy_stop_refuses", "list_sorted_distinct",
            # order 408 (A16/A16b): run paths, CFG, the run-directory pre-read, the outcome codec
            "run_path_unchecked", "cfg_missing_member_readable", "cfg_nesting_unbounded",
            "rundir_preread_off", "outcome_r9_off", "outcome_r10_off", "outcome_q1_refuses",
            # order 422 (5A-TE-19)
            "provenance_lenient", "mention_decodes_flag_only", "t3_source_split_scalar",
            # order 432 (5A-TE-20)
            "t_reads_researcher_rows",
            # order 479 (5A-TE-22: A17, A17b, A17c)
            "x3_duplicates_collapse", "t9_group_winner", "t9_no_rightid",
            "dc_outcome_jobs_repeat_ok", "t6_distinct_members", "t7_ignores_duplicates",
            # order 489 (5A-TE-23: A17d)
            "grp_counts_lines"]


def endpoint_source(kind, ident, msrc):
    """The source of a decision endpoint: a mention's run of origin (s2, RC-3); a work by its ID
    form. An endpoint with no single bound mention line has no source (RC-7, RC-19)."""
    if kind == "MENTION":
        return msrc.get(ident)
    if ident.startswith("dblp:"):
        return "DBLP"
    if ident.startswith("openalex:"):
        return "OPENALEX"
    return None


# s11 refusal listing: when X-1 holds (S1) exactly X-1, X-6 and X-9 are evaluated. Tags split the
# parts of X-5 and X-7 so that each part can be mutated and reported.
X1_SCOPE = ("X-1", "X-6", "X-9")
X1_SCOPE_REVIEWER = ("X-1", "X-2", "X-5o", "X-6", "X-7s", "X-7p", "X-8", "X-9")   # record 112 RC-1


def path_ok(p):
    """s2.1 listed-path rule: a non-empty relative path with no empty, '.' or '..' segment."""
    return isinstance(p, str) and p != "" and all(s not in ("", ".", "..") for s in p.split("/"))


def listed_path_lexical(p, own_name, R):
    """s2.1 listed-path rule, lexical part (A15 RC-79, A15b RC-95): as decoded from JSON, a
    well-formed non-empty string, no empty, '.' or '..' segment, no NUL in a segment, and not the
    completion's own name. None when it passes, else the reason."""
    if not is_str(p):
        return "path not a string"
    if not well_formed(p) and not R["path_surrogate_ok"]:
        return "path holds a lone surrogate"
    if not R["path_rule_off"] and not path_ok(p):
        return "listed path with an empty, '.' or '..' segment"
    if "\x00" in p and not R["path_nul_ok"]:
        return "a segment holds U+0000"
    if p == own_name and not R["path_own_name_ok"]:
        return "the path is the completion's own name"
    return None


def run_dir_ok(v):
    """s7.6 `runDir` lexical pin (record 239 A.9), also for Dc's runDir members: starts with '/',
    no U+0000, well-formed."""
    return is_str(v) and v.startswith("/") and "\x00" not in v and well_formed(v)


# s2.2 CFG "When the configuration cannot be read" (A16 RC-151..RC-153, A16b RC-176) and s1 B-2
# "Run paths" (A16 RC-150): both are operational stops decided after the configuration is read and
# before the gate pass, so no run is opened, no gate is called, no input is read and no rule is
# evaluated or listed, whatever else the input holds (s11 'Operational stops'). The model's config
# members stand for CFG's: options = identityOptions, outsideInputs = otherInputs,
# maxClusterMembers (its JSON token as written; may be absent); a slot entry's dir, runId and
# snapshot are CFG's runDir, runId and snapshot (A-40). The stop labels are test-local (A-35).
CFG_STOP = "CONFIG_UNREADABLE"
RUN_PATH_STOP = "UNSAFE_RUN_PATH"
CFG_MEMBERS = ["maxClusterMembers", "options", "outsideInputs"]
CFG_REQUIRED = ["options", "outsideInputs"]          # maxClusterMembers may be absent (item (3))
NESTING_LIMIT = 64                                  # item (6); part of the label (A16 RC-152)


def nesting(v):
    """s2.2 CFG item (6) as A16b states it (RC-176): a scalar is 1 level, an empty array or object
    is 1 level, and a non-empty array or object is one level more than its deepest element."""
    if isinstance(v, (list, dict)):
        kids = list(v.values()) if isinstance(v, dict) else v
        return 1 if not kids else 1 + max(nesting(k) for k in kids)
    return 1


def strings_well_formed(v):
    """Every JSON string in v, member names included, is well-formed UTF-16 (CFG item (1))."""
    if isinstance(v, str):
        return well_formed(v)
    if isinstance(v, list):
        return all(strings_well_formed(x) for x in v)
    if isinstance(v, dict):
        return all(well_formed(k) and strings_well_formed(x) for k, x in v.items())
    return True


def cfg_unreadable(run, R):
    """The reason CFG cannot be read under items (1)-(6) of s2.2 CFG, or None. Item (2)
    (schemaVersion) and the byte-level part of item (1) are not modelled: every presented
    configuration here is strict UTF-8 and strict JSON with the right schemaVersion."""
    cfg = run["config"]
    lenient = R["cfg_missing_member_readable"]
    for k in CFG_REQUIRED:
        if k not in cfg and not lenient:
            return "item (3): top-level member %s missing" % k
    for k in cfg:
        if k not in CFG_MEMBERS and not lenient:
            return "item (3): top-level member %s not named by the contract" % k
    for k in CFG_REQUIRED:
        if k in cfg and not isinstance(cfg[k], list):
            return "item (4): %s is not an array" % k
    for s in SLOTS:
        if not isinstance(run["slots"].get(s), list):
            return "item (4): slot %s is not an array" % s
        for e in run["slots"][s]:
            for m in ("dir", "runId", "snapshot"):
                if not is_str(e.get(m)):
                    return "item (5): a %s entry has no string %s" % (s, m)
            if not all(well_formed(e[m]) for m in ("dir", "runId", "snapshot")):
                return "item (1): a %s entry holds an ill-formed string" % s
    kept = [x for k in CFG_REQUIRED for x in cfg.get(k, [])]
    if "maxClusterMembers" in cfg:
        try:
            kept.append(json.loads(cfg["maxClusterMembers"]))
        except (TypeError, ValueError):
            pass
    if not all(strings_well_formed(x) for x in kept):
        return "item (1): an ill-formed string"
    if not R["cfg_nesting_unbounded"] and any(nesting(x) > NESTING_LIMIT for x in kept):
        return "item (6): a kept value nested more than %d levels" % NESTING_LIMIT
    return None


def run_path_problem(p):
    """B-2 'Run paths' (A16 RC-150): the run directory parses as a path of the local file system
    (a POSIX default file system, s2.1 'Supported input' (a): no U+0000), is absolute (starts with
    '/') and has no '.' or '..' segment. None when it meets the rule."""
    if "\x00" in p:
        return "does not parse as a local path (U+0000)"
    if not p.startswith("/"):
        return "not absolute"
    if any(seg in (".", "..") for seg in p.split("/")):
        return "a '.' or '..' segment"
    return None


def pre_gate_stop(run, R):
    """The operational stop decided after CFG is read and before the gate pass, or None: first a
    configuration that cannot be read (s2.2 CFG), then a slot run directory that breaks B-2 'Run
    paths' (s11 'Operational stops': 'A configuration that cannot be read, and a slot run directory
    that breaks B-2's run-path rule, stop the run ... before the gate pass')."""
    if cfg_unreadable(run, R) is not None:
        return CFG_STOP
    if R["run_path_unchecked"]:
        return None
    for s in SLOTS:
        for e in run["slots"][s]:
            if run_path_problem(e["dir"]) is not None:
                return RUN_PATH_STOP
    return None


DC_TOP = ["schemaVersion", "runId", "snapshot", "decisionPolicyVersion", "evidenceClass", "files",
          "candidate", "upstreams", "records", "producer", "jobs"]
DC_FILE = ["path", "sha256", "bytes"]
DC_CAND = ["runId", "snapshot", "blockingPolicyVersion", "featureSetVersion", "evidenceClass",
           "completionSha256", "runDir"]
DC_ROLE = ["role", "runId", "snapshot", "evidenceClass", "completionSha256", "runDir"]
DC_ROLES = ["DBLP_EXTRACT", "IDENTIFIER", "SOURCE_NORMALIZE"]        # sorted under UnsignedUtf8


def dc_codec_problem(dc, R):
    """The decision-run-completion-v1 codec's lexical checks (s2.1 item 1; A.3): exactly the member
    set at every level with its types, well-formed strings, the schemaVersion, the producer
    MatchDecisionJob, the hash forms and the lexical listed-path rule. None when Dc reads strictly
    under the codec, else the reason. The codec opens nothing (no file-system check here)."""
    def members(obj, want):
        if not isinstance(obj, dict):
            return False
        if R["dc_extra_member_ok"]:
            return set(want) <= set(obj)          # negative control: an added member admitted
        return set(obj) == set(want)

    def sha(v):
        return R["dc_hash_form_off"] or hash_form_ok(v, R)

    if not members(dc, DC_TOP):
        return "top-level member set is not exactly that of s2.1"
    if not well_formed(dc) and not R["path_surrogate_ok"]:
        return "a string member holds a lone surrogate"
    if dc["schemaVersion"] != DC_SCHEMA or dc["producer"] != DJ_PRODUCER:
        return "schemaVersion or producer"
    if not (is_run_id(dc["runId"]) and is_token(dc["snapshot"])
            and is_version_label(dc["decisionPolicyVersion"]) and is_token(dc["evidenceClass"])
            and is_count(dc["records"]) and isinstance(dc["jobs"], list)):
        return "a top-level member of another type"
    if not isinstance(dc["files"], list):
        return "files is not a list"
    paths = []
    for f in dc["files"]:
        if not members(f, DC_FILE):
            return "a listed file's member set"
        if not sha(f["sha256"]):
            return "a SHA-256 member not in the s2.1 form"
        if not is_count(f["bytes"]):
            return "a listed file's bytes is not a count"
        why = listed_path_lexical(f["path"], DC_NAME, R)
        if why:
            return why
        paths.append(f["path"])
    if not R["path_rule_off"] and len(set(paths)) != len(paths):
        return "a path listed twice"
    c = dc["candidate"]
    if not members(c, DC_CAND):
        return "candidate entry member set"
    if not (is_run_id(c["runId"]) and is_token(c["snapshot"])
            and is_version_label(c["blockingPolicyVersion"])
            and is_version_label(c["featureSetVersion"]) and is_token(c["evidenceClass"])
            and sha(c["completionSha256"]) and run_dir_ok(c["runDir"])):
        return "candidate entry member of another type or form"
    ups = dc["upstreams"]
    if not isinstance(ups, list) or [u.get("role") if isinstance(u, dict) else None
                                     for u in ups] != DC_ROLES:
        return "upstreams are not the three role entries sorted by role"
    for u in ups:
        want = DC_ROLE + (["policyVersion"] if u["role"] != "IDENTIFIER" else [])
        if not members(u, want):
            return "role entry %s member set" % u["role"]
        if not (is_run_id(u["runId"]) and is_token(u["snapshot"]) and is_token(u["evidenceClass"])
                and sha(u["completionSha256"]) and run_dir_ok(u["runDir"])
                and ("policyVersion" not in want or is_version_label(u["policyVersion"]))):
            return "role entry %s member of another type or form" % u["role"]
    return None


OUTCOME_NOT_STRICT = ["missing", "symlink", "directory", "fifo", "other", "first-read-error",
                      "null-filekey", "open-fails", "second-read-fails", "second-read-missing",
                      "second-read-not-regular", "second-read-symlink",
                      "second-read-null-filekey", "second-read-differs", "channel-read-fails"]


def outcome_problem(o, dc, R):
    """s2.1 outcome read (o) (A15b RC-89): rows (o) of the classification table, then the outcome
    rule (it reads strictly, names Dc's runId and snapshot, and records a succeeded run whose
    completion is committed and published). The outcome is never absent: a missing file is not
    strict. None when accepted, else the reason."""
    if o is None:
        return "no run-outcome.json (an outcome is never absent)"
    st = o.get("state", "regular")
    if st in OUTCOME_NOT_STRICT:
        return "outcome state %s" % st
    if st != "regular":
        raise ValueError(st)
    if over_bound(o.get("channelBytes"), R):
        return "outcome channel passed the byte bound"
    if not o.get("decodes", True):
        return "outcome does not read strictly"
    # s7.6 'A repeated job name makes an outcome invalid' (A17 Q-3, A17c): J10's outcome rule
    # requires, as part of reading the outcome strictly, that no two `jobs` elements share a `job`
    # value; the bytes then fail the outcome rule (row (o)). `jobs` absent = J10's one job.
    names = o.get("jobs", [DC_JOB])
    if len(set(names)) != len(names) and not R["dc_outcome_jobs_repeat_ok"]:
        return "outcome jobs repeat a job value (Q-3)"
    if o.get("runId", dc["runId"]) != dc["runId"] or o.get("snapshot", dc["snapshot"]) \
            != dc["snapshot"]:
        return "outcome names another run or snapshot"
    for k, v in sorted(OUTCOME_ACCEPTED.items()):
        if o.get(k) != v:
            return "outcome %s is %r" % (k, o.get(k))
    return None


def over_bound(n, R):
    """s2.1 'Byte bound': a channel read that passes GB stops (a channel of exactly GB bytes is
    read). An abstract length, `channelBytes`, stands for a file this reference does not create."""
    return n is not None and not R["byte_bound_off"] and n > GB


def read_dc(e, R):
    """s2.1, s2.2 Dc(e) and DL(e) for one decision-slot entry, by the s2.1 mechanism (abstract).

    Returns strict (Dc present and reads strictly), the per-listed-file status (present / absent),
    the DL lines (of present listed files, whatever their SHA-256), and whether every listed file
    is present with its listed SHA-256 (B-2 item 1). `completion` is the completion's own result
    under the A14 order: not-strict when step (i) fails (the completion is then not read), else
    the first (c) row that applies (absent, not-strict or present); `blocked` is set only by the
    mutations that open a FIFO (no result: the open blocks, PE-13, PE-17)."""
    res = {"strict": False, "why": "", "status": [], "lines": [], "allPresentShaOk": False,
           "completion": "not-strict", "outcome": "not-read"}
    dc = e.get("dc")
    st = "missing" if dc is None else e.get("dcState", "regular")
    rundir_ok = e.get("runDir", "secure") == "secure" or R["insecure_dir_ok"] or (
        R["rundir_only_with_files"] and dc is not None and not dc.get("files"))
    if e.get("runDir") == "not-directory" and R["rundir_preread_off"]:
        # mutation: no run-directory pre-read (A16 RC-154, D3), so step (i) opens a run directory
        # that is a link to a FIFO with no writer, and the open blocks (PE-18)
        res["blocked"] = True
        res["why"] = "the run directory, a link to a FIFO, was opened: the open blocks (PE-18)"
        return res
    if R["completion_before_rundir"] and st in COMPLETION_ABSENT:
        # mutation: the A13 order, in which an absent completion was found before step (i)
        res["completion"] = "absent"
        res["why"] = "completion absent"
        return res
    # (i) (A14 RC-59): for every decision-slot entry, before its completion is read, the run
    # directory is opened; otherwise the completion is not read and does not read strictly. Since
    # A16 (RC-154) step (i) first makes the run-directory pre-read: 'not-directory' is a run
    # directory that the pre-read finds not to be a directory after following any link; it is
    # never opened and is not strict by row (i), as 'no-open' and 'not-secure' are
    if not rundir_ok:
        res["why"] = "run directory does not open or gives no SecureDirectoryStream"
        return res
    # (c) completion read (A14 RC-59), relative to the run-directory handle, before any open
    if R["completion_by_path"]:
        # mutation: a read by path follows a link, opens a FIFO and makes no attribute read
        if st == "symlink" or st in ("null-filekey",) or st in COMPLETION_SECOND_READ_NOT_STRICT:
            st = "regular" if dc is not None else "missing"
    if st == "fifo" and (R["completion_open_fifo"] or R["completion_by_path"]):
        res["blocked"] = True
        res["why"] = "a FIFO at the completion's name was opened: the open blocks (PE-13, PE-17)"
        return res
    if R["completion_symlink_absent"] and st == "symlink":
        st = "missing"
    if st in COMPLETION_ABSENT:
        res["completion"] = "absent"
        res["why"] = "completion absent (first read: no file of that name)"
        return res
    if st in COMPLETION_NOT_STRICT:
        res["why"] = "completion read (c): %s, not strict" % st
        return res
    if st not in COMPLETION_PRESENT:
        raise ValueError(st)
    # (c) channel read under the gate's byte bound (s2.1 'Byte bound', A15 RC-80, A15b RC-94): a
    # channel that passes the bound stops and is not strict, never absent
    if over_bound(e.get("dcChannelBytes"), R):
        res["why"] = "completion read (c): channel passed the byte bound, not strict"
        return res
    res["completion"] = "present"
    # the decision-run-completion-v1 codec: lexical checks only (s2.1 'Lexical codec checks', item
    # 1; A15 RC-78, A15b RC-90, RC-95)
    if e.get("dcBytesNotJson"):
        res["why"] = "completion bytes are not strict JSON (codec)"
        return res
    why = dc_codec_problem(dc, R)
    if why:
        res["why"] = "codec: " + why
        return res
    # (o) outcome read (A15b RC-89): only when the completion reads strictly under its codec
    if not R["outcome_read_skipped"]:
        why = outcome_problem(e.get("outcome"), dc, R)
        if why:
            res["outcome"] = "not-strict"
            res["why"] = "outcome read (o): " + why
            return res
        res["outcome"] = "accepted"
    paths = [f["path"] for f in dc["files"]]
    # (i) (A13 RC-52, A14 RC-59) was applied above, before the completion read, for every entry
    keys = {}
    nodes = []
    for f in dc["files"]:
        node = e["tree"].get(f["path"], {"state": "missing"})
        st = node["state"]
        # s2.1 classification table (A13 RC-53): the state is the first row that applies
        if st in PRESENT_STATES:
            status = "present"
            if over_bound(node.get("channelBytes"), R):
                status = "undetermined"            # (v) byte bound: not strict, never absent
        elif st in ABSENT_STATES:
            status = "absent"
            if R["follow_links"] and st in ("symlink", "segment-symlink") \
                    and e["tree"].get(node.get("target"), {}).get("state") == "regular":
                node = e["tree"][node["target"]]
                status = "present"
        elif st in NOT_STRICT_STATES:
            status = "undetermined"
            if R["nonregular_absent"] and st in FIRST_READ_NOT_STRICT:
                status = "absent"
            if R["second_read_skip"] and st in SECOND_READ_NOT_STRICT:
                status = "present"
            if R["open_fail_absent"] and st in OPEN_NOT_STRICT:
                status = "absent"
            if R["segment_nondir_absent"] and st in ("segment-regular", "segment-fifo",
                                                     "segment-other"):
                status = "absent"
            if R["segment_open_fail_absent"] and st == "segment-open-fails":
                status = "absent"
            if R["channel_fail_absent"] and st in CHANNEL_NOT_STRICT:
                status = "absent"
        else:
            raise ValueError(st)
        if status == "undetermined":
            res["why"] = "listed file %s: status and identity not determined (%s)" % (f["path"],
                                                                                    st)
            return res
        if status == "present":
            k = node.get("fileKey")
            if k in keys and not R["identity_off"]:
                res["why"] = "two listed paths name one file (%s, %s)" % (keys[k], f["path"])
                return res
            keys[k] = f["path"]
        nodes.append((f, status, node))
    res["strict"] = True
    ok = True
    for f, status, node in nodes:
        res["status"].append(status)
        if status == "present":
            b = file_bytes(node)
            sha_ok = digest_eq(sha_form(sha256hex(b)), f["sha256"], R)
            if sha_ok or not R["x1_require_sha"]:
                res["lines"].extend(split_lines(b))
            ok &= sha_ok or R["ignore_listed_sha"]
        else:
            ok &= R["absent_ok"]
    if R["x1_read_tree"]:
        listed = set(paths)
        for p in sorted(e["tree"], key=u8):
            if p not in listed and e["tree"][p]["state"] == "regular":
                res["lines"].extend(split_lines(file_bytes(e["tree"][p])))
    res["allPresentShaOk"] = ok
    return res


def digest_eq(a, b, R):
    """s2.1 'Hash forms' (A13 RC-55): an own value computed from bytes is written as `sha256:` +
    64 lowercase hex before it is compared; a value in any other form is not equal to any value.
    (Replaces the A12 reading 'compared as the digests they denote, whatever their written form'.)"""
    if not hash_form_ok(a, R) or not hash_form_ok(b, R):
        return False
    norm = []
    for v in (a, b):
        if len(v) == 64:
            v = SHA_PREFIX + v              # bare_hex_ok mutation only
        norm.append(v[:7] + v[7:].lower() if R.get("hex_case_insensitive") else v)
    return norm[0] == norm[1]


def observed_label(run, origin, R):
    """s2.1 observed label of J01 or J02 (None = no own policy value)."""
    labels = set()
    n_works = 0
    for w in run["works"]:
        if w["runOfOrigin"] != origin:
            continue
        dec_ok = w.get("decodes", True)
        if dec_ok:
            n_works += 1
        if dec_ok or R["label_include_undecodable"]:
            labels.add(w["provenance"]["policyVersion"])
            labels.update(w["authorPolicyVersions"])
    for m in run["mentions"]:
        if m["runOfOrigin"] == origin and (mention_decodes(m, R)
                                             or R["label_include_undecodable"]):
            labels.add(m["provenance"]["policyVersion"])
    accepted = J01_ACCEPTED if origin == "J01" else J02_ACCEPTED
    if n_works >= 1 and len(labels) == 1 and (next(iter(labels)) in accepted or R["label_any"]):
        return next(iter(labels))
    return None


def own_policy(run, slot, r, cand, R):
    if R["j_policy_from_manifest"]:
        return r.get("manifestPolicyVersion")
    v = observed_label(run, ORIGIN_OF_SLOT[slot], R)
    if v is None and R["label_from_cc"] and slot == "j02" and cand is not None:
        v = cand["upstreams"].get("SOURCE_NORMALIZE", {}).get("policyVersion")
    return v


def fields_equal(own, rec_map, names, R):
    """B-2 'field by field': each own value equals the recorded value; an own value that cannot be
    read and a recorded entry or member that is absent are not equal."""
    if rec_map is None:
        return False
    for own_name, rec_name in names:
        if own_name == R["compare_skip"]:
            continue
        a = own.get(own_name)
        if rec_name not in rec_map or a is None:
            return False
        b = rec_map[rec_name]
        if own_name == "completionSha256":
            if not digest_eq(a, b, R):
                return False
        elif a != b:
            return False
    return True


def one_entry(slots, slot, R):
    es = slots.get(slot, [])
    if len(es) == 1:
        return es[0]
    if R["slot_first_entry"] and es:
        return es[0]
    return None


def binding(run, x1, dres, R):
    """B-2: the five runs, each bound or unbound (decision -> candidate -> the three upstreams)."""
    slots = run["slots"]
    b = dict((s, False) for s in SLOTS)
    dents = slots["decision"]
    if len(dents) == 1 and not x1:
        e, d = dents[0], dres[0]
        names_ok = d["strict"] and (R["dc_ignore_entry_ids"] or (
            e["dc"]["runId"] == e["runId"] and e["dc"]["snapshot"] == e["snapshot"]))
        b["decision"] = d["strict"] and names_ok and d["allPresentShaOk"]
    dc = dents[0]["dc"] if b["decision"] else None
    cand = one_entry(slots, "candidate", R)
    # s2.1 'Hash forms' (A13 RC-55): openCandidate reads the Cc recorded runCompletionSha256 values
    # strictly and refuses any other form, so the candidate run is then unbound
    cc_forms_ok = cand is not None and all(
        hash_form_ok(u.get("runCompletionSha256"), R) for u in cand["upstreams"].values()
        if "runCompletionSha256" in u)
    if b["decision"] and cand is not None and ((cand["gateOpens"] and cc_forms_ok)
                                               or R["ignore_gate"]):
        b["candidate"] = fields_equal(
            cand, dc.get("candidate"),
            [("runId", "runId"), ("snapshot", "snapshot"),
             ("blockingPolicyVersion", "blockingPolicyVersion"),
             ("featureSetVersion", "featureSetVersion"), ("evidenceClass", "evidenceClass"),
             ("completionSha256", "completionSha256")], R)
    for slot in ("identifier", "j01", "j02"):
        r = one_entry(slots, slot, R)
        if not b["candidate"] or r is None or not (r["gateOpens"] or R["ignore_gate"]):
            continue
        # s2.2 'Numeric forms' (2) (A13 RC-56): openIdentifier reads rejectedRecords strictly, so an
        # identifier completion carrying it in another form is refused and the run is unbound
        if slot == "identifier" and not count_ok(r.get("rejectedRecords", 0), R) \
                and not R["ignore_gate"]:
            continue
        role = ROLE_OF[slot]
        own = dict(r)
        names_cc = [("runId", "runId"), ("snapshot", "snapshot"), ("evidenceClass", "evidenceClass"),
                    ("completionSha256", "runCompletionSha256")]
        names_dc = [("runId", "runId"), ("snapshot", "snapshot"), ("evidenceClass", "evidenceClass"),
                    ("completionSha256", "completionSha256")]
        if slot != "identifier":
            own["policyVersion"] = own_policy(run, slot, r, cand, R)
            names_cc.append(("policyVersion", "policyVersion"))
            names_dc.append(("policyVersion", "policyVersion"))
        elif R["compare_identifier_policy"]:
            own["policyVersion"] = IDENTIFIER_LABEL
            names_cc.append(("policyVersion", "policyVersion"))
        b[slot] = fields_equal(own, cand["upstreams"].get(role), names_cc, R) and \
            fields_equal(own, dc_role(dc, role), names_dc, R)
    return b


def record_rules(run, lines, records, R, out):
    """The S4 rules X-3, X-4, X-5, X-7, X-11, X-12 and X-13 (s11 'Per record', s2.2 read sets)."""
    mlines = [m for m in run["mentions"] if mention_decodes(m, R)]
    mids = set(m["mentionId"] for m in mlines)
    origins = {}
    for m in mlines:
        origins.setdefault(m["mentionId"], set()).add(m["runOfOrigin"])
    msrc = {}
    for m in mlines:
        if len(origins[m["mentionId"]]) == 1:
            msrc[m["mentionId"]] = mention_source(m, R)
        elif R["x13_first_origin"]:
            msrc[m["mentionId"]] = "DBLP"
    wids = set(w["workId"] for w in run["works"] if w.get("decodes", True)
               or R["x5_any_works_line"])
    if R["x5_work_universe_from_mentions"]:
        wids |= set(w["workId"] for w in run["works"]) | set(m["workId"] for m in mlines)
    # s11 X-3 (A17, record 380 choice 4, the literal reading; A17b record 467 (c)): the published
    # candidate lines PC reads, per kind and canonical pair, byte-identical lines counted apart; a
    # record cites a candidate only when it is the unique line of its kind and pair
    cands = {}
    cand_ids = {}
    for c in run["candidates"]:
        cands.setdefault((c["subjectKind"], c["leftId"], c["rightId"]), []).append(
            c["candidateId"])
        cand_ids[c["candidateId"]] = (c["subjectKind"], c["leftId"], c["rightId"])

    def unique_candidate(key_):
        ids_ = cands.get(key_, [])
        if R["x3_duplicates_collapse"]:
            return ids_[-1] if ids_ else None     # the refused pre-A17 reading
        return ids_[0] if len(ids_) == 1 else None
    cited = set()
    for d in records:
        kind, l, r = d["subjectKind"], d["leftId"], d["rightId"]
        universe = mids if kind == MM else (wids if kind == WW else None)
        known = universe is not None and l in universe and r in universe
        if not known:
            out.add("X-5d")
        if (kind in PAIR_KINDS or R["x11_all_kinds"]) and u8(l) >= u8(r):
            out.add("X-11")
        key = (CAND_KIND_OF.get(kind, kind),) + ((l, r) if u8(l) < u8(r) else (r, l))
        if R["x3_by_candidate_id"]:
            if d["candidateId"] in cand_ids:
                cited.add(cand_ids[d["candidateId"]])
            elif known or not R["x3_skip_on_x5"]:
                out.add("X-3")
        else:
            uc = unique_candidate(key)
            if uc is not None:
                cited.add(key)
            if (known or not R["x3_skip_on_x5"]) and (uc is None or uc != d["candidateId"]):
                out.add("X-3")
        if R["x13"] and known and (kind == MM or (R["x13_any_kind"] and kind == WW)):
            ck = CAND_KIND_OF[kind]
            sl, sr = endpoint_source(ck, l, msrc), endpoint_source(ck, r, msrc)
            if sl is not None and sl == sr \
                    and (d["outcome"] == "ACCEPTED" or not R["x13_accepted_only"]) \
                    and (sl == "DBLP" or not R["x13_dblp_only"]):
                out.add("X-13")
        # X-14 (A13 RC-48): a decision record of any kind, ACCEPTED with matchPath LLM_ADJUDICATED
        # (s2.2 read set: DR outcome and matchPath only)
        if R["x14"] and d["matchPath"] == "LLM_ADJUDICATED" \
                and (d["outcome"] == "ACCEPTED" or R["x14_any_outcome"]) \
                and (kind == MM or not R["x14_mention_only"]):
            out.add("X-14")
    for key in cands:
        if key not in cited:
            out.add("X-4")
    for o in run["observations"]:
        if o.get("decodes", True) and o["namespace"] in (NS_ORCID, NS_OA) \
                and o["subjectMentionId"] not in mids:
            out.add("X-5o")
    seen = {}
    for d in records:
        b = encode_record(d)
        if d["decisionId"] in seen and seen[d["decisionId"]] != b:
            out.add("X-12")
        seen.setdefault(d["decisionId"], b)
    # X-7 (s2.2 X-7 row; s11 X-7)
    if R["x7_decision_lines"] and any(decision_record(b, R=R) is None for b in lines):
        out.add("X-7d")
    if any(not mention_decodes(m, R) for m in run["mentions"]):
        out.add("X-7m")
    if any(not w.get("decodes", True) for w in run["works"]):
        out.add("X-7l")
    if R["x7_identifier_lines"] and any(not x.get("decodes", True)
                                        for x in run["observations"] + run["groups"]):
        out.add("X-7l")
    slot_seen = set()
    for m in mlines:
        s = (m["workId"], m["position"]) + ((m["runOfOrigin"],) if R["x7_slot_per_run"] else ())
        if s in slot_seen:
            out.add("X-7s")
        slot_seen.add(s)
        srcs = m.get("provenance", {}).get("sources", [])
        if R["x7_provenance"] and len(srcs) != 1:
            out.add("X-7p")
        if R["x7_source_type"] and len(srcs) == 1 \
                and srcs[0].get("sourceType") != SOURCE_OF_RUN[m["runOfOrigin"]]:
            out.add("X-7t")
        if R["x7_works_per_mention"]:
            n = sum(1 for w in run["works"] if w.get("decodes", True)
                    and w["runOfOrigin"] == m["runOfOrigin"] and w["workId"] == m["workId"])
            if n != 1:
                out.add("X-7w")


def x8_holds(run, R):
    """X-8 over the own evidence classes of s2.1 (decision run: Dc evidenceClass)."""
    s = run["slots"]
    cl = [s[x][0]["evidenceClass"] for x in ("candidate", "identifier", "j01", "j02") if s[x]]
    if not R["x8_skip_decision"] and s["decision"] and s["decision"][0].get("dc"):
        cl.append(s["decision"][0]["dc"]["evidenceClass"])
    if R["x8_any_difference"] and len(set(cl)) > 1:
        return True
    return "SYNTHETIC" in cl and any(c != "SYNTHETIC" for c in cl)


def evaluate(run, R=None):
    """s11: the binding state (S1-S4, evaluation scope) and the refusal listing decided before
    computation (X-10 is decided after it, in derive)."""
    if R is None:
        R = DEFAULT_RULES
    cfg = run["config"]
    slots = run["slots"]
    out = set()
    dents = slots["decision"]
    dres = [read_dc(e, R) for e in dents]
    if any(d.get("blocked") for d in dres):
        # mutations only: an implementation that opens a FIFO completion hangs and decides nothing
        return {"state": "BLOCKED", "refusals": [], "bound": None, "records": [], "blocked": True,
                "dcReads": [{"strict": d["strict"], "why": d["why"], "status": d["status"],
                             "completion": d["completion"]} for d in dres]}
    # X-1 (s2.2 X-1 row): entries; each strict Dc's version and its decision records' versions
    versions = set()
    for e, d in zip(dents, dres):
        if not d["strict"]:
            continue
        if not R["x1_records_only"]:
            versions.add(e["dc"]["decisionPolicyVersion"])
        if not R["x1_dc_version_only"]:
            for b in d["lines"]:
                rec = decision_record(b, R["x1_reads_noncanonical"], R)
                if rec is not None:
                    versions.add(rec["decisionPolicyVersion"])
    n_entries = len(set(e["runId"] for e in dents)) if R["x1_distinct_runs"] else len(dents)
    x1 = n_entries >= 2 or len(versions) >= 2 or (R["x1_zero_runs"] and n_entries == 0)
    if x1:
        out.add("X-1")
    b = binding(run, x1, dres, R)
    all_bound = all(b.values())
    rr = slots["identifier"][0].get("rejectedRecords", 0) if all_bound else 0
    rejected = all_bound and count_ok(rr, R) and float(token_text(rr) if isinstance(rr, dict)
                                                       else rr) > 0
    state = "S1" if x1 else ("S2" if not all_bound else ("S3" if rejected else "S4"))
    if not all_bound or rejected:
        out.add("X-2")
    if cfg.get("outsideInputs"):
        out.add("X-6")
    if R["x6_forbidden_kind_in_slot"] and any(r.get("forbiddenKind") for s in SLOTS
                                              for r in slots[s]):
        out.add("X-6")
    # X-9, s2.2 'Numeric forms' (1) (A13 RC-56): maxClusterMembers is 1024 only as the JSON integer
    # token `1024`, the four ASCII bytes as written
    mcm = cfg.get("maxClusterMembers")       # absent: X-9 (s2.2 CFG, A16 RC-151)
    int_ok = mcm == MAX_TOKEN or (R["x9_int_lenient"] and mcm == json.dumps(MAX_TOKEN))
    if R["x9_numeric_value"] and not int_ok:
        try:
            v = json.loads(mcm)
            int_ok = not isinstance(v, (bool, str)) and v == MAX_CLUSTER_MEMBERS
        except (TypeError, ValueError):
            pass
    opts = cfg.get("options", [])           # absent only under cfg_missing_member_readable
    opts_ok = (sorted(set(opts)) == sorted(OPTIONS_IN_FORCE)) if R["x9_set_compare"] else (
        sorted(opts) == sorted(OPTIONS_IN_FORCE) and len(opts) == len(OPTIONS_IN_FORCE))
    # X-9 (A15b RC-115): P's SHA-256 is not in ACC (a machine check; the Status row is never read)
    if not accepts(run) or not opts_ok or not int_ok:
        out.add("X-9")
    records = []
    full_s1 = state == "S1" and bool(R["x1_scope_all"] or R["x1_scope_reviewer"]
                                     or R["x1_scope_keep"] or R["x1_scope_drop"])
    if state == "S4" or full_s1 or (state in ("S2", "S3") and R["s2_evaluate_records"]):
        lines = []
        if state == "S4":
            lines = dres[0]["lines"]
        else:
            # mutations only: what a scope-free implementation would read from the presented runs
            for d in dres:
                lines = lines + d["lines"]
        records = [r for r in (decision_record(x, R=R) for x in lines) if r is not None]
        tags = set()
        record_rules(run, lines, records, R, tags)
        if state != "S4" and not full_s1 and not b["candidate"]:
            tags.discard("X-3")      # D-5 needs a bound candidate run even under A-13
            tags.discard("X-4")
        out |= tags
        if x8_holds(run, R):
            out.add("X-8")
    if state == "S1":
        if full_s1:
            if not R["x1_scope_all"]:
                scope = set(X1_SCOPE_REVIEWER if R["x1_scope_reviewer"] else X1_SCOPE)
                if R["x1_scope_keep"]:
                    scope.add(R["x1_scope_keep"])
                scope.discard(R["x1_scope_drop"])
                out = set(t for t in out if t in scope)
        else:
            out = set(t for t in out if t in X1_SCOPE or (R["x2_in_s1"] and t == "X-2"))
    elif state in ("S2", "S3") and not R["s2_evaluate_records"]:
        out = set(t for t in out if t in ("X-1", "X-2", "X-6", "X-9"))
    ids = set(t[:3] if t[:3] in ("X-5", "X-7") and len(t) == 4 else t for t in out)
    listed = sorted(ids) if R["refusal_lexical_order"] else sorted(ids, key=lambda x: int(x[2:]))
    listed = listed[:1] if R["refusal_first_only"] else listed
    return {"state": state, "refusals": listed, "bound": b, "records": records,
            "dcReads": [{"strict": d["strict"], "why": d["why"], "status": d["status"],
                         "completion": d["completion"]} for d in dres]}


def pre_refusals(run, R=None):
    return evaluate(run, R)["refusals"]


def compute_core(run, records, R):
    """s3-s6 over the decision records of the bound decision run (S4, nothing refused)."""
    cfg = run["config"]
    # the token is `1024` here, unless a mutation (x9_int_lenient, x9_numeric_value) let another
    # token of that value through
    maxm = int(json.loads(cfg["maxClusterMembers"]))
    # internal working copy: `source` here is the run of origin (s2, RC-3), never a line field;
    # B-3 is the decoding mention lines of the bound J01 and J02 runs
    ments = {m["mentionId"]: dict(m, source=mention_source(m, R)) for m in run["mentions"]
             if mention_decodes(m, R)}
    mids = usort(ments)
    # s3 D-3, D-4 (D-6 handled by X-12 before this point)
    by_key = {}
    for rec in records:
        by_key.setdefault((rec["subjectKind"], rec["leftId"], rec["rightId"]), []).append(rec)
    eff = {}
    collapsed = 0
    disagreeing = 0
    for key in sorted(by_key, key=lambda k: (u8(k[0]), u8(k[1]), u8(k[2]))):
        recs = by_key[key]
        ids = usort(r["decisionId"] for r in recs)
        outs = set(r["outcome"] for r in recs)
        if len(outs) == 1:
            outcome, origin = recs[0]["outcome"], "RECORDS"
            collapsed += (len(recs) - 1) if R["d3_count_repeats"] else (len(ids) - 1)
        elif R["d4_later_wins"]:
            outcome, origin = recs[-1]["outcome"], "RECORDS"
        else:
            outcome, origin = "CONFLICT", "DUPLICATE_DISAGREES"
            disagreeing += 1
        eff[key] = {"subjectKind": key[0], "leftId": key[1], "rightId": key[2],
                    "outcome": outcome, "citedDecisionIds": ids, "origin": origin}
    meff = {k: v for k, v in eff.items() if k[0] == MM}
    incident = {m: [] for m in mids}
    for k in meff:
        incident[k[1]].append(k)
        incident[k[2]].append(k)
    covered = set()
    for c in run["candidates"]:
        if c["subjectKind"] == "MENTION":
            covered.update([c["leftId"], c["rightId"]])
    # s4.1, s4.2 graph and exact transitive closure
    parent = {m: m for m in mids}

    def find(x):
        while parent[x] != x:
            parent[x] = parent[parent[x]]
            x = parent[x]
        return x

    for k, v in meff.items():
        if v["outcome"] == "ACCEPTED":
            ra, rb = find(k[1]), find(k[2])
            if ra != rb:
                parent[ra] = rb
    groups_of = {}
    for m in mids:
        groups_of.setdefault(find(m), []).append(m)
    comps = sorted((usort(v) for v in groups_of.values()), key=lambda c: u8(c[0]))
    comp_of = {}
    for i, c in enumerate(comps):
        for m in c:
            comp_of[m] = i
    vals = {}   # (mention, ns) -> set of normalized values
    obs_lines = [o for o in run["observations"] if o.get("decodes", True)]
    for o in obs_lines:
        if o["subjectMentionId"] in ments and o["namespace"] in (NS_ORCID, NS_OA):
            vals.setdefault((o["subjectMentionId"], o["namespace"]), set()).add(o["value"])

    def cvals(members, ns):
        s = set()
        for m in members:
            s |= vals.get((m, ns), set())
        return s

    info = []
    for i, members in enumerate(comps):
        mset = set(members)
        ci = {"index": i, "members": members, "size": len(members),
              "digest": component_digest(members) if len(members) >= 2 else None,
              "fired": {}, "status": None}
        internal = [k for k in meff if k[1] in mset and k[2] in mset]
        ci["edges"] = [k for k in internal if meff[k]["outcome"] == "ACCEPTED"]
        ci["acceptedIds"] = usort(x for k in ci["edges"] for x in meff[k]["citedDecisionIds"])
        ci["internalUnresolved"] = any(meff[k]["outcome"] == "UNRESOLVED" for k in internal)
        if len(members) >= 2:
            f = ci["fired"]
            rej = usort(x for k in internal if meff[k]["outcome"] == "REJECTED"
                        for x in meff[k]["citedDecisionIds"])
            if rej and R["c1"]:
                f["C-1"] = rej
            con_keys = [k for k in internal if meff[k]["outcome"] == "CONFLICT"]
            if R["unresolved_blocks"]:
                con_keys += [k for k in internal if meff[k]["outcome"] == "UNRESOLVED"]
            con = usort(x for k in con_keys for x in meff[k]["citedDecisionIds"])
            if con and R["c2"]:
                f["C-2"] = con
            by_work = {}
            for m in members:
                by_work.setdefault(ments[m]["workId"], set()).add(ments[m]["position"])
            shared = [[w, sorted(by_work[w])] for w in usort(by_work)
                      if sum(1 for m in members if ments[m]["workId"] == w) >= 2]
            if shared and R["c3"]:
                f["C-3"] = shared
            n_orcid = len(cvals(members, NS_ORCID))
            if n_orcid >= 2 and R["c4"]:
                f["C-4"] = [NS_ORCID, dec(n_orcid)]
            n_oa = len(cvals(members, NS_OA))
            if n_oa >= 2 and R["c5"]:
                f["C-5"] = [NS_OA, dec(n_oa)]
            over = len(members) >= maxm if R["c6_ge"] else len(members) > maxm
            if over and R["c6"]:
                f["C-6"] = [dec(len(members)), dec(maxm)]
            sfx = set()
            for m in members:
                ml = ments[m]
                if ml["source"] != "DBLP" and not R["c8_read_openalex"]:
                    continue
                s = ml.get("homonymSuffix")
                if s is None or s == "":
                    if R["c8_compare_empty"]:
                        sfx.add("")
                    continue
                sfx.add(s)
            if len(sfx) >= 2 and R["c8"]:
                f["C-8"] = ["homonymSuffix", dec(len(sfx))]
        info.append(ci)
    multi = [ci for ci in info if ci["size"] >= 2]
    m0 = [ci for ci in multi if not ci["fired"]]
    scope = multi if R["c7_all_components"] else m0
    in_force = [NS_OA] + ([NS_ORCID] if R["c7_orcid_in_force"] else [])
    c7 = {}
    for ci in scope:
        entries = []
        for ns in usort(in_force):
            mine = cvals(ci["members"], ns)
            others = usort(o["digest"] for o in scope
                           if o is not ci and mine & cvals(o["members"], ns))
            if others:
                entries.append([ns, others])
        if entries and R["c7"]:
            c7[ci["index"]] = entries
    for idx, entries in c7.items():
        info[idx]["fired"]["C-7"] = entries
    # s2.2 GRP and s7.5 (A17d): a group is its group ID, counted as distinct IDs (group_counts).
    # When two or more groups carry one anchor value (s11 (ao), taken as given) this producer
    # selects no group and picks no winner (record 486 F-3; human order 453 s1): it writes null,
    # which is no more the recomputation than any group ID (s7.4 T-9). derive() stores nothing
    # derived from that output: the text states X-10 for every producer output and pins no
    # failing set. The wrong reading t9_group_winner selects the last line's group instead.
    groups = {(g["namespace"], g["value"]): g["groupId"] for g in run["groups"]
              if g.get("family", "G") == "G" and g.get("decodes", True)}
    n_groups_p = group_counts(run, R)
    for key_ in list(groups):
        if n_groups_p.get(key_, 0) >= 2 and not R["t9_group_winner"]:
            del groups[key_]
    for ci in multi:
        if ci["fired"]:
            ci["status"] = "BLOCKED"
            continue
        oa = cvals(ci["members"], NS_OA)
        orc = cvals(ci["members"], NS_ORCID)
        anchor = None
        if R["rung1_orcid"] and len(orc) == 1:
            v = next(iter(orc))
            ci.update(status="MINTED", rid="orcid:" + v, rules=list(RUNG1_INACTIVE))
            anchor = (NS_ORCID, v)
        elif len(oa) == 1:
            v = next(iter(oa))
            ci.update(status="MINTED", rid=researcher_id_openalex(v), rules=list(RUNG2))
            anchor = (NS_OA, v)
        elif R["rung3_scc1"]:
            ci.update(status="MINTED", rid="scc1:" + ci["digest"][:32], rules=list(RUNG3_INACTIVE))
        else:
            ci["status"] = "UNANCHORED"
        if ci["status"] == "MINTED":
            ci["anchor"] = anchor
            if anchor:
                q = usort(o["observationId"] for o in obs_lines
                          if o["subjectMentionId"] in set(ci["members"])
                          and o["namespace"] == anchor[0] and o["value"] == anchor[1])
                ci["obs"] = q[:1] if R["obs_first_only"] else q
                ci["group"] = None if R["group_always_null"] else groups.get(anchor)
            else:
                ci["obs"], ci["group"] = [], None
            ci["orcids"] = orc
    # s6.1 partition, first matching class wins
    cls = {}
    for m in mids:
        ci = info[comp_of[m]]
        if ci["size"] >= 2:
            if ci["status"] == "MINTED":
                cls[m] = ("MAPPED", [])
            elif ci["status"] == "BLOCKED":
                cls[m] = ("CONFLICT", usort("COMPONENT_CONTRADICTION(%s)" % c
                                            for c in ci["fired"]))
            else:
                cls[m] = ("UNRESOLVED", ["UNANCHORED_COMPONENT"])
            continue
        inc = [meff[k] for k in incident[m]]
        cons = [e for e in inc if e["outcome"] == "CONFLICT"]
        if cons:
            toks = set()
            for e in cons:
                toks.add("DUPLICATE_DISAGREES" if e["origin"] == "DUPLICATE_DISAGREES"
                         else "PAIR_CONFLICT")
            cls[m] = ("CONFLICT", usort(toks))
        elif any(e["outcome"] == "UNRESOLVED" for e in inc):
            cls[m] = ("UNRESOLVED", ["DECISION_UNRESOLVED"])
        elif m in covered:
            cls[m] = ("COVERED_ALL_REJECTED", [])
        else:
            cls[m] = ("UNCOVERED", [UNCOVERED_MARKER])
    return {"ments": ments, "mids": mids, "eff": eff, "meff": meff, "incident": incident,
            "covered": covered, "info": info, "comp_of": comp_of, "cls": cls, "vals": vals,
            "collapsed": collapsed, "disagreeing": disagreeing}


def out_provenance(run, sources=None, pointer=None):
    """s7.6 'Output provenance' (A15 RC-76, A15b RC-109; A.10): producer PRD, runId RID,
    policyVersion this label, model/prompt/textHash null; `sources` the mention line's one entry
    (mention-level artifacts) or empty; `sourcesPointer` null or the bare researcher ID, item ID
    or RID; the nested schemaVersion `provenance-v1` first (A.10, record 301 W-4)."""
    return {"schemaVersion": PROV_SCHEMA, "producer": PRD,
            "sources": copy.deepcopy(sources or []), "sourcesPointer": pointer,
            "runId": run["resolution"]["runId"], "policyVersion": LABEL, "modelVersion": None,
            "promptVersion": None, "textHash": None}


def mention_sources(line):
    """The mention line's provenance.sources, copied as decoded (X-7 guarantees one entry)."""
    return list(line.get("provenance", {}).get("sources", []))


def fact_record(check, f):
    """s4.4 'Record members' (record 239 D-4): one fact per fired check, from the internal fact
    form of compute_core; every count and position a JSON number, not a string."""
    if check in ("C-1", "C-2"):
        return {"check": check, "decisionIds": list(f)}
    if check == "C-3":
        return {"check": check, "works": [{"workId": w, "positions": [int(x) for x in ps]}
                                          for w, ps in f]}
    if check in ("C-4", "C-5"):
        return {"check": check, "namespace": f[0], "distinctValues": int(f[1])}
    if check == "C-6":
        return {"check": check, "memberCount": int(f[0]), "maxClusterMembers": int(f[1])}
    if check == "C-7":
        return {"check": check, "entries": [{"namespace": ns, "componentDigests": list(ds)}
                                            for ns, ds in f]}
    if check == "C-8":
        return {"check": check, "field": f[0], "distinctValues": int(f[1])}
    raise ValueError(check)


def dc_own_sha(dc):
    """The decision run's own completion SHA-256 (s2.1 decision row; A-16: the stand-in bytes of
    Dc are its sorted-key JSON), in the s2.1 form."""
    return sha_form(sha256hex(canon(dc)))


def emit(run, core, R=None):
    """s6.3, s7.5, s7.6, s4.4 (A15): the records of the six artifacts, as the run computes them,
    and the resolution-run-completion-v1 value computed for them."""
    if R is None:
        R = DEFAULT_RULES
    ments, mids, info, comp_of, cls = (core["ments"], core["mids"], core["info"],
                                       core["comp_of"], core["cls"])
    meff = core["meff"]
    sl = run["slots"]
    snaps = (sl["j01"][0]["snapshot"], sl["j02"][0]["snapshot"])
    researchers = []
    for ci in info:
        if ci["status"] == "MINTED":
            names = {}
            for m in ci["members"]:
                n = ments[m]["rawName"]
                names[n] = names.get(n, 0) + 1
            top = max(names.values())
            display = usort(n for n, c in names.items() if c == top)[0]
            anchor = ci.get("anchor")
            # s7.6 'researcher-v1 rows' (A15 RC-75): exactly these members
            researchers.append({
                "schemaVersion": "researcher-v1", "researcherId": ci["rid"],
                "displayName": display, "nameVariants": usort(n for n in names if n != display),
                "externalIds": [], "identityBasis": "SOURCE_AUTHOR_KEY",
                "anchorKey": ({"source": "OPENALEX", "sourceAuthorId": anchor[1]}
                              if anchor and anchor[0] == NS_OA else None),
                "identityConfidence": None, "supersededIds": [],
                "provenance": out_provenance(run, pointer=ci["rid"])})
    researchers.sort(key=lambda r: u8(r["researcherId"]))
    membership, authorship, mapping = [], [], []
    res_map = {"MAPPED": "ACCEPTED", "CONFLICT": "CONFLICT", "UNRESOLVED": "UNRESOLVED",
               "COVERED_ALL_REJECTED": "REJECTED", "UNCOVERED": None}
    for m in mids:
        ml = ments[m]
        ci = info[comp_of[m]]
        c, reasons = cls[m]
        acc = usort(x for k in core["incident"][m] if meff[k]["outcome"] == "ACCEPTED"
                    for x in meff[k]["citedDecisionIds"])
        mapped = c == "MAPPED"
        srcs = mention_sources(ml)
        membership.append({
            "schemaVersion": "researcher-membership-v1", "mentionId": m, "workId": ml["workId"],
            "source": ml["source"], "position": ml["position"], "class": c, "reasons": reasons,
            "researcherId": ci["rid"] if mapped else None, "componentDigest": ci["digest"],
            "acceptedDecisionIds": acc,
            "blockingChecks": (sorted(ci["fired"], key=lambda x: int(x[2:]))
                               if ci["status"] == "BLOCKED" else None),
            "rulesFired": ci["rules"] if mapped else None,
            "anchorObservationIds": ci["obs"] if mapped else None,
            "anchorGroupId": ci["group"] if mapped else None,
            "provenance": out_provenance(run, sources=srcs)})
        # s6.3 (A7, RC-39): the year of the one decoding works line of the mention's run of origin
        wl = [w for w in run["works"] if w.get("decodes", True)
              and w["runOfOrigin"] == ml["runOfOrigin"] and w["workId"] == ml["workId"]]
        year = None if R.get("year_null") or len(wl) != 1 else wl[0]["year"]
        # s6.3 'One authorship-v1 line per mention' (A14 RC-57), confidence null (A15 RC-76)
        authorship.append({"schemaVersion": "authorship-v1", "mentionId": m,
                           "workId": ml["workId"], "position": ml["position"], "year": year,
                           "resolution": res_map[c],
                           "researcherId": ci["rid"] if mapped else None, "confidence": None,
                           "provenance": out_provenance(run, sources=srcs)})
        if mapped:
            # s6.3 'Its md2 ID', s3.1 MENTION_RESEARCHER (A15 RC-68, RC-70)
            rec = {"schemaVersion": MD2_SCHEMA, "decisionId": None, "subjectKind": MR,
                   "leftId": m, "rightId": ci["rid"], "outcome": "ACCEPTED", "matchPath": None,
                   "candidateId": None, "decisionPolicyVersion": LABEL,
                   "dblpSnapshot": snaps[0], "openalexSnapshot": snaps[1],
                   "inputDigest": mapping_input_digest(ci["digest"], ci["acceptedIds"],
                                                       ci["rules"], ci["obs"], ci["group"],
                                                       ci["rid"]),
                   "rulesFired": list(ci["rules"]), "reasonCodes": [], "features": [],
                   "score": None, "thresholdSetVersion": None, "adjudicationRef": None,
                   "exactGroupIds": [], "exactConflictIds": [],
                   "citedDecisionIds": list(ci["acceptedIds"]),
                   "anchorObservationIds": list(ci["obs"]), "anchorGroupId": ci["group"],
                   "provenance": out_provenance(run, sources=srcs)}
            rec["decisionId"] = md2_of_record(rec)
            mapping.append(rec)
    review = []
    for ci in info:
        if ci["status"] == "BLOCKED":
            iid = review_item_id("COMPONENT_BLOCKED", ci["digest"])
            fired = sorted(ci["fired"], key=lambda x: int(x[2:]))
            review.append({
                "schemaVersion": "review-queue-item-v1", "reviewItemId": iid,
                "kind": "COMPONENT_BLOCKED", "componentDigest": ci["digest"],
                "memberMentionIds": ci["members"], "acceptedDecisionIds": ci["acceptedIds"],
                "firedChecks": fired, "facts": [fact_record(k, ci["fired"][k]) for k in fired],
                "researcherIds": None, "orcidObservationIds": None,
                "provenance": out_provenance(run, pointer=iid)})
    review.sort(key=lambda r: u8(r["componentDigest"]))
    # s4.4 'ORCID split items' (A13 RC-47)
    split_items = []
    if R.get("split_items", True):
        carriers = {}
        for ci in info:
            if ci["status"] == "MINTED":
                for m in ci["members"]:
                    for v in core["vals"].get((m, NS_ORCID), set()):
                        carriers.setdefault(v, set()).add(ci["index"])
        for v in sorted(carriers, key=u8):
            if len(carriers[v]) < 2:
                continue
            cis = [info[i] for i in carriers[v]]
            members = set(m for ci in cis for m in ci["members"])
            rids = usort(ci["rid"] for ci in cis)
            iid = review_item_id("ORCID_SPLIT_ACROSS_RESEARCHERS", rids)
            split_items.append({
                "schemaVersion": "review-queue-item-v1", "reviewItemId": iid,
                "kind": "ORCID_SPLIT_ACROSS_RESEARCHERS", "componentDigest": None,
                "memberMentionIds": None, "acceptedDecisionIds": None, "firedChecks": None,
                "facts": None, "researcherIds": rids,
                "orcidObservationIds": usort(o["observationId"] for o in run["observations"]
                                             if o.get("decodes", True)
                                             and o["namespace"] == NS_ORCID
                                             and o["subjectMentionId"] in members
                                             and o["value"] == v),
                "provenance": out_provenance(run, pointer=iid)})
        split_items.sort(key=lambda r: [u8(x) for x in r["researcherIds"]])
    review += split_items
    effective = [{k2: v[k2] for k2 in ("subjectKind", "leftId", "rightId", "outcome",
                                       "citedDecisionIds", "origin")}
                 for _, v in sorted(core["eff"].items(),
                                    key=lambda kv: (u8(kv[0][0]), u8(kv[0][1]), u8(kv[0][2])))]
    table = make_table(run, core, membership, researchers, R)
    summary = [{"componentDigest": ci["digest"], "size": dec(ci["size"]), "status": ci["status"],
                "firedChecks": sorted(ci["fired"], key=lambda x: int(x[2:])),
                "internalUnresolved": ci["internalUnresolved"]}
               for ci in info if ci["size"] >= 2]
    summary.sort(key=lambda s: u8(s["componentDigest"]))
    out = {"membership": membership, "authorship": authorship, "mappingDecisions": mapping,
           "researchers": researchers, "reviewItems": review, "effectiveDecisions": effective,
           "components": summary, "table": table}
    out["completion"] = completion_value(run, out, table["header"]["resolution"]["evidenceClass"])
    return out


def artifact_records(out):
    """The records of each s7.6 artifact (COUNTS is the one table record)."""
    return {"AUTHORSHIPS": out["authorship"], "COUNTS": [out["table"]],
            "DERIVED_DECISIONS": out["mappingDecisions"], "MEMBERSHIP": out["membership"],
            "RESEARCHERS": out["researchers"], "REVIEW_ITEMS": out["reviewItems"]}


def standin_line(token, rec):
    """A stand-in canonical line of an emitted record (the encoders are domain-engineer's, A-30):
    encode_record for match-decision-v2, compact JSON in member order otherwise."""
    if token == "DERIVED_DECISIONS":
        return encode_record(rec)
    return json.dumps(rec, separators=(",", ":"), ensure_ascii=False).encode("utf-8",
                                                                         "surrogatepass")


def completion_value(run, out, evidence_class):
    """s7.6 resolution-run-completion-v1 (A15 RC-74, A15b RC-110), the value the run computes for
    its written, unpublished files before X-10 is decided. `files` follow hadoop-engineer's layout
    (record 237 H-3) with one reducer and the stand-in encoders; `jobs` is hadoop-engineer's and is
    modelled as the empty list (no invariant reads either, s2.2 'Closed')."""
    sl = run["slots"]
    dent = sl["decision"][0]
    dc = dent["dc"]
    cand = sl["candidate"][0]
    j01, j02, ident = sl["j01"][0], sl["j02"][0], sl["identifier"][0]
    ups = [
        {"role": "CANDIDATE", "runId": cand["runId"], "snapshot": cand["snapshot"],
         "runDir": cand["dir"], "completionSha256": cand["completionSha256"],
         "evidenceClass": cand["evidenceClass"],
         "blockingPolicyVersion": cand["blockingPolicyVersion"],
         "featureSetVersion": cand["featureSetVersion"]},
        {"role": "DBLP_EXTRACT", "runId": j01["runId"], "snapshot": j01["snapshot"],
         "runDir": j01["dir"], "completionSha256": j01["completionSha256"],
         "evidenceClass": j01["evidenceClass"],
         "policyVersion": observed_label(run, "J01", DEFAULT_RULES)},
        {"role": "DECISION", "runId": dc["runId"], "snapshot": dc["snapshot"],
         "runDir": dent["dir"], "completionSha256": dc_own_sha(dc),
         "evidenceClass": dc["evidenceClass"],
         "decisionPolicyVersion": dc["decisionPolicyVersion"]},
        {"role": "IDENTIFIER", "runId": ident["runId"], "snapshot": ident["snapshot"],
         "runDir": ident["dir"], "completionSha256": ident["completionSha256"],
         "evidenceClass": ident["evidenceClass"],
         "policyVersion": cand["upstreams"]["IDENTIFIER"].get("policyVersion")},
        {"role": "SOURCE_NORMALIZE", "runId": j02["runId"], "snapshot": j02["snapshot"],
         "runDir": j02["dir"], "completionSha256": j02["completionSha256"],
         "evidenceClass": j02["evidenceClass"],
         "policyVersion": observed_label(run, "J02", DEFAULT_RULES)}]
    recs = artifact_records(out)
    arts = []
    for tok, schema, dirn in ARTIFACTS:
        rs = recs[tok]
        files = []
        if rs:
            b = b"".join(standin_line(tok, r) + b"\n" for r in rs)
            files = [{"path": "ResearcherResolutionJob/output/%s/part-r-00000" % dirn,
                      "bytes": len(b), "sha256": sha_form(sha256hex(b))}]
        arts.append({"artifact": tok, "schemaVersion": schema, "records": len(rs),
                     "files": files})
    return {"schemaVersion": RRC_SCHEMA, "runId": run["resolution"]["runId"],
            "snapshot": dent["snapshot"], "policyVersion": LABEL,
            "policySha256": sha_form(presented_policy_sha(run)), "evidenceClass": evidence_class,
            "producer": PRD, "decisionGateByteBound": run["resolution"]["gateByteBound"],
            "jobs": [], "upstreams": ups, "artifacts": arts}


def entries(d):
    """A breakdown as the list of {token, value} entries of s7.3 'Record layout'."""
    return [{"token": k, "value": v} for k, v in d.items()]


def make_table(run, core, membership, researchers, R=None):
    """s7 researcher-count-v1 (A15 RC-105, record 239 D-5): one record, every value a JSON string."""
    if R is None:
        R = DEFAULT_RULES
    cfg = run["config"]
    cnt = run["counters"]
    info = core["info"]
    multi = [ci for ci in info if ci["size"] >= 2]
    sl = run["slots"]
    dc = sl["decision"][0]["dc"]
    cand = sl["candidate"][0]
    j01, j02, ident = sl["j01"][0], sl["j02"][0], sl["identifier"][0]
    # s7.1 (A5 RC-33, A14 RC-60, A15 RC-83): each run's own values; every completion SHA-256 and
    # this file's in the sha256: form
    ups = [
        {"role": "CANDIDATE", "runId": cand["runId"], "completionSha256": cand["completionSha256"],
         "blockingPolicyVersion": cand["blockingPolicyVersion"],
         "featureSetVersion": cand["featureSetVersion"], "evidenceClass": cand["evidenceClass"]},
        {"role": "DBLP_EXTRACT", "runId": j01["runId"], "completionSha256": j01["completionSha256"],
         "policyVersion": observed_label(run, "J01", DEFAULT_RULES),
         "evidenceClass": j01["evidenceClass"]},
        {"role": "DECISION", "runId": dc["runId"], "completionSha256": dc_own_sha(dc),
         "decisionPolicyVersion": dc["decisionPolicyVersion"], "evidenceClass": dc["evidenceClass"]},
        {"role": "IDENTIFIER", "runId": ident["runId"],
         "completionSha256": ident["completionSha256"],
         "policyVersion": cand["upstreams"]["IDENTIFIER"].get("policyVersion"),
         "evidenceClass": ident["evidenceClass"]},
        {"role": "SOURCE_NORMALIZE", "runId": j02["runId"],
         "completionSha256": j02["completionSha256"],
         "policyVersion": observed_label(run, "J02", DEFAULT_RULES),
         "evidenceClass": j02["evidenceClass"]}]
    # s7.1 'Evidence class of the table' (A15b RC-104): SYNTHETIC if any bound run is SYNTHETIC
    classes = [u["evidenceClass"] for u in ups]
    own_class = "SYNTHETIC" if "SYNTHETIC" in classes else "REAL_SAMPLE_DERIVED"
    header = {
        "snapshots": {"dblp": j01["snapshot"], "openalex": j02["snapshot"]},
        "upstreams": ups,
        "resolution": {"runId": run["resolution"]["runId"], "policyVersion": LABEL,
                       "policySha256": sha_form(presented_policy_sha(run)),
                       "evidenceClass": own_class},
        "options": list(OPTIONS_IN_FORCE),
        "maxClusterMembers": dec(int(json.loads(cfg["maxClusterMembers"]))),
    }
    for name in HEADER_ONLY_COUNTERS:
        header[name] = copy_counter(cnt, name, R)
    members_of = {}
    for r in membership:
        if r["researcherId"] is not None:
            members_of.setdefault(r["researcherId"], []).append(r)
    rows = {}
    for rname in ROWS:
        sel = [r for r in membership if rname == "ALL" or r["source"] == rname]
        n = len(sel)
        by = {c: [r for r in sel if r["class"] == c] for c in CLASSES}
        withc = sum(1 for r in sel if r["mentionId"] in core["covered"])
        res = [x for x in researchers
               if rname == "ALL" or any(r["source"] == rname
                                        for r in members_of.get(x["researcherId"], []))]
        hist = {}
        for x in res:
            ms = members_of.get(x["researcherId"], [])
            size = len(ms)
            if R["hist_per_source"] and rname != "ALL":
                size = sum(1 for r in ms if r["source"] == rname)
            hist[size] = hist.get(size, 0) + 1
        row = {
            "mentions": dec(n),
            "mentionsSeen": copy_counter(cnt, "SIDES_MENTION") if rname == "ALL" else NA,
            "mentionsWithPublishedCandidate": dec(withc),
            "mentionsMapped": dec(len(by["MAPPED"])),
            "mentionsConflict": dec(len(by["CONFLICT"])),
            "mentionsConflictByReason": entries(dict(
                (t, dec(sum(1 for r in by["CONFLICT"] if t in r["reasons"])))
                for t in CONFLICT_TOKENS)),
            "mentionsConflictByCheck": entries(dict(
                (c, dec(sum(1 for r in by["CONFLICT"] if r["blockingChecks"]
                            and c in r["blockingChecks"]))) for c in CHECK_IDS)),
            "mentionsUnresolved": dec(len(by["UNRESOLVED"])),
            "mentionsUnresolvedByReason": entries(dict(
                (t, dec(sum(1 for r in by["UNRESOLVED"] if t in r["reasons"])))
                for t in UNRESOLVED_TOKENS)),
            "mentionsCoveredAllRejected": dec(len(by["COVERED_ALL_REJECTED"])),
            "mentionsUncovered": dec(len(by["UNCOVERED"])),
            # s7.3 :473 (record 415): a breakdown is a list of {token, value} entries in every
            # row ("one column has one type"); the source rows state no split, so each value is
            # N/A there
            "mentionsUncoveredByReason": entries(dict(
                (r, copy_counter(cnt, j06_counter(r)) if rname == "ALL" else NA)
                for r in J06_REASONS)),
            "distinctResolvedResearchers": dec(len(res)),
            "clusterSizeHistogram": [{"memberCount": dec(k), "researchers": dec(hist[k])}
                                     for k in sorted(hist)],
            "maxClusterSize": dec(max(hist)) if hist else NA,
        }
        all_only = {
            "componentsMinted": dec(sum(1 for ci in multi if ci["status"] == "MINTED")),
            "componentsBlocked": dec(sum(1 for ci in multi if ci["status"] == "BLOCKED")),
            "componentsUnanchored": dec(sum(1 for ci in multi if ci["status"] == "UNANCHORED")),
            "componentsWithInternalUnresolved": dec(sum(1 for ci in multi
                                                        if ci["internalUnresolved"])),
            "duplicateDecisionsCollapsed": dec(core["collapsed"]),
            "duplicateDecisionsDisagreeing": dec(core["disagreeing"]),
            "componentsWithSingleAssertedOrcid": dec(sum(
                1 for ci in multi if ci["status"] in ("MINTED", "UNANCHORED")
                and len(set().union(*[core["vals"].get((m, NS_ORCID), set())
                                      for m in ci["members"]])) == 1)),
            "orcidsSplitAcrossResearchers": dec(orcid_split(core)),
        }
        for k, v in all_only.items():
            row[k] = v if rname == "ALL" else NA
        # s7.3 (A2, R5): both breakdowns in every row, every entry listed, zeros included
        for bk in ("mentionsConflictByReason", "mentionsConflictByCheck",
                   "mentionsUnresolvedByReason"):
            if R["breakdown_all_only"] and rname != "ALL":
                row[bk] = NA
            elif R["breakdown_omit_zero"]:
                row[bk] = [x for x in row[bk] if x["value"] != "0"]
        mapped, conf, unr = len(by["MAPPED"]), len(by["CONFLICT"]), len(by["UNRESOLVED"])
        row["candidateCoverage"] = ratio(withc, n)
        row["resolutionCoverage"] = ratio(mapped, n)
        row["unresolvedRate"] = ratio(unr + conf, withc)
        row["notMappedRate"] = ratio(n - mapped, n)
        rows[rname] = row
    return {"schemaVersion": "researcher-count-v1", "header": header, "rows": rows,
            "provenance": out_provenance(run, pointer=run["resolution"]["runId"])}


def orcid_split(core):
    carriers = {}
    for ci in core["info"]:
        if ci["status"] == "MINTED":
            for m in ci["members"]:
                for v in core["vals"].get((m, NS_ORCID), set()):
                    carriers.setdefault(v, set()).add(ci["index"])
    return sum(1 for v in carriers if len(carriers[v]) >= 2)


# ---------------------------------------------------------------- invariants T-1 .. T-13

def t11_recompute(run, records):
    """T-11 (A13 RC-46), written apart from compute_core on purpose: recompute, from DR, ML and OBS
    only, the components of two or more members (breadth-first search over effective ACCEPTED
    MENTION-MENTION decisions), whether any check of s4.3 fires on each (C-1..C-6, C-8, then C-7
    over M0), the T-9 rung, and the members' normalized ORCID values. Returns
    (componentsWithSingleAssertedOrcid, orcidsSplitAcrossResearchers)."""
    ml = {}
    for m in run["mentions"]:
        if mention_decodes(m):
            ml[m["mentionId"]] = m
    outcomes = {}
    for d in records:
        if d["subjectKind"] == MM:
            k = frozenset([d["leftId"], d["rightId"]])
            outcomes.setdefault(k, set()).add(d["outcome"])
    eff = {k: (next(iter(v)) if len(v) == 1 else "CONFLICT") for k, v in outcomes.items()}
    adj = dict((m, []) for m in ml)
    for k, o in eff.items():
        a, b = sorted(k) if len(k) == 2 else (list(k)[0], list(k)[0])
        if o == "ACCEPTED" and a in adj and b in adj:
            adj[a].append(b)
            adj[b].append(a)
    seen, comps = set(), []
    for start in sorted(ml):
        if start in seen:
            continue
        comp, todo = [], [start]
        seen.add(start)
        while todo:
            x = todo.pop()
            comp.append(x)
            for y in adj[x]:
                if y not in seen:
                    seen.add(y)
                    todo.append(y)
        if len(comp) >= 2:
            comps.append(frozenset(comp))
    ovals = {}
    for o in run["observations"]:
        if o.get("decodes", True) and o["namespace"] in (NS_ORCID, NS_OA) \
                and o["subjectMentionId"] in ml:
            ovals.setdefault((o["namespace"], o["subjectMentionId"]), set()).add(o["value"])

    def carried(comp, ns):
        out = set()
        for m in comp:
            out |= ovals.get((ns, m), set())
        return out

    def fires(comp):
        pairs = [k for k in eff if len(k) == 2 and k <= comp]
        if any(eff[k] in ("REJECTED", "CONFLICT") for k in pairs):          # C-1, C-2
            return True
        works = [ml[m]["workId"] for m in comp]
        if len(set(works)) != len(works):                                    # C-3
            return True
        if len(carried(comp, NS_ORCID)) >= 2 or len(carried(comp, NS_OA)) >= 2:   # C-4, C-5
            return True
        if len(comp) > MAX_CLUSTER_MEMBERS:                                  # C-6
            return True
        sfx = set(ml[m].get("homonymSuffix") for m in comp if ml[m]["runOfOrigin"] == "J01")
        return len(sfx - {None, ""}) >= 2                                    # C-8

    m0 = [c for c in comps if not fires(c)]
    unblocked = [c for c in m0 if not any(o is not c and carried(c, NS_OA) & carried(o, NS_OA)
                                          for o in m0)]                      # C-7 over M0
    single = sum(1 for c in unblocked if len(carried(c, NS_ORCID)) == 1)
    minted = [c for c in unblocked if len(carried(c, NS_OA)) == 1]           # T-9 rung 2
    holders = {}
    for i, c in enumerate(minted):
        for v in carried(c, NS_ORCID):
            holders.setdefault(v, set()).add(i)
    split = sum(1 for v in holders if len(holders[v]) >= 2)
    return single, split


# s7.4 T-9 (A17, record 380 choice 2; A17b): when two or more family-G groups in namespace
# openalex-author carry one anchor value, this label selects no group and no winner, and no value
# of anchorGroupId, null included, is then the recomputation. This marker stands for that
# recomputation: it is no group ID and no null, so every written value differs from it.
NO_GROUP_RECOMPUTATION = "<no recomputation: two or more family-G groups for one anchor value>"


def group_counts(run, R=None):
    """s2.2 GRP (A17d, record 486 F-1): the number of groups per (namespace, value) of the bound
    J04 run's decoding family-G lines. A group is identified by its group ID, so lines that carry
    one group ID are one group, byte-identical lines included: the count is of distinct group IDs,
    never of lines (the wrong reading grp_counts_lines counts lines). recompute_all reads
    DEFAULT_RULES, as under --control."""
    R = R or DEFAULT_RULES
    ids = {}
    n = {}
    for g in run["groups"]:
        if g.get("decodes", True) and g.get("family", "G") == "G":
            key = (g["namespace"], g["value"])
            if R["grp_counts_lines"]:
                n[key] = n.get(key, 0) + 1
            else:
                ids.setdefault(key, set()).add(g["groupId"])
                n[key] = len(ids[key])
    return n


def recompute_all(run, records):
    """T-10, T-12, T-13 and T-14 (A14 RC-57, RC-58; A15 RC-73, RC-76, RC-77, RC-106), written
    apart from compute_core, emit and make_table on purpose: recompute, from DR, PC, ML, WL, OBS,
    GRP, the own values of s2.1, CFG, GB, RID and PRD only (never from written outputs), every
    record the run must emit, keyed as each invariant matches it, and the members of the
    completion value that T-14 names. Classes follow s6.1 (first matching class), researcher IDs
    the T-9 rung, items s4.4 in its byte forms, with the constant 1024 of this label for the C-6
    fact and the header (C-6 reads no CFG)."""
    rid_run = run["resolution"]["runId"]

    def prov(sources=None, pointer=None):
        # A.10: provenance-v1 with its nested schemaVersion
        return {"schemaVersion": "provenance-v1", "producer": "ResearcherResolutionJob",
                "sources": copy.deepcopy(sources or []),
                "sourcesPointer": pointer, "runId": rid_run,
                "policyVersion": "researcher-resolution-v1", "modelVersion": None,
                "promptVersion": None, "textHash": None}

    ml = dict((m["mentionId"], m) for m in run["mentions"] if mention_decodes(m))
    # s3: effective decisions, keyed by kind and unordered pair (no reversed record is computed)
    groups_by = {}
    for d in records:
        groups_by.setdefault((d["subjectKind"], frozenset([d["leftId"], d["rightId"]])),
                             []).append(d)
    collapsed = disagreeing = 0
    eff = {}
    for (kind, pair), rs in groups_by.items():
        outs = set(r["outcome"] for r in rs)
        if len(outs) == 1:
            collapsed += len(rs) - 1
        else:
            disagreeing += 1
        if kind == "MENTION_MENTION":
            eff[pair] = {"outcome": rs[0]["outcome"] if len(outs) == 1 else "CONFLICT",
                         "disagree": len(outs) > 1,
                         "ids": sorted(set(r["decisionId"] for r in rs), key=u8)}
    nbrs = dict((m, set()) for m in ml)
    for pair, e in eff.items():
        if e["outcome"] == "ACCEPTED" and len(pair) == 2 and pair <= set(ml):
            a, b = tuple(pair)
            nbrs[a].add(b)
            nbrs[b].add(a)
    # s4.2: connected components, by repeated relaxation of a smallest-member label
    label = dict((m, m) for m in ml)
    changed = True
    while changed:
        changed = False
        for m in ml:
            for n in nbrs[m]:
                if u8(label[n]) < u8(label[m]):
                    label[m] = label[n]
                    changed = True
    comps = {}
    for m in ml:
        comps.setdefault(label[m], []).append(m)
    comps = [sorted(c, key=u8) for c in comps.values() if len(c) >= 2]
    obs = [o for o in run["observations"] if o.get("decodes", True)]

    def values(members, ns):
        ms = set(members)
        return set(o["value"] for o in obs if o["namespace"] == ns and o["subjectMentionId"] in ms)

    def digest(members):
        return hashlib.sha256(b"".join(m.encode("utf-8") + b"\n" for m in members)).hexdigest()

    info = []
    for members in comps:
        ms = set(members)
        inside = [(p, e) for p, e in eff.items() if len(p) == 2 and p <= ms]
        facts = {}
        rej = sorted(set(i for p, e in inside if e["outcome"] == "REJECTED" for i in e["ids"]),
                     key=u8)
        if rej:
            facts["C-1"] = {"check": "C-1", "decisionIds": rej}
        con = sorted(set(i for p, e in inside if e["outcome"] == "CONFLICT" for i in e["ids"]),
                     key=u8)
        if con:
            facts["C-2"] = {"check": "C-2", "decisionIds": con}
        pos = {}
        for m in members:
            pos.setdefault(ml[m]["workId"], []).append(ml[m]["position"])
        shared = [{"workId": w, "positions": sorted(set(ps))}
                  for w, ps in sorted(pos.items(), key=lambda kv: u8(kv[0])) if len(ps) >= 2]
        if shared:
            facts["C-3"] = {"check": "C-3", "works": shared}
        for cid, ns in (("C-4", NS_ORCID), ("C-5", NS_OA)):
            n = len(values(members, ns))
            if n >= 2:
                facts[cid] = {"check": cid, "namespace": ns, "distinctValues": n}
        if len(members) > 1024:
            facts["C-6"] = {"check": "C-6", "memberCount": len(members), "maxClusterMembers": 1024}
        sfx = set(ml[m].get("homonymSuffix") for m in members
                  if ml[m]["runOfOrigin"] == "J01") - {None, ""}
        if len(sfx) >= 2:
            facts["C-8"] = {"check": "C-8", "field": "homonymSuffix", "distinctValues": len(sfx)}
        acc = sorted(set(i for p, e in inside if e["outcome"] == "ACCEPTED" for i in e["ids"]),
                     key=u8)
        info.append({"members": members, "digest": digest(members), "facts": facts,
                     "accepted": acc,
                     "unresolvedInside": any(e["outcome"] == "UNRESOLVED" for p, e in inside)})
    m0 = [k for k in info if not k["facts"]]
    for k in m0:
        mine = values(k["members"], NS_OA)
        others = sorted(set(o["digest"] for o in m0 if o is not k
                            and mine & values(o["members"], NS_OA)), key=u8)
        if others:
            k["c7"] = {"check": "C-7", "entries": [{"namespace": NS_OA,
                                                    "componentDigests": others}]}
    for k in m0:
        if k.get("c7"):
            k["facts"]["C-7"] = k.pop("c7")
    groups = dict(((g["namespace"], g["value"]), g["groupId"]) for g in run["groups"]
                  if g.get("decodes", True) and g.get("family", "G") == "G")
    n_groups = group_counts(run)
    comp_of = {}
    for k in info:
        oa = values(k["members"], NS_OA)
        if k["facts"]:
            k["status"] = "CONFLICT"
        elif len(oa) == 1:
            a = next(iter(oa))
            k["status"] = "MAPPED"
            k["anchor"] = a
            k["rid"] = researcher_id_openalex(a)
            k["obs"] = sorted(set(o["observationId"] for o in obs if o["namespace"] == NS_OA
                                  and o["value"] == a and o["subjectMentionId"] in
                                  set(k["members"])), key=u8)
            # s7.4 T-9 (A17, record 380 choice 2): two or more groups for the anchor value select
            # no group, so no anchorGroupId (null included) is the recomputation
            k["group"] = groups.get((NS_OA, a)) if n_groups.get((NS_OA, a), 0) < 2 \
                or DEFAULT_RULES["t9_group_winner"] else NO_GROUP_RECOMPUTATION
        else:
            k["status"] = "UNRESOLVED"
        k["checks"] = sorted(k["facts"], key=lambda c: int(c[2:]))
        for m in k["members"]:
            comp_of[m] = k
    covered = set()
    for c in run["candidates"]:
        if c["subjectKind"] == "MENTION":
            covered |= set([c["leftId"], c["rightId"]])
    cls, reasons = {}, {}
    for m in ml:
        k = comp_of.get(m)
        if k is not None:
            cls[m] = k["status"]
            reasons[m] = (["COMPONENT_CONTRADICTION(%s)" % c for c in k["checks"]]
                          if k["status"] == "CONFLICT" else
                          (["UNANCHORED_COMPONENT"] if k["status"] == "UNRESOLVED" else []))
            continue
        inc = [e for p, e in eff.items() if m in p]
        if any(e["outcome"] == "CONFLICT" for e in inc):
            cls[m] = "CONFLICT"
            reasons[m] = sorted(set("DUPLICATE_DISAGREES" if e["disagree"] else "PAIR_CONFLICT"
                                    for e in inc if e["outcome"] == "CONFLICT"), key=u8)
        elif any(e["outcome"] == "UNRESOLVED" for e in inc):
            cls[m], reasons[m] = "UNRESOLVED", ["DECISION_UNRESOLVED"]
        elif m in covered:
            cls[m], reasons[m] = "COVERED_ALL_REJECTED", []
        else:
            cls[m], reasons[m] = "UNCOVERED", ["UNCOVERED_REASON_RUN_LEVEL_ONLY"]
    resolution = {"MAPPED": "ACCEPTED", "CONFLICT": "CONFLICT", "UNRESOLVED": "UNRESOLVED",
                  "COVERED_ALL_REJECTED": "REJECTED", "UNCOVERED": None}
    j01, j02 = run["slots"]["j01"][0], run["slots"]["j02"][0]
    lines, member_rows, derived = {}, {}, {}
    for m, line in ml.items():
        k = comp_of.get(m)
        mapped = cls[m] == "MAPPED"
        srcs = list(line.get("provenance", {}).get("sources", []))
        wl = [w for w in run["works"] if w.get("decodes", True)
              and w["runOfOrigin"] == line["runOfOrigin"] and w["workId"] == line["workId"]]
        lines[m] = {"mentionId": m, "workId": line["workId"], "position": line["position"],
                    "year": wl[0]["year"] if len(wl) == 1 else "NO-SINGLE-WORKS-LINE",
                    "resolution": resolution[cls[m]], "researcherId": k["rid"] if mapped else None,
                    "confidence": None, "provenance": prov(sources=srcs)}
        acc = sorted(set(i for p, e in eff.items() if m in p and e["outcome"] == "ACCEPTED"
                         for i in e["ids"]), key=u8)
        member_rows[m] = {
            "mentionId": m, "workId": line["workId"],
            "source": {"J01": "DBLP", "J02": "OPENALEX"}[line["runOfOrigin"]],
            "position": line["position"], "class": cls[m], "reasons": reasons[m],
            "researcherId": k["rid"] if mapped else None,
            "componentDigest": k["digest"] if k else None, "acceptedDecisionIds": acc,
            "blockingChecks": k["checks"] if k and k["status"] == "CONFLICT" else None,
            "rulesFired": ["researcher-resolution-v1/S-4.2", "SOURCE_AUTHOR_KEY"]
            if mapped else None,
            "anchorObservationIds": k["obs"] if mapped else None,
            "anchorGroupId": k["group"] if mapped else None,
            "provenance": prov(sources=srcs)}
        if mapped:
            rules = ["researcher-resolution-v1/S-4.2", "SOURCE_AUTHOR_KEY"]
            fields = ([k["digest"], str(len(k["accepted"]))] + k["accepted"] + rules
                      + [str(len(k["obs"]))] + k["obs"] + [k["group"] or "", k["rid"]])
            ind = hashlib.sha256(preimage("scholarchain.researcher-mapping-input", "v1",
                                          fields)).hexdigest()
            rec = {"subjectKind": "MENTION_RESEARCHER", "leftId": m, "rightId": k["rid"],
                   "outcome": "ACCEPTED", "matchPath": None, "candidateId": None,
                   "decisionPolicyVersion": "researcher-resolution-v1",
                   "dblpSnapshot": j01["snapshot"], "openalexSnapshot": j02["snapshot"],
                   "inputDigest": ind, "rulesFired": rules, "reasonCodes": [], "features": [],
                   "score": None, "thresholdSetVersion": None, "adjudicationRef": None,
                   "exactGroupIds": [], "exactConflictIds": [], "citedDecisionIds": k["accepted"],
                   "anchorObservationIds": k["obs"], "anchorGroupId": k["group"],
                   "provenance": prov(sources=srcs)}
            rec["decisionId"] = hid("md2", "scholarchain.match-decision-v2", [
                rec["subjectKind"], m, k["rid"], rec["dblpSnapshot"], rec["openalexSnapshot"],
                rec["decisionPolicyVersion"], ind])
            derived[m] = rec
    items = {}
    for k in info:
        if k["status"] != "CONFLICT":
            continue
        iid = "rqi1:" + hashlib.sha256(preimage("scholarchain.review-queue-item", "v1",
                                                ["COMPONENT_BLOCKED", k["digest"]])
                                       ).hexdigest()[:32]
        items[iid] = {"reviewItemId": iid, "kind": "COMPONENT_BLOCKED",
                      "componentDigest": k["digest"], "memberMentionIds": k["members"],
                      "acceptedDecisionIds": k["accepted"], "firedChecks": k["checks"],
                      "facts": [k["facts"][c] for c in k["checks"]], "researcherIds": None,
                      "orcidObservationIds": None, "provenance": prov(pointer=iid)}
    minted = [k for k in info if k["status"] == "MAPPED"]
    split_n = 0
    for v in sorted(set(x for k in minted for x in values(k["members"], NS_ORCID))):
        holders = [k for k in minted if v in values(k["members"], NS_ORCID)]
        if len(holders) < 2:
            continue
        split_n += 1
        rids = sorted(set(k["rid"] for k in holders), key=u8)
        ms = set(m for k in holders for m in k["members"])
        iid = "rqi1:" + hashlib.sha256(preimage(
            "scholarchain.review-queue-item", "v1",
            ["ORCID_SPLIT_ACROSS_RESEARCHERS", str(len(rids))] + rids)).hexdigest()[:32]
        items[iid] = {"reviewItemId": iid, "kind": "ORCID_SPLIT_ACROSS_RESEARCHERS",
                      "componentDigest": None, "memberMentionIds": None,
                      "acceptedDecisionIds": None, "firedChecks": None, "facts": None,
                      "researcherIds": rids,
                      "orcidObservationIds": sorted(set(o["observationId"] for o in obs
                                                        if o["namespace"] == NS_ORCID
                                                        and o["subjectMentionId"] in ms
                                                        and o["value"] == v), key=u8),
                      "provenance": prov(pointer=iid)}
    # s7.6 researcher-v1 rows (S-5 display name and variants, verbatim)
    researchers = {}
    for k in minted:
        counts = {}
        for m in k["members"]:
            counts[ml[m]["rawName"]] = counts.get(ml[m]["rawName"], 0) + 1
        best = max(counts.values())
        display = sorted([n for n in counts if counts[n] == best], key=u8)[0]
        researchers[k["rid"]] = {
            "researcherId": k["rid"], "displayName": display,
            "nameVariants": sorted([n for n in counts if n != display], key=u8),
            "externalIds": [], "identityBasis": "SOURCE_AUTHOR_KEY",
            "anchorKey": {"source": "OPENALEX", "sourceAuthorId": k["anchor"]},
            "identityConfidence": None, "supersededIds": [], "provenance": prov(pointer=k["rid"])}
    # s7.1-s7.3 the table (every value a string)
    sl = run["slots"]
    dc, cand, ident = sl["decision"][0]["dc"], sl["candidate"][0], sl["identifier"][0]
    cnt = run["counters"]

    def counter(name):
        v = cnt.get(name, "NOT_RECORDED")
        ok = isinstance(v, int) and not isinstance(v, bool) and 0 <= v < 2 ** 63
        return str(v) if ok else "NOT_RECORDED"

    def frac(a, b):
        return "%d/%d" % (a, b) if b else "N/A (%d/0)" % a

    dsha = "sha256:" + hashlib.sha256(canon(dc)).hexdigest()
    lab1 = observed_label(run, "J01", DEFAULT_RULES)
    lab2 = observed_label(run, "J02", DEFAULT_RULES)
    hups = [
        {"role": "CANDIDATE", "runId": cand["runId"], "completionSha256": cand["completionSha256"],
         "blockingPolicyVersion": cand["blockingPolicyVersion"],
         "featureSetVersion": cand["featureSetVersion"], "evidenceClass": cand["evidenceClass"]},
        {"role": "DBLP_EXTRACT", "runId": j01["runId"], "completionSha256": j01["completionSha256"],
         "policyVersion": lab1, "evidenceClass": j01["evidenceClass"]},
        {"role": "DECISION", "runId": dc["runId"], "completionSha256": dsha,
         "decisionPolicyVersion": dc["decisionPolicyVersion"], "evidenceClass": dc["evidenceClass"]},
        {"role": "IDENTIFIER", "runId": ident["runId"],
         "completionSha256": ident["completionSha256"],
         "policyVersion": cand["upstreams"]["IDENTIFIER"].get("policyVersion"),
         "evidenceClass": ident["evidenceClass"]},
        {"role": "SOURCE_NORMALIZE", "runId": j02["runId"],
         "completionSha256": j02["completionSha256"], "policyVersion": lab2,
         "evidenceClass": j02["evidenceClass"]}]
    own_class = ("SYNTHETIC" if any(u["evidenceClass"] == "SYNTHETIC" for u in hups)
                 else "REAL_SAMPLE_DERIVED")
    header = {"snapshots": {"dblp": j01["snapshot"], "openalex": j02["snapshot"]},
              "upstreams": hups,
              "resolution": {"runId": rid_run, "policyVersion": "researcher-resolution-v1",
                             "policySha256": "sha256:" + presented_policy_sha(run),
                             "evidenceClass": own_class},
              "options": ["E5-A", "E6.1-A", "E6.2-A", "E7-B"], "maxClusterMembers": "1024"}
    for name in ("NOT_NORMALIZED_ORCID", "NOT_NORMALIZED_OPENALEX_AUTHOR",
                 "PARTNERS_WITH_WITHHELD"):
        header[name] = counter(name)
    src_of = dict((m, member_rows[m]["source"]) for m in ml)
    rows = {}
    reason_tokens = sorted(["COMPONENT_CONTRADICTION(C-%d)" % i for i in range(1, 9)]
                           + ["DUPLICATE_DISAGREES", "PAIR_CONFLICT"], key=u8)
    for rn in ("DBLP", "OPENALEX", "ALL"):
        sel = [m for m in ml if rn == "ALL" or src_of[m] == rn]
        n = len(sel)

        def count(c):
            return sum(1 for m in sel if cls[m] == c)

        withc = sum(1 for m in sel if m in covered)
        mapped, conf, unr = count("MAPPED"), count("CONFLICT"), count("UNRESOLVED")
        conf_ms = [m for m in sel if cls[m] == "CONFLICT"]
        unr_ms = [m for m in sel if cls[m] == "UNRESOLVED"]
        rs = [k for k in minted if rn == "ALL" or any(src_of[m] == rn for m in k["members"])]
        hist = {}
        for k in rs:
            hist[len(k["members"])] = hist.get(len(k["members"]), 0) + 1
        row = {
            "mentions": str(n),
            "mentionsSeen": counter("SIDES_MENTION") if rn == "ALL" else "N/A",
            "mentionsWithPublishedCandidate": str(withc), "mentionsMapped": str(mapped),
            "mentionsConflict": str(conf),
            "mentionsConflictByReason": [{"token": t, "value": str(sum(
                1 for m in conf_ms if t in reasons[m]))} for t in reason_tokens],
            "mentionsConflictByCheck": [{"token": "C-%d" % i, "value": str(sum(
                1 for m in conf_ms if comp_of.get(m) is not None
                and "C-%d" % i in comp_of[m]["checks"]))} for i in range(1, 9)],
            "mentionsUnresolved": str(unr),
            "mentionsUnresolvedByReason": [{"token": t, "value": str(sum(
                1 for m in unr_ms if reasons[m] == [t]))}
                for t in ("DECISION_UNRESOLVED", "UNANCHORED_COMPONENT")],
            "mentionsCoveredAllRejected": str(count("COVERED_ALL_REJECTED")),
            "mentionsUncovered": str(count("UNCOVERED")),
            "mentionsUncoveredByReason": [
                {"token": r, "value": counter("RECORDS_WITHOUT_CANDIDATE_%s_MENTION" % r)
                 if rn == "ALL" else "N/A"}
                for r in ("NO_CROSS_SOURCE_PARTNER", "OVER_CAP", "ALL_PARTNERS_WITHHELD")],
            "distinctResolvedResearchers": str(len(rs)),
            "clusterSizeHistogram": [{"memberCount": str(sz), "researchers": str(hist[sz])}
                                     for sz in sorted(hist)],
            "maxClusterSize": str(max(hist)) if hist else "N/A"}
        multi = info
        allv = {
            "componentsMinted": str(sum(1 for k in multi if k["status"] == "MAPPED")),
            "componentsBlocked": str(sum(1 for k in multi if k["status"] == "CONFLICT")),
            "componentsUnanchored": str(sum(1 for k in multi if k["status"] == "UNRESOLVED")),
            "componentsWithInternalUnresolved": str(sum(1 for k in multi
                                                        if k["unresolvedInside"])),
            "duplicateDecisionsCollapsed": str(collapsed),
            "duplicateDecisionsDisagreeing": str(disagreeing),
            "componentsWithSingleAssertedOrcid": str(sum(
                1 for k in multi if k["status"] != "CONFLICT"
                and len(values(k["members"], NS_ORCID)) == 1)),
            "orcidsSplitAcrossResearchers": str(split_n)}
        for key, v in allv.items():
            row[key] = v if rn == "ALL" else "N/A"
        row["candidateCoverage"] = frac(withc, n)
        row["resolutionCoverage"] = frac(mapped, n)
        row["unresolvedRate"] = frac(unr + conf, withc)
        row["notMappedRate"] = frac(n - mapped, n)
        rows[rn] = row
    table = {"header": header, "rows": rows, "provenance": prov(pointer=rid_run)}
    # s7.4 T-14 'The completion's own members' (A15b RC-106): every member it names
    rec_counts = {"AUTHORSHIPS": len(lines), "COUNTS": 1, "DERIVED_DECISIONS": len(derived),
                  "MEMBERSHIP": len(member_rows), "RESEARCHERS": len(researchers),
                  "REVIEW_ITEMS": len(items)}
    cups = []
    for u in hups:
        e = dict(u)
        if u["role"] == "DECISION":
            e["snapshot"] = dc["snapshot"]
        else:
            slot = {"CANDIDATE": "candidate", "DBLP_EXTRACT": "j01", "IDENTIFIER": "identifier",
                    "SOURCE_NORMALIZE": "j02"}[u["role"]]
            e["snapshot"] = sl[slot][0]["snapshot"]
        cups.append(e)
    completion = {"runId": rid_run, "snapshot": sl["decision"][0]["snapshot"],
                  "policyVersion": "researcher-resolution-v1",
                  "policySha256": "sha256:" + presented_policy_sha(run),
                  "evidenceClass": own_class,
                  "producer": "ResearcherResolutionJob",
                  "decisionGateByteBound": run["resolution"]["gateByteBound"],
                  "upstreams": cups,
                  "artifacts": [{"artifact": t, "schemaVersion": sv, "records": rec_counts[t]}
                                for t, sv in (("AUTHORSHIPS", "authorship-v1"),
                                              ("COUNTS", "researcher-count-v1"),
                                              ("DERIVED_DECISIONS", "match-decision-v2"),
                                              ("MEMBERSHIP", "researcher-membership-v1"),
                                              ("RESEARCHERS", "researcher-v1"),
                                              ("REVIEW_ITEMS", "review-queue-item-v1"))]}
    return {"lines": lines, "items": items, "derived": derived, "membership": member_rows,
            "researchers": researchers, "table": table, "completion": completion}


def squash(s):
    """CanonicalResearcher.squash (SourceRecords.scala:472-473): lower case (Locale.ROOT), then
    keep letters and digits only (ASCII-exact; Java's and Python's Unicode categories may differ
    outside the synthetic names used here)."""
    return "".join(c for c in s.lower() if c.isalpha() or c.isdecimal())


def researcher_row_problem(row):
    """Whether CanonicalResearcher.create / AnchorKey.create return Left for a researcher-v1 row of
    s7.6 (X-15): on gated input the one reachable cause is a name that squashes to the anchor
    (s7.6 'Scope'). None when it can be built."""
    if row.get("anchorKey") is None:
        return "no anchor key"
    key = squash(row["anchorKey"]["sourceAuthorId"])
    names = [squash(x) for x in [row["displayName"]] + list(row["nameVariants"])]
    if key and key in names:
        return "the anchor key equals a name (squashed)"
    return None


def same_value(a, b):
    """Values compared as their codecs decode them (s2.2 'Numeric forms' (3)): equal and of one
    JSON type (so 2023 differs from "2023" and from 2023.0, and null only equals null)."""
    return a == b and type(a) is type(b)


def strip_schema(rec):
    """A record without its schemaVersion, which is the codec's and is recomputed by no invariant
    (s2.2 'Closed', s7.6)."""
    if not isinstance(rec, dict):
        return rec
    return dict((k, v) for k, v in rec.items() if k != "schemaVersion")


def cells_as_text(v):
    """The negative-control reading t14_lenient_cells: a JSON number cell taken as its text."""
    if isinstance(v, bool):
        return v
    if isinstance(v, (int, float)):
        return str(v)
    if isinstance(v, list):
        return [cells_as_text(x) for x in v]
    if isinstance(v, dict):
        return dict((k, cells_as_text(x)) for k, x in v.items())
    return v


def match_keyed(written, expected, key, tid, what, f, compare):
    """Missing / extra / duplicate / differing, keyed by `key` (T-10, T-12, T-13, T-14)."""
    got = {}
    for r in written:
        k = r.get(key) if isinstance(r, dict) else None
        got.setdefault(k if isinstance(k, str) else repr(k), []).append(r)
    for k in expected:
        if k not in got:
            f(tid, "(missing) no %s for %s" % (what, k))
    for k, rs in sorted(got.items(), key=lambda kv: u8(kv[0])):
        if k not in expected:
            f(tid, "(extra) %s %s is not recomputed" % (what, k))
            continue
        if len(rs) > 1:
            f(tid, "(duplicate) %d %s carry %s" % (len(rs), what, k))
        for r in rs:
            if not compare(r, expected[k]):
                f(tid, "(differing) %s %s differs from its recomputation" % (what, k))


def check_invariants(run, out, records=None, R=None):
    """Recompute T-1..T-14 (s7.4) against the outputs; return [(T-id, message)]. The decision
    records are those of the bound decision run (DR); by default they are read as this reference
    reads them, else the caller passes the records its own reading bound."""
    if R is None:
        R = DEFAULT_RULES
    fails = []

    def f(t, msg):
        fails.append((t, msg))

    if records is None:
        records = evaluate(run)["records"]
    truth = emit(run, compute_core(run, records, DEFAULT_RULES))
    rc = recompute_all(run, records)
    rows = out["table"]["rows"]
    mem = out["membership"]
    ml = [m for m in run["mentions"] if mention_decodes(m, R)]
    mids = [m["mentionId"] for m in ml]
    src = {m["mentionId"]: mention_source(m) for m in ml}
    cnt = run["counters"]

    def num(v):
        try:
            return int(v)
        except (TypeError, ValueError):
            return None

    def members_by_rid(rows_):
        by = {}
        for r in rows_:
            if r.get("researcherId") is not None:
                by.setdefault(r["researcherId"], []).append(r["mentionId"])
        return by

    # T-7 (rows; A17, human order 453 s1, W-e3): exactly one-to-one with B-3, so a missing, a
    # duplicate and an extra row each fail (mutation t7_ignores_duplicates: the set reading)
    ids = [r["mentionId"] for r in mem]
    if R["t7_ignores_duplicates"]:
        if set(ids) != set(mids):
            f("T-7", "membership rows are not exactly one per mention")
    elif sorted(ids, key=u8) != sorted(mids, key=u8) or len(set(ids)) != len(ids):
        f("T-7", "membership rows are not exactly one per mention")
    memrow = {}
    for r in mem:
        memrow.setdefault(r["mentionId"], r)
    # T-1
    for rn in ROWS:
        row = rows[rn]
        sel = [memrow[m] for m in mids if m in memrow and (rn == "ALL" or src[m] == rn)]
        parts = [num(row[c]) for c in ("mentionsMapped", "mentionsConflict", "mentionsUnresolved",
                                       "mentionsCoveredAllRejected", "mentionsUncovered")]
        if None in parts or num(row["mentions"]) is None or sum(parts) != num(row["mentions"]):
            f("T-1", rn + ": the five classes do not add to mentions")
        recount = [sum(1 for r in sel if r["class"] == c) for c in CLASSES]
        if parts != recount:
            f("T-1", rn + ": class columns differ from the membership rows")
    # T-1 per row (A17 s7.4): every written row of a mention of B-3, repeated rows included, has
    # its mention's recomputed class, reasons and blockingChecks; a row whose mentionId is no
    # mention of B-3 has none (it fails T-7 and T-14, and T-1 only through the researcher clause)
    trow = {r["mentionId"]: r for r in truth["membership"]}
    for r in mem:
        m = r.get("mentionId")
        t = trow.get(m)
        if t is None:
            continue
        for k in ("class", "reasons", "blockingChecks"):
            if r.get(k) != t[k]:
                f("T-1", "mention %s: %s is %r, recomputed %r" % (m, k, r.get(k), t[k]))
    minted = set(tuple(usort(v)) for v in members_by_rid(truth["membership"]).values())
    out_by = members_by_rid(mem)
    # record 428 A/D (order 432): for T-1 to T-13 a researcher is a researcherId that membership
    # rows carry, and its members are the rows that carry it (closed read sets :239; researcher-v1
    # has no member list, A.8 :898-910); researcher-v1 rows are read by T-14 and X-15 only.
    # Mutation t_reads_researcher_rows: the refused reading that iterates out["researchers"].
    if R["t_reads_researcher_rows"]:
        res_ids = [x["researcherId"] for x in out["researchers"]]
    else:
        res_ids = sorted(out_by, key=u8)
    out_members = [tuple(usort(out_by.get(x, []))) for x in res_ids]
    if sorted(out_members) != sorted(minted) or set(out_by) != set(res_ids):
        f("T-1", "the researchers' members are not exactly the minted components")
    # T-2
    for rn in ROWS:
        row = rows[rn]
        parts = [num(row[c]) for c in ("mentionsMapped", "mentionsConflict", "mentionsUnresolved",
                                       "mentionsCoveredAllRejected")]
        if None in parts or num(row["mentionsWithPublishedCandidate"]) != sum(parts):
            f("T-2", rn + ": withPublishedCandidate differs from the four covered classes")
    # T-3
    counters = [cnt.get(j06_counter(x), NR) for x in J06_REASONS]
    unc = sum(1 for r in mem if r["class"] == "UNCOVERED")
    if NR in counters:
        f("T-3", "a J06 RECORDS_WITHOUT_CANDIDATE counter is NOT_RECORDED")
    elif not all(count_ok(x, R) for x in counters):
        f("T-3", "a J06 RECORDS_WITHOUT_CANDIDATE counter is not a digit-only count")
    elif sum(int(float(x)) for x in counters) != unc:
        f("T-3", "UNCOVERED %d differs from the J06 counters %r" % (unc, counters))
    split = rows["ALL"]["mentionsUncoveredByReason"]
    split = dict((e.get("token"), e.get("value")) for e in split
                 if isinstance(e, dict)) if isinstance(split, list) else None
    for x in J06_REASONS:
        if not isinstance(split, dict) or split.get(x) != copy_counter(cnt, j06_counter(x)):
            f("T-3", "the ALL split for %s is not the counter as recorded" % x)
    for rn in ("DBLP", "OPENALEX"):
        # record 415: exactly the three tokens, in their fixed order, each N/A (mutation
        # t3_source_split_scalar: the refused scalar reading)
        want = NA if R["t3_source_split_scalar"] else [{"token": x, "value": NA}
                                                        for x in J06_REASONS]
        if rows[rn]["mentionsUncoveredByReason"] != want:
            f("T-3", rn + " row does not state the UNCOVERED split as three N/A entries")
    # T-4
    sides = cnt.get("SIDES_MENTION", NR)
    if sides == NR:
        f("T-4", "SIDES_MENTION is NOT_RECORDED")
    elif not count_ok(sides, R):
        f("T-4", "SIDES_MENTION is not a digit-only count")
    elif int(float(sides)) != len(mids):
        f("T-4", "SIDES_MENTION %r differs from %d mention lines" % (sides, len(mids)))
    if num(rows["ALL"]["mentions"]) != len(mids):
        f("T-4", "ALL mentions differs from the mention lines")
    if rows["ALL"]["mentionsSeen"] != copy_counter(cnt, "SIDES_MENTION"):
        f("T-4", "mentionsSeen is not SIDES_MENTION as recorded")
    # T-5 (effective decisions of each record kind against published candidates of that kind)
    eff = out["effectiveDecisions"]
    keys = set((CAND_KIND_OF.get(e["subjectKind"], e["subjectKind"]), e["leftId"], e["rightId"])
               for e in eff)
    ckeys = set((c["subjectKind"], c["leftId"], c["rightId"]) for c in run["candidates"])
    for kind in PAIR_KINDS:
        if sum(1 for e in eff if e["subjectKind"] == kind) != \
                sum(1 for c in run["candidates"] if c["subjectKind"] == CAND_KIND_OF[kind]):
            f("T-5", "effective %s decisions differ from published candidates" % kind)
    if len(eff) != len(run["candidates"]) or keys != ckeys or len(keys) != len(eff):
        f("T-5", "effective decisions are not one per published candidate")
    # T-6 (a researcher's members are the membership rows that carry its ID, counted as rows with
    # multiplicity, rows outside B-3 included; A17 W-e2, record 441 F-2; mutation
    # t6_distinct_members: distinct mentionIds)
    if R["t6_distinct_members"]:
        total = sum(len(set(out_by.get(x, []))) for x in res_ids)
    else:
        total = sum(len(out_by.get(x, [])) for x in res_ids)
    if total != num(rows["ALL"]["mentionsMapped"]):
        f("T-6", "member counts do not add to mentionsMapped")
    # T-7 (researchers)
    obs = [o for o in run["observations"] if o.get("decodes", True)]

    def rvals(members, ns):
        ms = set(members)
        return set(o["value"] for o in obs if o["subjectMentionId"] in ms and o["namespace"] == ns)

    for rid_, ms in out_by.items():
        if len(rvals(ms, NS_ORCID)) > 1:
            f("T-7", "researcher with two ORCIDs")
        if len(rvals(ms, NS_OA)) > 1:
            f("T-7", "researcher with two OpenAlex author IDs")
    # T-8
    for x in res_ids:
        ms = out_by.get(x, [])
        ss = [src.get(m) for m in ms]
        if "DBLP" not in ss or "OPENALEX" not in ss or len(ms) < 2:
            f("T-8", "researcher %s lacks a DBLP or an OpenAlex member" % x)
    # T-9 (per researcher ID that membership rows carry; record 428 A; A17 s7.4 'Scope'): it reads
    # only the written rows that carry a researcherId and the emitted decisions whose leftId is a
    # written member of a researcher, and its read set is not widened (record 441 F-3)
    gmap = {(g["namespace"], g["value"]): g["groupId"] for g in run["groups"]
            if g.get("family", "G") == "G" and g.get("decodes", True)}
    n_groups = group_counts(run, R)
    rids = set(out_by) | set(res_ids)
    for rid_ in sorted(rids, key=u8):
        ms = out_by.get(rid_, [])
        oa = rvals(ms, NS_OA)
        if len(oa) != 1:
            f("T-9", "recomputed rung is 4: no researcher may exist (%s)" % rid_)
            continue
        a = next(iter(oa))
        if rid_ != researcher_id_openalex(a):
            f("T-9", "researcherId does not recompute from the anchor")
        q_ = usort(o["observationId"] for o in obs
                   if o["subjectMentionId"] in set(ms) and o["namespace"] == NS_OA
                   and o["value"] == a)
        rows_ = [r for r in mem if r.get("researcherId") == rid_]
        decs_ = [d for d in out["mappingDecisions"] if d.get("leftId") in set(ms)]
        # two or more groups for the anchor value (record 380 choice 2; A17b): no group and no
        # winner is selected, so T-9 fails for this researcher whatever its rows and decisions
        # carry (mutation t9_group_winner: the last group is selected)
        no_group = n_groups.get((NS_OA, a), 0) >= 2 and not R["t9_group_winner"]
        if no_group:
            f("T-9", "two or more family-G groups carry the anchor value: no anchorGroupId is "
              "its recomputation (%s)" % rid_)
        for r in rows_ + decs_:
            if r.get("rulesFired") != RUNG2:
                f("T-9", "rulesFired %r is not the rung 2 pair" % (r.get("rulesFired"),))
            if r.get("anchorObservationIds") != q_:
                f("T-9", "anchorObservationIds is not all of Q, sorted, distinct")
            if not no_group and r.get("anchorGroupId") != gmap.get((NS_OA, a)):
                f("T-9", "anchorGroupId does not match the J04 family-G group")
        # each such decision carries the researcher ID as its rightId (record 433 W-e6; mutation
        # t9_no_rightid)
        for d in decs_:
            if d.get("rightId") != rid_ and not R["t9_no_rightid"]:
                f("T-9", "the decision of written member %s carries rightId %r, not the "
                  "researcher ID" % (d.get("leftId"), d.get("rightId")))
    # T-10 (A15 RC-77): (e) researcher IDs outside MAPPED, and the full derived set recomputed
    auth = {}
    for a in out["authorship"]:
        auth.setdefault(a["mentionId"], []).append(a)
    in_res = set(m for ms in out_by.values() for m in ms)
    for m in mids:
        r = memrow.get(m)
        if r is None:
            continue
        decs = [d for d in out["mappingDecisions"] if d.get("leftId") == m]
        lines = auth.get(m, [])
        if r["class"] != "MAPPED":
            if r["researcherId"] is not None or any(l.get("researcherId") is not None
                                                    for l in lines) or decs:
                f("T-10", "(e) non-MAPPED mention %s carries a researcherId" % m)
        else:
            want = rc["membership"][m]["researcherId"]
            if r["researcherId"] != want or any(l.get("researcherId") != want for l in lines):
                f("T-10", "(e) MAPPED mention %s does not carry its recomputed researcher ID" % m)
            if len(decs) != 1 or decs[0].get("rightId") != r["researcherId"] or \
                    decs[0].get("outcome") != "ACCEPTED":
                f("T-10", "MAPPED mention %s is not in exactly one ACCEPTED derived decision" % m)
    if R["t10_full"]:
        match_keyed(out["mappingDecisions"], rc["derived"], "leftId", "T-10", "derived decision",
                    f, lambda w, e: canon(strip_schema(w)) == canon(e))
    # T-11 (A13 RC-46)
    if R["t11"]:
        single, split_n = t11_recompute(run, records)
        for col, want in (("componentsWithSingleAssertedOrcid", single),
                          ("orcidsSplitAcrossResearchers", split_n)):
            if rows["ALL"].get(col) != dec(want):
                f("T-11", "%s is %r, recomputed %d" % (col, rows["ALL"].get(col), want))
    # T-12 (A14 RC-57, A15 RC-76): every authorship-v1 line, every member
    if R["t12"] and not R["t12_year_only"]:
        fields = AUTHORSHIP_FIELDS[1:] if R["t12_provenance"] else AUTHORSHIP_FIELDS[1:6]

        def cmp12(w, e):
            return all(same_value(w.get(k, "ABSENT"), e[k]) if k != "provenance"
                       else canon(w.get(k)) == canon(e[k]) for k in fields)

        match_keyed(out["authorship"], rc["lines"], "mentionId", "T-12", "authorship line", f,
                    cmp12)
    # T-13 (A14 RC-58, A15 RC-73): the complete review-item set, keyed by the s4.4 rqi1 ID
    if R["t13"]:
        def cmp13(w, e):
            w2, e2 = strip_schema(w), dict(e)
            if not R["t13_provenance"]:
                w2 = dict((k, v) for k, v in w2.items() if k != "provenance")
                e2.pop("provenance", None)
            return canon(w2) == canon(e2)

        match_keyed(out["reviewItems"], rc["items"], "reviewItemId", "T-13", "review item", f,
                    cmp13)
    # T-14 (A15 RC-77, A15b RC-106): membership rows, researcher-v1 rows, every table value and
    # the completion's own members
    if R["t14"]:
        match_keyed(mem, rc["membership"], "mentionId", "T-14", "membership row", f,
                    lambda w, e: canon(strip_schema(w)) == canon(e))
        match_keyed(out["researchers"], rc["researchers"], "researcherId", "T-14",
                    "researcher-v1 row", f, lambda w, e: canon(strip_schema(w)) == canon(e))
        tw = strip_schema(out["table"])
        if R["t14_lenient_cells"]:
            tw = cells_as_text(tw)
        if canon(tw) != canon(rc["table"]):
            for part in ("header", "rows", "provenance"):
                if canon(tw.get(part)) != canon(rc["table"][part]):
                    f("T-14", "researcher-count-v1 %s differs from its recomputation" % part)
        if R["t14_completion"]:
            cw = out.get("completion") or {}
            ce = rc["completion"]
            for k in ("runId", "snapshot", "policyVersion", "policySha256", "evidenceClass",
                      "producer", "decisionGateByteBound"):
                if not same_value(cw.get(k, "ABSENT"), ce[k]):
                    f("T-14", "completion %s is %r, recomputed %r" % (k, cw.get(k), ce[k]))
            ups = [dict((k, v) for k, v in u.items() if k != "runDir")
                   for u in cw.get("upstreams", []) if isinstance(u, dict)]
            if canon(ups) != canon(ce["upstreams"]):
                f("T-14", "completion upstreams differ from their recomputation")
            arts = [dict((k, u.get(k, "ABSENT")) for k in ("artifact", "schemaVersion", "records"))
                    for u in cw.get("artifacts", []) if isinstance(u, dict)]
            if canon(arts) != canon(ce["artifacts"]):
                f("T-14", "completion artifacts (artifact, schemaVersion, records) differ")
    # T-12 as of A13 (RC-49), kept as the mutation t12_year_only (a negative reading)
    if R["t12"] and R["t12_year_only"]:
        by_mid = dict((m["mentionId"], m) for m in ml)
        for a in out["authorship"]:
            m = by_mid.get(a.get("mentionId"))
            if m is None:
                f("T-12", "authorship line for a mentionId outside B-3")
                continue
            wl = [w for w in run["works"] if w.get("decodes", True)
                  and w["runOfOrigin"] == m["runOfOrigin"] and w["workId"] == m["workId"]]
            want = wl[0]["year"] if len(wl) == 1 else "NO-SINGLE-WORKS-LINE"
            got = a.get("year", "ABSENT")
            if got != want or type(got) is not type(want):
                f("T-12", "authorship year %r for %s, recomputed %r" % (got, m["mentionId"], want))
    return fails


# s2.1 'Staged copy' (A15c RC-124, A15d RC-133, RC-138): after the gate pass decided none of X-1
# to X-9 and X-11 to X-14, the copy pass reads the decision run a second time by the same
# mechanism, re-reads Dc and the outcome, and copies exactly the files the gate pass's Dc lists,
# each verified against the SHA-256 that the gate pass's Dc lists. Any other classification, a
# completion whose bytes differ from the gate pass's, a listed file not present or not copied, or a
# copy without its listed SHA-256 is an operational stop (s11 'Operational stops'): no X-ID, nothing
# published, never a change of binding. The copy pass is modelled ABSTRACTLY (A-34): an entry's
# `copyPass` holds patch operations, relative to the entry, that give what the copy pass reads;
# absent, it reads what the gate pass read. The stop causes are test-local labels (A-35).
COPY_STOPS = ["COPY_PASS_RUN_DIRECTORY", "COPY_PASS_COMPLETION_NOT_PRESENT",
              "COPY_PASS_COMPLETION_CHANGED", "COPY_PASS_OUTCOME_NOT_ACCEPTED",
              "COPY_PASS_FILE_NOT_PRESENT", "COPY_NOT_WRITTEN", "COPY_SHA_MISMATCH"]
ENCODER_STOP = "COMPLETION_ENCODER_REFUSED"


def copy_pass_stop(run, R):
    """None when the copy pass completes, else its stop cause (one of COPY_STOPS)."""
    e = run["slots"]["decision"][0]
    cp = e.get("copyPass")
    if cp is None:
        return None
    e2 = copy.deepcopy(e)
    del e2["copyPass"]
    apply_patch(e2, cp.get("patch", []))
    if isinstance(e2.get("dc"), dict):
        for f in e2["dc"].get("files", []):
            src = f.pop("sha256From", None)
            if src is not None:
                f["sha256"] = sha_form(sha256hex(file_bytes(e2["tree"].get(src, {}))))
    # step (i): the run directory opens and gives a SecureDirectoryStream
    if e2.get("runDir", "secure") != "secure":
        return "COPY_PASS_RUN_DIRECTORY"
    # completion read (c), with the byte bound
    st = "missing" if e2.get("dc") is None else e2.get("dcState", "regular")
    if st not in COMPLETION_PRESENT or over_bound(e2.get("dcChannelBytes"), R):
        return "COPY_PASS_COMPLETION_NOT_PRESENT"
    gate_dc = e["dc"]
    if R["copy_trusts_own_dc"]:
        listed = e2["dc"]["files"]             # wrong reading: its own list and its own hashes
    else:
        if canon(e2["dc"]) != canon(gate_dc) or bool(e2.get("dcBytesNotJson")) != bool(
                e.get("dcBytesNotJson")):
            return "COPY_PASS_COMPLETION_CHANGED"
        listed = gate_dc["files"]
    # outcome read (o): accepted by the outcome rule (its bytes need not equal the gate pass's)
    if outcome_problem(e2.get("outcome"), gate_dc, R) is not None:
        return "COPY_PASS_OUTCOME_NOT_ACCEPTED"
    for f in listed:
        node = e2["tree"].get(f["path"], {"state": "missing"})
        if node.get("state") not in PRESENT_STATES or over_bound(node.get("channelBytes"), R):
            return "COPY_PASS_FILE_NOT_PRESENT"
        if node.get("copyWriteFails"):
            return "COPY_NOT_WRITTEN"
        if not digest_eq(sha_form(sha256hex(file_bytes(node))), f["sha256"], R):
            return "COPY_SHA_MISMATCH"
    return None


def encoder_refuses(run):
    """s7.6 'An emitted record that cannot be encoded', second exception (A15c RC-126, A15d
    RC-132): whether the completion's encoder refuses the computed completion value in a member no
    invariant recomputes (files, jobs, an upstream's runDir). Abstract (A-37): the codec and the
    jobs shape are domain-engineer's and hadoop-engineer's."""
    return run["resolution"].get("completionEncoder", "accepts") == "refuses"


def stopped(state, cause):
    return {"refused": False, "operationalStop": cause, "state": state, "refusals": [],
            "failedInvariants": []}


def x15_holds(run, records, out, R):
    """X-15 (A15 RC-75, A15b RC-108): decided on the researcher-v1 rows as T-14 recomputes them
    (never on what the implementation computed, unless the wrong reading x15_on_computed)."""
    rows = out["researchers"] if R["x15_on_computed"] else list(
        recompute_all(run, records)["researchers"].values())
    return any(researcher_row_problem(r) for r in rows)


def no_group_selected(run, records):
    """s7.4 T-9 'Two or more groups' (A17b, A17d): some component the T-14 recomputation mints
    has an anchor value carried by two or more family-G groups (distinct group IDs, s2.2 GRP), so
    this label selects no group for it (NO_GROUP_RECOMPUTATION)."""
    return any(r.get("anchorGroupId") == NO_GROUP_RECOMPUTATION
               for r in recompute_all(run, records)["membership"].values())


def derive(run, rules=None, check=True):
    R = dict(DEFAULT_RULES)
    R.update(rules or {})
    # s2.2 CFG and B-2 'Run paths' (A16 RC-150..RC-153): decided before the gate pass, so no
    # binding state, no rule and no listing, whatever else the input holds (DRAFT included)
    pre = pre_gate_stop(run, R)
    if pre:
        return stopped(None, pre)
    ev = evaluate(run, R)
    if ev.get("blocked"):
        # mutations only (completion_open_fifo, completion_by_path): the run hangs, no listing
        return {"refused": False, "blocked": True, "state": ev["state"], "refusals": [],
                "failedInvariants": []}
    if ev["refusals"]:
        return {"refused": True, "state": ev["state"], "refusals": ev["refusals"],
                "failedInvariants": []}
    # s2.1 'Staged copy' (A15d RC-133): only when the gate pass decided none of the rules decided
    # before computation does the copy pass run; its stop is never a refusal
    stop = copy_pass_stop(run, R)
    if stop:
        if R["copy_stop_refuses"]:
            return {"refused": True, "state": ev["state"], "refusals": ["X-2"],
                    "failedInvariants": []}
        return stopped(ev["state"], stop)
    out = emit(run, compute_core(run, ev["records"], R), R)
    enc = encoder_refuses(run)
    if enc and R["encoder_suppresses_x15"]:
        return stopped(ev["state"], ENCODER_STOP)
    # s11: X-15 only in S4 when none of X-1..X-9 and X-11..X-14 holds; X-10 only when no other
    # rule, X-15 included, holds
    if R["x15"] and x15_holds(run, ev["records"], out, R):
        return {"refused": True, "state": ev["state"], "refusals": ["X-15"],
                "failedInvariants": []}
    if enc and R["encoder_suppresses_x10"]:
        return stopped(ev["state"], ENCODER_STOP)
    if check and not R["t9_group_winner"] and no_group_selected(run, ev["records"]):
        # s7.4 T-9 'Two or more groups' and s11 (ao) (A17b, A17d; record 486 F-3): for a minted
        # component whose anchor value has two or more groups (distinct group IDs, s2.2 GRP), no
        # anchorGroupId, null included, is the recomputation, so X-10's condition holds whatever
        # the producer writes (through T-9 when a written row carries the researcher ID, else
        # through T-1, T-10, T-14 and T-7). The text pins no failing set for that output, so
        # none is stored: no failedInvariants and no failureMessages
        return {"refused": True, "state": ev["state"], "refusals": ["X-10"]}
    if check:
        fails = check_invariants(run, out, ev["records"], R)
        if fails:
            return {"refused": True, "state": ev["state"], "refusals": ["X-10"],
                    "failedInvariants": sorted(set(t for t, _ in fails), key=lambda t: int(t[2:])),
                    "failureMessages": sorted(set(m for _, m in fails))}
    # s7.6 (A15d RC-132): an encoder refusal of the computed completion while T-1..T-14 all hold
    # and X-15 does not is an operational stop: no X-ID, nothing published, no completion staged
    if enc:
        if R["encoder_refusal_x10"]:
            return {"refused": True, "state": ev["state"], "refusals": ["X-10"],
                    "failedInvariants": []}
        return stopped(ev["state"], ENCODER_STOP)
    return {"refused": False, "state": ev["state"], "refusals": [], "failedInvariants": [],
            "outputs": out}


def result_with_outputs(run, out, enc=False, R=None):
    """s7.4 T-9 failure inputs and the s11 output-failure inputs: the run's result when an
    implementation computes `out` for `run` and its completion encoder accepts (enc False) or
    refuses (enc True) the computed completion value: ("REFUSED", listing), ("OPERATIONAL_STOP",
    []) or ("PRODUCED", []). X-15 first, then X-10 (only when no other rule holds, s11), then the
    encoder (s7.6, A15d RC-132)."""
    R = R or DEFAULT_RULES
    if pre_gate_stop(run, R):
        return "OPERATIONAL_STOP", []
    ev = evaluate(run, R)
    if ev["refusals"]:
        return "REFUSED", ev["refusals"]
    if copy_pass_stop(run, R):
        return ("REFUSED", ["X-2"]) if R["copy_stop_refuses"] else ("OPERATIONAL_STOP", [])
    if enc and R["encoder_suppresses_x15"]:
        return "OPERATIONAL_STOP", []
    if R["x15"] and x15_holds(run, ev["records"], out, R):
        return "REFUSED", ["X-15"]
    if enc and R["encoder_suppresses_x10"]:
        return "OPERATIONAL_STOP", []
    if check_invariants(run, out, ev["records"], R):
        return "REFUSED", ["X-10"]
    if enc:
        return ("REFUSED", ["X-10"]) if R["encoder_refusal_x10"] else ("OPERATIONAL_STOP", [])
    return "PRODUCED", []


def encoder_refuses_in(desc):
    """An output-failure input whose computed completion value its encoder refuses (A-37)."""
    return desc.startswith("(d3) encoder refuses")


def listing_with_outputs(run, out, enc=False):
    """The listing of result_with_outputs ([] when not refused)."""
    return result_with_outputs(run, out, enc)[1]


def draft_of(run):
    """The same presented input while this file is DRAFT (s0 Examples, s11 item 3)."""
    r = copy.deepcopy(run)
    r["acc"] = []          # s2.2 ACC: empty while this file is DRAFT
    r[P_KEY] = draft_policy_sha()   # order 574: the pinned DRAFT bytes, never the live file
    return r


BULKY = ["membership", "authorship", "mappingDecisions", "researchers", "reviewItems",
         "effectiveDecisions", "components"]


def compact(result, n_mentions):
    if n_mentions <= LARGE or "outputs" not in result:
        return result
    r = dict(result)
    o = dict(r["outputs"])
    for k in BULKY:
        o[k] = {"count": len(o[k]), "sha256": sha256hex(canon(o[k]))}
    r["outputs"] = o
    return r


# ---------------------------------------------------------------- the vectors (SYNTHETIC)

def pair_spec(dk, ok, dw, ow, outcome="ACCEPTED"):
    return {"mentions": [[dk, dw, 0], [ok, ow, 0]], "decisions": [[dk, ok, outcome]]}


def merge(*specs):
    out = {"mentions": [], "decisions": [], "names": {}, "suffix": {}, "orcid": {},
           "openalex": {}}
    for s in specs:
        out["mentions"] += s.get("mentions", [])
        out["decisions"] += s.get("decisions", [])
        for k in ("names", "suffix", "orcid", "openalex"):
            out[k].update(s.get(k, {}))
    return out


def star(n_openalex, anchor):
    m = [["d0", "dWstar", 0]] + [["o%d" % i, "oWstar%d" % i, 0] for i in range(1, n_openalex + 1)]
    return {"mentions": m, "decisions": [["d0", "o%d" % i, "ACCEPTED"]
                                         for i in range(1, n_openalex + 1)],
            "openalex": {"o1": [anchor]}}


def specs():
    V = []

    def add(name, source, description, spec):
        V.append({"name": name, "source": source, "description": description, "spec": spec})

    # --- policy s10
    x1 = {"mentions": [["d11", "dW1", 0], ["o11", "oW1", 0]],
          "decisions": [["d11", "o11", "ACCEPTED"]], "openalex": {"o11": ["A1101"]}}
    add("x1", "policy s10 X1", "Clean two-source cluster; A<p> := A1101.", x1)
    x1n = copy.deepcopy(x1)
    x1n["openalex"] = {}
    add("x1-no-anchor", "policy s10 X1 (variant)", "X1 with no OpenAlex author ID (rung 4).", x1n)
    x1o = copy.deepcopy(x1)
    x1o["orcid"] = {"d11": ["X"]}
    add("x1-orcid", "policy s7.4 T-9 failure input (C)", "X1 with d11 also carrying ORCID-X.", x1o)
    x2 = {"mentions": [["d21", "dW21", 0], ["d22", "dW22", 0], ["o21", "oW21", 0],
                       ["o22", "oW22", 0]],
          "decisions": [["d21", "o21", "ACCEPTED"], ["o21", "d22", "ACCEPTED"],
                        ["d22", "o22", "ACCEPTED"], ["d21", "o22", "REJECTED"]]}
    add("x2", "policy s10 X2", "Transitive chain broken by a REJECT.", x2)
    x3 = {"mentions": [["d31", "dW31", 0], ["o31", "oW31", 0]],
          "decisions": [["d31", "o31", "ACCEPTED"]], "orcid": {"d31": ["X"], "o31": ["Y"]}}
    add("x3", "policy s10 X3", "Two ORCIDs.", x3)
    x3v = copy.deepcopy(x3)
    x3v["orcid"] = {"o31": ["X", "Y"]}
    add("x3-variant", "policy s10 X3 variant", "o31 alone carries ORCID-X and ORCID-Y.", x3v)
    # A9 (record 147): position 1 of each work holds d43 / o43 (work-v1 position = index), with no
    # published candidate, so both are UNCOVERED
    x4 = {"mentions": [["d41", "dW4", 0], ["d42", "dW4", 2], ["o41", "oW4", 0], ["o42", "oW4", 2],
                       ["d43", "dW4", 1], ["o43", "oW4", 1]],
          "names": {"d41": "Synthetic Repeated Name", "d42": "Synthetic Repeated Name",
                    "o41": "Synthetic Repeated Name", "o42": "Synthetic Repeated Name",
                    "d43": "Synthetic Other Name", "o43": "Synthetic Other Name"},
          "decisions": [["d41", "o41", "ACCEPTED"], ["d42", "o42", "ACCEPTED"],
                        ["d42", "o41", "ACCEPTED"]]}
    add("x4", "policy s10 X4", "Same work, repeated name.", x4)
    x4c = copy.deepcopy(x4)
    x4c["decisions"] = x4c["decisions"][:2]
    add("x4-contrast-unanchored", "policy s10 X4 contrast",
        "Without the third decision; no OpenAlex author ID stated in X4.", x4c)
    x4a = copy.deepcopy(x4c)
    x4a["openalex"] = {"o41": ["A41"], "o42": ["A42"]}
    add("x4-contrast-two-anchors", "policy s10 X4 contrast",
        "Without the third decision; o41 carries A41 and o42 carries A42.", x4a)
    x4s = copy.deepcopy(x4c)
    x4s["openalex"] = {"o41": ["A40"], "o42": ["A40"]}
    add("x4-contrast-shared-anchor", "policy s10 X4 contrast (adversarial)",
        "Without the third decision; o41 and o42 both carry A40 (C-7).", x4s)
    x5 = {"mentions": [["d51", "dW51", 0], ["o51", "oW51", 0], ["d52", "dW52", 0],
                       ["o52", "oW52", 0]],
          "decisions": [{"pair": ["d51", "o51"], "outcome": "ACCEPTED", "digest": "in-1"},
                        {"pair": ["d51", "o51"], "outcome": "UNRESOLVED", "digest": "in-2"},
                        ["d52", "o52", "ACCEPTED"], ["d52", "o52", "ACCEPTED"]]}
    add("x5", "policy s10 X5", "Disagreeing duplicates and a byte-identical repeat.", x5)
    x5r = copy.deepcopy(x5)
    x5r["decisions"][0]["reversed"] = True
    add("x5-refused-reversed", "policy s10 X5 refused variant", "A record out of PairOrder.", x5r)
    x5c = copy.deepcopy(x5)
    x5c["decisions"][0]["forceId"] = "collide"
    x5c["decisions"][1]["forceId"] = "collide"
    add("x5-refused-collision", "policy s10 X5 refused variant",
        "Two records with one md2 ID and different outcomes.", x5c)
    x6 = {"mentions": [["d61", "dW61", 0], ["d62", "dW62", 0], ["o61", "oW61", 0],
                       ["o62", "oW62", 0], ["o63", "oW63", 0]],
          "decisions": [["d61", "o61", "REJECTED"], ["d61", "o62", "REJECTED"],
                        ["d62", "o63", "UNRESOLVED"]]}
    add("x6", "policy s10 X6", "Unlinked mentions.", x6)
    x7 = {"mentions": [["d71", "dW71", 0]], "decisions": []}
    add("x7", "policy s10 X7", "Uncovered mention.", x7)
    x8 = {"mentions": [["d81", "dW81", 0], ["o81", "oW81", 0], ["o82", "oW82", 0]],
          "decisions": [["d81", "o81", "ACCEPTED"]],
          "openalex": {"o81": ["A1801"], "o82": ["A1801"]}}
    add("x8", "policy s10 X8", "One OpenAlex author on two works; A<q> := A1801.", x8)
    x8c = copy.deepcopy(x8)
    x8c["mentions"].append(["d82", "dW82", 0])
    x8c["decisions"].append(["d82", "o82", "ACCEPTED"])
    add("x8-contrast", "policy s10 X8 contrast", "Add d82 and (d82, o82) ACC.", x8c)
    x9 = {"mentions": [["d91", "dW91", 0], ["d92", "dW92", 0], ["o91", "oW91", 0]],
          "suffix": {"d91": "S1", "d92": "S2"}, "openalex": {"o91": ["A91"]},
          "decisions": [["d91", "o91", "ACCEPTED"], ["d92", "o91", "ACCEPTED"]]}
    add("x9", "policy s10 X9", "Different DBLP homonym suffixes.", x9)
    x9e = copy.deepcopy(x9)
    # 5A-TE-19 (record 418 M-3): the policy's empty suffix is null or the zero-length string, and
    # the zero-length case is unreachable on valid input (s2 'Homonym suffixes' :64: author-
    # mention-v1 refuses a blank homonymSuffix); it is presented as null (s11 :712 (d)), so this
    # vector now has the input of x9-contrast-null and is kept under its name for its STATED items
    x9e["suffix"]["d92"] = None
    add("x9-contrast-empty", "policy s10 X9 contrast; adversarial C-8 empty suffix one side",
        "d92 has an empty suffix, presented as null (s2 :64; the zero-length string does not "
        "decode under author-mention-v1).", x9e)
    x9n = copy.deepcopy(x9)
    del x9n["suffix"]["d92"]
    add("x9-contrast-null", "policy s10 X9 contrast; adversarial C-8 empty suffix one side",
        "d92 suffix is null.", x9n)
    x10 = {"mentions": [["d101", "dW101", 0], ["o101", "oW101", 0], ["d102", "dW102", 0],
                        ["o102", "oW102", 0]],
           "orcid": {"d101": ["X"], "d102": ["X"]},
           "openalex": {"o101": ["A101"], "o102": ["A102"]},
           "decisions": [["d101", "o101", "ACCEPTED"], ["d102", "o102", "ACCEPTED"]]}
    add("x10", "policy s10 X10", "One ORCID on two researchers.", x10)
    add("combined-x1-x2-x6-x7", "policy s10 combined table", "X1, X2, X6 and X7 in one run.",
        merge(x1, x2, x6, x7))
    # --- policy s4.4 failure inputs, s7.4 T-9 failure input (B), s2 consequence
    fa = merge(pair_spec("d1", "o1", "dW1", "oW1"), pair_spec("d2", "o2", "dW2", "oW2"),
               pair_spec("d3", "o3", "dW3", "oW3"))
    fa["openalex"] = {"o1": ["A1"], "o2": ["A1"], "o3": ["A1"]}
    fa["orcid"] = {"d1": ["X"], "d2": ["X"]}
    add("c7-failure-a", "policy s4.4 failure input (A)", "Three M0 components share A1.", fa)
    fb = merge(pair_spec("d1", "o1", "dW1", "oW1"), pair_spec("d2", "o2", "dW2", "oW2"),
               pair_spec("d3", "o3", "dW3", "oW3"),
               {"mentions": [["d4", "dW4", 0], ["o4", "oW4", 0], ["o5", "oW5", 0]],
                "decisions": [["d4", "o4", "ACCEPTED"], ["d4", "o5", "ACCEPTED"]]})
    fb["openalex"] = {"o1": ["A1"], "o2": ["A1"], "o3": ["A2"], "o5": ["A2"], "o4": ["A1"]}
    add("c7-failure-b", "policy s4.4 failure input (B)", "K4 blocked by C-5 is not in M0.", fb)
    t9b = {"mentions": [["d1", "dW1", 0], ["o1", "oW1", 0], ["o2", "oW2", 0]],
           "decisions": [["d1", "o1", "ACCEPTED"], ["d1", "o2", "ACCEPTED"]],
           "openalex": {"o1": ["A1"], "o2": ["A1"]}}
    add("t9-failure-b", "policy s7.4 T-9 failure input (B)",
        "Minted {d1, o1, o2}; both OpenAlex members carry A1.", t9b)
    s2 = {"mentions": [["d1", "dW1", 0], ["o1", "oW1", 0]],
          "decisions": [["d1", "o1", "ACCEPTED"]], "orcid": {"d1": ["X"]},
          "openalex": {"o1": ["A1"]}, "counters": {"NOT_NORMALIZED_ORCID": 1}}
    add("s2-consequence", "policy s2 Normalized values only (A9: o1 carries A1)",
        "d1 valid ORCID-X; o1 checksum-invalid ORCID (no J03 observation, header counter 1) and A1.",
        s2)
    s2a = copy.deepcopy(s2)
    s2a["openalex"] = {"o1": ["A5"]}
    add("s2-consequence-anchored", "policy s2 (variant)", "As s2-consequence, o1 carries A5.", s2a)
    s2u = copy.deepcopy(s2)
    s2u["openalex"] = {}
    add("s2-consequence-unanchored", "policy s2 (variant; the A3 form of the example)",
        "As s2-consequence, but o1 carries no OpenAlex author ID: unanchored, still counted in "
        "componentsWithSingleAssertedOrcid.", s2u)
    add("s8-2-k2000-scope", "policy s8.2", "No candidate run and no decision run bound.",
        {"mentions": [["d1", "dW1", 0], ["d2", "dW2", 0]], "decisions": [],
         "config": {"candidateRunBound": False, "decisionRunBound": False,
                    "decisionRunIds": []}})
    add("s8-3-candidate-a-scope", "policy s8.3", "A candidate run but no decision run.",
        {"mentions": [["d1", "dW1", 0], ["o1", "oW1", 0]], "decisions": [],
         "extraCandidates": [["d1", "o1"]],
         "config": {"decisionRunBound": False, "decisionRunIds": []}})
    # --- record 96 examples
    ra = pair_spec("d1", "o1", "dW1", "oW1")
    ra["openalex"] = {"o1": ["A1"]}
    rb = pair_spec("d2", "o2", "dW2", "oW2")
    rb["orcid"] = {"d2": ["B"], "o2": ["B"]}
    rc = {"mentions": [["d3", "dW3", 0], ["o3", "oW3", 0], ["o4", "oW4", 0]],
          "decisions": [["d3", "o3", "ACCEPTED"], ["d3", "o4", "ACCEPTED"]],
          "openalex": {"o3": ["A3"], "o4": ["A4"]}}
    rd = merge(pair_spec("d5", "o5", "dW5", "oW5"), pair_spec("d6", "o6", "dW6", "oW6"))
    rd["openalex"] = {"o5": ["A5"], "o6": ["A5"]}
    re_ = {"mentions": [["d7", "dW7", 0], ["d8", "dW8", 0], ["o7", "oW7", 0]],
           "suffix": {"d7": "S1", "d8": "S2"}, "openalex": {"o7": ["A7"]},
           "decisions": [["d7", "o7", "ACCEPTED"], ["d8", "o7", "ACCEPTED"]]}
    rf = merge(pair_spec("d9", "o9", "dW9", "oW9"), pair_spec("d10", "o10", "dW10", "oW10"))
    rf["orcid"] = {"d9": ["X"], "d10": ["X"]}
    rf["openalex"] = {"o9": ["A9"], "o10": ["A10"]}
    add("r96-a", "record 96 (a)", "", ra)
    add("r96-b", "record 96 (b)", "", rb)
    add("r96-c", "record 96 (c)", "", rc)
    add("r96-d", "record 96 (d)", "", rd)
    add("r96-e", "record 96 (e)", "", re_)
    rec = copy.deepcopy(re_)
    rec["suffix"]["d8"] = None      # 5A-TE-19: the empty suffix presented as null (s2 :64)
    add("r96-e-contrast", "record 96 (e) contrast",
        "d8 suffix empty, presented as null (s2 :64).", rec)
    add("r96-f", "record 96 (f)", "", rf)
    g = merge(ra, rb, rc, rd, re_, rf, {"mentions": [["d11", "dW11", 0]]},
              pair_spec("d12", "o12", "dW12", "oW12", "REJECTED"),
              pair_spec("d13", "o13", "dW13", "oW13", "UNRESOLVED"))
    g["counters"] = {"NOT_NORMALIZED_ORCID": NR, "NOT_NORMALIZED_OPENALEX_AUTHOR": 0,
                     "PARTNERS_WITH_WITHHELD": 0}
    add("r96-g", "record 96 (g)", "Combined run (a)-(f) plus d11, (d12,o12) REJ, (d13,o13) UNR.", g)
    # --- adversarial
    c8 = copy.deepcopy(x9)
    c8["mentions"].append(["d93", "dW93", 0])
    c8["decisions"].append(["d93", "o91", "ACCEPTED"])
    c8["suffix"] = {"d91": "S1", "d92": None, "d93": "S1"}   # 5A-TE-19: empty as null (s2 :64)
    add("adv-c8-same-and-empty", "adversarial C-8",
        "Suffixes S1, empty (null) and S1: one distinct non-empty value, no fire.", c8)
    c8b = copy.deepcopy(x9)
    c8b["suffix"] = {"d91": "S1", "d92": "S1 "}
    add("adv-c8-exact-bytes", "adversarial C-8", "Suffixes 'S1' and 'S1 ' differ as bytes.", c8b)
    c8c = copy.deepcopy(x9)
    c8c["suffix"] = {"d91": "S1", "o91": "S9"}
    add("adv-c8-openalex-suffix-ignored", "adversarial C-8",
        "An OpenAlex line carrying a suffix field is never read; d92 null.", c8c)
    c7x = merge(pair_spec("d1", "o1", "dW1", "oW1"), pair_spec("d2", "o2", "dW2", "oW2"),
                {"mentions": [["d3", "dW3", 0], ["o3", "oW3", 0]],
                 "decisions": [["d3", "o3", "ACCEPTED"]]})
    c7x["openalex"] = {"o1": ["A1"], "o2": ["A1"], "o3": ["A1"]}
    c7x["suffix"] = {}
    c7x["orcid"] = {"d3": ["X"], "o3": ["Y"]}
    add("adv-c7-two-components-and-blocked-third", "adversarial C-7 across two components",
        "K1, K2 share A1 in M0; K3 also carries A1 but is blocked by C-4, so never cited.", c7x)
    c7u = merge(pair_spec("d1", "o1", "dW1", "oW1"), pair_spec("d2", "o2", "dW2", "oW2"))
    c7u["extraObservations"] = [["o1", NS_OA, "A1", "second-origin"]]
    c7u["openalex"] = {"o1": ["A1"], "o2": ["A2"]}
    add("adv-two-observations-same-value", "adversarial T-9 provenance",
        "o1 holds two J03 observations of A1; Q holds both.", c7u)
    nrh = copy.deepcopy(x1)
    nrh["counters"] = {"NOT_NORMALIZED_ORCID": None, "NOT_NORMALIZED_OPENALEX_AUTHOR": None,
                       "PARTNERS_WITH_WITHHELD": None}
    add("adv-not-recorded-header-only", "adversarial F1",
        "Header-only counters not recorded: NOT_RECORDED written, the run proceeds.", nrh)
    nrs = copy.deepcopy(x1)
    nrs["counters"] = {"SIDES_MENTION": None}
    add("adv-not-recorded-sides-mention", "adversarial F1",
        "SIDES_MENTION not recorded: T-4 fails, X-10 refuses.", nrs)
    nrj = copy.deepcopy(merge(x1, x7))
    nrj["counters"] = {j06_counter("OVER_CAP"): None}
    add("adv-not-recorded-j06", "adversarial F1",
        "J06 OVER_CAP counter not recorded: T-3 fails, X-10 refuses.", nrj)
    sm = copy.deepcopy(x1)
    sm["counters"] = {"SIDES_MENTION": 3}
    add("adv-sides-mention-mismatch", "adversarial T-4", "SIDES_MENTION 3 for 2 mentions.", sm)
    jm = merge(x1, x7)
    jm["counters"] = {j06_counter("NO_CROSS_SOURCE_PARTNER"): 0, j06_counter("OVER_CAP"): 1}
    add("adv-j06-split-moved", "adversarial T-3",
        "Uncovered 1 with the counter sum 1 under OVER_CAP: T-3 holds, split copied as recorded.",
        jm)
    jm2 = merge(x1, x7)
    jm2["counters"] = {j06_counter("NO_CROSS_SOURCE_PARTNER"): 2}
    add("adv-j06-mismatch", "adversarial T-3", "Uncovered 1 but the counters sum to 2.", jm2)
    d3 = {"mentions": [["d1", "dW1", 0], ["o1", "oW1", 0]],
          "decisions": [{"pair": ["d1", "o1"], "outcome": "ACCEPTED", "digest": "in-1"},
                        {"pair": ["d1", "o1"], "outcome": "ACCEPTED", "digest": "in-1"},
                        {"pair": ["d1", "o1"], "outcome": "UNRESOLVED", "digest": "in-2"}]}
    add("adv-dup-disagree-with-repeat", "adversarial D-4",
        "ACC, a byte-identical ACC repeat and UNR on one pair.", d3)
    d3b = {"mentions": [["d1", "dW1", 0], ["o1", "oW1", 0], ["o2", "oW2", 0]],
           "decisions": [{"pair": ["d1", "o1"], "outcome": "CONFLICT", "digest": "c-1"},
                         {"pair": ["d1", "o1"], "outcome": "CONFLICT", "digest": "c-2"},
                         {"pair": ["d1", "o2"], "outcome": "ACCEPTED", "digest": "a-1"},
                         {"pair": ["d1", "o2"], "outcome": "REJECTED", "digest": "r-1"}]}
    add("adv-dup-both-conflict-origins", "adversarial D-3/D-4 reasons",
        "d1: one D-3 CONFLICT pair and one D-4 pair (both tokens).", d3b)
    d4i = {"mentions": [["d1", "dW1", 0], ["d2", "dW2", 0], ["o1", "oW1", 0], ["o2", "oW2", 0]],
           "decisions": [["d1", "o1", "ACCEPTED"], ["o1", "d2", "ACCEPTED"],
                         ["d2", "o2", "ACCEPTED"],
                         {"pair": ["d1", "o2"], "outcome": "ACCEPTED", "digest": "x-acc"},
                         {"pair": ["d1", "o2"], "outcome": "REJECTED", "digest": "x-rej"}],
           "openalex": {"o1": ["A1"]}}
    add("adv-dup-disagree-inside-component", "adversarial D-4 + C-2",
        "A D-4 CONFLICT pair between two members fires C-2 citing both records.", d4i)
    add("adv-oversize-1025", "adversarial C-6",
        "Star of 1 DBLP + 1024 OpenAlex = 1025 members > maxClusterMembers 1024.",
        {"generator": ["star", 1024, "A7001"]})
    add("adv-oversize-1024", "adversarial C-6 boundary",
        "Star of 1 DBLP + 1023 OpenAlex = 1024 members: C-6 does not fire; minted.",
        {"generator": ["star", 1023, "A7001"]})
    small = copy.deepcopy(x2)
    small["config"] = {"maxClusterMembers": 3}
    add("adv-oversize-small-bound", "adversarial C-6 small bound",
        "X2's 4-member component with maxClusterMembers 3: X-9 refuses the configuration.", small)
    e5c = copy.deepcopy(x1)
    e5c["config"] = {"options": ["E5-C", "E6.1-A", "E6.2-A", "E7-B"]}
    add("adv-e5c-config", "adversarial E5-C", "Configuration names E5-C: X-9.", e5c)
    e5d = copy.deepcopy(e5c)
    e5d["decisions"].append({"pair": ["d11", "X"], "outcome": "ACCEPTED",
                             "kind": "AUTHOR_MENTION_RESEARCHER"})
    add("adv-e5c-config-and-decision", "adversarial E5-C",
        "E5-C configuration plus an AuthorMention->Researcher input decision: X-5 and X-9.", e5d)
    for nm, cfg, extra in [
        ("refuse-x1-two-decision-runs", {"decisionRunIds": ["run-a", "run-b"]}, {}),
        ("refuse-x1-two-policy-versions", {}, {"decisions": [
            {"pair": ["d11", "o11"], "outcome": "ACCEPTED", "policy": P2}]}),
        ("refuse-x2-identifier-rejects", {"identifierRejectedRecords": 1}, {}),
        ("refuse-x2-binding-mismatch", {"upstreamsMatchFieldByField": False}, {}),
        ("refuse-x6-forbidden-input", {"forbiddenInputs": ["orcid-doi-listings"]}, {}),
        ("refuse-x8-mixed-classes", {"evidenceClasses": {"dblp": "SYNTHETIC",
                                                         "openalex": "REAL_SAMPLE",
                                                         "identifier": "SYNTHETIC",
                                                         "candidate": "SYNTHETIC",
                                                         "decision": "SYNTHETIC"}}, {}),
        ("refuse-x9-draft", {"policyStatus": "DRAFT"}, {}),
        ("refuse-x9-max-members-1025", {"maxClusterMembers": 1025}, {}),
        ("refuse-x3-uncited-pair", {}, {"omitCandidates": [["d11", "o11"]]}),
        ("refuse-x4-missing-decision", {}, {"mentions": [["o12", "oW12", 0]],
                                            "extraCandidates": [["d11", "o12"]]}),
        ("refuse-x5-unknown-subject", {}, {"extraObservations": [["zz", NS_OA, "A9", "o"]]}),
        ("refuse-x7-shared-slot", {}, {"mentions": [["d12", "dW1", 0]]}),
    ]:
        s = copy.deepcopy(x1)
        s["config"] = cfg
        for k, v in extra.items():
            s[k] = s.get(k, []) + v if isinstance(v, list) else v
        add(nm, "policy s11 " + nm.split("-")[1].upper(), "Refusal.", s)
    p1 = {"mentions": [["d1", "dW1", 0], ["d2", "dW2", 0]],
          "decisions": [["d1", "d2", "ACCEPTED"]], "openalex": {"d2": ["A3"]}}
    add("adv-p1-violation-minted", "adversarial B-4 / X-13 (was T-8 via X-10 before A2)",
        "A DBLP-DBLP ACC pair that would be minted on an OpenAlex author ID: X-13 refuses before "
        "computation, so T-8 (X-10) is never evaluated.", p1)
    p1u = copy.deepcopy(p1)
    p1u["openalex"] = {}
    add("adv-p1-violation-unanchored", "adversarial B-4 / X-13 (was unrefused before A2)",
        "A DBLP-DBLP ACC pair with no anchor (would be unanchored): X-13 refuses.", p1u)
    iu = {"mentions": [["d1", "dW1", 0], ["d2", "dW2", 0], ["o1", "oW1", 0], ["o2", "oW2", 0]],
          "decisions": [["d1", "o1", "ACCEPTED"], ["d1", "o2", "ACCEPTED"],
                        ["d2", "o2", "ACCEPTED"], ["d2", "o1", "UNRESOLVED"]],
          "openalex": {"o1": ["A1"], "o2": ["A1"]}}
    add("adv-internal-unresolved", "adversarial s4.3 note",
        "UNR between two members of a minted component is not a contradiction.", iu)
    oc = {"mentions": [["d1", "dW1", 0], ["o1", "oW1", 0], ["o2", "oW2", 0]],
          "decisions": [["d1", "o1", "ACCEPTED"], ["d1", "o2", "CONFLICT"]],
          "openalex": {"o1": ["A1"]}}
    add("adv-conflict-outside-component", "adversarial s6.1",
        "d1 MAPPED although it has an incident CONFLICT to o2; o2 CONFLICT(PAIR_CONFLICT).", oc)
    wd = copy.deepcopy(x1)
    wd["workDecisions"] = [["dW1", "oW1", "ACCEPTED"]]
    add("adv-work-decision-ignored", "adversarial D-2/T-5",
        "A WORK-WORK ACC is no edge but counts in T-5.", wd)
    dn = {"mentions": [["d1", "dW1", 0], ["d2", "dW2", 0], ["o1", "oW1", 0], ["o2", "oW2", 0]],
          "names": {"d1": "Zed B", "d2": "Ann A", "o1": "Zed B", "o2": "Ann A"},
          "decisions": [["d1", "o1", "ACCEPTED"], ["d2", "o1", "ACCEPTED"],
                        ["d2", "o2", "ACCEPTED"]],
          "openalex": {"o1": ["A1"], "o2": ["A1"]}}
    add("adv-display-name-tie", "adversarial S-5", "Tie 2-2 goes to the smallest rawName.", dn)
    # 5A-TE-19 (record 418 M-3): d2 at position 1, not 3: a work-v1 line's author positions are
    # its indices 0..n-1, so a works line of authors at 0 and 3 does not decode (X-7)
    c13 = {"mentions": [["d1", "dW1", 0], ["d2", "dW1", 1], ["o1", "oW1", 0], ["o2", "oW2", 0]],
           "decisions": [["d1", "o1", "ACCEPTED"], ["d2", "o1", "ACCEPTED"],
                         ["d2", "o2", "ACCEPTED"], ["d1", "o2", "REJECTED"]],
           "openalex": {"o1": ["A1"]}}
    add("adv-c1-and-c3", "adversarial s6.1 reasons", "C-1 and C-3 fire: two tokens.", c13)
    c4a = copy.deepcopy(x1)
    c4a["orcid"] = {"d11": ["X"], "o11": ["Y"]}
    add("adv-c4-blocks-anchored", "adversarial C-4", "One OpenAlex ID but two ORCIDs: CONFLICT.",
        c4a)
    # --- 5A-TE-8: A2 pass (record 102). X4 contrast with one anchor (s10 :356, per component).
    x4o = copy.deepcopy(x4c)
    x4o["openalex"] = {"o41": ["A41"]}
    add("x4-contrast-one-anchor", "policy s10 X4 contrast (A2 :356, per component)",
        "Without the third decision; only o41 carries A41: one minted, one unanchored.", x4o)
    # --- X-13 SAME_SOURCE_PAIR (s11 :412, B-4 :37)
    xm = {"mentions": [["d1", "dW1", 0], ["d2", "dW2", 0], ["o1", "oW1", 0]],
          "decisions": [["d1", "o1", "ACCEPTED"], ["d2", "o1", "ACCEPTED"],
                        ["d1", "d2", "ACCEPTED"]],
          "openalex": {"o1": ["A1"]}}
    add("x13-dblp-dblp-accepted-minted", "policy s11 X-13 (DBLP-DBLP ACCEPTED, would be minted)",
        "{d1, d2, o1} with (d1,d2) ACC and o1 carrying A1: without X-13 it is minted with a DBLP and "
        "an OpenAlex member, so T-8 cannot catch it; X-13 refuses.", xm)
    xb = copy.deepcopy(xm)
    xb["orcid"] = {"d1": ["X"], "o1": ["Y"]}
    add("x13-dblp-dblp-accepted-blocked", "policy s11 X-13 (DBLP-DBLP ACCEPTED, not minted)",
        "As x13-dblp-dblp-accepted-minted, but C-4 would block the component: X-13 refuses.", xb)
    for oc in ("REJECTED", "UNRESOLVED", "CONFLICT"):
        xo = copy.deepcopy(xm)
        xo["decisions"][2][2] = oc
        add("x13-dblp-dblp-" + oc.lower(), "policy s11 X-13 (DBLP-DBLP, outcome %s)" % oc,
            "As x13-dblp-dblp-accepted-minted with (d1,d2) %s: X-13 holds for any outcome." % oc,
            xo)
    xoa = {"mentions": [["d1", "dW1", 0], ["o1", "oW1", 0], ["o2", "oW2", 0]],
           "decisions": [["d1", "o1", "ACCEPTED"], ["o1", "o2", "ACCEPTED"]],
           "openalex": {"o1": ["A1"]}}
    add("x13-openalex-openalex-accepted", "policy s11 X-13 (OpenAlex-OpenAlex ACCEPTED)",
        "{d1, o1, o2} with (o1,o2) ACC: would be minted on A1 and pass T-8; X-13 refuses.", xoa)
    xor = copy.deepcopy(xoa)
    xor["decisions"][1][2] = "REJECTED"
    add("x13-openalex-openalex-rejected", "policy s11 X-13 (OpenAlex-OpenAlex REJECTED)",
        "(o1,o2) REJ beside a clean (d1,o1) ACC: X-13 refuses.", xor)
    xd = copy.deepcopy(xm)
    xd["decisions"] = [["d1", "o1", "ACCEPTED"],
                       {"pair": ["d1", "d2"], "outcome": "ACCEPTED", "digest": "ss-1"},
                       {"pair": ["d1", "d2"], "outcome": "UNRESOLVED", "digest": "ss-2"}]
    add("x13-duplicate-records", "policy s11 X-13 and refusal listing (distinct IDs)",
        "Two disagreeing DBLP-DBLP records on one pair: X-13 named once.", xd)
    xw = copy.deepcopy(xm)
    xw["decisions"][2] = {"pair": ["d1", "d2"], "outcome": "ACCEPTED", "reversed": True}
    xw["config"] = {"policyStatus": "DRAFT"}
    add("x13-with-other-refusals", "policy s11 refusal listing (ascending numeric order)",
        "A reversed DBLP-DBLP record under a DRAFT configuration: X-9, X-11 and X-13, in numeric "
        "(not lexical) order.", xw)
    xc = copy.deepcopy(x1)
    xc["mentions"] = xc["mentions"] + [["d12", "dW12", 0]]
    xc["extraCandidates"] = [["d11", "d12"]]
    add("x13-same-source-candidate-no-decision", "policy s11 X-4 (record 102 R1 scope note)",
        "A published DBLP-DBLP candidate with no decision record: X-4 only; X-13 reads decision "
        "records, not candidates.", xc)
    xu = copy.deepcopy(x1)
    xu["decisions"] = xu["decisions"] + [["zz", "d11", "ACCEPTED"]]
    add("x13-unknown-endpoint", "policy s11 X-5 / X-13 scope",
        "A MENTION decision between d11 and a mention ID of no bound run (its candidate is "
        "published): X-5 only; an endpoint with no mention line has no source, so X-13 does not "
        "hold.", xu)
    xww = copy.deepcopy(x1)
    xww["extraWorks"] = ["dW2"]
    xww["workDecisions"] = [["dW1", "dW2", "ACCEPTED"]]
    add("x13-work-work-not-refused", "policy s11 X-13 scope (MENTION-MENTION only)",
        "A DBLP-DBLP WORK-WORK ACC decision: not X-13 (D-2, no edge); the run proceeds.", xww)
    z = copy.deepcopy(x1)
    z["config"] = {"decisionRunIds": []}
    add("refuse-x2-zero-decision-runs", "policy s11 refusal listing (zero decision runs)",
        "Zero decision runs presented: X-2 alone (not X-1; X-3 and X-4 not evaluated).", z)
    # --- 5A-TE-9: A3 pass (record 112). RC-1: s11 X-1 failure inputs (A), (B), (C) of :414.
    # A15: RunIds in their grammar (run- + 32 lowercase hex; a record's provenance-v1 runId)
    r1, r2 = run_id("aa1"), run_id("aa2")
    cand_c, cand_c2 = "run-5a7e0000000000000000000000000c01", "run-5a7e0000000000000000000000000c02"
    base2 = merge(pair_spec("d1", "o1", "dW1", "oW1"), pair_spec("d2", "o2", "dW2", "oW2"))
    base2["openalex"] = {"o1": ["A1"], "o2": ["A2"]}
    pairs2 = [["d1", "o1"], ["d2", "o2"]]

    def x1_failure(r2_pairs, r2_digest, r2_cand):
        sp = copy.deepcopy(base2)
        # entry 0 is R1, entry 1 is R2: each entry's completion lists its own decision file
        sp["decisions"] = ([{"pair": pr, "outcome": "ACCEPTED", "run": r1} for pr in pairs2]
                           + [{"pair": pr, "outcome": "ACCEPTED", "run": r2, "entry": 1,
                               "digest": r2_digest or "syn-input:ACCEPTED"} for pr in r2_pairs])
        sp["config"] = {"decisionRunIds": [r1, r2], "recordedCandidateRunIds": [cand_c, r2_cand]}
        return sp

    fails = [
        ("a", "R2 reruns R1 under one decision policy with the same inputDigest values: the records "
              "share md2 IDs and differ only in run provenance (X-12 if it were evaluated).",
         x1_failure(pairs2, None, cand_c)),
        ("b", "As (a), but R2 decides only half of C's published candidates (one of two).",
         x1_failure(pairs2[:1], None, cand_c)),
        ("c", "R1 and R2 completions record different candidate runs (X-2 if it were evaluated); "
              "R2's inputDigest values differ, so no md2 ID is shared.",
         x1_failure(pairs2, "syn-input:r2", cand_c2)),
    ]
    for tag, desc, sp in fails:
        add("x1-failure-%s-accepted" % tag, "policy s11 X-1 failure input (%s) :414 (A3, RC-1)"
            % tag.upper(), desc + " Accepted, options in force, 1024: [X-1].", sp)
        spd = copy.deepcopy(sp)
        spd["config"]["policyStatus"] = "DRAFT"
        add("x1-failure-%s-draft" % tag, "policy s11 X-1 failure input (%s) :414 (A3, RC-1)"
            % tag.upper(), desc + " DRAFT: [X-1, X-9].", spd)
    # RC-1: X-1 with every other rule's condition holding on the presented input
    ev = {"mentions": [["d11", "dW1", 0], ["o11", "oW1", 0], ["d12", "dW1", 0],
                       ["d13", "dW13", 0], ["o12", "oW12", 0]],
          "openalex": {"o11": ["A1101"]},
          # 5A-TE-19 (record 421): two distinct entries, so d13's line decodes (provenance-v1
          # accepts it), stays a mention line of B-3 for X-13, and meets X-7's sources clause; an
          # empty list with no sourcesPointer would not decode and would hide X-13
          "provenanceSources": {"d13": ["DBLP", "OPENALEX"]},
          "decisions": [{"pair": ["d11", "o11"], "outcome": "ACCEPTED", "forceId": "x1-ev"},
                        {"pair": ["d11", "o11"], "outcome": "UNRESOLVED", "forceId": "x1-ev"},
                        {"pair": ["d12", "o11"], "outcome": "ACCEPTED", "reversed": True},
                        {"pair": ["d13", "o11"], "outcome": "ACCEPTED", "noCandidate": True},
                        ["zz", "d11", "ACCEPTED"],
                        ["d11", "d13", "ACCEPTED"]],
          "extraCandidates": [["d11", "o12"]],
          "extraObservations": [["zz", NS_OA, "A9", "o"]]}
    ev["config"] = {"decisionRunIds": [r1, r2], "identifierRejectedRecords": 1,
                    "evidenceClasses": {"dblp": "SYNTHETIC", "openalex": "REAL_SAMPLE",
                                        "identifier": "SYNTHETIC", "candidate": "SYNTHETIC",
                                        "decision": "SYNTHETIC"}}
    add("x1-scope-only-x1", "policy s11 refusal listing :414 (A3, RC-1)",
        "Two decision runs, and the input would also raise X-2, X-3, X-4, X-5 (both parts), X-7 "
        "(both parts), X-8, X-11, X-12 and X-13 if they were evaluated: none is evaluated, [X-1].",
        ev)
    ev9 = copy.deepcopy(ev)
    ev9["config"].update({"policyStatus": "DRAFT", "forbiddenInputs": ["orcid-doi-listings"]})
    add("x1-scope-with-x6-x9", "policy s11 refusal listing :414 (A3, RC-1)",
        "As x1-scope-only-x1 plus a forbidden input and a DRAFT policy: exactly X-1, X-6 and X-9 "
        "are evaluated, [X-1, X-6, X-9].", ev9)
    evp = copy.deepcopy(ev)
    evp["config"]["decisionRunIds"] = ["run-5a7e0000000000000000000000000dec"]
    # A4/A5 (RC-12, RC-21): the second version is carried by a decision record of the one listed
    # file, the first by the completion
    evp["decisions"] = evp["decisions"] + [{"pair": ["d11", "o11"], "outcome": "ACCEPTED",
                                            "policy": P2}]
    evp["config"]["forbiddenInputs"] = ["crossref"]
    add("x1-scope-two-policy-versions", "policy s11 refusal listing :414 (A3, RC-1)",
        "One decision run with two decision-policy versions, a forbidden input, and the other "
        "rules' conditions as in x1-scope-only-x1: [X-1, X-6].", evp)
    # RC-3: a mention's source is its run of origin; provenance.sources is never read for it
    dc = copy.deepcopy(x1)
    dc["provenanceSources"] = {"d11": ["OPENALEX"], "o11": ["DBLP"]}
    add("rc3-provenance-decoy-x1", "policy s2 :47 (A3, RC-3)",
        "X1 with the single provenance.sources entries swapped (d11 says OPENALEX, o11 says DBLP): "
        "the entry is not read; outputs equal X1's.", dc)
    ds = {"mentions": [["d1", "dW1", 0], ["d2", "dW2", 0], ["o1", "oW1", 0]],
          "decisions": [["d1", "o1", "ACCEPTED"], ["d1", "d2", "ACCEPTED"]],
          "openalex": {"o1": ["A1"]}, "provenanceSources": {"d2": ["OPENALEX"]}}
    add("rc3-provenance-decoy-same-source", "policy s2 :47, s11 X-13 :412 (A3, RC-3)",
        "{d1, d2, o1} with (d1,o1) and (d1,d2) ACC and d2's single provenance entry OPENALEX: both "
        "d1 and d2 are J01 lines, so (d1,d2) is DBLP-DBLP by run of origin, X-13. Read from the "
        "entry, it would mint a 3-member researcher with no invariant failing.", ds)
    dx = copy.deepcopy(xm)
    dx["decisions"] = [["d1", "o1", "ACCEPTED"]]
    dx["mentions"] = [["d1", "dW1", 0], ["o1", "oW1", 0]]
    dx["provenanceSources"] = {"o1": ["DBLP"]}
    add("rc3-provenance-decoy-cross-source", "policy s2 :47, s11 X-13 :412 (A3, RC-3)",
        "(d1,o1) ACC with o1's single provenance entry DBLP: o1 is a J02 line, so the pair is "
        "cross-source; not refused, minted on A1.", dx)
    # RC-4: X-7 for a mention line whose provenance.sources does not have exactly one entry
    for nm, ps, desc in [("rc4-provenance-sources-empty", [], "zero entries"),
                         ("rc4-provenance-sources-two", ["DBLP", "OPENALEX"],
                          "two entries of different source types"),
                         ("rc4-provenance-sources-two-same", ["DBLP", "DBLP"],
                          "two entries of one source type")]:
        sp = copy.deepcopy(x1)
        sp["provenanceSources"] = {"d11": ps}
        add(nm, "policy s11 X-7 :406, s2 :47 (A3, RC-4)",
            "X1 with d11's provenance.sources holding %s: X-7." % desc, sp)
    sp = copy.deepcopy(x1)
    sp["provenanceSources"] = {"d11": [], "o11": ["OPENALEX", "OPENALEX"]}
    sp["mentions"] = sp["mentions"] + [["d12", "dW1", 0]]
    add("rc4-provenance-and-shared-slot", "policy s11 X-7 :406 (A3, RC-4)",
        "Both X-7 conditions hold (two bad provenance lists and a shared slot): X-7 named once.",
        sp)
    # RC-5: per record, independently
    xu2 = copy.deepcopy(x1)
    xu2["decisions"] = xu2["decisions"] + [{"pair": ["zz", "d11"], "outcome": "ACCEPTED",
                                            "noCandidate": True}]
    add("x13-unknown-endpoint-unpublished", "policy s11 refusal listing :414 (A3, RC-5, RC-7)",
        "As x13-unknown-endpoint, but its pair is not a published candidate: X-3 and X-5; never "
        "X-13 (an endpoint outside B-3).", xu2)
    one = copy.deepcopy(xm)
    one["decisions"][2] = {"pair": ["d1", "d2"], "outcome": "REJECTED", "reversed": True,
                           "noCandidate": True}
    add("rc5-one-record-three-rules", "policy s11 refusal listing :414 (A3, RC-5)",
        "One DBLP-DBLP record, out of PairOrder, citing no published candidate: that one record "
        "raises X-3, X-11 and X-13.", one)
    # RC-6: X-11 pair records only
    rr = copy.deepcopy(x1)
    rr["decisions"] = rr["decisions"] + [{"pair": ["d11", "X"], "outcome": "ACCEPTED",
                                          "kind": "AUTHOR_MENTION_RESEARCHER", "reversed": True}]
    add("rc6-researcher-endpoint-reversed", "policy s11 refusal listing :414 (A3, RC-6)",
        "An AuthorMention->Researcher input record stored researcher first: X-3 and X-5; X-11 is "
        "not evaluated on a record with a researcher endpoint.", rr)
    wr = copy.deepcopy(x1)
    wr["decisions"] = wr["decisions"] + [{"pair": ["dW1", "oW1"], "outcome": "ACCEPTED",
                                          "kind": "WORK", "reversed": True}]
    add("rc6-work-work-reversed", "policy s11 X-11 :410, :414 (A3, RC-6)",
        "A WORK-WORK record out of PairOrder: X-11 (a pair record).", wr)
    # RC-8: a same-source WORK-WORK record is not refused
    wo = copy.deepcopy(x1)
    wo["extraWorks"] = ["oW2"]
    wo["workDecisions"] = [["oW1", "oW2", "REJECTED"]]
    add("rc8-work-work-openalex-not-refused", "policy s11 refusal listing :414 (A3, RC-8)",
        "An OpenAlex-OpenAlex WORK-WORK REJ decision: not refused; no edge; coverage only.", wo)
    # Former A-13, now pinned by the s11 evaluation scope (A4, RC-11): X-2 through a field
    # mismatch is state S2, where X-13 is not evaluated
    am = copy.deepcopy(xm)
    am["config"] = {"upstreamsMatchFieldByField": False}
    add("assumption-a13-x2-mismatch-with-x13", "policy s11 evaluation scope S2 (A4 RC-11; former "
        "assumption A-13)",
        "A field-by-field binding mismatch (Cc DBLP_EXTRACT snapshot) with a DBLP-DBLP record: J01 "
        "is unbound, the state is S2 and X-13 is not evaluated, [X-2] (was [X-2, X-13] under A-13).",
        am)
    V.extend(specs_a4_a12(x1, x2, x5, x8, xm))
    V.extend(specs_a13(x1, x7, xm))
    V.extend(specs_a14(x1, x7))
    V.extend(specs_a15(x1, x2, V))
    V.extend(specs_a15d(x1, V))
    V.extend(specs_a16(x1))
    V.extend(specs_a17(x1, x8))
    return V


DC = ["slots", "decision", 0, "dc"]
TREE = ["slots", "decision", 0, "tree"]


def specs_a4_a12(x1, x2, x5, x8, xm):
    """Vectors for the A4-A12 passes (records 117-162): every s11 failure input, the s10 and s8.2
    refusals, and adversarial inputs for RC-9..RC-44. Each vector is a set of changes to the s11
    baseline (s11 'Every example and failure input')."""
    V = []

    def add(name, source, description, spec):
        V.append({"name": name, "source": source, "description": description, "spec": spec})

    def with_(base, **kw):
        s = copy.deepcopy(base)
        for k, v in kw.items():
            s[k] = v
        return s

    def p2_file(path="decisions/part-2"):
        """A listed, present file holding one canonical decision record under P2 (no candidate)."""
        return {"pair": ["d11", "o11"], "outcome": "ACCEPTED", "policy": P2, "file": path,
                "noCandidate": True}

    # --- s11 record 115 (S2)
    c2 = run_id("c02")
    add("r115-e", "policy s11 failure input (E) record 115",
        "Decision run R records candidate run C1; C2 (another RunId, otherwise valid) is presented "
        "in the candidate slot; R decides exactly C1's published candidates.",
        with_(x1, patch=[["set", ["slots", "candidate", 0, "runId"], c2],
                         ["set", ["slots", "candidate", 0, "completionSha256"],
                          completion_sha(c2)]]))
    add("r115-e-prime-classes", "policy s11 failure input (E') record 115",
        "Zero decision runs, candidate run C presented, J01 SYNTHETIC with J02 REAL.",
        with_(x1, config={"decisionRunIds": [],
                          "evidenceClasses": {"openalex": "REAL_SAMPLE_DERIVED"}}))
    sh = copy.deepcopy(x1)
    sh["mentions"] = sh["mentions"] + [["d12", "dW1", 0]]
    sh["config"] = {"decisionRunIds": []}
    add("r115-e-prime-shared-slot", "policy s11 failure input (E') record 115",
        "Zero decision runs, candidate run C presented, two J01 mention lines in one (workId, "
        "position).", sh)
    add("r115-e-prime-two-j01", "policy s11 failure input (E') record 115",
        "Zero decision runs, candidate run C presented, two entries in the J01 slot.",
        with_(x1, config={"decisionRunIds": []},
              # the second entry presents its run directory (s2.2 CFG item (5); A16 input repair)
              patch=[["append", ["slots", "j01"], {"runId": RUN_IDS["j01"],
                                                    "dir": run_dir_path("j01", RUN_IDS["j01"]),
                                                    "snapshot": SNAP_DBLP,
                                                    "evidenceClass": "SYNTHETIC",
                                                    "completionSha256":
                                                        completion_sha(RUN_IDS["j01"]),
                                                    "gateOpens": True,
                                                    "manifestPolicyVersion": LABEL_J01}]]))
    # --- s11 record 121
    f1a = copy.deepcopy(x1)
    f1a["decisions"] = f1a["decisions"] + [dict(p2_file("decisions/f2"))]
    f1a["unlisted"] = [[0, "decisions/f2"]]
    add("r121-f1a", "policy s11 failure input (F1a) record 121 (A5 RC-21, RC-22)",
        "The completion lists f1 (decisions/part-0) only; the tree also holds unlisted f2 with a "
        "decision record under P2: never read, does not unbind.", f1a)
    f1b = copy.deepcopy(x1)
    f1b["decisions"] = f1b["decisions"] + [p2_file()]
    f1b["patch"] = [["set", DC + ["decodes"], False]]
    add("r121-f1b", "policy s11 failure input (F1b) record 121",
        "The completion is truncated (does not read strictly); the tree's files hold records "
        "under P1 and P2.", f1b)
    f1c = copy.deepcopy(x1)
    f1c["decisions"] = f1c["decisions"] + [dict(p2_file(), file=DECISION_FILE)]
    f1c["patch"] = [["set", DC + ["files", 0], {"path": DECISION_FILE,
                                                "sha256": sha_form("0" * 64)}]]
    add("r121-f1c", "policy s11 failure input (F1c) record 121",
        "The completion reads strictly and names P1; it lists f1, whose bytes do not have the "
        "listed SHA-256 and which holds a decision record under P2.", f1c)
    f2 = copy.deepcopy(x1)
    f2["labels"] = {"J01": "dblp-slice-v2"}
    f2["patch"] = [["set", ["slots", "candidate", 0, "upstreams", "DBLP_EXTRACT",
                            "policyVersion"], "dblp-slice-v2"],
                   ["set", DC + ["upstreams", "DBLP_EXTRACT", "policyVersion"], "dblp-slice-v2"]]
    add("r121-f2", "policy s11 failure input (F2) record 121 (A5 RC-23, RC-24)",
        "The J01 manifest records dblp-slice-v1; every J01 works and mentions line and both "
        "recorded DBLP_EXTRACT entries carry dblp-slice-v2: bound.", f2)
    f3 = copy.deepcopy(x1)
    f3["decisions"] = [["d11", "o11", "ACCEPTED"],
                       {"pair": ["d11", "o11"], "outcome": "ACCEPTED", "form": "noncanonical"}]
    add("r121-f3", "policy s11 failure input (F3) record 121 (A5 RC-26, RC-27)",
        "Two lines with one md2 ID and equal decoded records: L1 canonical, L2 the same record "
        "with its members in another order.", f3)
    f3p = copy.deepcopy(x1)
    f3p["decisions"] = [{"pair": ["d11", "o11"], "outcome": "ACCEPTED", "form": "noncanonical"},
                        {"pair": ["d11", "o11"], "outcome": "ACCEPTED", "form": "noncanonical"}]
    add("r121-f3-prime", "policy s11 failure input (F3') record 121",
        "As (F3), but neither line is canonical.", f3p)
    # --- s11 record 129
    r2 = {"mentions": x1["mentions"] + [["o12", "oW12", 0]], "decisions": x1["decisions"],
          "openalex": x1["openalex"]}
    for pol, tag in ((DECISION_POLICY, "p1"), (P2, "p2")):
        s = copy.deepcopy(r2)
        s["decisions"] = s["decisions"] + [{"pair": ["d11", "o12"], "outcome": "ACCEPTED",
                                            "policy": pol, "file": "../R2/decisions/part-0",
                                            "noCandidate": True}]
        add("r129-a-" + tag, "policy s11 failure input (a) record 129 (A6 RC-36)",
            "R1's completion is otherwise valid but also lists ../R2/decisions/part-0; R2's tree "
            "holds an ACCEPTED record under %s; R2 is presented in no slot." % (
                "P1" if tag == "p1" else "another version"), s)
    s = copy.deepcopy(x1)
    s["decisions"] = s["decisions"] + [{"pair": ["d11", "o11"], "outcome": "ACCEPTED",
                                        "policy": P2, "file": "/runs/R2/decisions/part-0",
                                        "noCandidate": True}]
    add("r129-a-absolute", "policy s2.2 DL(e) (an absolute path), s11 (a) record 129",
        "The completion also lists an absolute path (empty first segment).", s)
    add("r129-b-same-sha", "policy s11 failure input (b) record 129",
        "The completion lists decisions/part-0 twice with equal SHA-256 values.",
        with_(x1, patch=[["append", DC + ["files"], {"path": DECISION_FILE,
                                                     "sha256From": DECISION_FILE}]]))
    add("r129-b-different-sha", "policy s11 failure input (b) record 129",
        "The completion lists decisions/part-0 twice with different SHA-256 values.",
        with_(x1, patch=[["append", DC + ["files"], {"path": DECISION_FILE,
                                                     "sha256": sha_form("1" * 64)}]]))
    add("r129-c-zero-works-j02", "policy s11 failure input (c) record 129; s2.1 zero works lines "
        "(A6 RC-35)",
        "The bound candidate run's J02 upstream is an OpenAlex run with zero works lines (every "
        "line of a non-empty input rejected, so no mention line either); d71 is the one DBLP "
        "mention.", {"mentions": [["d71", "dW71", 0]], "decisions": [], "noAutoWork": ["J02"]})
    # --- s11 record 133 (d) family (A7 RC-39, RC-40; A8)
    dd = {"mentions": [["d1", "dW1", 0], ["o1", "oW1", 0]], "decisions": [["d1", "o1", "ACCEPTED"]],
          "openalex": {"o1": ["A1"]}, "years": {"dW1": 2023}}
    add("r133-d", "policy s11 failure input (d) record 133 (A7 RC-39)",
        "dW1 year 2023, its one mention d1; o1 on oW1 carries A1; (d1, o1) ACC: d1's authorship "
        "year is 2023.", dd)
    add("r133-d-prime", "policy s11 failure input (d') record 133",
        "As (d) with dW1's year null.", with_(dd, years={"dW1": None}))
    add("r133-d2-1-equal", "policy s11 failure input (d''1) record 133 (taken as given)",
        "Two decoding J01 works lines carry dW1 (equal bytes).", with_(dd, duplicateWorks={"dW1": 1}))
    add("r133-d2-1-different", "policy s11 failure input (d''1) record 133 (taken as given)",
        "Two decoding J01 works lines carry dW1 (different bytes: another year).",
        with_(dd, duplicateWorksOtherYear=["dW1"]))
    for sub, extra in (("absent", {"dropWorks": ["dW1"]}),
                       ("undecodable", {"undecodableWorks": ["dW1"]})):
        s = with_(dd, noAutoWork=["J01"], **extra)
        add("r133-d2-2-" + sub, "policy s11 failure input (d''2) record 133 (taken as given)",
            "No decoding works line carries dW1 (%s), and J01 holds no other decoding works line."
            % ("its line is absent" if sub == "absent" else "its line does not decode"), s)
        base3 = with_(dd, mentions=dd["mentions"] + [["d2", "dW2", 0]],
                      decisions=[{"pair": ["d1", "o1"], "outcome": "ACCEPTED",
                                  "noCandidate": True}], **extra)
        add("r133-d2-3-" + sub, "policy s11 failure input (d''3) record 133",
            "dW1 has no decoding works line (%s); J01 also holds dW2 with d2; no published "
            "candidate contains d1 or dW1; the ACCEPTED record on (d1, o1) is kept." % sub, base3)
        add("r133-d2-4-" + sub, "policy s11 failure input (d''4) record 133",
            "As (d''3), but no record names d1 or o1.", with_(base3, decisions=[]))
        add("r133-d2-5-" + sub, "policy s11 failure input (d''5) record 133",
            "As (d''4), plus one canonical WORK-WORK record on (dW1, oW1) with a unique md2 ID; no "
            "published candidate is (dW1, oW1).",
            with_(base3, decisions=[{"pair": ["dW1", "oW1"], "outcome": "ACCEPTED",
                                     "kind": "WORK", "noCandidate": True}]))
        add("r133-d2-6-" + sub, "policy s11 failure input (d''6) record 133 (taken as given)",
            "As (d''3), but the candidate run still publishes (d1, o1), cited by the record.",
            with_(base3, decisions=[["d1", "o1", "ACCEPTED"]]))
    # --- s11 record 133 (e), (f) (A7 RC-41, RC-42; A11/A12 RC-44)
    alias = "decisions/alias"
    add("r133-e-hardlink", "policy s11 failure input (e) record 133 (A7 RC-42)",
        "The completion lists decisions/part-0 and decisions/alias, each with part-0's SHA-256; "
        "alias is a hard link to part-0 (one fileKey).",
        with_(x1, patch=[["copy", TREE + [DECISION_FILE], TREE + [alias]],
                         ["append", DC + ["files"], {"path": alias,
                                                     "sha256From": DECISION_FILE}]]))
    add("r133-e-symlink", "policy s11 failure input (e) record 133 (A7 RC-41)",
        "As (e), but decisions/alias is a symbolic link to part-0 (first read reports a link).",
        with_(x1, patch=[["set", TREE + [alias], {"state": "symlink", "target": DECISION_FILE}],
                         ["append", DC + ["files"], {"path": alias,
                                                     "sha256From": DECISION_FILE}]]))
    for nm, state, desc in (("file", "symlink", "decisions/part-0 is a symbolic link to "
                                                "../store/part-0"),
                            ("segment", "segment-symlink", "decisions is a symbolic link to store")):
        s = copy.deepcopy(x1)
        s["decisions"] = [{"pair": ["d11", "o11"], "outcome": "ACCEPTED", "file": "store/part-0"}]
        s["unlisted"] = [[0, "store/part-0"]]
        s["patch"] = [["set", TREE + [DECISION_FILE], {"state": state,
                                                       "target": "store/part-0"}],
                      ["append", DC + ["files"], {"path": DECISION_FILE,
                                                  "sha256From": "store/part-0"}]]
        add("r133-f-" + nm, "policy s11 failure input (f) record 133 (A7 RC-41)",
            "The completion lists decisions/part-0 with the SHA-256 of store/part-0, a regular "
            "file of R's own tree; %s." % desc, s)
    # --- s11 record 137 (g), (g') (A8 RC-43)
    g = copy.deepcopy(x1)
    g["extraWorks"] = ["dWY", "oW2"]
    g["undecodableWorks"] = ["dWY"]
    g["workDecisions"] = [["dWY", "oW2", "ACCEPTED"]]
    add("r137-g", "policy s11 failure input (g) record 137 (A8 RC-43; taken as given)",
        "J01 work wY (dWY) has one works line that does not decode and no mention line; the "
        "candidate run publishes WORK-WORK (wY, oW2) and one canonical record cites it.", g)
    gp = with_(g, undecodableWorks=[], dropWorks=["dWY"])
    add("r137-g-prime", "policy s11 failure input (g') record 137",
        "As (g), but wY has no works line at all.", gp)
    # --- s10 X7 with the candidate slot empty, s8.2 with two decision-slot entries (s0)
    add("x7-candidate-slot-empty", "policy s10 X7 (A9: candidate slot empty)",
        "X7 with the candidate slot empty: S2.",
        {"mentions": [["d71", "dW71", 0]], "decisions": [],
         "config": {"candidateRunBound": False}})
    add("s8-2-two-decision-entries", "policy s8.2 (X-1 instead when X-1 holds)",
        "No candidate run, and two decision-slot entries: S1.",
        {"mentions": [["d1", "dW1", 0], ["d2", "dW2", 0]], "decisions": [],
         "config": {"candidateRunBound": False,
                    "decisionRunIds": [RUN_IDS["decision"], run_id("de1")]}})
    # --- RC-11 evaluation scope: S3 with record conditions
    add("rc11-s3-rejected-with-x13", "policy s11 evaluation scope S3 (A4 RC-11; taken as given)",
        "All five bound, the identifier run records rejectedRecords 1, and a DBLP-DBLP record: "
        "S3 abstains as S2 does.", with_(xm, config={"identifierRejectedRecords": 1}))
    # --- RC-9 bound / unbound, field by field (B-2, s2.1)
    add("rc9-two-j01-entries-one-run", "policy B-2 (A4 RC-9: every entry counts)",
        "The J01 slot holds two entries naming one run.",
        with_(x1, patch=[["appendCopy", ["slots", "j01", 0], ["slots", "j01"]]]))
    for slot in ("candidate", "identifier", "j01", "j02"):
        add("rc9-%s-gate-refuses" % slot, "policy B-2 items 2-3 (A4 RC-9)",
            "The %s run's gate does not open it." % slot,
            with_(x1, patch=[["set", ["slots", slot, 0, "gateOpens"], False]]))
    for fld in ("runId", "snapshot", "blockingPolicyVersion", "featureSetVersion", "evidenceClass",
                "completionSha256"):
        add("rc9-candidate-%s-differs" % fld, "policy B-2 item 2, s2.1 candidate row (A5 RC-23)",
            "Dc's candidate entry records another %s." % fld,
            with_(x1, patch=[["set", DC + ["candidate", fld], completion_sha("other")
                              if fld == "completionSha256" else (
                                  run_id("0aa") if fld == "runId" else "OTHER-" + fld)]]))
    for slot in ("identifier", "j01", "j02"):
        role = ROLE_OF[slot]
        flds = [("runId", "runId", "runId"), ("snapshot", "snapshot", "snapshot"),
                ("evidenceClass", "evidenceClass", "evidenceClass"),
                ("completionSha256", "runCompletionSha256", "completionSha256")]
        if slot != "identifier":
            flds.append(("policyVersion", "policyVersion", "policyVersion"))
        for own_f, cc_f, dc_f in flds:
            add("rc9-%s-%s-differs-cc" % (slot, own_f), "policy B-2 item 3, s2.1 (A5 RC-23)",
                "The candidate run's %s entry records another %s." % (role, cc_f),
                with_(x1, patch=[["set", ["slots", "candidate", 0, "upstreams", role, cc_f],
                                  completion_sha("other") if own_f == "completionSha256"
                                  else (run_id("0aa") if cc_f == "runId"
                                        else "OTHER-" + cc_f)]]))
            add("rc9-%s-%s-differs-dc" % (slot, own_f), "policy B-2 item 3, s2.1 (A5 RC-23)",
                "The decision run's %s entry records another %s." % (role, dc_f),
                with_(x1, patch=[["set", DC + ["upstreams", role, dc_f],
                                  completion_sha("other") if own_f == "completionSha256"
                                  else (run_id("0aa") if dc_f == "runId"
                                        else "OTHER-" + dc_f)]]))
    add("rc9-dc-role-member-absent", "policy B-2 (an absent recorded member is not equal)",
        "Dc's SOURCE_NORMALIZE entry has no policyVersion member.",
        with_(x1, patch=[["del", DC + ["upstreams", "SOURCE_NORMALIZE", "policyVersion"]]]))
    add("rc9-cc-role-entry-absent", "policy B-2 (an absent recorded entry is not equal)",
        "The candidate completion has no IDENTIFIER entry.",
        with_(x1, patch=[["del", ["slots", "candidate", 0, "upstreams", "IDENTIFIER"]]]))
    add("rc23-identifier-policy-not-compared", "policy s2.1 identifier row (A5 RC-23, RC-33)",
        "The candidate run's IDENTIFIER entry records policyVersion 'synthetic-identifier-other': "
        "not compared, so bound; the header copies it as the identifier run's label.",
        with_(x1, patch=[["set", ["slots", "candidate", 0, "upstreams", "IDENTIFIER",
                                  "policyVersion"], "synthetic-identifier-other"]]))
    add("rc23-hash-written-form", "policy s2.1 'Hash forms' (A13 RC-55; was bound under A12)",
        "Dc's candidate entry writes the candidate completion SHA-256 as sha256: with upper-case "
        "hex: not the one form, so Dc does not read strictly (S2).",
        with_(x1, patch=[["set", DC + ["candidate", "completionSha256"],
                          SHA_PREFIX + completion_sha(RUN_IDS["candidate"])[7:].upper()]]))
    # --- RC-12, RC-21, RC-22 (B-2 item 1, X-1)
    add("rc12-two-entries-one-run", "policy s11 X-1 (A4 RC-12: entries, even naming one run)",
        "Two decision-slot entries naming one run.",
        with_(x1, config={"decisionRunIds": [RUN_IDS["decision"], RUN_IDS["decision"]]}))
    add("rc12-dc-names-p2-records-p1", "policy s11 X-1, s2.2 X-1 row (A5 RC-21)",
        "One entry; the completion names P2 while its listed file's records are under P1.",
        with_(x1, patch=[["set", DC + ["decisionPolicyVersion"], P2]]))
    add("rc22-dc-other-runid", "policy B-2 item 1 (A5 RC-22)",
        "The completion names another RunId than its entry.",
        with_(x1, patch=[["set", DC + ["runId"], run_id("dee")]]))
    add("rc22-dc-other-snapshot", "policy B-2 item 1 (A5 RC-22)",
        "The completion names another snapshot than its entry.",
        with_(x1, patch=[["set", DC + ["snapshot"], "SYNTHETIC-OTHER-SNAPSHOT"]]))
    add("rc22-dc-absent", "policy B-2 item 1 (completion absent)", "No completion.",
        with_(x1, patch=[["set", DC, None]]))
    add("rc22-listed-file-absent", "policy B-2 item 1 (A5 RC-22)",
        "The completion also lists decisions/part-1, which does not exist (first read: no such "
        "file).", with_(x1, patch=[["append", DC + ["files"], {"path": "decisions/part-1",
                                                                "sha256": sha_form("2" * 64)}]]))
    add("rc22-listed-sha-mismatch", "policy B-2 item 1 (A5 RC-22)",
        "The listed file's bytes do not have its listed SHA-256 (records under P1 only).",
        with_(x1, patch=[["set", DC + ["files", 0], {"path": DECISION_FILE,
                                                     "sha256": sha_form("0" * 64)}]]))
    # --- RC-13 cites; RC-15 X-6; RC-16 X-7; RC-17/RC-30 X-8; RC-18 X-9; RC-19 X-13
    add("rc13-candidate-id-mismatch", "policy s11 X-3 (A4 RC-13)",
        "The record's pair is a published candidate but its candidateId names no candidate: X-3; "
        "the candidate is still cited (by pair), so no X-4.",
        with_(x1, decisions=[{"pair": ["d11", "o11"], "outcome": "ACCEPTED",
                              "candidateIdOverride": "mc1:" + "0" * 32}]))
    cr = copy.deepcopy(x1)
    cr["labels"] = {"J02": "crossref-sample-v1"}
    cr["patch"] = [["set", ["slots", "j02", 0, "forbiddenKind"], True]]
    add("rc15-crossref-j02-in-slot", "policy s11 X-6 (A4 RC-15)",
        "A Crossref J02 run (its lines carry a Crossref label) in the J02 slot: unbound (X-2), "
        "not X-6.", cr)
    ss = copy.deepcopy(x1)
    ss["mentions"] = ss["mentions"] + [["oS", "oWS", 0]]
    ss["names"] = {"oS": "Synthetic Other Name"}
    ss["workIdOverride"] = {"oWS": work_id("dW1", "DBLP")}
    add("rc16-slot-shared-across-runs", "policy s11 X-7 (A4 RC-16: J01 and J02 together; taken "
        "as given)",
        "A J02 mention line oS (with its own J02 works line) shares d11's (workId, position).", ss)
    rb = {"mentions": [["d1", "dW1", 0], ["d2", "dW2", 0], ["o1", "oW1", 0]],
          "decisions": [["d1", "o1", "ACCEPTED"], ["d1", "d2", "ACCEPTED"]],
          "openalex": {"o1": ["A1"]}, "alsoInRun": [["d1", "J02"]]}
    add("rc19-mention-in-both-runs", "policy s11 X-13 (A4 RC-19; taken as given)",
        "d1's mention line is carried by both the J01 and the J02 run; (d1, d2) ACC: no single run "
        "of origin, so no X-13; the shared (workId, position) raises X-7.", rb)
    add("rc17-two-real-classes", "policy s11 X-8 (A4 RC-17)",
        "No run is SYNTHETIC: J01 REAL_RESERIALIZED, the other four REAL_SAMPLE_DERIVED: not "
        "refused.",
        with_(x1, config={"evidenceClasses": {"dblp": "REAL_RESERIALIZED",
                                              "openalex": "REAL_SAMPLE_DERIVED",
                                              "identifier": "REAL_SAMPLE_DERIVED",
                                              "candidate": "REAL_SAMPLE_DERIVED",
                                              "decision": "REAL_SAMPLE_DERIVED"}}))
    add("rc30-decision-class-real", "policy s11 X-8, s2.1 decision row (A5 RC-30)",
        "Dc's evidenceClass is REAL_SAMPLE_DERIVED; the other four are SYNTHETIC.",
        with_(x1, config={"evidenceClasses": {"decision": "REAL_SAMPLE_DERIVED"}}))
    add("rc18-options-repeated", "policy s11 X-9 (A4 RC-18: each once)",
        "The configuration names the four options and E7-B a second time.",
        with_(x1, config={"options": OPTIONS_IN_FORCE + ["E7-B"]}))
    add("rc18-options-missing-one", "policy s11 X-9 (A4 RC-18)",
        "The configuration omits E7-B.", with_(x1, config={"options": OPTIONS_IN_FORCE[:3]}))
    add("rc18-max-members-string", "policy s11 X-9 (A4 RC-18: the integer 1024)",
        "maxClusterMembers is the string \"1024\".", with_(x1, config={"maxClusterMembers": "1024"}))
    # --- RC-24 observed label; RC-26 decision lines; RC-29 identifier lines; RC-31 closure
    add("rc24-two-labels-j01", "policy s2.1 observed label (A5 RC-24)",
        "One J01 mention line (and its embedded copy) carries dblp-slice-v2, the rest v1.",
        with_(x1, mentionLabels={"d11": "dblp-slice-v2"}))
    nl = copy.deepcopy(x1)
    nl["labels"] = {"J01": "dblp-slice-v9"}
    nl["patch"] = [["set", ["slots", "candidate", 0, "upstreams", "DBLP_EXTRACT",
                            "policyVersion"], "dblp-slice-v9"],
                   ["set", DC + ["upstreams", "DBLP_EXTRACT", "policyVersion"], "dblp-slice-v9"]]
    add("rc24-label-not-accepted", "policy s2.1 observed label (A5 RC-24: the role's accepted set)",
        "Every J01 line and both recorded DBLP_EXTRACT entries carry dblp-slice-v9, outside "
        "{dblp-slice-v1, dblp-slice-v2}.", nl)
    ul = copy.deepcopy(x1)
    ul["mentions"] = ul["mentions"] + [["o99", "oW99", 0]]
    ul["undecodableMentions"] = ["o99"]
    ul["mentionLabels"] = {"o99": "openalex-slice-v2"}
    add("rc24-undecodable-line-other-label", "policy s2.1 observed label (a line that does not "
        "decode contributes no label and is left to X-7)",
        "A J02 mention line that does not decode carries openalex-slice-v2; every decoding J02 line "
        "carries v1.", ul)
    nc = copy.deepcopy(x1)
    nc["decisions"] = nc["decisions"] + [{"pair": ["d11", "o11"], "outcome": "ACCEPTED",
                                          "policy": P2, "form": "noncanonical",
                                          "noCandidate": True}]
    add("rc26-noncanonical-p2-not-x1", "policy s3 Decision lines, s11 X-1 (A5 RC-26)",
        "The listed file also holds a non-canonical line of a P2 record: not a record for any rule, "
        "X-1 included.", nc)
    add("rc26-invalid-utf8-line", "policy s3 Decision lines (A5 RC-26)",
        "The listed file also holds a line that is not valid UTF-8.",
        with_(x1, decisions=x1["decisions"] + [{"pair": ["d11", "o11"], "outcome": "REJECTED",
                                                "form": "invalid-utf8", "noCandidate": True}]))
    add("rc26-blank-line", "policy s3 Decision lines (two adjacent LF bytes)",
        "The listed file also holds an empty line.",
        with_(x1, extraLines=[[0, DECISION_FILE, [""]]]))
    add("rc26-no-final-lf", "policy s3 Decision lines (bytes after the last LF form one line)",
        "X1 with its decision file written without a final LF: the same records.",
        with_(x1, patch=[["set", TREE + [DECISION_FILE, "finalLF"], False]]))
    add("rc29-undecodable-observation", "policy s11 X-7 (A5 RC-29)",
        "One J03 observations line does not decode.",
        with_(x1, patch=[["append", ["observations"],
                          {"decodes": False, "observationId": "syn-eio:undecodable"}]]))
    add("rc29-undecodable-group", "policy s11 X-7 (A5 RC-29)",
        "One J04 groups line does not decode.",
        with_(x1, patch=[["append", ["groups"], {"decodes": False, "family": "G"}]]))
    un = copy.deepcopy(x1)
    un["decisions"] = [{"pair": ["d11", "o11"], "outcome": "ACCEPTED",
                        "exactGroupIds": ["syn-eig:not-a-group"],
                        "exactConflictIds": ["syn-eic:not-a-conflict"]}]
    un["counters"] = {"SUBJECTS_WITH_CANDIDATE": 999}
    un["patch"] = [["set", ["slots", "j01", 0, "manifestPolicyVersion"], "dblp-slice-v2"]]
    add("rc31-unread-members", "policy s2.2 Closed (A5 RC-28, RC-31)",
        "X1 whose record carries exactGroupIds and exactConflictIds naming nothing, whose candidate "
        "run records SUBJECTS_WITH_CANDIDATE 999, and whose J01 manifest says dblp-slice-v2: no "
        "rule reads them; the outputs are X1's.", un)
    # --- RC-36 listed-path rule (segments)
    for nm, bad in (("dot-segment", "decisions/./part-0"), ("dotdot-inside", "decisions/../part-0"),
                    ("trailing-slash", "decisions/part-0/"),
                    ("double-slash", "decisions//part-0"), ("empty", "")):
        add("rc36-path-" + nm, "policy s2.1 listed-path rule (A6 RC-36)",
            "The completion lists %r (a copy of part-0 sits at that name)." % bad,
            with_(x1, patch=[["copy", TREE + [DECISION_FILE], TREE + [bad]],
                             ["set", DC + ["files", 0], {"path": bad,
                                                         "sha256From": DECISION_FILE}]]))
    # --- RC-41, RC-42, RC-44: every abstract state of a listed file, beside a present P2 file, so
    # that 'absent' (Dc strict, X-1 reads the P2 file) and 'not strict' (nothing read) differ
    # A13 RC-53: one vector per row of the s2.1 classification table (abstract states). A segment
    # state applies to the directory segment `sub` of the listed path sub/part-1 (A13: the
    # segment-level states moved off `decisions`, which holds part-0 and part-2)
    for st in ABSENT_STATES + NOT_STRICT_STATES:
        s = copy.deepcopy(x1)
        s["decisions"] = s["decisions"] + [p2_file()]
        node = {"state": st}
        if st in ("symlink", "segment-symlink"):
            node["target"] = "store/part-1"
        path = "sub/part-1" if st.startswith("segment-") else "decisions/part-1"
        s["extraLines"] = [[0, "store/part-1", []]]
        s["unlisted"] = [[0, "store/part-1"]]
        s["patch"] = [["set", TREE + [path], node],
                      ["append", DC + ["files"], {"path": path,
                                                  "sha256From": "store/part-1"}]]
        add("rc44-state-" + st, "policy s2.1 mechanism (i)-(v) and classification table "
            "(A11/A12 RC-44; RC-41; A13 RC-53)",
            "The completion (P1) lists part-0 (P1 records), %s in abstract state '%s', and "
            "part-2 holding a P2 record." % (path, st), s)
    for rd in ("no-open", "not-secure"):
        s = copy.deepcopy(x1)
        s["decisions"] = s["decisions"] + [p2_file()]
        s["patch"] = [["set", ["slots", "decision", 0, "runDir"], rd]]
        add("rc44-rundir-" + rd, "policy s2.1 mechanism (i) (A12 RC-44)",
            "The run directory %s; the completion (P1) lists part-0 (P1) and part-2 (P2)." % (
                "does not open" if rd == "no-open" else "opens without a SecureDirectoryStream"), s)
    add("rc44-rundir-through-link", "policy s2.1 mechanism (i) (A12: a link at or above the run "
        "directory is followed)",
        "X1 whose run directory is reached through a symbolic link and opens with a "
        "SecureDirectoryStream (modelled as 'secure'; the marker is read by no rule).",
        with_(x1, patch=[["set", ["slots", "decision", 0, "runDirReachedThroughLink"], True]]))
    hp = copy.deepcopy(x1)
    hp["decisions"] = hp["decisions"] + [p2_file()]
    hp["patch"] = [["copy", TREE + [DECISION_FILE], TREE + [alias]],
                   ["append", DC + ["files"], {"path": alias, "sha256From": DECISION_FILE}]]
    add("rc42-hardlink-plus-p2", "policy s2.1 listed-path rule (A7 RC-42)",
        "As (e) hard link, plus a listed part-2 holding a P2 record: not strict, so X-1 reads "
        "nothing.", hp)
    return V


def specs_a13(x1, x7, xm):
    """Vectors for the A13 pass (record 176, RC-45..RC-56): the s11 failure inputs (h)-(m) of
    record 170, one vector per classification-table row not covered by rc44-state-*, the hash and
    numeric forms, X-14, matchPath and the ORCID split items. Each is a set of changes to the s11
    baseline. The (n) inputs are output-failure inputs (outputFailureInputs), not vectors."""
    V = []

    def add(name, source, description, spec):
        V.append({"name": name, "source": source, "description": description, "spec": spec})

    def with_(base, **kw):
        s = copy.deepcopy(base)
        for k, v in kw.items():
            s[k] = v
        return s

    llm = [{"pair": ["d11", "o11"], "outcome": "ACCEPTED", "matchPath": "LLM_ADJUDICATED"}]
    p2 = {"pair": ["d11", "o11"], "outcome": "ACCEPTED", "policy": P2, "file": "decisions/part-2",
          "noCandidate": True}
    # --- (h), (h') X-14 (RC-48)
    add("r170-h-accepted-llm", "policy s11 failure input (h) record 170 (A13 RC-48)",
        "X1 whose one record is ACCEPTED with matchPath LLM_ADJUDICATED: X-14.",
        with_(x1, decisions=llm))
    for oc in ("UNRESOLVED", "REJECTED"):
        add("r170-h-prime-" + oc.lower(), "policy s11 failure input (h') record 170 (A13 RC-48)",
            "As (h), but the record is %s: no rule holds once accepted." % oc,
            with_(x1, decisions=[dict(llm[0], outcome=oc)]))
    add("x14-conflict-llm", "policy s11 X-14 (a record of another outcome does not raise it)",
        "As (h), but the record is CONFLICT: not refused; both mentions CONFLICT(PAIR_CONFLICT).",
        with_(x1, decisions=[dict(llm[0], outcome="CONFLICT")]))
    add("x14-accepted-other-paths", "policy s11 X-14 (another matchPath does not raise it)",
        "X1 plus a second ACCEPTED pair, each record on a non-LLM matchPath (EXACT_ID, "
        "DETERMINISTIC_BIBLIOGRAPHIC): not refused.",
        with_(x1, mentions=x1["mentions"] + [["d12", "dW12", 0], ["o12", "oW12", 0]],
              openalex={"o11": ["A1101"], "o12": ["A1102"]},
              decisions=[dict(llm[0], matchPath="EXACT_ID"),
                         {"pair": ["d12", "o12"], "outcome": "ACCEPTED",
                          "matchPath": "DETERMINISTIC_BIBLIOGRAPHIC"}]))
    add("x14-work-work-llm", "policy s11 X-14 (applies to decision records of every kind)",
        "X1 plus an ACCEPTED WORK-WORK record (dW1, oW1) with matchPath LLM_ADJUDICATED: X-14.",
        with_(x1, decisions=x1["decisions"] + [{"pair": ["dW1", "oW1"], "outcome": "ACCEPTED",
                                                "kind": "WORK",
                                                "matchPath": "LLM_ADJUDICATED"}]))
    add("x14-author-mention-researcher-llm", "policy s11 Per record (X-3, X-5 and X-14 on one "
        "AuthorMention->Researcher input record)",
        "X1 plus an ACCEPTED AuthorMention->Researcher input record with matchPath "
        "LLM_ADJUDICATED: X-3, X-5 and X-14.",
        with_(x1, decisions=x1["decisions"] + [{"pair": ["d11", "X"], "outcome": "ACCEPTED",
                                                "kind": "AUTHOR_MENTION_RESEARCHER",
                                                "matchPath": "LLM_ADJUDICATED"}]))
    xr = copy.deepcopy(xm)
    xr["decisions"][2] = {"pair": ["d1", "d2"], "outcome": "ACCEPTED", "reversed": True,
                          "matchPath": "LLM_ADJUDICATED"}
    add("x14-per-record-with-x11-x13", "policy s11 Per record (X-11, X-13 and X-14 on one record)",
        "A DBLP-DBLP record, out of PairOrder, ACCEPTED with matchPath LLM_ADJUDICATED: X-11, X-13 "
        "and X-14.", xr)
    add("x14-collision-with-llm", "policy s11 X-12 and X-14 (matchPath is part of the bytes)",
        "Two ACCEPTED records on (d11, o11) with one md2 ID (one inputDigest), one LLM_ADJUDICATED "
        "and one PROBABILISTIC: X-12 and X-14.",
        with_(x1, decisions=[llm[0], dict(llm[0], matchPath="PROBABILISTIC")]))
    add("x14-not-evaluated-s2", "policy s11 evaluation scope S2 (X-14 evaluated in S4 only)",
        "As (h), with the candidate run's DBLP_EXTRACT entry recording another snapshot: S2.",
        with_(x1, decisions=llm, config={"upstreamsMatchFieldByField": False}))
    add("x14-not-evaluated-s1", "policy s11 evaluation scope S1 (X-14 evaluated in S4 only)",
        "As (h), plus a listed file holding a P2 record: X-1, S1.",
        with_(x1, decisions=llm + [p2]))
    add("x14-matchpath-missing", "policy s9 #6 (A13: matchPath required, so the line does not "
        "decode)",
        "X1 whose one record has no matchPath member: X-7, and its candidate is cited by no "
        "record: X-4.",
        with_(x1, decisions=[{"pair": ["d11", "o11"], "outcome": "ACCEPTED",
                              "omitMatchPath": True}]))
    # --- (i) maxClusterMembers tokens (RC-56 (1)); X-9 in every binding state
    for tok, tag in (("1024.0", "fraction"), ("1.024e3", "exponent"), ("1024e0", "exponent-e0"),
                     ("-1024", "sign"), ('"1024"', "string")):
        add("r170-i-" + tag, "policy s11 failure input (i) record 170; s2.2 Numeric forms (1)",
            "The configuration names maxClusterMembers as the token %s: X-9." % tok,
            with_(x1, config={"maxClusterMembersToken": tok}))
    add("r170-i-fraction-s1", "policy s11 failure input (i) (X-9 in every state: S1)",
        "maxClusterMembers 1024.0 and a listed file holding a P2 record: X-1 and X-9.",
        with_(x1, decisions=x1["decisions"] + [p2],
              config={"maxClusterMembersToken": "1024.0"}))
    add("r170-i-fraction-s2", "policy s11 failure input (i) (X-9 in every state: S2)",
        "maxClusterMembers 1024.0 and the DBLP_EXTRACT entry mismatch: X-2 and X-9.",
        with_(x1, config={"maxClusterMembersToken": "1024.0",
                          "upstreamsMatchFieldByField": False}))
    # --- (j) hash forms (RC-55)
    fdc = DC + ["files", 0]
    bad = [("listed-bare", fdc + ["sha256Form"], "bare"),
           ("listed-upper", fdc + ["sha256Form"], "upper")]
    for nm, path, form in bad:
        add("r170-j-" + nm, "policy s11 failure input (j) record 170 (A13 RC-55)",
            "The listed file's SHA-256 in Dc is written %s: Dc does not read strictly, S2." % (
                "as 64 lowercase hex with no prefix" if form == "bare" else
                "as sha256: with upper-case hex"),
            with_(x1, patch=[["set", path, form]]))
    good = completion_sha(RUN_IDS["candidate"])
    ident = completion_sha(RUN_IDS["identifier"])
    for nm, path, val in (
            ("candidate-bare", DC + ["candidate", "completionSha256"], good[7:]),
            ("role-bare", DC + ["upstreams", "IDENTIFIER", "completionSha256"], ident[7:]),
            ("role-upper", DC + ["upstreams", "IDENTIFIER", "completionSha256"],
             SHA_PREFIX + ident[7:].upper()),
            ("candidate-mixed-case", DC + ["candidate", "completionSha256"],
             SHA_PREFIX + "".join(ch.upper() if i == min(j for j, x in enumerate(good[7:])
                                                         if x in "abcdef") else ch
                                  for i, ch in enumerate(good[7:]))),
            ("candidate-prefix-case", DC + ["candidate", "completionSha256"], "SHA256:" + good[7:]),
            ("candidate-whitespace", DC + ["candidate", "completionSha256"], good + " "),
            ("candidate-short", DC + ["candidate", "completionSha256"], good[:-1]),
            ("candidate-not-string", DC + ["candidate", "completionSha256"], 0)):
        add("r170-j-" + nm, "policy s11 failure input (j) record 170; s2.1 Hash forms (A13 RC-55)",
            "A Dc SHA-256 member (%s) in another form than sha256: + 64 lowercase hex: Dc does not "
            "read strictly, S2." % nm, with_(x1, patch=[["set", path, val]]))
    add("r170-j-cc-upper", "policy s2.1 Hash forms (a Cc recorded value in another form: "
        "openCandidate refuses it)",
        "The candidate completion's DBLP_EXTRACT runCompletionSha256 is written with upper-case "
        "hex: the candidate run is unbound, S2.",
        with_(x1, patch=[["set", ["slots", "candidate", 0, "upstreams", "DBLP_EXTRACT",
                                  "runCompletionSha256"],
                          SHA_PREFIX + completion_sha(RUN_IDS["j01"])[7:].upper()]]))
    add("r170-j-upper-with-p2", "policy s11 (j), s2.2 DL(e) (a non-strict Dc contributes nothing "
        "to X-1)",
        "The completion names P1, lists part-0 (P1) and part-2 (a P2 record), and writes "
        "part-0's SHA-256 with upper-case hex: Dc not strict, X-1 sees no P2, S2 (S1 if read).",
        with_(x1, decisions=x1["decisions"] + [p2], patch=[["set", fdc + ["sha256Form"],
                                                            "upper"]]))
    add("r170-j-s1-two-entries", "policy s2.1 Hash forms ('or S1 when X-1 holds on the other "
        "decision-slot entries')",
        "Two decision-slot entries, the first carrying a bare listed SHA-256: S1, X-1.",
        with_(x1, config={"decisionRunIds": [RUN_IDS["decision"], run_id("de1")]},
              patch=[["set", fdc + ["sha256Form"], "bare"]]))
    # --- (k) a non-directory segment; (l) failed open or read; per X1 (no P2 file)
    for st in ("segment-fifo", "segment-regular", "segment-other"):
        add("r170-k-" + st, "policy s11 failure input (k) record 170 (A13 RC-50, RC-53)",
            "The one listed path is decisions/part-0 and `decisions` is in state '%s': not "
            "opened, Dc not strict, S2." % st,
            with_(x1, patch=[["set", TREE + [DECISION_FILE], {"state": st}]]))
    for st in ("open-fails", "second-read-fails", "second-read-differs", "channel-read-fails",
               "segment-open-fails"):
        add("r170-l-" + st, "policy s11 failure input (l) record 170 (A13 RC-53)",
            "As the baseline (X1), but the listed file decisions/part-0 is in state '%s': Dc not "
            "strict (no failed open makes a file absent), S2." % st,
            with_(x1, patch=[["set", TREE + [DECISION_FILE], {"state": st}]]))
    # --- (m) present completion listing no file (RC-52); closed content as X7 (no candidate)
    for rd in ("no-open", "not-secure", "secure"):
        add("r170-m-rundir-" + rd, "policy s11 failure input (m) record 170 (A13 RC-52)%s" % (
            "; control" if rd == "secure" else ""),
            "One DBLP mention with no candidate; the completion lists no file and the run "
            "directory is '%s'%s." % (rd, ": strict, bound, not refused" if rd == "secure"
                                      else ": Dc not strict, S2"),
            with_(x7, patch=[["set", DC + ["files"], []], ["set", TREE, {}],
                             ["set", ["slots", "decision", 0, "runDir"], rd]]))
    # --- RC-56 (2): counters and rejectedRecords in another form
    add("num-sides-mention-fraction", "policy s2.2 Numeric forms (2) (gate opens it: not a "
        "number, T-4 fails)", "X1 with SIDES_MENTION recorded as 2.0: X-10 (T-4).",
        with_(x1, counters={"SIDES_MENTION": 2.0}))
    add("num-j06-string", "policy s2.2 Numeric forms (2) (T-3)",
        "X7 with NO_CROSS_SOURCE_PARTNER recorded as the JSON string \"1\": X-10 (T-3).",
        with_(x7, counters={j06_counter("NO_CROSS_SOURCE_PARTNER"): "1"}))
    add("num-j06-leading-zero", "policy s2.2 Numeric forms (2) (no leading zero)",
        "X7 with NO_CROSS_SOURCE_PARTNER recorded as the token 01: X-10 (T-3).",
        with_(x7, counters={j06_counter("NO_CROSS_SOURCE_PARTNER"): {"token": "01"}}))
    for nm, v in (("fraction", 0.0), ("string", "0"), ("minus-zero", {"token": "-0"})):
        add("num-rejected-records-" + nm, "policy s2.2 Numeric forms (2) (openIdentifier refuses "
            "rejectedRecords in another form)",
            "X1 whose identifier completion records rejectedRecords as %s: identifier run "
            "unbound, S2." % token_text(v),
            with_(x1, config={"identifierRejectedRecords": v}))
    # --- RC-47 ORCID split items
    sp = {"mentions": [], "decisions": [], "openalex": {}, "orcid": {}}
    for i, (oa, oc_key, val) in enumerate((("A1", "d", "X"), ("A2", "d", "X"), ("A3", "o", "X"),
                                           (None, "d", "X"), ("A5", "d", "Y"),
                                           ("A6", "o", "Y")), 1):
        d, o = "d%d" % i, "o%d" % i
        sp["mentions"] += [[d, "dW%d" % i, 0], [o, "oW%d" % i, 0]]
        sp["decisions"].append([d, o, "ACCEPTED"])
        if oa:
            sp["openalex"][o] = [oa]
        sp["orcid"][(d if oc_key == "d" else o)] = [val]
    add("adv-orcid-split-items", "policy s4.4 ORCID split items, s7.3 (A13 RC-47)",
        "Six components: K1-K3 minted, each carrying ORCID-X; K4 unanchored, carrying ORCID-X; K5 "
        "and K6 minted, carrying ORCID-Y: two split items (X over 3 researchers, Y over 2).", sp)
    return V


ENTRY0 = ["slots", "decision", 0]
# s11 (u) (A14 RC-64): IDs that do not validate as MatchDecisionV2Id, and one valid control
_MD2_HEX = sha256hex(u8("syn-md2-form-vectors"))[:32]
MD2_BAD_FORMS = [
    ("md1-prefix", "md1:" + _MD2_HEX), ("upper-hex", MD2_PREFIX + _MD2_HEX.upper()),
    ("hex-31", MD2_PREFIX + _MD2_HEX[:31]), ("hex-33", MD2_PREFIX + _MD2_HEX + "0"),
    ("prefix-upper", "MD2:" + _MD2_HEX), ("non-hex", MD2_PREFIX + "g" + _MD2_HEX[1:]),
    ("trailing-space", MD2_PREFIX + _MD2_HEX + " "), ("bare-hex", _MD2_HEX), ("empty", ""),
]
# s11 (s) (A14 RC-63): matchPath values outside the four strings
MATCHPATH_BAD = [("llm-lower", "llm_adjudicated"), ("manual", "MANUAL"), ("empty", ""),
                 ("null", None), ("number", 1), ("trailing-space", "LLM_ADJUDICATED "),
                 ("mixed-case", "Probabilistic")]
# s11 (r) (A14 RC-61): header-only counters in another form than s2.2 'Numeric forms' (2)
HEADER_COUNTER_FORMS = [
    ("NOT_NORMALIZED_ORCID", "string", "3"), ("NOT_NORMALIZED_ORCID", "fraction", 3.0),
    ("NOT_NORMALIZED_ORCID", "exponent", {"token": "3e0"}),
    ("NOT_NORMALIZED_ORCID", "sign", {"token": "-3"}),
    ("NOT_NORMALIZED_ORCID", "leading-zero", {"token": "03"}),
    ("NOT_NORMALIZED_ORCID", "null", {"token": "null"}),
    ("NOT_NORMALIZED_OPENALEX_AUTHOR", "string", "3"),
    ("NOT_NORMALIZED_OPENALEX_AUTHOR", "fraction", 3.0),
    ("NOT_NORMALIZED_OPENALEX_AUTHOR", "sign", {"token": "-3"}),
    ("PARTNERS_WITH_WITHHELD", "string", "3"), ("PARTNERS_WITH_WITHHELD", "fraction", 3.0),
    ("PARTNERS_WITH_WITHHELD", "sign", {"token": "-3"}),
]


def specs_a14(x1, x7):
    """Vectors for the A14 pass (record 209, RC-57..RC-65): the s11 failure inputs (q)-(u) of
    record 204, each a set of changes to the s11 baseline (X1 or X7 as its closed content). The
    (o) and (p) inputs are output-failure inputs (outputFailureInputs), not vectors."""
    V = []

    def add(name, source, description, spec):
        V.append({"name": name, "source": source, "description": description, "spec": spec})

    def with_(base, **kw):
        s = copy.deepcopy(base)
        for k, v in kw.items():
            s[k] = v
        return s

    p2 = {"pair": ["d11", "o11"], "outcome": "ACCEPTED", "policy": P2, "file": "decisions/part-2",
          "noCandidate": True}
    # --- (q) the completion's name is not a regular file, or a later (c) row fails
    for st in COMPLETION_NOT_STRICT:
        patch = [["set", ENTRY0 + ["dcState"], st]]
        if st == "symlink":
            patch.append(["set", ENTRY0 + ["dcLinkTarget"], "regular file inside the run tree"])
        add("r204-q-" + st, "policy s11 failure input (q) record 204 (A14 RC-59)",
            "X1 whose run directory opens securely and whose completion is in completion state "
            "'%s' (the first (c) row that applies): not strict, S2." % st,
            with_(x1, patch=patch))
    add("r204-q-symlink-outside", "policy s11 failure input (q) record 204 (a symbolic link to a "
        "regular file outside the run tree)",
        "As r204-q-symlink, the link pointing outside the run tree (the marker is read by no "
        "rule): never followed, not strict, S2.",
        with_(x1, patch=[["set", ENTRY0 + ["dcState"], "symlink"],
                         ["set", ENTRY0 + ["dcLinkTarget"], "regular file outside the run tree"]]))
    for st in ("fifo", "symlink"):
        add("r204-q-%s-with-p2" % st, "policy s11 (q), s2.2 Dc(e) (a non-strict completion "
            "contributes nothing to X-1)",
            "The completion (as X1's, naming P1 and listing part-0 and part-2, which holds a P2 "
            "record) is in completion state '%s': it is never opened, X-1 reads nothing, S2." % st,
            with_(x1, decisions=x1["decisions"] + [p2],
                  patch=[["set", ENTRY0 + ["dcState"], st]]))
    add("r204-q-s1-second-entry-fifo", "policy s11 (q) beside X-1 (S1 by the entry count)",
        "Two decision-slot entries; the second's completion is a FIFO: X-1 by the entry count, S1.",
        with_(x1, config={"decisionRunIds": [RUN_IDS["decision"], run_id("de1")]},
              patch=[["set", ["slots", "decision", 1, "dcState"], "fifo"]]))
    add("r204-q-control-regular", "policy s11 baseline item (2) (A14: the completion is present by "
        "the completion read); control",
        "X1 with its completion state stated explicitly as 'regular': present, not refused.",
        with_(x1, patch=[["set", ENTRY0 + ["dcState"], "regular"]]))
    # --- (q') the completion is absent, or the run directory does not open
    add("r204-q-prime-absent", "policy s11 failure input (q') record 204",
        "X1 with no file of the completion's name in the run directory: absent, S2.",
        with_(x1, patch=[["set", ENTRY0 + ["dc"], None]]))
    for rd in ("no-open", "not-secure"):
        add("r204-q-prime-rundir-%s-no-completion" % rd, "policy s11 failure input (q') record "
            "204 (row (i) before the completion read)",
            "X1 with no completion file and a run directory '%s': step (i) fails first, so the "
            "completion is not read and is not strict (was absent under A13), S2." % rd,
            with_(x1, patch=[["set", ENTRY0 + ["dc"], None], ["set", ENTRY0 + ["runDir"], rd]]))
    add("r204-q-prime-rundir-no-open-fifo", "policy s11 failure input (q') record 204 (row (i) "
        "decides before (c))",
        "X1 whose run directory does not open and whose completion's name holds a FIFO: the "
        "completion is never read, so nothing is opened, S2.",
        with_(x1, patch=[["set", ENTRY0 + ["dcState"], "fifo"],
                         ["set", ENTRY0 + ["runDir"], "no-open"]]))
    # --- (r) a header-only counter in another form; control: digits
    for name, tag, v in HEADER_COUNTER_FORMS:
        add("r204-r-%s-%s" % (name.lower().replace("_", "-"), tag),
            "policy s11 failure input (r) record 204; s7.1 (A14 RC-61)",
            "X1 whose %s is recorded as %s: the gates open the runs, no rule reads it; not "
            "refused, and the header writes NOT_RECORDED." % (name, token_text(v)),
            with_(x1, counters={name: v}))
    add("r204-r-control-digits", "policy s7.1 (a header-only counter in the s2.2 form is copied as "
        "its digits); control",
        "X1 whose three header-only counters are recorded as the JSON integer 3: the header writes "
        "3 for each.",
        with_(x1, counters=dict((n, 3) for n in HEADER_ONLY_COUNTERS)))
    # --- (r') a CO counter that T-3 or T-4 compares, in another form
    for nm, base, ctr, v in (("sides-string", x1, "SIDES_MENTION", "2"),
                             ("sides-sign", x1, "SIDES_MENTION", {"token": "-2"}),
                             ("sides-exponent", x1, "SIDES_MENTION", {"token": "2e0"}),
                             ("over-cap-fraction", x7, j06_counter("OVER_CAP"), 0.0),
                             ("withheld-minus-zero", x7, j06_counter("ALL_PARTNERS_WITHHELD"),
                              {"token": "-0"})):
        add("r204-r-prime-" + nm, "policy s11 failure input (r') record 204; s2.2 Numeric forms "
            "(2) (A14 RC-62)",
            "%s whose %s is recorded as %s: openCandidate opens the run, T-%s fails: X-10." % (
                "X1" if base is x1 else "X7", ctr, token_text(v),
                "4" if ctr == "SIDES_MENTION" else "3"),
            with_(base, counters={ctr: v}))
    # --- (s) matchPath outside the four strings, on the only line citing its candidate
    for tag, v in MATCHPATH_BAD:
        add("r204-s-" + tag, "policy s11 failure input (s) record 204; s9 #6 (A14 RC-63)",
            "X1 whose one record is ACCEPTED with matchPath %s: the line does not decode (X-7), "
            "its candidate is cited by no record (X-4)." % json.dumps(v),
            with_(x1, decisions=[{"pair": ["d11", "o11"], "outcome": "ACCEPTED",
                                  "matchPath": v}]))
    for tag, v, oc in (("manual-rejected", "MANUAL", "REJECTED"),
                       ("llm-lower-unresolved", "llm_adjudicated", "UNRESOLVED"),
                       ("null-conflict", None, "CONFLICT")):
        add("r204-s-" + tag, "policy s11 failure input (s) record 204 (any outcome)",
            "X1 whose one record is %s with matchPath %s: X-4 and X-7." % (oc, json.dumps(v)),
            with_(x1, decisions=[{"pair": ["d11", "o11"], "outcome": oc, "matchPath": v}]))
    add("r204-s-not-only-line", "policy s11 'Per record' (an out-of-enum line beside a record "
        "citing the same candidate)",
        "X1 plus a second line on (d11, o11) with matchPath MANUAL: X-7 only (the candidate is "
        "still cited by X1's record).",
        with_(x1, decisions=x1["decisions"] + [{"pair": ["d11", "o11"], "outcome": "ACCEPTED",
                                                "matchPath": "MANUAL", "digest": "in-manual",
                                                "noCandidate": True}]))
    # --- (t) a self-pair line in addition to the baseline records
    for tag, pair, oc, kind in (("mention-accepted", ["d11", "d11"], "ACCEPTED", "MENTION"),
                                ("mention-rejected", ["d11", "d11"], "REJECTED", "MENTION"),
                                ("mention-unresolved", ["d11", "d11"], "UNRESOLVED", "MENTION"),
                                ("mention-conflict", ["d11", "d11"], "CONFLICT", "MENTION"),
                                ("openalex-accepted", ["o11", "o11"], "ACCEPTED", "MENTION"),
                                ("work-dblp-accepted", ["dW1", "dW1"], "ACCEPTED", "WORK"),
                                ("work-openalex-rejected", ["oW1", "oW1"], "REJECTED", "WORK")):
        d = {"pair": pair, "outcome": oc, "noCandidate": True, "digest": "in-self"}
        if kind == "WORK":
            d["kind"] = "WORK"
        add("r204-t-" + tag, "policy s11 failure input (t) record 204; s3 'Producer and decoder' "
            "(A14 RC-65)",
            "X1 plus a %s-%s self-pair line (%s) on %s: the decoder rejects it: X-7 only." % (
                kind, kind, oc, pair[0]),
            with_(x1, decisions=x1["decisions"] + [d]))
    # --- (u) an md2 ID that does not validate as MatchDecisionV2Id; control: another valid ID
    for tag, v in MD2_BAD_FORMS:
        add("r204-u-" + tag, "policy s11 failure input (u) record 204; s9 'ID type, no reserved "
            "prefix' (A14 RC-64)",
            "X1 whose one record carries the ID %s: the line does not decode (X-7), its candidate "
            "is cited by no record (X-4)." % json.dumps(v),
            with_(x1, decisions=[{"pair": ["d11", "o11"], "outcome": "ACCEPTED",
                                  "decisionIdOverride": v}]))
    add("r204-u-control-other-valid-id", "policy s9 'ID type, no reserved prefix' (any md2: + 32 "
        "lowercase hex validates; no rule recomputes an input md2 ID); control",
        "X1 whose one record carries md2:%s, grammatical but not the s9 #3 function of its "
        "members: since A15 it does not decode (s11 (w-triple-prime)): X-4, X-7 (A14: not "
        "refused)." % _MD2_HEX,
        with_(x1, decisions=[{"pair": ["d11", "o11"], "outcome": "ACCEPTED",
                              "decisionIdOverride": MD2_PREFIX + _MD2_HEX}]))
    return V


def specs_a15(x1, x2, earlier):
    """Vectors for the combined A15 delta (records 228 and 243, RC-68..RC-120): the s11 failure
    inputs (v)-(ab) of record 226 and (ac)-(af) of record 240, each a set of changes to the s11
    baseline (X1 as its closed content), plus ACC and X-15 controls. The (z), (ag) and (ah) inputs
    are output-failure inputs (outputFailureInputs), not vectors."""
    V = []
    spec_of = dict((v["name"], v["spec"]) for v in earlier)

    def add(name, source, description, spec):
        V.append({"name": name, "source": source, "description": description, "spec": spec})

    def with_(base, **kw):
        s_ = copy.deepcopy(base)
        for k, v in kw.items():
            s_[k] = v
        return s_

    def plus(*recs):
        return with_(x1, decisions=x1["decisions"] + list(recs))

    def only(**kw):
        d = {"pair": ["d11", "o11"], "outcome": "ACCEPTED"}
        d.update(kw)
        return with_(x1, decisions=[d])

    mr = {"pair": ["d11", "A1101"], "outcome": "ACCEPTED", "kind": "AUTHOR_MENTION_RESEARCHER",
          "structural": True}
    other = {"pair": ["d11", "o11"], "outcome": "ACCEPTED", "noCandidate": True,
             "digest": "in-further"}
    src = "policy s11 failure input (%s) record %s (%s)"
    # --- (v), (v'): a structurally valid MENTION_RESEARCHER input record
    for oc in OUTCOMES:
        add("r226-v" + ("" if oc == "ACCEPTED" else "-" + oc.lower()),
            src % ("v", "226", "A15 RC-69; A15b RC-116"),
            "X1 plus a structurally valid MENTION_RESEARCHER record (%s, P1, scr1 rightId, null "
            "matchPath and candidateId, cited accepted decision, anchor observation): X-3, X-5."
            % oc, plus(dict(mr, outcome=oc)))
    add("r226-v-prime", src % ("v-prime", "240", "A15b RC-116"),
        "As r226-v, but the record's decisionPolicyVersion is researcher-resolution-v1: two "
        "decision-policy versions, X-1 (S1).", plus(dict(mr, policy=LABEL)))
    add("r226-v-orcid-target", src % ("v", "226", "s3.1: an orcid: rightId decodes"),
        "As r226-v with the researcher endpoint orcid:ORCID-X (the ResearcherId grammar accepts "
        "it): X-3, X-5.", plus(dict(mr, pair=["d11", "X"], anchor="A1101")))
    # --- (w) and its primed variants
    add("r226-w", src % ("w", "226", "A15 RC-69"),
        "As r226-v, the researcher named first: does not decode, X-7 only.",
        plus(dict(mr, reversed=True)))
    add("r226-w-prime", src % ("w-prime", "226", "A15 RC-69"),
        "X1 plus a MENTION_MENTION line whose rightId is a WorkId: does not decode, X-7 only.",
        plus(dict(other, set={"rightId": work_id("oW1", "OPENALEX")})))
    add("r226-w-prime-work-mention", src % ("w-prime", "226", "A15 RC-69 (WORK_WORK side)"),
        "X1 plus a WORK_WORK line whose rightId is a MentionId: does not decode, X-7 only.",
        plus({"pair": ["dW1", "oW1"], "outcome": "ACCEPTED", "kind": "WORK", "noCandidate": True,
              "set": {"rightId": "mnt1:" + "e" * 32}}))
    add("r226-w-dprime", src % ("w-double-prime", "226", "A15 RC-69"),
        "X1 whose one record has a null candidateId: does not decode, its candidate is cited by "
        "no record: X-4, X-7.", only(candidateIdOverride=None))
    add("r226-w-dprime-syn-cand", src % ("w-double-prime", "226",
                                         "s3.1 candidateId a MatchCandidateId"),
        "X1 whose one record carries a candidateId that is not mc1:<32 hex> (the A14 stand-in "
        "syn-cand: form): does not decode: X-4, X-7.",
        only(candidateIdOverride="syn-cand:" + "0" * 32))
    add("r226-w-tprime", src % ("w-triple-prime", "226", "A15 RC-70"),
        "X1 whose one record's decisionId is a grammatical md2 that is not the s9 #3 function of "
        "its members: X-4, X-7.", only(decisionIdOverride="md2:" + "1" * 32))
    add("r226-w-tprime-old-tag", src % ("w-triple-prime", "226", "A15b RC-112: the pinned tag"),
        "X1 whose one record's decisionId is its md2 formula under the A14 stand-in tag "
        "test-engineer.synthetic-match-decision-v2: X-4, X-7.",
        only(decisionIdOverride=hid("md2", "test-engineer.synthetic-match-decision-v2",
                                    ["MENTION_MENTION", "x", "y"])))
    # --- (x) members of the other kind
    add("r226-x-pair-cited", src % ("x", "226", "A15 RC-68"),
        "X1 plus a pair line with a non-null citedDecisionIds: X-7 only.",
        plus(dict(other, set={"citedDecisionIds": ["md2:" + "0" * 32]})))
    add("r226-x-pair-anchor-obs", src % ("x", "226", "A15 RC-68"),
        "X1 plus a pair line with a non-null anchorObservationIds: X-7 only.",
        plus(dict(other, set={"anchorObservationIds": ["eio1:" + "0" * 32]})))
    add("r226-x-pair-anchor-group", src % ("x", "226", "A15 RC-68"),
        "X1 plus a pair line with a non-null anchorGroupId: X-7 only.",
        plus(dict(other, set={"anchorGroupId": "eig1:" + "0" * 32})))
    for mp in ("PROBABILISTIC", "LLM_ADJUDICATED"):
        add("r226-x-mr-matchpath-" + mp.lower().replace("_", "-"), src % ("x", "226", "A15 RC-68"),
            "As r226-v with matchPath %s: does not decode, X-7 only (X-14 not evaluated)." % mp,
            plus(dict(mr, set={"matchPath": mp})))
    add("r226-x-mr-candidate", src % ("x", "226", "A15 RC-68"),
        "As r226-v with a candidateId: does not decode, X-7 only.",
        plus(dict(mr, set={"candidateId": "mc1:" + "0" * 32})))
    add("r226-x-mr-reason-codes", src % ("x", "226", "s3.1 scoring members empty on the derived "
                                         "kind"),
        "As r226-v with reasonCodes [SYNTHETIC]: does not decode, X-7 only.",
        plus(dict(mr, set={"reasonCodes": ["SYNTHETIC"]})))
    add("r226-x-mr-score", src % ("x", "226", "s3.1 score null on the derived kind"),
        "As r226-v with score 1.0: does not decode, X-7 only.",
        plus(dict(mr, set={"score": 1.0})))
    add("r226-x-mr-cited-empty", src % ("x", "226", "s3.1 citedDecisionIds non-empty"),
        "As r226-v with citedDecisionIds []: does not decode, X-7 only.",
        plus(dict(mr, set={"citedDecisionIds": []})))
    # --- (y) X-15
    add("r226-y", src % ("y", "226", "A15 RC-75"),
        "X1 with o11's rawName A1101 (its anchor): S-5 makes it the displayName, it squashes to "
        "the anchor: X-15 once accepted, X-9 while DRAFT.",
        with_(x1, names={"o11": "A1101"}))
    add("r226-y-case-punct", src % ("y", "226", "s7.6 'Scope': case or punctuation"),
        "X1 with o11's rawName a-1101: squashes to the anchor: X-15.",
        with_(x1, names={"o11": "a-1101"}))
    add("r226-y-name-variant", src % ("y", "226", "s7.6: in nameVariants"),
        "X1 with d11's rawName 00 Synthetic (the displayName) and o11's rawName a1101 (a name "
        "variant that squashes to the anchor): X-15.",
        with_(x1, names={"d11": "00 Synthetic", "o11": "a1101"}))
    add("r226-y-control", src % ("y", "226", "control"),
        "X1 with o11's rawName A1102 (not the anchor A1101): not refused.",
        with_(x1, names={"o11": "A1102"}))
    add("r226-y-with-x14", src % ("y", "226", "s11 evaluation scope: X-15 only when none of "
                                  "X-1..X-9, X-11..X-14 holds"),
        "As r226-y plus an ACCEPTED LLM_ADJUDICATED pair line: X-14 only (X-15 not evaluated).",
        with_(x1, names={"o11": "A1101"},
              decisions=x1["decisions"] + [dict(other, matchPath="LLM_ADJUDICATED")]))
    # --- (aa) lexical path rule; (af) lone surrogate
    for tag, path, why in (("nul", "decisions/pa\x00rt-0", "a segment holding U+0000"),
                           ("nul-segment", "deci\x00sions/part-0", "a directory segment "
                                                                    "holding U+0000"),
                           ("own-name", DC_NAME, "the completion's own name"),
                           ("lone-surrogate", "decisions/part-\ud800", "a lone surrogate")):
        rec = "240" if tag == "lone-surrogate" else "226"
        letter = "af" if rec == "240" else "aa"
        add("r%s-%s-%s" % (rec, letter, tag), src % (letter, rec, "A15 RC-79, A15b RC-95"),
            "X1 whose completion lists its one file at a path with %s (a regular file of that "
            "name holds X1's record): not strict: X-2." % why,
            with_(x1, patch=[["copy", TREE + [DECISION_FILE], TREE + [path]],
                             ["del", TREE + [DECISION_FILE]],
                             ["set", DC + ["files", 0], {"path": path, "sha256From": path}]]))
    # --- (ab) byte bound
    add("r226-ab-completion", src % ("ab", "226", "A15 RC-80, A15b RC-94"),
        "X1 whose completion channel holds GB + 1 bytes: not strict: X-2.",
        with_(x1, patch=[["set", ENTRY0 + ["dcChannelBytes"], GB + 1]]))
    add("r226-ab-file", src % ("ab", "226", "A15 RC-80"),
        "X1 whose listed file's channel holds GB + 1 bytes: not strict (never absent): X-2.",
        with_(x1, patch=[["set", TREE + [DECISION_FILE, "channelBytes"], GB + 1]]))
    add("r226-ab-outcome", src % ("ab", "226", "A15b RC-94: also for the outcome"),
        "X1 whose decision run's outcome channel holds GB + 1 bytes: not strict: X-2.",
        with_(x1, patch=[["set", ENTRY0 + ["outcome", "channelBytes"], GB + 1]]))
    add("r226-ab-control-at-bound", src % ("ab", "226", "control: a channel of exactly GB"),
        "X1 whose completion, outcome and listed file each hold exactly GB bytes: read, not "
        "refused.", with_(x1, patch=[["set", ENTRY0 + ["dcChannelBytes"], GB],
                                     ["set", ENTRY0 + ["outcome", "channelBytes"], GB],
                                     ["set", TREE + [DECISION_FILE, "channelBytes"], GB]]))
    # --- (ac), (ac-prime) the decision run's outcome
    for st in OUTCOME_NOT_STRICT:
        add("r240-ac-state-" + st, src % ("ac", "240", "A15b RC-89"),
            "X1 whose decision run's run-outcome.json is in state '%s': not strict: X-2." % st,
            with_(x1, patch=[["set", ENTRY0 + ["outcome", "state"], st]]))
    add("r240-ac-absent-entry", src % ("ac", "240", "A15b RC-89: an outcome is never absent"),
        "X1 with no run-outcome.json at all: not strict: X-2.",
        with_(x1, patch=[["set", ENTRY0 + ["outcome"], None]]))
    for tag, k, v in (("revocation-failed", "outcome", "REVOCATION_FAILED"),
                      ("failed", "outcome", "FAILED"),
                      ("not-committed", "completionState", "STAGED"),
                      ("not-published", "published", False), ("not-strict", "decodes", False),
                      ("other-run", "runId", run_id("dee")),
                      ("other-snapshot", "snapshot", "SYNTHETIC-OTHER-SNAPSHOT")):
        add("r240-ac-" + tag, src % ("ac", "240", "A15b RC-89: the outcome rule"),
            "X1 whose decision run's outcome reads but fails the outcome rule (%s %r): not "
            "strict: X-2." % (k, v), with_(x1, patch=[["set", ENTRY0 + ["outcome", k], v]]))
    f1c = copy.deepcopy(spec_of["r121-f1c"])
    f1c["patch"] = f1c.get("patch", []) + [["set", ENTRY0 + ["outcome", "outcome"],
                                             "REVOCATION_FAILED"]]
    add("r240-ac-prime", src % ("ac-prime", "240", "A15b RC-117"),
        "As r121-f1c (P1 and P2 in the listed file), with an outcome that records "
        "REVOCATION_FAILED: Dc contributes nothing, X-1 does not hold: X-2.", f1c)
    # --- (ad), (ad-prime) the exact Dc member set
    for tag, ops in (
            ("top-comment", [["set", DC + ["comment"], "synthetic"]]),
            ("identifier-policy-version", [["set", DC + ["upstreams", "IDENTIFIER",
                                                         "policyVersion"],
                                            IDENTIFIER_LABEL]]),
            ("no-producer", [["del", DC + ["producer"]]]),
            ("producer-other", [["set", DC + ["producer"], "SyntheticJob"]]),
            ("no-jobs", [["del", DC + ["jobs"]]]),
            ("records-string", [["set", DC + ["records"], "1"],
                                ["set", DC + ["_set"], ["records"]]]),
            ("schema-other", [["set", DC + ["schemaVersion"], "decision-run-completion-v2"]]),
            ("candidate-no-rundir", [["del", DC + ["candidate", "runDir"]]]),
            ("role-rundir-relative", [["set", DC + ["upstreams", "DBLP_EXTRACT", "runDir"],
                                       "runs/j01"]]),
            ("role-rundir-nul", [["set", DC + ["upstreams", "SOURCE_NORMALIZE", "runDir"],
                                  "/runs/j\x0002"]]),
            ("file-extra-member", [["set", DC + ["files", 0, "mode"], "0644"]])):
        add("r240-ad-" + tag, src % ("ad", "240", "A15b RC-90"),
            "X1 whose completion breaks the exact member set or its types (%s): not strict: X-2."
            % tag, with_(x1, patch=ops))
    add("r240-ad-file-no-bytes", src % ("ad", "240", "A15b RC-90"),
        "X1 whose listed file has no bytes member: not strict: X-2.",
        with_(x1, patch=[["set", DC + ["files", 0], {"path": DECISION_FILE,
                                                     "sha256From": DECISION_FILE,
                                                     "noBytes": True}]]))
    add("r240-ad-prime", src % ("ad-prime", "240", "A15b RC-90: bytes read by no rule"),
        "X1 whose listed file's bytes member is not its length: not refused.",
        with_(x1, patch=[["set", DC + ["files", 0], {"path": DECISION_FILE,
                                                     "sha256From": DECISION_FILE,
                                                     "bytes": 999999}]]))
    add("r240-ad-prime-records", src % ("ad-prime", "240", "A15b RC-90: records read by no rule"),
        "X1 whose completion's records member is 7: not refused.",
        with_(x1, patch=[["set", DC + ["records"], 7], ["set", DC + ["_set"], ["records"]]]))
    # --- (ae) decision lines that do not meet s3.1 or are not canonical
    for tag, extra in (("lone-surrogate", {"set": {"provenance": dict(
                           pair_provenance(RUN_IDS["decision"], DECISION_POLICY),
                           producer="SURROGATEPLACEHOLDER")},
                           "escape": ['"SURROGATEPLACEHOLDER"', '"\\ud800"']}),
                       ("snapshot-space", {"set": {"dblpSnapshot": "SYNTHETIC DBLP"}}),
                       ("snapshot-empty", {"set": {"openalexSnapshot": ""}}),
                       ("no-features", {"drop": ["features"]}),
                       ("added-member", {"set": {"comment": "x"}}),
                       ("reordered", {"form": "reordered"}),
                       ("escaped-matchpath", {"escape": ['"PROBABILISTIC"',
                                                         '"\\u0050ROBABILISTIC"']}),
                       ("score-minus-zero", {"set": {"score": -0.0}}),
                       ("score-above-one", {"set": {"score": 1.5}}),
                       ("input-digest-prefixed", {"set": {"inputDigest": "sha256:" + "0" * 64}}),
                       ("input-digest-upper", {"set": {"inputDigest": "A" * 64}}),
                       ("kind-legacy-token", {"set": {"subjectKind": "MENTION"}}),
                       ("schema-other", {"set": {"schemaVersion": "match-decision-v1"}}),
                       ("provenance-missing-member", {"set": {"provenance": {
                           "producer": DJ_PRODUCER, "runId": RUN_IDS["decision"]}}}),
                       ("exact-group-unsorted", {"set": {"exactGroupIds": [
                           "eig1:" + "f" * 32, "eig1:" + "0" * 32]}})):
        add("r240-ae-" + tag, src % ("ae", "240", "A15b RC-100; s3.1"),
            "X1 whose one record (%s) does not decode or is not canonical: X-4, X-7." % tag,
            only(**extra))
    add("r240-ae-control-score", src % ("ae", "240", "control: a pair record's score in [0, 1]"),
        "X1 whose one record carries score 0.5: decodes, not refused.",
        only(set={"score": 0.5}))
    add("r240-ae-control-exact-groups", src % ("ae", "240", "control: sorted eig1/exc1 lists"),
        "X1 whose one record carries sorted exactGroupIds and exactConflictIds: not refused.",
        only(set={"exactGroupIds": ["eig1:" + "0" * 32, "eig1:" + "f" * 32],
                  "exactConflictIds": ["exc1:" + "1" * 32]}))
    # --- X-9 against ACC (A15b RC-115)
    add("r240-acc-other-revision", "policy s11 X-9, s2.2 ACC (A15b RC-115)",
        "X1 with ACC holding only the A14 revision's SHA-256: P's SHA-256 is not in ACC: X-9.",
        with_(x1, config={"acc": [sha_form(
            "6c2b4d99a83d607d55534ee366e3480b42238885aa190e377c70f2deba060530")]}))
    add("r240-acc-bare-hex", "policy s11 X-9, s2.2 ACC (A15b RC-115; s2.1 Hash forms)",
        "X1 with ACC holding this file's SHA-256 as bare hex: not the sha256: value: X-9.",
        with_(x1, config={"acc": [POLICY_SHA256]}))
    add("r240-acc-two-values", "policy s11 X-9, s2.2 ACC (A15b RC-115)",
        "X1 with ACC holding this file's SHA-256 and another: P's SHA-256 is in ACC: not refused.",
        with_(x1, config={"acc": [sha_form("0" * 64), sha_form(POLICY_SHA256)]}))
    return V


def specs_a15d(x1, earlier):
    """Vectors for the A15c and A15d deltas (records 249, 259; RC-121..RC-142): the copy pass of
    s2.1 'Staged copy' as abstract states (each an operational stop, never a refusal), the
    completion encoder of s7.6 decided by the invariants (D-3), a Dc that lists run-outcome.json
    (N5), the s3.1 list order, distinctness and CandidateFeature grammar, and two A14-form
    instances for the A14-annotation audit (s3.1 cases (1) and (2))."""
    V = []
    spec_of = dict((v["name"], v["spec"]) for v in earlier)

    def add(name, source, description, spec):
        V.append({"name": name, "source": source, "description": description, "spec": spec})

    def with_(base, **kw):
        s_ = copy.deepcopy(base)
        for k, v in kw.items():
            s_[k] = v
        return s_

    def patched(base, *ops):
        s_ = copy.deepcopy(base)
        s_["patch"] = s_.get("patch", []) + [list(op) for op in ops]
        return s_

    def copy_pass(base, *ops):
        return patched(base, ["set", ENTRY0 + ["copyPass"], {"patch": [list(o) for o in ops]}])

    def only(**kw):
        d = {"pair": ["d11", "o11"], "outcome": "ACCEPTED"}
        d.update(kw)
        return with_(x1, decisions=[d])

    enc = ["set", ["resolution", "completionEncoder"], "refuses"]
    src_cp = "policy s2.1 'Staged copy' (A15d RC-133, RC-138; record 255 C-1, record 256 finding 3)"
    src_d3 = "policy s7.6 'An emitted record that cannot be encoded', s11 X-10 (A15d RC-132)"
    src_l = "policy s3.1 'List order, distinctness and cited grammars' (A15d RC-141)"
    # --- the copy pass (abstract): each stop publishes nothing and lists no X-ID
    add("r259-copy-control-same", src_cp + "; control",
        "X1 whose copy pass reads exactly what the gate pass read: the run completes (X1's "
        "outputs).", copy_pass(x1))
    for st in ("not-secure", "no-open"):
        add("r259-copy-rundir-" + st, src_cp,
            "X1 whose copy pass finds the run directory %s: operational stop (no X-ID)." % st,
            copy_pass(x1, ["set", ["runDir"], st]))
    for st in ("missing", "symlink", "fifo", "second-read-differs", "channel-read-fails"):
        add("r259-copy-completion-" + st, src_cp,
            "X1 whose copy pass reads the completion in state '%s': operational stop." % st,
            copy_pass(x1, ["set", ["dcState"], st]))
    add("r259-copy-completion-over-bound", src_cp + "; s2.1 'Byte bound'",
        "X1 whose completion channel holds GB + 1 bytes at the copy pass: operational stop.",
        copy_pass(x1, ["set", ["dcChannelBytes"], GB + 1]))
    add("r259-copy-completion-changed-unread-member", src_cp,
        "X1 whose completion, at the copy pass, differs from the gate pass's only in `records`, a "
        "member no rule reads: its bytes differ: operational stop.",
        copy_pass(x1, ["set", ["dc", "records"], 7]))
    add("r259-copy-completion-not-json", src_cp,
        "X1 whose completion bytes at the copy pass are not strict JSON: operational stop.",
        copy_pass(x1, ["set", ["dcBytesNotJson"], True]))
    two = with_(x1, extraLines=[[0, "decisions/part-1", []]])
    add("r259-copy-dc-subset", src_cp + "; record 256 finding 3 (subset swap)",
        "X1 with a second, empty listed file decisions/part-1; at the copy pass Dc lists only "
        "decisions/part-1: the completion bytes differ: operational stop (a copy pass trusting its "
        "own Dc would copy the subset and continue).",
        copy_pass(two, ["del", ["dc", "files", 0]]))
    add("r259-copy-dc-rewritten", src_cp + "; record 255 C-1 (a rewritten decision run)",
        "X1 whose decision run is rewritten between the passes: at the copy pass decisions/part-0 "
        "is empty and Dc lists that file's new SHA-256: the completion bytes differ: operational "
        "stop (a copy pass verifying against its own Dc would continue).",
        copy_pass(x1, ["set", ["tree", DECISION_FILE, "lines"], []],
                  ["set", ["dc", "files", 0], {"path": DECISION_FILE,
                                               "sha256From": DECISION_FILE, "bytes": 0}]))
    for tag, k, v in (("revocation-failed", "outcome", "REVOCATION_FAILED"),
                      ("failed", "outcome", "FAILED"),
                      ("not-committed", "completionState", "STAGED"),
                      ("not-published", "published", False), ("not-strict", "decodes", False),
                      ("other-run", "runId", run_id("dee")),
                      ("other-snapshot", "snapshot", "SYNTHETIC-OTHER-SNAPSHOT"),
                      ("state-fifo", "state", "fifo"), ("state-symlink", "state", "symlink"),
                      ("state-missing", "state", "missing"),
                      ("over-bound", "channelBytes", GB + 1)):
        add("r259-copy-outcome-" + tag, src_cp + "; the outcome rule",
            "X1 whose outcome at the copy pass is not accepted (%s %r): operational stop." % (k, v),
            copy_pass(x1, ["set", ["outcome", k], v]))
    add("r259-copy-outcome-absent", src_cp + "; an outcome is never absent",
        "X1 with no run-outcome.json at the copy pass: operational stop.",
        copy_pass(x1, ["set", ["outcome"], None]))
    add("r259-copy-outcome-bytes-changed-accepted", src_cp + "; owner assumption A4 of record 259",
        "X1 whose outcome bytes differ at the copy pass but which is still accepted: the copy pass "
        "requires equal completion bytes and only an accepted outcome: the run completes.",
        copy_pass(x1, ["set", ["outcome", "diagnosticCount"], 7]))
    for st in ("missing", "symlink", "segment-symlink", "fifo", "directory", "open-fails",
               "second-read-differs", "channel-read-fails"):
        add("r259-copy-file-" + st, src_cp,
            "X1 whose listed file is in state '%s' at the copy pass: operational stop." % st,
            copy_pass(x1, ["set", ["tree", DECISION_FILE, "state"], st]))
    add("r259-copy-file-over-bound", src_cp + "; s2.1 'Byte bound'",
        "X1 whose listed file's channel holds GB + 1 bytes at the copy pass: operational stop.",
        copy_pass(x1, ["set", ["tree", DECISION_FILE, "channelBytes"], GB + 1]))
    add("r259-copy-file-changed", src_cp + ", item (3)",
        "X1 whose listed file is empty at the copy pass while Dc is unchanged: the copy does not "
        "have the gate pass's listed SHA-256: operational stop.",
        copy_pass(x1, ["set", ["tree", DECISION_FILE, "lines"], []]))
    add("r259-copy-not-written", src_cp,
        "X1 whose copy cannot be written: operational stop.",
        copy_pass(x1, ["set", ["tree", DECISION_FILE, "copyWriteFails"], True]))
    add("r259-copy-gate-decides-binding", src_cp + "; only the gate pass decides binding",
        "X1 whose listed file is missing at the gate pass and present at the copy pass: the gate "
        "pass unbinds the decision run: S2, X-2 (no copy pass).",
        copy_pass(patched(x1, ["set", TREE + [DECISION_FILE, "state"], "missing"]),
                  ["set", ["tree", DECISION_FILE, "state"], "regular"]))
    add("r259-copy-after-refusal", src_cp + "; s11 (v)",
        "As r226-v, with a copy pass that would stop: X-3 and X-5 are decided on the gate pass "
        "before the run directory exists, so no copy pass runs: [X-3, X-5].",
        copy_pass(spec_of["r226-v"], ["set", ["runDir"], "not-secure"]))
    add("r259-copy-stop-and-encoder", src_cp + "; " + src_d3,
        "X1 whose copy pass stops and whose completion encoder would refuse: the copy pass "
        "stops first (before computation): operational stop.",
        copy_pass(patched(x1, enc), ["set", ["runDir"], "not-secure"]))
    # --- D-3: the completion encoder, decided by the invariants (output inputs: (d3) below)
    add("r259-d3-encoder-refuses", src_d3,
        "X1 whose computed completion value (equal to its recomputation) its encoder refuses: "
        "every invariant holds and X-15 does not: operational stop.", patched(x1, enc))
    add("r259-d3-x15-and-encoder", src_d3 + "; s11 (y)",
        "As r226-y (X-15), with the completion encoder refusing: X-15 first: [X-15].",
        patched(spec_of["r226-y"], enc))
    add("r259-d3-encoder-after-refusal", src_d3 + "; s11 (v)",
        "As r226-v, with the completion encoder refusing: [X-3, X-5] (decided before "
        "computation).", patched(spec_of["r226-v"], enc))
    add("r259-d3-encoder-accepts-control", src_d3 + "; control",
        "X1 with the completion encoder stated as accepting: the run completes (X1's outputs).",
        patched(x1, ["set", ["resolution", "completionEncoder"], "accepts"]))
    # --- N5 (A15c RC-129): a Dc that lists run-outcome.json
    add("r249-n5-dc-lists-outcome", "policy s2.1 'Listed-path rule' (A15c RC-129, record 246 N5)",
        "X1 whose Dc also lists run-outcome.json (the outcome's own line): the gate pass reads it "
        "twice; its line is not a decision record: S4, X-7.",
        with_(x1, extraLines=[[0, "run-outcome.json", [
            '{"outcome":"SUCCEEDED","completionState":"COMMITTED","published":true}']]]))
    # --- s3.1 list order, distinctness, CandidateFeature (A15d RC-141)
    for tag, member, value in (("rules-fired-unsorted", "rulesFired", ["SYN-Z", "SYN-A"]),
                               ("rules-fired-repeated", "rulesFired", ["SYN-A", "SYN-A"]),
                               ("reason-codes-unsorted-repeated", "reasonCodes",
                                ["SYN-B", "SYN-A", "SYN-A"]),
                               ("features-unsorted-repeated", "features",
                                [{"name": "syn-z", "status": "PRESENT", "value": 2},
                                 {"name": "syn-a", "status": "MISSING_LEFT", "value": None},
                                 {"name": "syn-a", "status": "MISSING_LEFT", "value": None}]),
                               ("feature-value-max", "features",
                                [{"name": "syn-a", "status": "PRESENT", "value": MAX_COUNT}])):
        add("r257-list-" + tag, src_l,
            "X1 whose one record carries %s %s: decodes and is canonical (no order or "
            "distinctness rule): not refused." % (member, json.dumps(value)),
            only(set={member: value}))
    for tag, feat in (("over-max", {"name": "syn-a", "status": "PRESENT", "value": MAX_COUNT + 1}),
                      ("negative", {"name": "syn-a", "status": "PRESENT", "value": -1}),
                      ("fraction", {"name": "syn-a", "status": "PRESENT", "value": 0.5}),
                      ("null-on-present", {"name": "syn-a", "status": "PRESENT", "value": None}),
                      ("value-on-missing", {"name": "syn-a", "status": "MISSING_BOTH",
                                            "value": 1}),
                      ("status-other", {"name": "syn-a", "status": "ABSENT", "value": None}),
                      ("name-not-token", {"name": "syn a", "status": "NOT_APPLICABLE",
                                          "value": None}),
                      ("extra-member", {"name": "syn-a", "status": "PRESENT", "value": 1,
                                        "unit": "x"})):
        add("r257-feature-" + tag, src_l + "; CandidateFeature (A-36)",
            "X1 whose one record carries the feature %s: not a CandidateFeature, the line does not "
            "decode: X-4, X-7." % json.dumps(feat), only(set={"features": [feat]}))
    add("r257-feature-member-order", src_l + "; CandidateFeature canonical member order (A-36)",
        "X1 whose one record writes its feature as value, status, name: not the canonical "
        "encoding: X-4, X-7.",
        only(set={"features": [{"name": "syn-a", "status": "PRESENT", "value": 1}]},
             escape=['{"name":"syn-a","status":"PRESENT","value":1}',
                     '{"value":1,"status":"PRESENT","name":"syn-a"}']))
    mr = {"pair": ["d11", "A1101"], "outcome": "ACCEPTED", "kind": "AUTHOR_MENTION_RESEARCHER",
          "structural": True}
    add("r257-list-mr-rules-fired-reversed", src_l + "; s11 (v)",
        "X1 plus the (v) MENTION_RESEARCHER line with its rulesFired in the other order: it "
        "decodes (T-9 and T-10 fix the values of emitted records only): X-3, X-5.",
        with_(x1, decisions=x1["decisions"] + [dict(mr, set={"rulesFired": list(reversed(
            RUNG2))})]))
    # --- A14-form instances for the annotation audit (s3.1 cases (1) and (2); A15c, A15d)
    add("r246-case1-reversed-llm", "policy s3.1 case (1), s11 (w) (A15c RC-122)",
        "X1 plus a MENTION_RESEARCHER line in its A14 form (matchPath LLM_ADJUDICATED, candidateId "
        "set), ACCEPTED, researcher first: does not decode: X-7 (A14: X-3, X-5, X-14).",
        with_(x1, decisions=x1["decisions"] + [{"pair": ["d11", "X"], "outcome": "ACCEPTED",
                                                "kind": "AUTHOR_MENTION_RESEARCHER",
                                                "reversed": True,
                                                "matchPath": "LLM_ADJUDICATED"}]))
    add("r256-case2-only-line", "policy s3.1 case (2) (A15d RC-139, record 256 finding 1)",
        "X1 whose one record's rightId is a WorkId: does not decode, its candidate is cited by no "
        "record: X-4, X-7 (A14: X-3, X-4, X-5).",
        only(set={"rightId": work_id("oW1", "OPENALEX")}))
    return V


def nest(depth):
    """A JSON array nested `depth` levels under s2.2 CFG item (6) as A16b counts them: the empty
    array is 1 level, so nest(1) is [] and nest(n) is [nest(n - 1)]."""
    v = []
    for _ in range(depth - 1):
        v = [v]
    return v


def specs_a16(x1):
    """Vectors for the A16 and A16b passes (records 364, 369; RC-150..RC-177), only where an
    expected output changes: B-2 'Run paths' (D1) and s2.2 CFG 'cannot be read' (D2), each an
    operational stop before the gate pass (the two s11 'Operational stops' examples first), the
    64-level nesting boundary of A16b, and the run-directory pre-read of step (i) (D3)."""
    V = []

    def add(name, source, description, spec):
        V.append({"name": name, "source": source, "description": description, "spec": spec})

    def patched(base, *ops):
        s_ = copy.deepcopy(base)
        s_["patch"] = s_.get("patch", []) + [list(op) for op in ops]
        return s_

    src_d1 = "policy s1 B-2 'Run paths' (A16 RC-150, human order 358 D1); s11 'Operational stops'"
    src_d2 = ("policy s2.2 CFG 'When the configuration cannot be read' (A16 RC-151..RC-153, human "
              "order 358 D2; A16b RC-176); s11 'Operational stops'")
    de1 = run_id("de1")
    two = copy.deepcopy(x1)
    two["config"] = {"decisionRunIds": [RUN_IDS["decision"], de1]}
    two["patch"] = [["set", ["slots", "decision", 1, "dir"], "synthetic/runs/decision/run=" + de1]]
    add("r364-d1-two-decision-entries-one-relative", src_d1 + " (its first example)",
        "Two decision-slot entries, the second presenting a relative run directory: stop "
        "UNSAFE_RUN_PATH before the gate pass, not refused with [X-1] (accepted) or [X-1, X-9] "
        "(DRAFT).", two)
    for slot, tag, path in (
            ("decision", "dotdot", "/synthetic/runs/decision/../decision/run=" + RUN_IDS["decision"]),
            ("candidate", "dot", "/synthetic/runs/./candidate/run=" + RUN_IDS["candidate"]),
            ("identifier", "relative", "synthetic/runs/identifier/run=" + RUN_IDS["identifier"]),
            ("j01", "trailing-dotdot", "/synthetic/runs/j01/run=" + RUN_IDS["j01"] + "/.."),
            ("j02", "nul", "/synthetic/runs/j02/run=\x00" + RUN_IDS["j02"])):
        add("r364-d1-%s-%s" % (slot, tag), src_d1,
            "X1 whose %s entry presents the run directory %s: stop UNSAFE_RUN_PATH before the gate "
            "pass (was X1's outputs once accepted, [X-9] while DRAFT)." % (slot, json.dumps(path)),
            patched(x1, ["set", ["slots", slot, 0, "dir"], path]))
    add("r364-d2-identity-options-missing-other-inputs", src_d2 + " (its second example)",
        "X1 whose configuration presents one input outside the slots and has no identityOptions "
        "member: it cannot be read (item (3)), a stop, not refused with [X-6, X-9].",
        patched(x1, ["del", ["config", "options"]], ["set", ["config", "outsideInputs"],
                                                      ["crossref"]]))
    add("r364-d2-other-inputs-missing", src_d2,
        "X1 whose configuration has no otherInputs member: it cannot be read (item (3)), a stop "
        "(was X1's outputs).", patched(x1, ["del", ["config", "outsideInputs"]]))
    add("r364-d2-added-member", src_d2,
        "X1 whose configuration holds a top-level member the contract does not name: it cannot be "
        "read (item (3)), a stop (was X1's outputs).",
        patched(x1, ["set", ["config", "syntheticExtra"], True]))
    add("r364-d2-identity-options-not-array", src_d2,
        "X1 whose identityOptions is a JSON string, not an array: it cannot be read (item (4)), a "
        "stop (was [X-9]).", patched(x1, ["set", ["config", "options"], "E5-A"]))
    add("r364-d2-entry-snapshot-missing", src_d2,
        "X1 whose candidate entry has no snapshot member: it cannot be read (item (5)), a stop.",
        patched(x1, ["del", ["slots", "candidate", 0, "snapshot"]]))
    add("r364-d2-other-input-lone-surrogate", src_d2,
        "X1 whose one otherInputs element is a JSON string holding a lone surrogate: it cannot be "
        "read (item (1)), a stop (was [X-6]).",
        patched(x1, ["set", ["config", "outsideInputs"], ["\udc00"]]))
    add("r364-d2-other-input-nested-65", src_d2 + "; item (6) as A16b counts it",
        "X1 whose one otherInputs element is an array nested 65 levels (the innermost array "
        "empty, 1 level): it cannot be read (item (6)), a stop (was [X-6]).",
        patched(x1, ["set", ["config", "outsideInputs"], [nest(NESTING_LIMIT + 1)]]))
    add("r364-d2-other-input-nested-64", src_d2 + "; item (6) as A16b counts it; boundary control",
        "X1 whose one otherInputs element is an array nested exactly 64 levels: it reads, and the "
        "element is one presented input: [X-6].",
        patched(x1, ["set", ["config", "outsideInputs"], [nest(NESTING_LIMIT)]]))
    add("r364-d3-rundir-link-to-fifo", "policy s2.1 step (i) run-directory pre-read and row (i) "
        "(A16 RC-154, human order 358 D3); residual (6)",
        "X1 whose run directory is a symbolic link to a FIFO with no writer, present before the "
        "pre-read: the pre-read reports a file that is not a directory, it is never opened and is "
        "not strict by row (i): S2, [X-2] (before A16 step (i) opened it and blocked).",
        patched(x1, ["set", ["slots", "decision", 0, "runDir"], "not-directory"]))
    return V


def specs_a17(x1, x8):
    """Vectors for the A17 pass and its A17b and A17c wording passes (human order 453 s1; records
    461, 470, 475): the s11 failure inputs (g''), (am), (an) with its byte-identical variant, (an')
    and (ao), each a set of changes to the s11 baseline (X1, or X8 for (ao)), plus controls. The
    (ai) to (al), W-e6 and record 461 item 4 inputs are output-failure inputs (outputFailureInputs;
    (ai) is the (z) T-10 (c) input #73 and (aj) the (z) T-14 extra input #77)."""
    V = []

    def add(name, source, description, spec):
        V.append({"name": name, "source": source, "description": description, "spec": spec})

    def patched(base, *ops, **kw):
        s_ = copy.deepcopy(base)
        for k, v in kw.items():
            s_[k] = v
        s_["patch"] = s_.get("patch", []) + [list(op) for op in ops]
        return s_

    src = "policy s11 failure input (%s) (A17, work order 455; human order 453 s1; %s)"
    # --- (g''): an OpenAlex mention line that does not decode, endpoint of a decision record
    add("a17-g-double-prime", src % ("g''", "record 421 W-d4"),
        "X1 whose OpenAlex mention line o11, an endpoint of the decision record, has "
        "provenance.sources [] and a null sourcesPointer: the provenance-v1 validator refuses it, "
        "so the line does not decode (X-7) and the record raises X-5; the record still cites its "
        "candidate (no X-3, no X-4): [X-5, X-7].", patched(x1, provenanceSources={"o11": []}))
    # --- (am): the decision run's outcome repeats a job value (Q-3, A17c)
    add("a17-am-dc-outcome-jobs-repeated", src % ("am", "Q-3; s7.6, A17c"),
        "X1 whose decision run's run-outcome.json is as the baseline's but whose jobs holds two "
        "elements with the job value MatchDecisionJob: the outcome read sorts it as not strict "
        "(row (o), the bytes fail J10's outcome rule): the listing of (ac), S2, [X-2].",
        patched(x1, ["set", ENTRY0 + ["outcome", "jobs"], [DC_JOB, DC_JOB]]))
    add("a17-am-control-one-job", src % ("am", "Q-3; control"),
        "X1 whose decision run's run-outcome.json states its one jobs element MatchDecisionJob "
        "explicitly (the baseline's): read, X1's outputs.",
        patched(x1, ["set", ENTRY0 + ["outcome", "jobs"], [DC_JOB]]))
    # --- (an), its byte-identical variant, and (an'): two candidates of one kind and pair
    other_cid = hid("mc1", "test-engineer.synthetic-candidate-second", ["a17-an"])
    second = [["appendCopy", ["candidates", 0], ["candidates"]],
              ["set", ["candidates", 1, "candidateId"], other_cid]]
    add("a17-an-two-candidates", src % ("an", "record 380 choice 4"),
        "X1 whose candidate run publishes, taken as given, a second MENTION-MENTION candidate "
        "of the pair (d11, o11) with another candidate ID; the one record cites the first ID: "
        "it cites no candidate (X-3), and neither candidate is cited (X-4): [X-3, X-4].",
        patched(x1, *second))
    add("a17-an-two-candidates-cites-second", src % ("an", "record 380 choice 4"),
        "As a17-an-two-candidates, the record's candidateId the second line's ID: [X-3, X-4].",
        patched(x1, *second, decisions=[{"pair": ["d11", "o11"], "outcome": "ACCEPTED",
                                         "candidateIdOverride": other_cid}]))
    add("a17-an-byte-identical", src % ("an", "record 380 choice 4; record 467 (c), A17b"),
        "X1 whose candidate run publishes the candidate of (d11, o11) twice, byte-identical (one "
        "candidate ID, two published lines), the record citing that ID: two lines count as two, "
        "so neither is cited: [X-3, X-4].",
        patched(x1, ["appendCopy", ["candidates", 0], ["candidates"]]))
    add("a17-an-prime-no-record", src % ("an'", "record 380 choice 4"),
        "As a17-an-two-candidates, but the decision run holds no record on that pair (none at "
        "all): X-4 holds, and X-3 does not: [X-4].",
        patched(x1, *second, decisions=[], extraCandidates=[["d11", "o11"]]))
    # --- (ao): two family-G groups for one anchor value (record 380 choice 2; A17b)
    other_gid = hid("eig1", "test-engineer.synthetic-group-second", ["a17-ao"])
    add("a17-ao-two-groups", src % ("ao", "record 380 choice 2; A17b record 467 option (i)"),
        "X8 whose bound J04 run holds, taken as given, a second family-G group in namespace "
        "openalex-author for A<q> (A1801) with another group ID: no group is selected, X-10 once "
        "accepted; the policy states no exact failing set for it, so none is stored (record 486 "
        "F-3: the reference's producer selects no group, and nothing derived from its output is "
        "stored).",
        patched(x8, ["appendCopy", ["groups", 0], ["groups"]],
                ["set", ["groups", 1, "groupId"], other_gid]))
    add("a17-ao-control-other-value", src % ("ao", "control: a second group for another value"),
        "X8 whose bound J04 run also holds a family-G openalex-author group for a value no "
        "member carries (A9999): one group per anchor value, X8's outputs.",
        patched(x8, ["appendCopy", ["groups", 0], ["groups"]],
                ["set", ["groups", 1, "groupId"], other_gid],
                ["set", ["groups", 1, "value"], "A9999"]))
    # --- (ao'): the family-G line repeated byte for byte (A17d, record 486 F-1; s2.2 GRP)
    add("a17-ao-prime-repeated-group-line", src % ("ao'", "A17d, record 486 F-1; s2.2 GRP"),
        "X8 whose bound J04 run holds the family-G group line of (openalex-author, A<q>) (A1801) "
        "twice, byte for byte: one group ID, so one group (s2.2 GRP counts distinct group IDs, "
        "never lines); X8's outputs, not refused once accepted, [X-9] while DRAFT.",
        patched(x8, ["appendCopy", ["groups", 0], ["groups"]]))
    return V


# s7.6 'Outcome-codec requirements' (A16 RC-159, human order 358 D7; Q-1, Q-2): the
# resolution-run-outcome-v1 codec refuses (1) resolutionRunCompletion NOT_STAGED with
# resolutionPublished true (JOBS.md R9) and (2) two jobs elements with one `job` (R10); it adds no
# further rule (Q-1 option (a): STAGED_NOT_COMMITTED with true decodes); resolutionPublished has
# one meaning, whose per-state values are NOT_STAGED false, COMMITTED true, REVOKED false and
# REVOCATION_FAILED true (Q-2). Reader consequence: such an outcome does not decode, so (g) fails
# it as unreadable. The member set, states and R1-R8 are hadoop-engineer's (JOBS.md, A-40). Every
# case below is built to meet JOBS.md R1-R6 and R8 (selftest checks R2, R3, R5, R7 and R8). Every
# case meets R7 too except oc-q2-revoked-published and
# oc-q2-revocation-failed-unpublished (5A-TE-19, record 418 L-5): those two break JOBS.md R7 only,
# the outcome codec's in-record rule that is hadoop-engineer's and outside this label (s7.6 :541:
# this label's codec adds no rule beyond (1) and (2)). Their refusal is R7's, cited from JOBS.md
# (`modules/hadoop/JOBS.md` "In-record rules the codec checks"), and Q-2's per-state values agree
# with it; no expectation of this label rests on them.
OUTCOME_SCHEMA = "resolution-run-outcome-v1"
OUTCOME_JOB = "ResearcherResolutionJob"


def outcome_case_record(outcome="SUCCEEDED", state="COMMITTED", published=True, jobs=None,
                        failure=None, refusals=None, invariants=None):
    """A resolution-run-outcome-v1 record with JOBS.md's 23 member rows (A-40): RID, the decision
    entry's snapshot, SYNTHETIC, GB, P's SHA-256; exitCode 0 for SUCCEEDED and 3 for FAILED."""
    succeeded = outcome == "SUCCEEDED"
    if jobs is None:
        jobs = [OUTCOME_JOB]
    return {
        "schemaVersion": OUTCOME_SCHEMA, "runId": RESOLUTION_RUN_ID,
        "snapshot": SNAPSHOTS["decision"], "evidenceClass": "SYNTHETIC", "outcome": outcome,
        "exitCode": 0 if succeeded else 3, "detail": "",
        "failureReason": None if succeeded else (failure or "JOB_FAILED"), "innerReason": None,
        "boundKind": None, "policyRefusals": list(refusals or []),
        "failedInvariants": list(invariants or []), "unrepresentableResearchers": None,
        "killStates": [], "peakWorkDirBytes": 0, "maxWorkDirBytes": 1073741824,
        "overshootBytes": 0, "decisionGateByteBound": GB, "policySha256": sha_form(POLICY_SHA256),
        "resolutionRunCompletion": state, "resolutionPublished": published,
        "resolutionRunCompletionSha256": None if state == "NOT_STAGED" else completion_sha(
            RESOLUTION_RUN_ID),
        "manifestWritten": True,
        "jobs": [{"job": j, "jobId": "job_synthetic_%04d" % i, "finalState": "SUCCEEDED",
                  "counters": {}} for i, j in enumerate(jobs)],
        "startedAt": "2026-01-01T00:00:00Z", "endedAt": "2026-01-01T00:00:01Z"}


def outcome_codec_rules(rec, R=None):
    """The codec rules that refuse the record, in a fixed order: R7 (JOBS.md, hadoop-engineer's,
    outside this label; Q-2's per-state values agree with it), R9 (this label's (1)), R10 (this
    label's (2)); [] when the record decodes."""
    R = R or DEFAULT_RULES
    st, pub = rec["resolutionRunCompletion"], rec["resolutionPublished"]
    out = []
    if (st == "REVOKED" and pub) or (st == "REVOCATION_FAILED" and not pub):
        out.append("R7")
    if st == "NOT_STAGED" and pub and not R["outcome_r9_off"]:
        out.append("R9")
    names = [j["job"] for j in rec["jobs"]]
    if len(set(names)) != len(names) and not R["outcome_r10_off"]:
        out.append("R10")
    if st == "STAGED_NOT_COMMITTED" and pub and R["outcome_q1_refuses"]:
        out.append("Q-1(b)")
    return out


def outcome_reader_g(rec, R=None):
    """s7.6 (g) on the record for the asked-for RID and the decision entry's snapshot:
    NOT_READABLE when the codec refuses it, else ACCEPTED exactly when it records a succeeded run
    whose completion is committed and published (the outcome rule), else REFUSED_BY_OUTCOME_RULE."""
    if outcome_codec_rules(rec, R):
        return "NOT_READABLE"
    ok = (rec["runId"] == RESOLUTION_RUN_ID and rec["snapshot"] == SNAPSHOTS["decision"]
          and rec["outcome"] == "SUCCEEDED" and rec["exitCode"] == 0
          and rec["resolutionRunCompletion"] == "COMMITTED" and rec["resolutionPublished"] is True)
    return "ACCEPTED" if ok else "REFUSED_BY_OUTCOME_RULE"


def outcome_cases(R=None):
    src = "policy s7.6 'Outcome-codec requirements' (A16 RC-159, human order 358 D7)"
    q3 = ("policy s7.6 'A repeated job name makes an outcome invalid' (A17 Q-3, A17c; human "
          "order 453 s1): for a resolution run, (2) is the shared codec's rule (JOBS.md R10), so "
          "both readers fail (g) as an outcome that cannot be read")
    two = [OUTCOME_JOB, OUTCOME_JOB]
    distinct = [OUTCOME_JOB, "SyntheticSecondJob"]
    rows = [
        ("oc-r9-not-staged-published", src + " (1), R9",
         "FAILED, NOT_STAGED, resolutionPublished true: refused (a run that never staged claims "
         "publication).", outcome_case_record("FAILED", "NOT_STAGED", True)),
        ("oc-r9-not-staged-unpublished-control", src + " (1); control",
         "FAILED, NOT_STAGED, resolutionPublished false: decodes; (g) refuses it by the outcome "
         "rule.", outcome_case_record("FAILED", "NOT_STAGED", False)),
        ("oc-r9-policy-refused-published", src + " (1), R9",
         "FAILED POLICY_REFUSED [X-10] (T-9), NOT_STAGED, resolutionPublished true: refused.",
         outcome_case_record("FAILED", "NOT_STAGED", True, failure="POLICY_REFUSED",
                             refusals=["X-10"], invariants=["T-9"])),
        ("oc-r10-jobs-repeated-succeeded", src + " (2), R10",
         "SUCCEEDED, COMMITTED, published, two jobs elements named ResearcherResolutionJob: "
         "refused, so (g) fails it as unreadable (before A16 (g) accepted it).",
         outcome_case_record(jobs=two)),
        ("oc-r10-jobs-distinct-control", src + " (2); control",
         "SUCCEEDED, COMMITTED, published, two jobs elements with distinct names: decodes, (g) "
         "accepts it.", outcome_case_record(jobs=distinct)),
        ("oc-r10-jobs-repeated-failed", src + " (2), R10",
         "FAILED, STAGED_NOT_COMMITTED, unpublished, two jobs elements with one name: refused.",
         outcome_case_record("FAILED", "STAGED_NOT_COMMITTED", False, jobs=two)),
        ("oc-r9-r10-both", src + " (1) and (2)",
         "FAILED, NOT_STAGED, published, two jobs elements with one name: refused by both.",
         outcome_case_record("FAILED", "NOT_STAGED", True, jobs=two)),
        ("oc-q1-staged-not-committed-published", src + "; Q-1 option (a)",
         "FAILED, STAGED_NOT_COMMITTED, resolutionPublished true: decodes (no rule beyond (1) and "
         "(2)); (g) refuses it by the outcome rule.",
         outcome_case_record("FAILED", "STAGED_NOT_COMMITTED", True)),
        ("oc-q1-staged-not-committed-unpublished", src + "; Q-1 option (a); control",
         "FAILED, STAGED_NOT_COMMITTED, resolutionPublished false: decodes.",
         outcome_case_record("FAILED", "STAGED_NOT_COMMITTED", False)),
        ("oc-q2-revoked-published", src + "; Q-2 (REVOKED false); refused by JOBS.md R7, "
         "hadoop-engineer's codec rule outside this label",
         "FAILED, REVOKED, resolutionPublished true: refused.",
         outcome_case_record("FAILED", "REVOKED", True, failure="RESOLUTION_CHECK_REFUSED")),
        ("oc-q2-revoked-unpublished", src + "; Q-2; control",
         "FAILED, REVOKED, resolutionPublished false: decodes.",
         outcome_case_record("FAILED", "REVOKED", False, failure="RESOLUTION_CHECK_REFUSED")),
        ("oc-q2-revocation-failed-unpublished", src + "; Q-2 (REVOCATION_FAILED true); refused "
         "by JOBS.md R7, hadoop-engineer's codec rule outside this label",
         "FAILED, REVOCATION_FAILED, resolutionPublished false: refused.",
         outcome_case_record("FAILED", "REVOCATION_FAILED", False,
                             failure="RESOLUTION_CHECK_REFUSED")),
        ("oc-q2-revocation-failed-published", src + "; Q-2; control",
         "FAILED, REVOCATION_FAILED, resolutionPublished true: decodes.",
         outcome_case_record("FAILED", "REVOCATION_FAILED", True,
                             failure="RESOLUTION_CHECK_REFUSED")),
        ("oc-q2-committed-control", src + "; Q-2 (COMMITTED true); control",
         "SUCCEEDED, COMMITTED, resolutionPublished true, one job: decodes, (g) accepts it.",
         outcome_case_record()),
        ("oc-r10-q3-three-jobs-one-repeated", q3 + "; R10",
         "SUCCEEDED, COMMITTED, published, three jobs elements of which two share one name (A17 "
         "Q-3): refused, so (g) fails it as unreadable, never as not succeeded.",
         outcome_case_record(jobs=[OUTCOME_JOB, "SyntheticSecondJob", OUTCOME_JOB])),
    ]
    out = []
    for name, source, desc, rec in rows:
        rules = outcome_codec_rules(rec, R)
        out.append({"name": name, "source": source, "description": desc, "synthetic": True,
                    "record": rec, "expected": {"decodes": not rules, "refusedBy": rules,
                                                "readerG": outcome_reader_g(rec, R)}})
    return out


def expand(v):
    s = v["spec"]
    if "generator" in s:
        kind, n, anchor = s["generator"]
        return build_run(star(n, anchor))
    return build_run(s)


OUTPUT_LISTS = ["authorship", "membership", "mappingDecisions", "researchers", "reviewItems"]
OUTPUT_ONES = ["table", "completion"]


def output_change(base, changed):
    """5A-TE-19 (record 418 M-2): a failure input's change of the computed outputs, as data a
    binding can apply: for each artifact list, the records the change removes and those it adds
    (as multisets of records, in the record model of `outputs`); for the table and the completion
    value, the whole changed value. Reference diagnostics (effectiveDecisions, components) are not
    artifacts and are left out."""
    out = {}
    for k in OUTPUT_LISTS:
        b = [canon(x) for x in base[k]]
        m = [canon(x) for x in changed[k]]
        removed, added = [], []
        rest = list(m)
        for x, rec in zip(b, base[k]):
            if x in rest:
                rest.remove(x)
            else:
                removed.append(copy.deepcopy(rec))
        rest_b = list(b)
        for x, rec in zip(m, changed[k]):
            if x in rest_b:
                rest_b.remove(x)
            else:
                added.append(copy.deepcopy(rec))
        if removed or added:
            out[k] = {"removed": removed, "added": added}
    for k in OUTPUT_ONES:
        if canon(base[k]) != canon(changed[k]):
            out[k] = copy.deepcopy(changed[k])
    return out


def generate():
    out = []
    for v in specs():
        run, keymap, works = expand(v)
        res = derive(run)
        n = len(run["mentions"])
        entry = {"name": v["name"], "source": v["source"], "description": v["description"],
                 "synthetic": True, "spec": v["spec"], "mentionKeys": keymap if n <= LARGE else
                 {"count": len(keymap), "sha256": sha256hex(canon(keymap))}}
        if n <= LARGE:
            entry["input"] = presented(run)
        else:
            entry["inputSha256"] = sha256hex(canon(presented(run)))
            entry["inputMentions"] = n
        entry["expected"] = compact(res, n)
        # s0 Examples, s11 item 3: while this file is DRAFT, X-9 holds in every binding state
        dres = derive(draft_of(run))
        entry["expectedDraft"] = {"refused": dres["refused"], "state": dres["state"],
                                  "refusals": dres["refusals"]}
        out.append(entry)
    failure_inputs = []
    for name, desc, fn, want in output_mutations():
        # s7.4 T-9 failure inputs (A)-(E), s11 failure input (n) of record 170 (T-11, T-12) and
        # s11 failure inputs (o) and (p) of record 204 (T-12, T-13)
        if not (desc.startswith("T-9 failure input") or desc[:3] in ("(n)", "(o)", "(p)", "(z)")
                or desc[:4] in ("(ag)", "(ah)", "(d3)", "(ak)", "(al)")
                or desc.startswith("(closed)") or desc.startswith("(list)")
                or desc.startswith("(W-e6)") or desc.startswith("(r461-4)")):
            continue
        c = ctx_for(name)
        if "outputs" not in c["res"]:
            # only under a negative control (for example t3_source_split_scalar) does a base
            # vector refuse; record that instead of failing, so that --check reports DIFFERS
            failure_inputs.append({"baseVector": name, "description": desc,
                                   "baseRefused": c["res"]["refusals"]})
            continue
        o = copy.deepcopy(c["res"]["outputs"])
        fn(o, c)
        enc = encoder_refuses_in(desc)
        result, listing = result_with_outputs(c["run"], o, enc)
        failure_inputs.append({
            "baseVector": name, "description": desc,
            "outputChange": output_change(c["res"]["outputs"], o),
            "completionEncoder": "refuses" if enc else "accepts",
            "failedInvariants": sorted(set(t for t, _ in check_invariants(c["run"], o)),
                                       key=lambda t: int(t[2:])),
            "resultAccepted": result,
            "refusalsAccepted": listing,
            "refusalsDraft": listing_with_outputs(draft_of(c["run"]), o, enc)})
    return {
        "title": "researcher-resolution-v1 independent expected values (SYNTHETIC)",
        "synthetic": True,
        "evidenceClass": "SYNTHETIC",
        "generator": "tests/contracts/tools/researcher_resolution_expected.py",
        "workOrder": WORK_ORDER,
        "baseline": BASELINE,
        "policy": {"path": POLICY_PATH, "sha256": POLICY_SHA256, "status": "ACCEPTED",
                   "acceptanceRecord": ACCEPTANCE_RECORD_PATH},
        "assumptions": ASSUMPTIONS,
        "pinnedFormerAssumptions": PINNED_FORMER_ASSUMPTIONS,
        "framing": {
            "idHash": "IdHash.scala:5-16 scheme v1: field = <utf8ByteLength>:<utf8 bytes>, ; "
                      "preimage = field(tag) field('v1') fields...; id = prefix ':' first 32 hex "
                      "of SHA-256",
            "componentDigest": "s7.5: sha256 hex of each sorted distinct member ID + LF",
            "mappingInputDigest": "s6.3 OC-5: sha256 hex of preimage(" + MAPPING_TAG + ", v1, "
                                  "[componentDigest, n, cited..., rung token, basis token, k, "
                                  "obs..., anchorGroupId or '', researcherId])",
            "largeVectors": "above %d mentions the bulky outputs are stored as count and sha256 "
                            "of canonical JSON (sorted keys, separators ',' ':', UTF-8)" % LARGE,
            "breakdowns": "s7.3 (A2): mentionsConflictByReason, mentionsConflictByCheck and "
                          "mentionsUnresolvedByReason are stated in every row with every entry, "
                          "zeros included; their key order in this file is the policy's fixed "
                          "order (ten CONFLICT tokens under UnsignedUtf8; C-1..C-8; "
                          "DECISION_UNRESOLVED then UNANCHORED_COMPONENT) and is significant",
            "refusals": "s11 (A4-A15b): exactly one binding state S1-S4 (expected.state); every "
                        "rule evaluated in that state whose condition holds, distinct, ascending "
                        "numeric order (X-1 .. X-15); X-15 only in S4 when none of X-1..X-9 and "
                        "X-11..X-14 holds, decided on the researcher-v1 rows as T-14 recomputes "
                        "them; X-10 only in S4 when no other rule holds (failedInvariants then "
                        "lists T-ids among T-1 .. T-14). expectedDraft is the same input with ACC "
                        "empty (X-9). An operational stop (s11 'Operational stops'; A15c, A15d) "
                        "is never a refusal: expected.refused false, refusals [], no outputs, and "
                        "expected.operationalStop names its abstract cause (A-35): a copy-pass "
                        "stop (s2.1 'Staged copy'), only after the gate pass decided none of "
                        "X-1..X-9 and X-11..X-14, or a completion-encoder refusal while T-1..T-14 "
                        "all hold and X-15 does not (D-3: X-15 first, then X-10, then the "
                        "encoder)",
            "inputModel": "acc: the accepted policy SHA-256 set (s2.2 ACC). resolution: RID and GB. "
                          "slots.decision[i]: runId, snapshot, dir (the run directory path, read "
                          "by no rule), runDir (secure | not-secure | no-open; step (i)), dcState "
                          "(the completion's abstract state for the completion read (c); absent "
                          "key = regular), dcChannelBytes (abstract channel length; > GB is not "
                          "strict), dcBytesNotJson (the completion's bytes are not strict JSON), "
                          "dc (the completion content with exactly the s2.1 member set; null = no "
                          "file of that name), outcome (the decision run's run-outcome.json: "
                          "abstract state, channelBytes and the members the outcome rule reads, "
                          "jobs being its jobs[].job values, absent = J10's one job (A17 Q-3); "
                          "null = no file), tree (path -> abstract state of the s2.1 mechanism; a "
                          "regular node holds fileKey, optional channelBytes and its decision "
                          "lines, one JSON text or {hex} per line, LF framed, finalLF false = no "
                          "LF after the last line). Every decision line is a match-decision-v2 "
                          "text in the stand-in encoding unless a vector states otherwise. Every "
                          "SHA-256 is sha256: + 64 lowercase hex unless a vector states otherwise. "
                          "config.maxClusterMembers is the JSON number token as written. Other "
                          "slots: run descriptors of their own s2.1 values; J01/J02 policy observed "
                          "from works and mentions lines (runOfOrigin, provenance.policyVersion, "
                          "decodes). Strings are written with JSON escapes (ASCII file), so a lone "
                          "surrogate is the escape \\udXXX. slots.decision[0].copyPass (A-34): "
                          "patch operations, relative to the entry, giving what the copy pass "
                          "reads; absent = what the gate pass read. resolution.completionEncoder "
                          "(A-37): accepts (absent) | refuses",
            "outputFailureInputs": "s7.4 T-9 failure inputs (A)-(E), s11 failure inputs (n) of "
                                   "record 170, (o) and (p) of record 204, (z) of record 226 and "
                                   "(ag), (ah) of record 240, (ak), (al) of the A17 pass ((ai) is "
                                   "(z) T-10 (c), (aj) is (z) T-14 extra), the record 433 W-e6 and "
                                   "record 461 item 4 inputs, and (closed) inputs that change only "
                                   "members no invariant recomputes: a base vector, a described "
                                   "change of its computed outputs, the invariants that then "
                                   "fail, and the listing once accepted and while DRAFT; and the "
                                   "(d3) inputs of D-3 and the (list) input of s3.1 (A15d). "
                                   "outputChange (5A-TE-19) is the change as data: per artifact "
                                   "list the records removed and added, and the whole changed "
                                   "table or completion value. "
                                   "completionEncoder is whether the encoder refuses the computed "
                                   "completion value (A-37); resultAccepted is REFUSED, "
                                   "OPERATIONAL_STOP or PRODUCED",
            "outputs": "s7.6 artifacts as records: authorship (authorship-v1), table "
                       "(researcher-count-v1), mappingDecisions (match-decision-v2 "
                       "MENTION_RESEARCHER), membership (researcher-membership-v1), researchers "
                       "(researcher-v1), reviewItems (review-queue-item-v1, rqi1 IDs, s4.4 "
                       "members), and completion (the resolution-run-completion-v1 value); "
                       "effectiveDecisions and components are reference diagnostics, not "
                       "artifacts",
            "starGenerator": "star(n, A): d0 on dWstar position 0; o1..on on oWstar1..n position "
                             "0; ACC (d0, oi) for every i; o1 carries A",
            "preGateStops": "A16 (RC-150..RC-153): a configuration that cannot be read (s2.2 CFG, "
                            "items (1)-(6); stop CONFIG_UNREADABLE) and then a slot run directory "
                            "that breaks B-2 'Run paths' (stop UNSAFE_RUN_PATH) are operational "
                            "stops decided before the gate pass: expected.state null, refused "
                            "false, refusals [], no outputs, in expected and expectedDraft alike",
            "runDirectoryStates": "secure | not-secure | no-open | not-directory (A16 RC-154: the "
                                  "run-directory pre-read reports a file that is not a directory "
                                  "after following any link; never opened; not strict by row (i))",
            "outcomeCodecCases": "s7.6 'Outcome-codec requirements' (A16 RC-159, D7; Q-1, Q-2): "
                                 "SYNTHETIC resolution-run-outcome-v1 records (JOBS.md member "
                                 "set, A-40), each with expected.decodes, expected.refusedBy (R7 "
                                 "of JOBS.md, hadoop-engineer's rule outside this label, with "
                                 "which Q-2's per-state values agree; R9 for (1), R10 for (2); in "
                                 "that "
                                 "order) and expected.readerG (NOT_READABLE when the codec "
                                 "refuses; else ACCEPTED or REFUSED_BY_OUTCOME_RULE for RID and "
                                 "the decision entry's snapshot); A17 Q-3: an outcome whose jobs "
                                 "repeat a job value cannot be read (readerG NOT_READABLE)",
        },
        "vectors": out,
        "outputFailureInputs": failure_inputs,
        "outcomeCodecCases": outcome_cases(),
    }


ASSUMPTIONS = [
    "A-1 Every vector's `expected` assumes ACC = [this file's SHA-256 in the sha256: form] "
    "(authoring key config.policyStatus ACCEPTED), except the vectors that set DRAFT (ACC empty) "
    "or state ACC; every vector also carries `expectedDraft`, the same input with ACC empty, which "
    "is what a run of the DRAFT bytes gives (X-9, s2.2 ACC). This file is ACCEPTED (acceptance "
    "record docs/agent-runs/phase-05/phase-5a/acceptance-researcher-resolution-v1.md); the DRAFT "
    "state presents the pinned DRAFT fixture tests/contracts/src/test/resources/contracts/"
    "researcher-resolution-v1.draft-cf75487f.md (SHA-256 cf75487f...), never the live file.",
    "A-6 J04 family-G groups are synthesised for every (namespace, value) carried by two or more "
    "distinct J03 subjects, and only then (JOBS.md:943 as the policy cites it; s11 example rule "
    "item 2(c) for the examples).",
    "A-7 The match-decision-v2 stand-in codec applies every s3.1 rule as pinned (24 members, wire "
    "kind tokens, per-kind types and nullness, token snapshots, 64-hex inputDigest, well-formed "
    "strings, provenance-v1 structure, the md2 formula, the self-pair rule) and its one encoder "
    "is compact JSON with the members in the s3.1 order, provenance in the provenance-v1 order "
    "(SourceRecords.scala:88-98) and source entries in the SourceRef order (Values.scala:28-33), "
    "no escaping beyond JSON's own (domain-engineer owns the real encoder; a different canonical "
    "text changes every line's bytes but no listing). Pair records' inputDigest, scoring members "
    "and provenance values are test-local (s9.1: the scoring label's); observation (eio1), group "
    "(eig1) and candidate (mc1) IDs have their core grammars and test-local preimages; RunIds and "
    "snapshots are test-local.",
    "A-8 Placeholders: A<p> := A1101, A<q> := A1801; ORCID-<L> := a checksum-valid synthetic iD "
    "(A-28); P1 := synthetic-decision-policy-v0, P2 := synthetic-decision-policy-v0-other.",
    "A-14 Run of origin (s2, RC-3) is modelled by the reserved key runOfOrigin (J01 or J02) on each "
    "mention and works line; it is not a field of author-mention-v1 or work-v1. A mention line's "
    "provenance is a provenance-v1 value whose one sources entry is a SourceRef {sourceType, "
    "snapshot, recordId}; only the entry count and sourceType are read (X-7) and the entry is "
    "copied as decoded into the output provenance (s7.6).",
    "A-16 Dc (s2.1, A.3) is modelled with exactly its member set; `upstreams` is the list of three "
    "role entries sorted by role; the entry flag dcBytesNotJson stands for completion bytes that "
    "are not strict JSON. Dc's own SHA-256 (header, completion DECISION entry) is the SHA-256 of "
    "its sorted-key JSON, standing for the bytes the completion read (c) takes from the channel. "
    "jobs is modelled as [] (its members are hadoop-engineer's; the codec checks a list).",
    "A-17 The s2.1 mechanism is modelled by abstract per-file states (addendum 165; no real link, "
    "FIFO or hard link is created), each the FIRST row of the classification table that applies: "
    "regular (present; fileKey is its identity); absent: segment-missing, segment-symlink, "
    "missing, symlink; not strict: segment-read-error, segment-regular, segment-fifo, "
    "segment-other, segment-open-fails, directory, fifo, other, first-read-error, null-filekey, "
    "open-fails, second-read-*, channel-read-fails; the run directory as secure, not-secure or "
    "no-open; the completion's own state dcState after step (i). A-B-A swaps, run-directory "
    "re-pointing (PA-5) and blocking opens after a concurrent swap (residual 4, PA-6) are not "
    "modelled, for the completion, a listed file or the outcome.",
    "A-18 Works lines carry year 2020 where an example states no year, and each J01/J02 run left "
    "with no works line holds one authorless works line (s11 example rule item 2(a)).",
    "A-19 A run descriptor's gate outcome is the boolean gateOpens; what the upstream gates check "
    "(JOBS.md) is not modelled, except openCandidate refusing a Cc runCompletionSha256 not in the "
    "s2.1 form and openIdentifier refusing an IC rejectedRecords not in the s2.2 count form.",
    "A-20 For the s11 record 105 inputs each decision record of a presented run carries "
    "provenance.runId of that run (md2 has no runId, s9 #3), so R1's and R2's records share md2 "
    "IDs with different bytes; every other record's provenance names the baseline decision run.",
    "A-22 (A13) CFG maxClusterMembers is held as its JSON number token as written. A counter or "
    "rejectedRecords in another form than a digit-only count is held as a JSON float, a JSON "
    "string or {\"token\": text}.",
    "A-24 (A13) Pair records carry matchPath PROBABILISTIC unless a vector states another value.",
    "A-26 (A15) Emitted records are modelled with the member names of Appendix A and record 239 "
    "(domain-engineer owns names and order where a section does not state them): authorship-v1 "
    "{schemaVersion, mentionId, workId, position, year, resolution, researcherId, confidence, "
    "provenance}; researcher-membership-v1 with the s7.5 fields; researcher-v1 with the frozen "
    "members, anchorKey {source, sourceAuthorId} (Values.scala:188); researcher-count-v1 "
    "{schemaVersion, header {snapshots, upstreams [role entries sorted], resolution {runId, "
    "policyVersion, policySha256, evidenceClass}, options, maxClusterMembers, the three "
    "header-only counters}, rows {DBLP, OPENALEX, ALL}, provenance} with breakdowns as {token, "
    "value} entries and the histogram as {memberCount, researchers} entries. Invariants compare "
    "decoded values (JSON types), never member order or schemaVersion (s2.2 'Closed').",
    "A-27 (A14) A run that opens a FIFO at the completion's name hangs (PE-13, PE-17); only the "
    "mutations completion_open_fifo and completion_by_path model it ({blocked: true}).",
    "A-28 (A14) Synthetic ORCID iDs have the first group 9999 and a valid ISO 7064 MOD 11-2 check "
    "character. ASSUMPTION, not verified here (no network): ORCID issues iDs only from a block "
    "whose first group is 0000.",
    "A-29 (A15b) The decision run's outcome (s2.1 (o)) is modelled as an abstract state (the (o) "
    "rows) plus the members the outcome rule reads: decodes, runId and snapshot (absent = those "
    "of the Dc beside it), outcome SUCCEEDED, completionState COMMITTED, published true. J10's "
    "outcome contract is not defined yet (hadoop-engineer), so these names and tokens are "
    "stand-ins; only the rule's three conditions are the policy's.",
    "A-30 (A15) The resolution-run-completion-v1 `files` entries use hadoop-engineer's layout "
    "(record 237 H-3) with one reducer, part-r-00000, and the stand-in encoders; no invariant "
    "reads them. RID is run-5a7e...e11 and every slot entry's runDir is "
    "/synthetic/runs/<slot>/run=<RunId> (CFG; read by no rule).",
    "A-31 (A15) A channel length (dcChannelBytes, channelBytes) is an abstract number standing for "
    "a file this reference does not create; the SHA-256 and lines still come from the modelled "
    "lines. GB is 67,108,864 (the planned gate's declared bound, s2.2).",
    "A-32 (A15) squash() follows SourceRecords.scala:472-473 for the ASCII synthetic names used "
    "here; Java's and Python's Unicode letter/digit categories may differ elsewhere.",
    "A-33 (A15) An A14-era MENTION_RESEARCHER input record (adv-e5c-config-and-decision, "
    "x14-author-mention-researcher-llm, rc6-researcher-endpoint-reversed) keeps its A14 members "
    "(matchPath and candidateId set; researcher first for rc6): those are the listing changes "
    "of s3.1 cases (1) (rc6, RC-69) and (5) (adv-e5c, x14, RC-68), audited against the A14 "
    "annotations in selftest (A15c, A15d). The structurally valid kind (s11 (v)) is authored with "
    "`structural`.",
    "A-34 (A15d) The copy pass of s2.1 'Staged copy' is modelled by ABSTRACT states: a decision "
    "entry's `copyPass` holds patch operations, relative to the entry, that give what the copy "
    "pass reads (run directory, completion state, channel length and bytes, outcome, listed-file "
    "states, a copy that cannot be written, the bytes copied); absent, the copy pass reads what "
    "the gate pass read (s11 baseline item (10): no operational stop occurs). Completion bytes "
    "are compared as the Dc content plus the not-JSON flag. Outcome bytes may differ while the "
    "outcome is accepted (s2.1 item (2) requires only an accepted outcome; owner assumption A4 of "
    "record 259).",
    "A-35 (A15d) The operational-stop causes written in `expected.operationalStop` "
    "(COPY_PASS_RUN_DIRECTORY, COPY_PASS_COMPLETION_NOT_PRESENT, COPY_PASS_COMPLETION_CHANGED, "
    "COPY_PASS_OUTCOME_NOT_ACCEPTED, COPY_PASS_FILE_NOT_PRESENT, COPY_NOT_WRITTEN, "
    "COPY_SHA_MISMATCH, COMPLETION_ENCODER_REFUSED) are test-local labels; hadoop-engineer names "
    "the real stop reasons in JOBS.md (record 255 proposed COMPLETION_ENCODE_REFUSED). The policy "
    "fixes only that a stop lists no X-ID, publishes nothing, stages no completion and never "
    "changes binding.",
    "A-36 (A15d) CandidateFeature and FeatureStatus are read as DATA from "
    "modules/core/src/main/scala/scholarchain/domain/MatchCandidates.scala:103-115 and "
    ":1103-1160 and Validation.scala:161-164 as they stand at this re-pin (members name, status, "
    "value in that order; value present exactly when PRESENT, then a count 0..2^53). s3.1 freezes "
    "them as modules/core defines them when the policy is accepted, so a core change before "
    "acceptance changes the r257-feature-* vectors.",
    "A-37 (A15d) Whether the completion's encoder refuses the computed completion value is an "
    "abstract input (`resolution.completionEncoder`, and the output-failure inputs whose "
    "description starts `(d3) encoder refuses`): the resolution-run-completion-v1 codec, its "
    "files, jobs and runDir rules and the jobs shape are domain-engineer's and hadoop-engineer's "
    "and are not written yet.",
    "A-38 (A15d) The A14-annotation audit reads A14 through structure_problem's a14_form, derived "
    "from s11 'Reading an A14 annotation' and s3.1 cases (1)-(5) only: it does not model A15b's "
    "member-set rules (s11 (ae) states those listings), and two (x) sub-cases have no pinnable A14 "
    "listing (a pair-kind citedDecisionIds has no A14 form; for pair-kind anchors A14 stated no "
    "listing). r226-w-dprime-syn-cand is not audited (A14's candidate-ID grammar is not stated).",
    "A-39 (A15d) Readers of resolution artifacts (s7.6 checks (a) to (g), the in-run check "
    "openResolutionInRun, Appendix A.9) are not modelled: this reference states the resolution "
    "run's own result only.",
    "A-40 (A16) The configuration's members are modelled as options (identityOptions), "
    "maxClusterMembers (its JSON token as written; may be absent) and outsideInputs (otherInputs); "
    "a slot entry's dir, runId and snapshot are CFG's runDir, runId and snapshot. CFG item (2) and "
    "the byte-level part of item (1) are not modelled (every presented configuration is strict "
    "UTF-8 and strict JSON with the right schemaVersion). B-2 'Run paths' is judged on a POSIX "
    "default file system (s7.6, A16b RC-177): absolute means starting with '/', and a run "
    "directory holding U+0000 does not parse as a local path. CONFIG_UNREADABLE is a test-local "
    "stop label; UNSAFE_RUN_PATH is the policy's. The resolution-run-outcome-v1 cases use "
    "hadoop-engineer's member set and R1-R8 (JOBS.md, outcome table) only to build records that "
    "meet them, exitCode 3 for FAILED and the job names ResearcherResolutionJob and "
    "SyntheticSecondJob; the expectations are the policy's (1), (2), Q-1 and Q-2, except that "
    "oc-q2-revoked-published and oc-q2-revocation-failed-unpublished break JOBS.md R7 only and "
    "are refused by R7, hadoop-engineer's codec rule outside this label (5A-TE-19, record 418 "
    "L-5); every other case meets R1-R8.",
]

# Former assumptions of 5A-TE-7..9 that the A2..A12 passes pinned in the policy text. Each is
# checked in selftest against its transcribed rule.
PINNED_FORMER_ASSUMPTIONS = [
    "A-2 -> s11 'Refusal listing' (:511) and 'Evaluation scope' (:513-522): every rule evaluated "
    "in the binding state whose condition holds, distinct, ascending numeric; X-1 two or more "
    "decision-slot entries or versions; zero runs is X-2, not X-1. Difference found under A2: see "
    "A-9.",
    "A-3 -> D-4 (:159): a D-4 pair adds 1 to duplicateDecisionsDisagreeing and 0 to "
    "duplicateDecisionsCollapsed. No difference.",
    "A-4 -> s7.3 (:340): source-row histograms use each researcher's total member count. No "
    "difference.",
    "A-5 -> s7.3 (:335-336): CONFLICT and UNRESOLVED breakdowns in every row, every entry, zeros "
    "included, fixed order. No difference.",
    "A-9 -> s11 'Per record': X-3, X-5, X-11, X-12, X-13 and X-14 (X-14 added by A13 RC-48) checked "
    "on every record independently in S4. No difference.",
    "A-10 -> s11 X-11 (:507, A4 RC-20): X-11 by declared kind, pair records only. No difference.",
    "A-11 -> s11 X-13 (:509) and 'Per record': X-13 only between B-3 mention lines with one run of "
    "origin each. Difference (A3): 5A-TE-8 read a `source` field. A4 adds RC-19 (an endpoint in "
    "both J01 and J02 raises no X-13); no earlier vector changed.",
    "A-12 -> B-2 item 1 (:40, A4 RC-9 / A5 RC-22): a decision run is bound only with exactly one "
    "decision-slot entry, X-1 not holding, a present strict completion naming the entry's RunId "
    "and snapshot, and every listed file present with its listed SHA-256. Difference: 5A-TE-9 read "
    "two configuration booleans (decisionRunBound and the entry count); the A12 text binds through "
    "the completion and the listed files, now modelled explicitly. No earlier expected listing "
    "changed through this.",
    "A-13 -> s11 evaluation scope S2/S3 (:518-519, A4 RC-11): when X-1 does not hold and a run is "
    "unbound (S2), or all are bound with rejectedRecords > 0 (S3), only X-1, X-2, X-6 and X-9 are "
    "evaluated. DIFFERENCE: 5A-TE-9 still evaluated X-3..X-13 there; "
    "assumption-a13-x2-mismatch-with-x13 changes from [X-2, X-13] to [X-2].",
    "A-15 -> s11 failure inputs (A)-(C) (:535) and the S1 row (:517): the candidate run recorded by "
    "each decision run's completion is read by no rule in S1. Difference: 5A-TE-9 kept it as a "
    "configuration list (recordedCandidateRunIds); it is now each entry's completion candidate "
    "entry. No expected listing changed.",
    # pinned by the A13 pass (record 176)
    "A-19 (hex-case part) and record 166 F-3 -> s2.1 'Hash forms' (A13 RC-55): only sha256: + 64 "
    "lowercase hex; bare, upper- or mixed-case and every other form is equal to no value (Dc not "
    "strict; Cc refused by openCandidate). DIFFERENCE: rc23-hash-written-form [] S4 -> [X-2] S2; "
    "every SHA-256 of every input is now written in that form (inputs only).",
    "A-17 (open-fails part) -> s2.1 classification table (A13 RC-53): a failed open, of a file or "
    "of a directory segment, makes Dc not strict and never makes a file absent. DIFFERENCE: "
    "rc44-state-open-fails [X-1] S1 -> [X-2] S2.",
    "Record 166 F-1 -> RC-52 (s2.1 step (i), DL(e)): the run directory is opened for every present "
    "Dc, whether or not it lists a file. No difference (the tool already took this reading); new "
    "vectors r170-m-*.",
    "Record 166 F-2 -> RC-50/RC-53: a FIFO, regular file or other non-directory at a directory "
    "segment is read before any open and makes Dc not strict. New vectors r170-k-*, "
    "rc44-state-segment-*; no earlier listing changed.",
    "Record 166 F-4 -> s2.2 'Numeric forms' (1) (A13 RC-56): maxClusterMembers only as the token "
    "1024; 1024.0, 1.024e3, 1024e0, -1024 and \"1024\" hold X-9 in every state. No difference "
    "(the tool refused a float already); new vectors r170-i-*.",
    # pinned by the A14 pass (record 209)
    "A-21 and record 189 F-1 -> s7.1 'Header byte forms' and the s2.1 decision row (A14 RC-60): "
    "every completion SHA-256 in the header, the decision run's own included, is sha256: + 64 "
    "lowercase hex. No difference (the tool already wrote that form).",
    "Record 189 F-2 -> s7.1 'Header-only counter in another form' (A14 RC-61): NOT_RECORDED, no "
    "rule reads it, the run proceeds. DIFFERENCE in copy_counter (it copied the token text); no "
    "earlier vector held such a value; new vectors r204-r-*.",
    "A-22 (CO-counter branch) and record 189 F-3 -> s2.2 'Numeric forms' (2) (A14 RC-62): "
    "openCandidate reads the outcome only through readOutcome, which checks no counter value, so "
    "the run stays bound and T-3 or T-4 fails (X-10). No difference (the tool read that branch); "
    "new vectors r204-r-prime-*.",
    "A-7 (matchPath enum part) and record 189 F-4 -> s9 #6 (A14 RC-63): any value other than the "
    "four strings, as exact bytes, does not decode (X-7; X-4 when it was the only line citing its "
    "candidate; X-14 not evaluated on it). No difference (the stand-in decoder already rejected "
    "it); new vectors r204-s-*.",
    "Record 189 F-5 -> T-12 (A14 RC-57) and s6.3 'One authorship-v1 line per mention': every "
    "mention of B-3, of every class, has exactly one line, checked for missing, duplicate, extra "
    "and differing members. DIFFERENCE: authorship lines gain workId and position (every "
    "computed vector); the T-9 failure inputs (C) and (D) now also fail T-12; new (o) "
    "output-failure inputs.",
    "Record 182 O4 -> T-13 (A14 RC-58): the complete review-item set. DIFFERENCE: every review "
    "item gains itemId (A-25); new (p) output-failure inputs.",
    "Record 182 O1 -> completion read (c) (A14 RC-59): step (i) first, then the completion's (c) "
    "rows. DIFFERENCE in labelling only: a decision-slot entry with no completion file and a run "
    "directory that does not open is not strict (was absent); no listing changed; new vectors "
    "r204-q-*, r204-q-prime-*.",
    "Q-A -> s9 'ID type, no reserved prefix' (A14 RC-64): a record's md2 ID validates as "
    "MatchDecisionV2Id (md2: + 32 lowercase hex) or the line does not decode. New check in the "
    "stand-in decoder; every earlier input ID already had that form; new vectors r204-u-*.",
    "Q-B -> s3 'Producer and decoder' (A14 RC-65): a reversed pair decodes (X-11, unchanged); a "
    "self-pair does not decode (X-7 only). New check in the stand-in decoder; new vectors "
    "r204-t-*.",
    # pinned by the A15 / A15b passes (records 228, 243)
    "A-25 and record 219 F-6 -> s4.4 'Review-item ID' (A15 RC-73): rqi1 under "
    "scholarchain.review-queue-item. DIFFERENCE: every itemId (syn-rqi:) becomes reviewItemId "
    "(rqi1:), and the x2/x10 preimages equal record 238 T-2 byte for byte.",
    "A-7 (md2 part) and record 238 F-2 -> s9 #3 (A15 RC-70, A15b RC-112): the md2 formula under "
    "scholarchain.match-decision-v2 with the wire kind tokens, checked by the codec. DIFFERENCE: "
    "every decision ID; r204-u-control-other-valid-id [] -> [X-4, X-7] (it now meets s11 "
    "(w-triple-prime)); x5-refused-collision and x1-scope-only-x1 re-formed to one inputDigest.",
    "A-26 (A14 six-member authorship) -> s6.3, s7.6 (A15 RC-76): confidence null and provenance "
    "on every line, checked by T-12. DIFFERENCE: every authorship line gains both.",
    "Record 238 F-1 (Dc extra members) -> s2.1 exact member set (A15b RC-90): an added or missing "
    "member makes Dc not strict. New vectors r240-ad-*; no earlier listing changed.",
    "Record 238 F-3/F-4 -> s2.2 RID, PRD, GB and P in the header read set (A15b RC-98): header "
    "and completion carry RID; PRD is ResearcherResolutionJob.",
    "Record 238 F-5 -> s7.1 evidence class (A15b RC-104): SYNTHETIC when any bound run is.",
    "Record 238 F-6 -> T-14 'The completion's own members' (A15b RC-106).",
]


# ---------------------------------------------------------------- selftest

class Tally(object):
    def __init__(self):
        self.passed = 0
        self.failed = 0
        self.findings = []

    def check(self, name, cond, detail=""):
        if cond:
            self.passed += 1
            print("PASS " + name)
        else:
            self.failed += 1
            print("FAIL " + name + (": " + detail if detail else ""))
        return cond


def ctx_for(name):
    for v in specs():
        if v["name"] == name:
            run, keymap, works = expand(v)
            return {"run": run, "keymap": keymap, "works": works, "res": derive(run), "vec": v,
                    "draft": derive(draft_of(run))}
    raise KeyError(name)


def q(ctx, path):
    """Mini query language over a derived result, in synthetic labels."""
    res, run = ctx["res"], ctx["run"]
    inv = {v: k for k, v in ctx["keymap"].items()}
    winv = {v: k for k, v in ctx["works"].items()}
    parts = path.split(":")
    if parts[0] == "refusals":
        return res["refusals"]
    if parts[0] == "listed":
        # a citation's item (s0 :32): the rule is in the listing, nothing about the others
        return parts[1] in res["refusals"]
    if parts[0] == "draftlisted":
        # the same, for the listing while DRAFT (order 432 listing audit)
        return parts[1] in ctx["draft"]["refusals"]
    if parts[0] == "state":
        return res["state"]
    if parts[0] == "draft":
        return ctx["draft"]["refusals"]
    if parts[0] == "draftstate":
        return ctx["draft"]["state"]
    if parts[0] == "failed":
        return res["failedInvariants"]
    if parts[0] == "completion":
        # A14 RC-59: each decision-slot entry's completion result (present / absent / not-strict)
        return [d["completion"] for d in evaluate(run)["dcReads"]]
    out = res.get("outputs")
    if out is None:
        return "REFUSED"
    rows = out["table"]["rows"]
    mem = {r["mentionId"]: r for r in out["membership"]}
    obs_label = {o["observationId"]: "%s/%s/%s" % (inv.get(o["subjectMentionId"], "?"),
                                                    o["namespace"], o["value"])
                 for o in run["observations"]}
    comp_label = {}
    for c in out["components"]:
        members = [r["mentionId"] for r in out["membership"]
                   if r["componentDigest"] == c["componentDigest"]]
        comp_label[c["componentDigest"]] = "{" + ",".join(sorted(inv[m] for m in members)) + "}"

    def sym_rid(rid):
        if rid is None:
            return None
        for o in run["observations"]:
            if o["namespace"] == NS_OA and researcher_id_openalex(o["value"]) == rid:
                return "scr1(%s)" % o["value"]
        return rid

    def sym_group(gid):
        for g in run["groups"]:
            if g["groupId"] == gid:
                return "group(%s,%s)" % (g["namespace"], g["value"])
        return gid

    def item_of(key):
        d = mem[ctx["keymap"][key]]["componentDigest"]
        for it in out["reviewItems"]:
            if it.get("componentDigest") == d:
                return it
        return None

    def fact_of(it, check):
        for x in it["facts"] or []:
            if x["check"] == check:
                return x
        return None

    def sym_fact(check, fact):
        # the s4.4 fact record (A15 RC-103) in the symbolic shape the transcriptions use
        if fact is None:
            return None
        if check == "C-7":
            return [[e["namespace"], [comp_label[d] for d in e["componentDigests"]]]
                    for e in fact["entries"]]
        if check == "C-3":
            return [[winv[e["workId"]], e["positions"]] for e in fact["works"]]
        if check in ("C-1", "C-2"):
            return dec(len(fact["decisionIds"]))
        if check in ("C-4", "C-5"):
            return [fact["namespace"], dec(fact["distinctValues"])]
        if check == "C-6":
            return [dec(fact["memberCount"]), dec(fact["maxClusterMembers"])]
        return [fact["field"], dec(fact["distinctValues"])]

    h = parts[0]
    if h == "row":
        v = rows[parts[1]][parts[2]]
        if parts[2] == "clusterSizeHistogram":
            return [[e["memberCount"], e["researchers"]] for e in v]
        return v
    if h == "rowsub":
        return dict((e["token"], e["value"]) for e in rows[parts[1]][parts[2]])[parts[3]]
    if h == "rowkeys":
        v = rows[parts[1]][parts[2]]
        return [e["token"] for e in v] if isinstance(v, list) else v
    if h == "effcited":
        pair = set([ctx["keymap"][parts[1]], ctx["keymap"][parts[2]]])
        for e in out["effectiveDecisions"]:
            if e["subjectKind"] == MM and set([e["leftId"], e["rightId"]]) == pair:
                return dec(len(e["citedDecisionIds"]))
        return None
    if h == "header":
        hd = out["table"]["header"]
        return hd["resolution"][parts[1]] if parts[1] in hd["resolution"] and \
            parts[1] not in hd else hd[parts[1]]
    if h == "headerrun":
        role = {"dblp": "DBLP_EXTRACT", "openalex": "SOURCE_NORMALIZE", "identifier": "IDENTIFIER",
                "candidate": "CANDIDATE", "decision": "DECISION"}[parts[1]]
        fld = {"policyLabel": "policyVersion"}.get(parts[2], parts[2])
        return [u for u in out["table"]["header"]["upstreams"] if u["role"] == role][0][fld]
    if h == "year":
        return [a["year"] for a in out["authorship"] if a["mentionId"] == ctx["keymap"][parts[1]]]
    if h == "class":
        return mem[ctx["keymap"][parts[1]]]["class"]
    if h == "reasons":
        return mem[ctx["keymap"][parts[1]]]["reasons"]
    if h == "blocking":
        return mem[ctx["keymap"][parts[1]]]["blockingChecks"]
    if h == "rid":
        return sym_rid(mem[ctx["keymap"][parts[1]]]["researcherId"])
    if h == "rules":
        return mem[ctx["keymap"][parts[1]]]["rulesFired"]
    if h == "obs":
        return [obs_label[o] for o in mem[ctx["keymap"][parts[1]]]["anchorObservationIds"]]
    if h == "group":
        return sym_group(mem[ctx["keymap"][parts[1]]]["anchorGroupId"])
    if h == "items":
        return dec(len(out["reviewItems"]))
    if h == "blockeditems":
        return dec(sum(1 for it in out["reviewItems"] if it["kind"] == "COMPONENT_BLOCKED"))
    if h == "splititems":
        return dec(sum(1 for it in out["reviewItems"]
                       if it["kind"] == "ORCID_SPLIT_ACROSS_RESEARCHERS"))
    if h == "splititem":
        # splititem:<n>:rids | splititem:<n>:obs (n-th split item, in symbolic labels)
        its = [it for it in out["reviewItems"] if it["kind"] == "ORCID_SPLIT_ACROSS_RESEARCHERS"]
        it = its[int(parts[1])]
        if parts[2] == "rids":
            return sorted(sym_rid(r) for r in it["researcherIds"])
        if parts[2] == "obs":
            # symbolic: the observation's subject key and namespace (no ORCID value is copied)
            lab = dict((o["observationId"], "%s/%s" % (inv.get(o["subjectMentionId"], "?"),
                                                       o["namespace"]))
                       for o in run["observations"])
            return sorted(lab[o] for o in it["orcidObservationIds"])
        if parts[2] == "sorted":
            return it["researcherIds"] == usort(it["researcherIds"]) and \
                it["orcidObservationIds"] == usort(it["orcidObservationIds"])
        if parts[2] == "fields":
            return sorted(k for k, v in it.items() if v is not None)
        raise KeyError(path)
    if h == "splitall":
        lab = dict((o["observationId"], "%s/%s" % (inv.get(o["subjectMentionId"], "?"),
                                                   o["namespace"]))
                   for o in run["observations"])
        return sorted([sorted(sym_rid(r) for r in it["researcherIds"]),
                       sorted(lab[o] for o in it["orcidObservationIds"])]
                      for it in out["reviewItems"] if it["kind"] == "ORCID_SPLIT_ACROSS_RESEARCHERS")
    if h == "itemfact":
        it = item_of(parts[1])
        return None if it is None else sym_fact(parts[2], fact_of(it, parts[2]))
    if h == "itemfactset":
        # C-7 digests are sorted by digest bytes (s4.4), not by label: compare labels as a set.
        it = item_of(parts[1])
        return None if it is None else [[ns, sorted(ls)] for ns, ls in
                                        (sym_fact("C-7", fact_of(it, "C-7")) or [])]
    if h == "itemfacts":
        it = item_of(parts[1])
        return None if it is None else sorted(x["check"] for x in it["facts"])
    if h == "itemaccepted":
        return dec(len(item_of(parts[1])["acceptedDecisionIds"]))
    if h == "researchers":
        return dec(len(out["researchers"]))
    if h == "membershipRows":
        return dec(len(out["membership"]))
    if h == "mappingDecisions":
        return dec(len(out["mappingDecisions"]))
    if h == "eff":
        return dec(len(out["effectiveDecisions"]))
    if h == "cands":
        return dec(len(run["candidates"]))
    if h == "compsize":
        d = mem[ctx["keymap"][parts[1]]]["componentDigest"]
        return dec(sum(1 for r in out["membership"] if r["componentDigest"] == d)) if d else "1"
    if h == "display":
        return [(x["displayName"], x["nameVariants"]) for x in out["researchers"]]
    raise KeyError(path)


C1 = ["COMPONENT_CONTRADICTION(C-1)"]
C3 = ["COMPONENT_CONTRADICTION(C-3)"]
C4 = ["COMPONENT_CONTRADICTION(C-4)"]
C5 = ["COMPONENT_CONTRADICTION(C-5)"]
C7 = ["COMPONENT_CONTRADICTION(C-7)"]
C8 = ["COMPONENT_CONTRADICTION(C-8)"]
POLICY = "policy"
R96 = "record96"
# s7.3 :238-239 (A2) fixed orders, transcribed from the text (the reference never reads these).
STATED_REASON_ORDER = ["COMPONENT_CONTRADICTION(C-1)", "COMPONENT_CONTRADICTION(C-2)",
                       "COMPONENT_CONTRADICTION(C-3)", "COMPONENT_CONTRADICTION(C-4)",
                       "COMPONENT_CONTRADICTION(C-5)", "COMPONENT_CONTRADICTION(C-6)",
                       "COMPONENT_CONTRADICTION(C-7)", "COMPONENT_CONTRADICTION(C-8)",
                       "DUPLICATE_DISAGREES", "PAIR_CONFLICT"]
STATED_CHECK_ORDER = ["C-1", "C-2", "C-3", "C-4", "C-5", "C-6", "C-7", "C-8"]


def S(vector, src, ref, quote, items):
    return {"vector": vector, "src": src, "ref": ref, "quote": quote, "items": items}


# Transcribed statements. Each value is what the cited text states; the reference never reads it.
STATED = [
    S("x1", POLICY, "s10 X1 :343",
      "Minted: both MAPPED, 1 researcher, 2 membership rows, 2 ACCEPTED AuthorMention",
      [("class:d11", "MAPPED"), ("class:o11", "MAPPED"), ("researchers", "1"),
       ("membershipRows", "2"), ("mappingDecisions", "2")]),
    S("x1", POLICY, "s10 X1 :342", "ID: rung 2 gives `scr1:H(OPENALEX, A<p>)` (E6.1-A)",
      [("rid:d11", "scr1(A1101)"), ("rid:o11", "scr1(A1101)")]),
    S("x1", POLICY, "s10 X1 :344",
      "`anchorGroupId` null, because only one subject carries `A<p>`",
      [("rules:d11", RUNG2), ("obs:d11", ["o11/openalex-author/A1101"]), ("group:d11", None)]),
    S("x1-no-anchor", POLICY, "s10 X1 :342",
      "the component would be UNRESOLVED(`UNANCHORED_COMPONENT`) (rung 4, E7-B)",
      [("class:d11", "UNRESOLVED"), ("reasons:d11", ["UNANCHORED_COMPONENT"]),
       ("researchers", "0")]),
    S("x2", POLICY, "s10 X2 :347-348",
      "All four are CONFLICT(`COMPONENT_CONTRADICTION(C-1)`). One review item cites the three ACC "
      "decision IDs and the REJ decision ID.",
      [("compsize:d21", "4"), ("class:d21", "CONFLICT"), ("class:d22", "CONFLICT"),
       ("class:o21", "CONFLICT"), ("class:o22", "CONFLICT"), ("reasons:o22", C1),
       ("items", "1"), ("itemaccepted:d21", "3"), ("itemfact:d21:C-1", "1")]),
    S("x3", POLICY, "s10 X3 :351",
      "C-4 fires (an asserted ORCID blocks although it never anchors, E5-A). Both CONFLICT.",
      [("class:d31", "CONFLICT"), ("class:o31", "CONFLICT"), ("reasons:d31", C4),
       ("itemfact:d31:C-4", ["orcid", "2"])]),
    S("x3-variant", POLICY, "s10 X3 :449",
      "C-4 fires on the component in the same way, with the count 2. No value is chosen.",
      [("class:d31", "CONFLICT"), ("reasons:o31", C4), ("itemfact:o31:C-4", ["orcid", "2"])]),
    S("x4", POLICY, "s10 X4 :355",
      "C-3 fires twice (dW4 at 0 and 2; oW4 at 0 and 2). All four CONFLICT.",
      [("class:d41", "CONFLICT"), ("class:d42", "CONFLICT"), ("class:o41", "CONFLICT"),
       ("class:o42", "CONFLICT"), ("itemfact:d41:C-3", [["dW4", [0, 2]], ["oW4", [0, 2]]])]),
    S("x4", POLICY, "s6.1 :176",
      "A check that fires on several facts of one component (X4, C-3 on two works) gives one "
      "token.", [("reasons:d41", C3), ("blocking:o42", ["C-3"])]),
    S("x4-contrast-two-anchors", POLICY, "s10 X4 :453 (A9)",
      "they are minted as two researchers exactly when each carries one and the two values differ",
      [("researchers", "2"), ("class:d41", "MAPPED"), ("class:d42", "MAPPED"),
       ("class:o41", "MAPPED"), ("class:o42", "MAPPED"), ("rid:d41", "scr1(A41)"),
       ("rid:d42", "scr1(A42)")]),
    S("x4-contrast-unanchored", POLICY, "s10 X4 :453 (A9)",
      "with no mention carrying an identifier value as stated, both are "
      "UNRESOLVED(`UNANCHORED_COMPONENT`) (rung 4)",
      [("researchers", "0"), ("reasons:d41", ["UNANCHORED_COMPONENT"]),
       ("reasons:o42", ["UNANCHORED_COMPONENT"]), ("row:ALL:componentsUnanchored", "2")]),
    S("x4-contrast-one-anchor", POLICY, "s10 X4 :453 (A9)",
      "a component whose OpenAlex member carries none is UNRESOLVED(`UNANCHORED_COMPONENT`)",
      [("reasons:d42", ["UNANCHORED_COMPONENT"]), ("reasons:o42", ["UNANCHORED_COMPONENT"]),
       ("class:d41", "MAPPED"), ("rid:o41", "scr1(A41)")]),
    S("x4-contrast-shared-anchor", POLICY, "s10 X4 :453 (A9)",
      "if `o41` and `o42` carry one shared ID, C-7 fires on both and all four are CONFLICT.",
      [("class:d41", "CONFLICT"), ("class:d42", "CONFLICT"), ("class:o41", "CONFLICT"),
       ("class:o42", "CONFLICT"), ("reasons:o41", C7), ("reasons:d42", C7), ("items", "2"),
       ("researchers", "0")]),
    S("x5", POLICY, "s10 X5 :359-360",
      "both are CONFLICT(`DUPLICATE_DISAGREES`). Counted in `duplicateDecisionsDisagreeing` (+1 "
      "pair).",
      [("class:d51", "CONFLICT"), ("reasons:d51", ["DUPLICATE_DISAGREES"]),
       ("reasons:o51", ["DUPLICATE_DISAGREES"]),
       ("row:ALL:duplicateDecisionsDisagreeing", "1"), ("failed", [])]),
    S("x5", POLICY, "s10 X5 :361",
      "one effective decision, one edge, `duplicateDecisionsCollapsed` +1; T-5 holds",
      [("row:ALL:duplicateDecisionsCollapsed", "1"), ("compsize:d52", "2"), ("eff", "2"),
       ("cands", "2")]),
    S("x5-refused-reversed", POLICY, "s10 X5 :459 (A9)",
      "so neither X-3 nor X-4 holds: exactly [`X-9`, `X-11`] while DRAFT and [`X-11`] once "
      "accepted", [("refusals", ["X-11"]), ("draft", ["X-9", "X-11"])]),
    S("x5-refused-collision", POLICY, "s10 X5 :459 (A9)",
      "both still cite the candidate: exactly [`X-9`, `X-12`] while DRAFT and [`X-12`] once "
      "accepted", [("refusals", ["X-12"]), ("draft", ["X-9", "X-12"])]),
    S("x6", POLICY, "s10 X6 :365",
      "`d61`, `o61`, `o62`: COVERED_ALL_REJECTED. `d62`, `o63`: UNRESOLVED(`DECISION_UNRESOLVED`).",
      [("class:d61", "COVERED_ALL_REJECTED"), ("class:o61", "COVERED_ALL_REJECTED"),
       ("class:o62", "COVERED_ALL_REJECTED"), ("class:d62", "UNRESOLVED"),
       ("reasons:o63", ["DECISION_UNRESOLVED"]), ("researchers", "0")]),
    S("x7", POLICY, "s10 X7 :367", "UNCOVERED, with membership `reasons` [`UNCOVERED_REASON_RUN_",
      [("class:d71", "UNCOVERED"), ("reasons:d71", [UNCOVERED_MARKER]),
       ("rowsub:ALL:mentionsUncoveredByReason:NO_CROSS_SOURCE_PARTNER", "1")]),
    S("x8", POLICY, "s10 X8 :372",
      "`ALL` row: mentions 3, withCandidate 2, MAPPED 2, CONFLICT 0, UNRESOLVED 0, "
      "COVERED_ALL_REJECTED 0, UNCOVERED 1, researchers 1, unresolvedRate 0/2.",
      [("row:ALL:mentions", "3"), ("row:ALL:mentionsWithPublishedCandidate", "2"),
       ("row:ALL:mentionsMapped", "2"), ("row:ALL:mentionsConflict", "0"),
       ("row:ALL:mentionsUnresolved", "0"), ("row:ALL:mentionsCoveredAllRejected", "0"),
       ("row:ALL:mentionsUncovered", "1"), ("row:ALL:distinctResolvedResearchers", "1"),
       ("row:ALL:unresolvedRate", "0/2"),
       ("rowsub:ALL:mentionsUncoveredByReason:NO_CROSS_SOURCE_PARTNER", "1"),
       ("rowsub:ALL:mentionsUncoveredByReason:OVER_CAP", "0"),
       ("rowsub:ALL:mentionsUncoveredByReason:ALL_PARTNERS_WITHHELD", "0"), ("failed", [])]),
    S("x8", POLICY, "s10 X8 :372", "DBLP 1/1/1/0/0/0/0; OpenAlex 2/1/1/0/0/0/1",
      [("row:DBLP:mentions", "1"), ("row:DBLP:mentionsWithPublishedCandidate", "1"),
       ("row:DBLP:mentionsMapped", "1"), ("row:DBLP:mentionsConflict", "0"),
       ("row:DBLP:mentionsUnresolved", "0"), ("row:DBLP:mentionsCoveredAllRejected", "0"),
       ("row:DBLP:mentionsUncovered", "0"),
       ("row:OPENALEX:mentions", "2"), ("row:OPENALEX:mentionsWithPublishedCandidate", "1"),
       ("row:OPENALEX:mentionsMapped", "1"), ("row:OPENALEX:mentionsConflict", "0"),
       ("row:OPENALEX:mentionsUnresolved", "0"),
       ("row:OPENALEX:mentionsCoveredAllRejected", "0"),
       ("row:OPENALEX:mentionsUncovered", "1")]),
    S("x8", POLICY, "s10 X8 :370-371",
      "`anchorObservationIds` = [`o81`'s observation of `A<q>`] only, because `o82` is not a "
      "member",
      [("rid:d81", "scr1(A1801)"), ("obs:d81", ["o81/openalex-author/A1801"]),
       ("group:o81", "group(openalex-author,A1801)"), ("class:o82", "UNCOVERED"),
       ("blocking:d81", None)]),
    S("x8-contrast", POLICY, "s10 X8 :373",
      "All four mentions are CONFLICT(`COMPONENT_CONTRADICTION(C-7)`), with two review items and "
      "0 researchers. `ALL`: mentions 4, withCandidate 4, CONFLICT 4, unresolvedRate 4/4.",
      [("reasons:d81", C7), ("reasons:o81", C7), ("reasons:d82", C7), ("reasons:o82", C7),
       ("items", "2"), ("researchers", "0"), ("row:ALL:mentions", "4"),
       ("row:ALL:mentionsWithPublishedCandidate", "4"), ("row:ALL:mentionsConflict", "4"),
       ("row:ALL:unresolvedRate", "4/4"), ("row:ALL:mentionsMapped", "0"),
       ("row:ALL:mentionsUnresolved", "0"), ("row:ALL:mentionsCoveredAllRejected", "0"),
       ("row:ALL:mentionsUncovered", "0"),
       ("rowsub:ALL:mentionsUncoveredByReason:NO_CROSS_SOURCE_PARTNER", "0")]),
    S("x9", POLICY, "s10 X9 :376",
      "One `COMPONENT_BLOCKED` item with the fact (`homonymSuffix`, 2); no suffix value is copied."
      " 0 researchers. `ALL`: mentions 3, withCandidate 3, CONFLICT 3, unresolvedRate 3/3; by "
      "check, C-8 = 3.",
      [("reasons:d91", C8), ("reasons:d92", C8), ("reasons:o91", C8), ("blocking:o91", ["C-8"]),
       ("items", "1"), ("itemfact:d91:C-8", ["homonymSuffix", "2"]), ("itemfacts:d91", ["C-8"]),
       ("researchers", "0"), ("row:ALL:mentions", "3"),
       ("row:ALL:mentionsWithPublishedCandidate", "3"), ("row:ALL:mentionsConflict", "3"),
       ("row:ALL:unresolvedRate", "3/3"), ("rowsub:ALL:mentionsConflictByCheck:C-8", "3")]),
    S("x9-contrast-empty", POLICY, "s10 X9 :377",
      "the component is minted as `scr1:H(OPENALEX, A91)`: MAPPED 3, 1 researcher.",
      [("rid:d91", "scr1(A91)"), ("row:ALL:mentionsMapped", "3"), ("researchers", "1")]),
    S("x9-contrast-null", POLICY, "s10 X9 :377",
      "the component is minted as `scr1:H(OPENALEX, A91)`: MAPPED 3, 1 researcher.",
      [("rid:d92", "scr1(A91)"), ("row:ALL:mentionsMapped", "3"), ("researchers", "1")]),
    S("x10", POLICY, "s10 X10 :381-382",
      "`orcidsSplitAcrossResearchers` = 1 (`ORCID-X` is carried by members of two minted "
      "researchers); `componentsWithSingleAssertedOrcid` = 2.",
      [("researchers", "2"), ("row:ALL:mentionsMapped", "4"),
       ("row:ALL:orcidsSplitAcrossResearchers", "1"),
       ("row:ALL:componentsWithSingleAssertedOrcid", "2")]),
    S("x10", POLICY, "s10 X10 (A13 RC-47)",
      "One `ORCID_SPLIT_ACROSS_RESEARCHERS` review item (§4.4) cites the two researcher IDs, "
      "`scr1:H(OPENALEX, A101)` and `scr1:H(OPENALEX, A102)`, sorted under `UnsignedUtf8`, and the "
      "IDs of the two `orcid` observations of `ORCID-X` (those of `d101` and `d102`), sorted, and "
      "no ORCID value. It changes no class or count.",
      [("splititems", "1"), ("items", "1"), ("blockeditems", "0"),
       ("splititem:0:rids", ["scr1(A101)", "scr1(A102)"]),
       ("splititem:0:obs", ["d101/orcid", "d102/orcid"]), ("splititem:0:sorted", True),
       ("splititem:0:fields", ["kind", "orcidObservationIds", "provenance", "researcherIds",
                               "reviewItemId", "schemaVersion"]),
       ("row:ALL:mentionsMapped", "4"), ("researchers", "2")]),
    S("combined-x1-x2-x6-x7", POLICY, "s10 combined table :388",
      "| DBLP (d11, d21, d22, d61, d62, d71) | 6 | 5 | 1 | 2 | 1 | 1 | 1 | 1 | 3/5 |",
      [("row:DBLP:mentions", "6"), ("row:DBLP:mentionsWithPublishedCandidate", "5"),
       ("row:DBLP:mentionsMapped", "1"), ("row:DBLP:mentionsConflict", "2"),
       ("row:DBLP:mentionsUnresolved", "1"), ("row:DBLP:mentionsCoveredAllRejected", "1"),
       ("row:DBLP:mentionsUncovered", "1"), ("row:DBLP:distinctResolvedResearchers", "1"),
       ("row:DBLP:unresolvedRate", "3/5")]),
    S("combined-x1-x2-x6-x7", POLICY, "s10 combined table :389",
      "| OPENALEX (o11, o21, o22, o61, o62, o63) | 6 | 6 | 1 | 2 | 1 | 2 | 0 | 1 | 3/6 |",
      [("row:OPENALEX:mentions", "6"), ("row:OPENALEX:mentionsWithPublishedCandidate", "6"),
       ("row:OPENALEX:mentionsMapped", "1"), ("row:OPENALEX:mentionsConflict", "2"),
       ("row:OPENALEX:mentionsUnresolved", "1"),
       ("row:OPENALEX:mentionsCoveredAllRejected", "2"), ("row:OPENALEX:mentionsUncovered", "0"),
       ("row:OPENALEX:distinctResolvedResearchers", "1"),
       ("row:OPENALEX:unresolvedRate", "3/6")]),
    S("combined-x1-x2-x6-x7", POLICY, "s10 combined table :390-392",
      "| ALL | 12 | 11 | 2 | 4 | 2 | 3 | 1 | 1 | 6/11 |",
      [("row:ALL:mentions", "12"), ("row:ALL:mentionsWithPublishedCandidate", "11"),
       ("row:ALL:mentionsMapped", "2"), ("row:ALL:mentionsConflict", "4"),
       ("row:ALL:mentionsUnresolved", "2"), ("row:ALL:mentionsCoveredAllRejected", "3"),
       ("row:ALL:mentionsUncovered", "1"), ("row:ALL:distinctResolvedResearchers", "1"),
       ("row:ALL:unresolvedRate", "6/11"), ("eff", "8"), ("cands", "8"),
       ("rowsub:ALL:mentionsUncoveredByReason:NO_CROSS_SOURCE_PARTNER", "1"), ("failed", [])]),
    S("c7-failure-a", POLICY, "s4.4 failure input (A) :103",
      "C-7 fires on all three, and the facts are exactly K1",
      [("itemfactset:d1", [["openalex-author", ["{d2,o2}", "{d3,o3}"]]]),
       ("itemfactset:d2", [["openalex-author", ["{d1,o1}", "{d3,o3}"]]]),
       ("itemfactset:d3", [["openalex-author", ["{d1,o1}", "{d2,o2}"]]]),
       ("itemfacts:d1", ["C-7"]), ("reasons:o3", C7), ("researchers", "0")]),
    S("c7-failure-b", POLICY, "s4.4 failure input (B) :103",
      "C-7 fires on K1 and K2 only, with the facts K1",
      [("itemfact:d1:C-7", [["openalex-author", ["{d2,o2}"]]]),
       ("itemfact:d2:C-7", [["openalex-author", ["{d1,o1}"]]]),
       ("rid:d3", "scr1(A2)"), ("class:o3", "MAPPED"), ("itemfacts:d4", ["C-5"]),
       ("itemfact:d4:C-5", ["openalex-author", "2"])]),
    S("s2-consequence", POLICY, "s2 :62 (A9)",
      "C-4 does not fire and no other check fires, the component {d1, o1} is minted as "
      "`scr1:H(OPENALEX, A1)` (rung 2), and it counts in `componentsWithSingleAssertedOrcid` (one "
      "distinct normalized ORCID), which is 1. The excluded value appears only in the header "
      "counter.",
      [("blocking:d1", None), ("blocking:o1", None), ("class:d1", "MAPPED"),
       ("rid:d1", "scr1(A1)"), ("rules:o1", RUNG2),
       ("row:ALL:componentsWithSingleAssertedOrcid", "1"), ("header:NOT_NORMALIZED_ORCID", "1"),
       ("refusals", []), ("draft", ["X-9"])]),
    S("s8-2-k2000-scope", POLICY, "s8.2 :393 (A10)",
      "**a resolution run over k=2000 is refused under this label and writes no table** (§11 "
      "evaluation scope: X-2, or X-1 instead when X-1 holds, for example when two or more "
      "decision-slot entries are presented",
      [("refusals", ["X-2"]), ("state", "S2"), ("draft", ["X-2", "X-9"])]),
    S("s8-2-two-decision-entries", POLICY, "s8.2 :393 (A10)",
      "X-1 instead when X-1 holds, for example when two or more decision-slot entries are "
      "presented", [("refusals", ["X-1"]), ("state", "S1"), ("draft", ["X-1", "X-9"])]),
    S("s8-3-candidate-a-scope", POLICY, "s8.3 :308",
      "**No decision run exists**, so under this policy no table can be produced (X-2)",
      [("refusals", ["X-2"])]),
    # A2 pass (record 102): B-4, D-4, s7.3, s11 X-13 and refusal listing
    S("adv-p1-violation-minted", POLICY, "B-4 :37 (A3)",
      "is refused (X-13), whether or not its component would be minted. WORK–WORK records are "
      "outside this enforcement", [("refusals", ["X-13"]), ("failed", [])]),
    S("adv-p1-violation-minted", POLICY, "B-4 :37 (A3)",
      "T-8 stays as a check on minted researchers.", [("refusals", ["X-13"]), ("failed", [])]),
    S("adv-p1-violation-unanchored", POLICY, "B-4 :37 (A2)",
      "is refused (X-13), whether or not its component would be minted",
      [("refusals", ["X-13"])]),
    S("x13-dblp-dblp-accepted-blocked", POLICY, "B-4 :37 (A2)",
      "is refused (X-13), whether or not its component would be minted",
      [("refusals", ["X-13"])]),
    S("x13-dblp-dblp-accepted-minted", POLICY, "s11 X-13 :412",
      "| X-13 | A MENTION–MENTION decision record, of any outcome, has two endpoints that are "
      "mentions of one source, DBLP–DBLP or OpenAlex–OpenAlex", [("refusals", ["X-13"])]),
    S("x13-dblp-dblp-rejected", POLICY, "s11 X-13 :412", "decision record, of any outcome",
      [("refusals", ["X-13"])]),
    S("x13-dblp-dblp-unresolved", POLICY, "s11 X-13 :412", "decision record, of any outcome",
      [("refusals", ["X-13"])]),
    S("x13-dblp-dblp-conflict", POLICY, "s11 X-13 :412", "decision record, of any outcome",
      [("refusals", ["X-13"])]),
    S("x13-openalex-openalex-accepted", POLICY, "s11 X-13 :412",
      "DBLP–DBLP or OpenAlex–OpenAlex", [("refusals", ["X-13"])]),
    S("x13-openalex-openalex-rejected", POLICY, "s11 X-13 :412",
      "DBLP–DBLP or OpenAlex–OpenAlex", [("refusals", ["X-13"])]),
    S("x13-work-work-not-refused", POLICY, "s11 X-13 :412",
      "| X-13 | A MENTION–MENTION decision record", [("refusals", []), ("failed", []),
                                                    ("researchers", "1"), ("eff", "2")]),
    S("x13-with-other-refusals", POLICY, "s11 refusal listing :511",
      "names every rule of this table that is evaluated in its binding state (evaluation scope, "
      "below) and whose condition holds on the presented input, as distinct IDs in ascending "
      "numeric order (`X-1`, `X-2`, …, `X-15`), not only the first found.",
      [("refusals", ["X-9", "X-11", "X-13"])]),
    S("x13-with-other-refusals", POLICY, "s0 Refuse :29 (A3)",
      "names every rule that the refusal listing of §11 requires (every evaluated rule whose "
      "condition holds, not only the first found)", [("refusals", ["X-9", "X-11", "X-13"])]),
    S("x13-duplicate-records", POLICY, "s11 refusal listing :511", "as distinct IDs",
      [("refusals", ["X-13"])]),
    S("refuse-x2-zero-decision-runs", POLICY, "s11 refusal listing :511",
      "X-1 means two or more decision-slot entries or decision-policy versions; zero decision runs "
      "is X-2, not X-1.", [("refusals", ["X-2"]), ("state", "S2")]),
    S("refuse-x1-two-decision-runs", POLICY, "s11 refusal listing :511",
      "X-1 means two or more decision-slot entries or decision-policy versions",
      [("refusals", ["X-1"]), ("state", "S1")]),
    S("s8-3-candidate-a-scope", POLICY, "s11 evaluation scope S2 :518",
      "| S2 | X-1 does not hold, and at least one of the five runs is unbound (binding part of X-2) "
      "| X-1 (as in S1; it does not hold). X-2: the five slots under B-2. X-6 and X-9 (as in S1) "
      "| X-3, X-4, X-5, X-7, X-8, X-10, X-11, X-12, X-13, X-14, X-15 |",
      [("refusals", ["X-2"]), ("state", "S2")]),
    S("x13-same-source-candidate-no-decision", POLICY, "s11 X-4 :500",
      "| X-4 | A published candidate of the bound candidate run is cited (X-3) by no decision "
      "record of the bound decision run |", [("refusals", ["X-4"])]),
    S("adv-p1-violation-minted", POLICY, "s11 Per record :545",
      "X-15 and X-10 are decided only after computation: X-15 is evaluated only in S4 when none "
      "of X-1 to X-9 and X-11 to X-14 holds, and X-10 only in S4 when no other rule, X-15 "
      "included, holds; a run refused by any rule other than these two is not computed",
      [("refusals", ["X-13"]), ("failed", [])]),
    S("adv-not-recorded-sides-mention", POLICY, "s11 Per record :545",
      "X-15 and X-10 are decided only after computation", [("refusals", ["X-10"]),
                                                            ("failed", ["T-4"])]),
    S("adv-dup-disagree-with-repeat", POLICY, "D-4 :64 (A2)",
      "Such a pair adds 1 to `duplicateDecisionsDisagreeing` and 0 to "
      "`duplicateDecisionsCollapsed`, even when its records include a byte-identical repeat "
      "(whose ID is cited once).",
      [("row:ALL:duplicateDecisionsDisagreeing", "1"), ("row:ALL:duplicateDecisionsCollapsed", "0"),
       ("effcited:d1:o1", "2"), ("reasons:d1", ["DUPLICATE_DISAGREES"])]),
    S("x5", POLICY, "D-4 :64 (A2)",
      "`duplicateDecisionsCollapsed` counts only pairs of D-3, each adding its number of records "
      "minus one.",
      [("row:ALL:duplicateDecisionsCollapsed", "1"), ("row:ALL:duplicateDecisionsDisagreeing", "1"),
       ("effcited:d52:o52", "1")]),
    S("adv-dup-both-conflict-origins", POLICY, "D-4 :64 (A2)",
      "`duplicateDecisionsCollapsed` counts only pairs of D-3, each adding its number of records "
      "minus one.",
      [("row:ALL:duplicateDecisionsCollapsed", "1"), ("row:ALL:duplicateDecisionsDisagreeing", "1")]),
    S("x1", POLICY, "s7.3 :238 (A2)",
      "Both breakdowns are stated in every row, and each lists every entry, with `0` where no "
      "mention of the row carries it: by reason, the ten tokens `COMPONENT_CONTRADICTION(C-1)` to "
      "`COMPONENT_CONTRADICTION(C-8)`, `DUPLICATE_DISAGREES` and `PAIR_CONFLICT`, sorted under "
      "`UnsignedUtf8`; by check, `C-1` to `C-8` in that order",
      [("rowkeys:%s:mentionsConflictByReason" % rn, STATED_REASON_ORDER) for rn in
       ("DBLP", "OPENALEX", "ALL")]
      + [("rowkeys:%s:mentionsConflictByCheck" % rn, STATED_CHECK_ORDER) for rn in
         ("DBLP", "OPENALEX", "ALL")]
      + [("rowsub:DBLP:mentionsConflictByReason:PAIR_CONFLICT", "0"),
         ("rowsub:OPENALEX:mentionsConflictByCheck:C-8", "0")]),
    S("x1", POLICY, "s7.3 :239 (A2)",
      "The split is stated in every row and lists both reasons, `DECISION_UNRESOLVED` and "
      "`UNANCHORED_COMPONENT` in that order (`UnsignedUtf8`), with `0` where no mention of the "
      "row carries it",
      [("rowkeys:%s:mentionsUnresolvedByReason" % rn, ["DECISION_UNRESOLVED",
                                                       "UNANCHORED_COMPONENT"])
       for rn in ("DBLP", "OPENALEX", "ALL")]
      + [("rowsub:DBLP:mentionsUnresolvedByReason:UNANCHORED_COMPONENT", "0")]),
    S("x1-no-anchor", POLICY, "s7.3 :239 (A2)",
      "with `0` where no mention of the row carries it",
      [("rowsub:DBLP:mentionsUnresolvedByReason:UNANCHORED_COMPONENT", "1"),
       ("rowsub:DBLP:mentionsUnresolvedByReason:DECISION_UNRESOLVED", "0"),
       ("rowsub:OPENALEX:mentionsConflictByReason:DUPLICATE_DISAGREES", "0")]),
    S("x9", POLICY, "s7.3 :238 (A2)", "Both breakdowns are stated in every row",
      [("rowsub:DBLP:mentionsConflictByCheck:C-8", "2"),
       ("rowsub:OPENALEX:mentionsConflictByCheck:C-8", "1"),
       ("rowsub:OPENALEX:mentionsConflictByReason:COMPONENT_CONTRADICTION(C-8)", "1")]),
    S("x9-contrast-empty", POLICY, "s7.3 :243 (A2)",
      "In every row, including `DBLP` and `OPENALEX`, a researcher's member count is its total "
      "member count over both sources, not the number of its members from that row's source",
      [("row:OPENALEX:clusterSizeHistogram", [["3", "1"]]), ("row:OPENALEX:maxClusterSize", "3"),
       ("row:DBLP:clusterSizeHistogram", [["3", "1"]]), ("row:DBLP:maxClusterSize", "3")]),
    S("x1", POLICY, "s7.3 :243 (A2)",
      "a researcher's member count is its total member count over both sources",
      [("row:DBLP:clusterSizeHistogram", [["2", "1"]]),
       ("row:OPENALEX:clusterSizeHistogram", [["2", "1"]])]),
    # A3 pass (record 112): RC-1 X-1 scope and failure inputs, RC-3, RC-4, RC-5, RC-6, RC-7, RC-8
    S("x1-failure-a-accepted", POLICY, "s11 X-1 failure input (A) :414 (A3)",
      "(A) candidate run C and decision runs R1 and R2, where R2 reruns R1 under one decision "
      "policy and the same `inputDigest` values, so their records share `md2` IDs and differ only "
      "in run provenance", [("refusals", ["X-1"])]),
    S("x1-failure-b-accepted", POLICY, "s11 X-1 failure input (B) :414 (A3)",
      "(B) as (A), but R2 decides only half of C's published candidates",
      [("refusals", ["X-1"])]),
    S("x1-failure-c-accepted", POLICY, "s11 X-1 failure input (C) :414 (A3)",
      "(C) R1 and R2 whose completions record different candidate runs",
      [("refusals", ["X-1"])]),
] + [S("x1-failure-%s-%s" % (tag, st), POLICY, "s11 failure inputs closed (S1, record 105) :535",
       "In each, X-12, X-4, X-3 and X-2 are not evaluated, and with no input outside the slots the "
       "listing is exactly [`X-1`, `X-9`] while this file is DRAFT, and exactly [`X-1`] once it is "
       "accepted and the configuration names exactly the options in force and "
       "`maxClusterMembers` 1024.",
       [("refusals", want), ("state", "S1"), ("draft", ["X-1", "X-9"])])
     for tag in ("a", "b", "c")
     for st, want in (("accepted", ["X-1"]), ("draft", ["X-1", "X-9"]))] + [
    S("x1-scope-only-x1", POLICY, "s11 evaluation scope S1 :517 (A4)",
      "| S1 | X-1 holds. Nothing is bound (B-2 item 1) | X-1: its read set (§2.2)",
      [("refusals", ["X-1"]), ("failed", []), ("state", "S1")]),
    S("x1-scope-only-x1", POLICY, "s11 evaluation scope S1 :517 (A4)",
      "X-9: the run configuration, and this file's SHA-256 against ACC | X-2, X-3, X-4, X-5, "
      "X-7, X-8, X-10, X-11, X-12, X-13, X-14, X-15 |", [("refusals", ["X-1"])]),
    S("x1-scope-with-x6-x9", POLICY, "s11 evaluation scope S1 :517 (A4)",
      "X-6: the presented inputs against the five slots. X-9: the run configuration, and this "
      "file's SHA-256 against ACC",
      [("refusals", ["X-1", "X-6", "X-9"])]),
    S("x1-scope-two-policy-versions", POLICY, "s11 X-1 :497 (A5)",
      "or the versions X-1 reads (§2.2) together name two or more distinct decision-policy "
      "versions", [("refusals", ["X-1", "X-6"])]),
    # 5A-TE-19 (records 418 L-1, 421): each item below is taken from a citation, which states
    # only that the rule's condition holds (s0 :32), so it yields only "X-n is in the listing";
    # the full listings are the reference's own (s11)
    S("rc3-provenance-decoy-x1", POLICY, "s2 :56 (A4 RC-16)",
      "a mention line whose `provenance.sources` does not have exactly one entry, or whose one "
      "entry's `sourceType` is not its run of origin (`DBLP` for J01, `OPENALEX` for J02), is "
      "refused as input integrity (X-7)", [("listed:X-7", True)]),
    S("rc3-provenance-decoy-same-source", POLICY, "s11 X-13 :690, X-7 :684 (A4 RC-16)",
      "where a mention's source is its run of origin (§2)",
      [("listed:X-7", True), ("listed:X-13", True)]),
    S("rc3-provenance-decoy-same-source", POLICY, "B-4 :46",
      "by the mention's source as pinned in §2, its run of origin", [("listed:X-13", True)]),
    S("rc3-provenance-decoy-cross-source", POLICY, "s11 X-7 :684 (A4 RC-16)",
      "or that entry's `sourceType` is not the line's run of origin, `DBLP` for J01 and `OPENALEX` "
      "for J02", [("listed:X-7", True)]),
] + [S(nm, POLICY, "s2 :56",
       "a mention line whose `provenance.sources` does not have exactly one entry",
       [("listed:X-7", True)])
     for nm in ("rc4-provenance-sources-empty", "rc4-provenance-sources-two",
                "rc4-provenance-sources-two-same")] + [
    S("rc4-provenance-sources-two", POLICY, "s11 X-7 :684",
      "or a mention line's `provenance.sources` does not have exactly one entry, or that entry's "
      "`sourceType` is not the line's run of origin", [("listed:X-7", True)]),
    # record 421: d11 (no source, no pointer) and o11 (one source twice) do not decode, so they
    # are no mention lines (s11 'Per record' :738): X-7 by the decode clause, and the (d11, o11)
    # record and o11's openalex-author observation name no mention line of B-3 (X-5 :682)
    S("rc4-provenance-and-shared-slot", POLICY, "s11 X-7 :684",
      "a line does not decode under its record contract (`match-decision-v2`, "
      "`author-mention-v1`, `work-v1`, `exact-identifier-observation-v1`, "
      "`exact-identifier-group-v1`)", [("listed:X-7", True)]),
    S("rc4-provenance-and-shared-slot", POLICY, "s11 Per record :738, X-5 :682",
      "is not a record, a mention line or a `works` line for any rule", [("listed:X-5", True)]),
    S("rc4-provenance-sources-empty", POLICY, "s11 Per record :738, X-5 :682",
      "is not a record, a mention line or a `works` line for any rule", [("listed:X-5", True)]),
    S("rc4-provenance-sources-two-same", POLICY, "s11 Per record :738, X-5 :682",
      "is not a record, a mention line or a `works` line for any rule", [("listed:X-5", True)]),
    S("adv-e5c-config-and-decision", POLICY, "s11 Per record (A15 RC-69)",
      "a line of that declared kind that fails §3.1 (for example one naming the researcher first, "
      "or one with a non-null `matchPath` or `candidateId`) does not decode and raises X-7 only",
      [("refusals", ["X-7", "X-9"])]),
    S("rc5-one-record-three-rules", POLICY, "s11 Per record :545",
      "In S4, X-3, X-5, X-11, X-12, X-13 and X-14 are each checked on every record of the bound "
      "decision "
      "run independently: a record that raises one of them is still checked against the others, "
      "and every one that holds is listed.",
      [("refusals", ["X-3", "X-11", "X-13"])]),
    S("rc6-researcher-endpoint-reversed", POLICY, "s11 Per record :545 (A4 RC-20)",
      "X-11 applies to pair records (declared kind MENTION–MENTION or WORK–WORK, §9 #2) only, so it "
      "is not evaluated on a record of any other kind, including one with a researcher endpoint",
      [("refusals", ["X-7"])]),
    S("rc6-researcher-endpoint-reversed", POLICY, "s3.1 table, s11 (w) (A15 RC-69)",
      "Fixed by type: the mention is `leftId` and the researcher `rightId`; a line naming the "
      "researcher first does not decode", [("refusals", ["X-7"]), ("draft", ["X-7", "X-9"])]),
    S("rc6-work-work-reversed", POLICY, "s11 X-11 :507 (A4 RC-20)",
      "| X-11 | A pair decision record, that is a record whose declared subject kind is "
      "MENTION–MENTION or WORK–WORK (§9 #2), does not name its endpoints in `PairOrder` canonical "
      "order (D-1) |", [("refusals", ["X-11"])]),
    S("x13-unknown-endpoint", POLICY, "s11 Per record :545",
      "X-13 holds only when both endpoints are mention lines of B-3 with one run of origin each "
      "(§2); a record with an endpoint outside B-3 raises X-5, not X-13.",
      [("refusals", ["X-5"])]),
    S("x13-unknown-endpoint-unpublished", POLICY, "s11 Per record :545",
      "a record with an endpoint outside B-3 raises X-5, not X-13", [("refusals", ["X-3", "X-5"])]),
    S("x13-work-work-not-refused", POLICY, "s11 Per record :545 (A4 NIT 4)",
      "A same-source WORK–WORK record is not refused by X-13; X-3, X-4, X-5 and X-11 still apply "
      "to it.", [("refusals", []), ("researchers", "1"), ("eff", "2"), ("cands", "2")]),
    S("rc8-work-work-openalex-not-refused", POLICY, "s11 Per record :545",
      "D-2 never reads a WORK–WORK record for clustering, so it forms no edge and changes no class, "
      "researcher or count; it enters only the coverage checks (D-5, X-3, X-4, T-5). A same-source "
      "WORK–WORK record is not refused by X-13",
      [("refusals", []), ("failed", []), ("researchers", "1"), ("eff", "2"), ("cands", "2"),
       ("class:d11", "MAPPED")]),
    S("rc8-work-work-openalex-not-refused", POLICY, "B-4 :37 (A3)",
      "WORK–WORK records are outside this enforcement, because they are never clustered",
      [("refusals", [])]),
    # A4-A12 (records 117-162): every example and failure input whose result the text states
    S("x1", POLICY, "s11 baseline :524 (A8)",
      "Under the baseline alone the listing is exactly [`X-9`] while DRAFT, and once accepted no "
      "rule holds and the run is not refused.",
      [("refusals", []), ("state", "S4"), ("draft", ["X-9"]), ("draftstate", "S4")]),
    S("x4", POLICY, "s10 X4 :451 (A9)",
      "and neither has a published candidate, so both are UNCOVERED",
      [("class:d43", "UNCOVERED"), ("class:o43", "UNCOVERED"), ("compsize:d43", "1"),
       ("rowsub:ALL:mentionsUncoveredByReason:NO_CROSS_SOURCE_PARTNER", "2")]),
    S("x4-contrast-unanchored", POLICY, "s10 X4 :451 (A9)",
      "and neither has a published candidate, so both are UNCOVERED",
      [("class:d43", "UNCOVERED"), ("class:o43", "UNCOVERED")]),
    S("x7", POLICY, "s10 X7 :464 (A9)",
      "split copied from its J06 counter, which is 1 (§6.1, T-3)",
      [("rowsub:ALL:mentionsUncoveredByReason:NO_CROSS_SOURCE_PARTNER", "1"), ("refusals", [])]),
    S("x7-candidate-slot-empty", POLICY, "s10 X7 :464 (A9)",
      "X7 with the candidate slot empty leaves the candidate, identifier, J01 and J02 runs unbound, "
      "so the state is S2, with exactly [`X-2`, `X-9`] while DRAFT and [`X-2`] once accepted.",
      [("refusals", ["X-2"]), ("state", "S2"), ("draft", ["X-2", "X-9"])]),
    S("adv-c7-two-components-and-blocked-third", POLICY, "s5.2 E6.1-A :230 (A9)",
      "gives, when two or more of those components are in M0, one CONFLICT(C-7) component per such "
      "linked work, not one researcher (§10 X8, contrast); a linked component that another check "
      "blocks is CONFLICT under that check instead, and is not in M0",
      [("reasons:d1", C7), ("reasons:o2", C7), ("reasons:d3", C4), ("reasons:o3", C4),
       ("researchers", "0")]),
    S("r115-e", POLICY, "s11 failure input (E) :535 (A8)",
      "the state is S2, X-3 and X-4 are not evaluated, and the listing is exactly [`X-2`, `X-9`] "
      "while DRAFT and [`X-2`] once accepted.",
      [("refusals", ["X-2"]), ("state", "S2"), ("draft", ["X-2", "X-9"])]),
] + [S(nm, POLICY, "s11 failure input (E') :535 (A8)",
       "with no decision run X-1 does not hold and all five runs are unbound, the state is S2, X-7 "
       "and X-8 are not evaluated, and the listing is exactly [`X-2`, `X-9`] while DRAFT and "
       "[`X-2`] once accepted.",
       [("refusals", ["X-2"]), ("state", "S2"), ("draft", ["X-2", "X-9"])])
     for nm in ("r115-e-prime-classes", "r115-e-prime-shared-slot", "r115-e-prime-two-j01")] + [
    S("r121-f1a", POLICY, "s11 failure input (F1a) :537 (A5)",
      "The state is S4, and the listing is exactly [`X-9`] while DRAFT; once accepted, no rule "
      "holds and the run is not refused.",
      [("refusals", []), ("state", "S4"), ("draft", ["X-9"])]),
    S("r121-f1b", POLICY, "s11 failure input (F1b) :537 (A5)",
      "R is unbound (B-2 item 1), so all five runs are unbound: S2, exactly [`X-2`, `X-9`] while "
      "DRAFT and [`X-2`] once accepted.",
      [("refusals", ["X-2"]), ("state", "S2"), ("draft", ["X-2", "X-9"])]),
    S("r121-f1c", POLICY, "s11 failure input (F1c) :537 (A5)",
      "X-1 reads f1's lines whether or not its hash matches, sees P1 and P2, and holds: S1, exactly "
      "[`X-1`, `X-9`] while DRAFT and [`X-1`] once accepted.",
      [("refusals", ["X-1"]), ("state", "S1"), ("draft", ["X-1", "X-9"])]),
    S("r121-f2", POLICY, "s11 failure input (F2) :537 (A5)",
      "so J01 is bound: S4, exactly [`X-9`] while DRAFT, and no rule holds once accepted.",
      [("refusals", []), ("state", "S4"), ("draft", ["X-9"]),
       ("headerrun:dblp:policyLabel", "dblp-slice-v2")]),
    S("r121-f3", POLICY, "s11 failure input (F3) :537 (A5)",
      "D-3 collapses nothing and X-12 does not hold: S4, exactly [`X-7`, `X-9`] while DRAFT and "
      "[`X-7`] once accepted.",
      [("refusals", ["X-7"]), ("state", "S4"), ("draft", ["X-7", "X-9"])]),
    S("r121-f3-prime", POLICY, "s11 failure input (F3') :537 (A5)",
      "so X-4 holds: exactly [`X-4`, `X-7`, `X-9`] while DRAFT and [`X-4`, `X-7`] once accepted.",
      [("refusals", ["X-4", "X-7"]), ("state", "S4"), ("draft", ["X-4", "X-7", "X-9"])]),
] + [S(nm, POLICY, "s11 failure input (a) :539 (A6)",
       "no line of R2 is read by any rule; R1 is unbound (B-2 item 1), so all five runs are "
       "unbound: S2, exactly [`X-2`, `X-9`] while DRAFT and [`X-2`] once accepted.",
       [("refusals", ["X-2"]), ("state", "S2"), ("draft", ["X-2", "X-9"])])
     for nm in ("r129-a-p1", "r129-a-p2")] + [
    S("r129-a-absolute", POLICY, "s2.2 DL(e) :94",
      "a Dc(e) that lists a path with an empty, `.` or `..` segment (for example "
      "`../R2/decisions/part-0`, or an absolute path)",
      [("refusals", ["X-2"]), ("state", "S2"), ("draft", ["X-2", "X-9"])]),
] + [S(nm, POLICY, "s11 failure input (b) :539 (A6)",
       "It does not read strictly: no record is read, so D-3 never sees the file's records twice; "
       "S2, exactly [`X-2`, `X-9`] while DRAFT and [`X-2`] once accepted.",
       [("refusals", ["X-2"]), ("state", "S2"), ("draft", ["X-2", "X-9"])])
     for nm in ("r129-b-same-sha", "r129-b-different-sha")] + [
    S("r129-c-zero-works-j02", POLICY, "s11 failure input (c) :539 (A6)",
      "J02 has no own policy value (§2.1, observed label), so it is unbound: S2, exactly [`X-2`, "
      "`X-9`] while DRAFT and [`X-2`] once accepted.",
      [("refusals", ["X-2"]), ("state", "S2"), ("draft", ["X-2", "X-9"])]),
    S("r129-c-zero-works-j02", POLICY, "s2.1 zero works lines :82 (A6, A10)",
      "is refused (S2, §11 record 129 (c): exactly [`X-2`, `X-9`] while DRAFT and [`X-2`] once "
      "accepted) and writes no table", [("refusals", ["X-2"]), ("draft", ["X-2", "X-9"])]),
    S("r133-d", POLICY, "s11 failure input (d) :541 (A7, A8)",
      "The state is S4: exactly [`X-9`] while DRAFT, so nothing is written; once accepted, no rule "
      "holds and the line is written with `year` 2023.",
      [("refusals", []), ("state", "S4"), ("draft", ["X-9"]), ("year:d1", [2023]),
       ("class:d1", "MAPPED"), ("rid:d1", "scr1(A1)")]),
    S("r133-d-prime", POLICY, "s11 failure input (d') :541",
      "As (d) with `dW1`'s `year` null: the line's `year` is null and nothing else changes.",
      [("refusals", []), ("year:d1", [None]), ("class:d1", "MAPPED"), ("draft", ["X-9"])]),
] + [S(nm, POLICY, "s11 failure input (d''1) :541 (A8)",
       "X-7 holds (two decoding `works` lines carry `d1`'s `workId`), and no other rule: S4, "
       "exactly [`X-7`, `X-9`] while DRAFT and [`X-7`] once accepted.",
       [("refusals", ["X-7"]), ("state", "S4"), ("draft", ["X-7", "X-9"])])
     for nm in ("r133-d2-1-equal", "r133-d2-1-different")] + [
    S(nm, POLICY, "s11 failure input (d''2) :541 (A8)",
      "J01 has no own policy value (§2.1, observed label), so it is unbound: S2, exactly [`X-2`, "
      "`X-9`] while DRAFT and [`X-2`] once accepted. (d″3)",
      [("refusals", ["X-2"]), ("state", "S2"), ("draft", ["X-2", "X-9"])])
    for nm in ("r133-d2-2-absent", "r133-d2-2-undecodable")] + [
    S(nm, POLICY, "s11 failure input (d''3) :541 (A8)",
      "X-4 does not hold, because every published candidate is still cited: S4, exactly [`X-3`, "
      "`X-7`, `X-9`] while DRAFT and [`X-3`, `X-7`] once accepted.",
      [("refusals", ["X-3", "X-7"]), ("state", "S4"), ("draft", ["X-3", "X-7", "X-9"])])
    for nm in ("r133-d2-3-absent", "r133-d2-3-undecodable")] + [
    S(nm, POLICY, "s11 failure input (d''4) :541 (A8, A9)",
      "but the decision run holds no record naming `d1` or `o1`: X-7 only, S4, exactly [`X-7`, "
      "`X-9`] while DRAFT and [`X-7`] once accepted.",
      [("refusals", ["X-7"]), ("state", "S4"), ("draft", ["X-7", "X-9"])])
    for nm in ("r133-d2-4-absent", "r133-d2-4-undecodable")] + [
    S(nm, POLICY, "s11 failure input (d''5) :541 (A8)",
      "X-13 does not apply to a WORK–WORK record: S4, exactly [`X-3`, `X-5`, `X-7`, `X-9`] while "
      "DRAFT and [`X-3`, `X-5`, `X-7`] once accepted.",
      [("refusals", ["X-3", "X-5", "X-7"]), ("state", "S4"),
       ("draft", ["X-3", "X-5", "X-7", "X-9"])])
    for nm in ("r133-d2-5-absent", "r133-d2-5-undecodable")] + [
    S(nm, POLICY, "s11 failure input (d''6) :541 (A8)",
      "still publishes (d1, o1), cited by (d)'s one ACCEPTED record: X-7 only, S4, exactly [`X-7`, "
      "`X-9`] while DRAFT and [`X-7`] once accepted.",
      [("refusals", ["X-7"]), ("state", "S4"), ("draft", ["X-7", "X-9"])])
    for nm in ("r133-d2-6-absent", "r133-d2-6-undecodable")] + [
    S("r133-e-hardlink", POLICY, "s11 failure input (e) :541 (A7)",
      "R is unbound (B-2 item 1): S2, exactly [`X-2`, `X-9`] while DRAFT and [`X-2`] once accepted.",
      [("refusals", ["X-2"]), ("state", "S2"), ("draft", ["X-2", "X-9"])]),
    S("r133-e-symlink", POLICY, "s11 failure input (e) :541 (A7)",
      "but a listed file is absent, so R is unbound: S2, the same listing.",
      [("refusals", ["X-2"]), ("state", "S2"), ("draft", ["X-2", "X-9"])]),
] + [S(nm, POLICY, "s11 failure input (f) :541 (A7)",
       "so the listed file is absent although its target lies inside R's tree; R is unbound: S2, "
       "exactly [`X-2`, `X-9`] while DRAFT and [`X-2`] once accepted.",
       [("refusals", ["X-2"]), ("state", "S2"), ("draft", ["X-2", "X-9"])])
     for nm in ("r133-f-file", "r133-f-segment")] + [
    S("r137-g", POLICY, "s11 failure input (g) :543 (A8)",
      "X-3 and X-4 do not hold: S4, exactly [`X-5`, `X-7`, `X-9`] while DRAFT and [`X-5`, `X-7`] "
      "once accepted.",
      [("refusals", ["X-5", "X-7"]), ("state", "S4"), ("draft", ["X-5", "X-7", "X-9"])]),
    S("r137-g-prime", POLICY, "s11 failure input (g') :543 (A8)",
      "and X-5 holds as in (g): S4, exactly [`X-5`, `X-9`] while DRAFT and [`X-5`] once accepted.",
      [("refusals", ["X-5"]), ("state", "S4"), ("draft", ["X-5", "X-9"])]),
    S("rc44-rundir-through-link", POLICY, "s2.1 mechanism (i) :84 (A12)",
      "so a symbolic link at or above the run directory is followed",
      [("refusals", []), ("state", "S4"), ("draft", ["X-9"])]),
    S("assumption-a13-x2-mismatch-with-x13", POLICY, "s11 evaluation scope S2 :518 (A4)",
      "| S2 | X-1 does not hold, and at least one of the five runs is unbound",
      [("refusals", ["X-2"]), ("state", "S2"), ("draft", ["X-2", "X-9"])]),
    S("refuse-x2-identifier-rejects", POLICY, "s11 evaluation scope S3 :519 (A4)",
      "| S3 | All five runs are bound, and the bound identifier run's completion has "
      "`rejectedRecords > 0` (rejected-records part of X-2 only) | As in S2 | As in S2 |",
      [("refusals", ["X-2"]), ("state", "S3")]),
    S("rc11-s3-rejected-with-x13", POLICY, "s11 evaluation scope S3 :519 (A4)",
      "it abstains as S2 does", [("refusals", ["X-2"]), ("state", "S3"),
                                 ("draft", ["X-2", "X-9"])]),
    # A13 (record 176): s11 failure inputs closed (record 170)
    S("r170-h-accepted-llm", POLICY, "s11 failure input (h) record 170",
      "One decision record of the bound decision run is ACCEPTED with `matchPath` "
      "`LLM_ADJUDICATED`: X-14 holds, and no other rule: S4, exactly [`X-9`, `X-14`] while DRAFT "
      "and [`X-14`] once accepted.",
      [("refusals", ["X-14"]), ("state", "S4"), ("draft", ["X-9", "X-14"])]),
] + [S("r170-h-prime-" + oc, POLICY, "s11 failure input (h') record 170",
       "As (h), but the record is UNRESOLVED or REJECTED: no rule other than X-9 holds: S4, "
       "exactly [`X-9`] while DRAFT, and once accepted no rule holds and the run is not refused.",
       [("refusals", []), ("state", "S4"), ("draft", ["X-9"])])
     for oc in ("unresolved", "rejected")] + [
    S("r170-i-" + tag, POLICY, "s11 failure input (i) record 170",
      "The configuration names `maxClusterMembers` as `1024.0`, `1.024e3`, `-1024` or `\"1024\"`: "
      "X-9 holds in every state, and no other rule: S4, exactly [`X-9`] while DRAFT and once "
      "accepted.", [("refusals", ["X-9"]), ("state", "S4"), ("draft", ["X-9"])])
    for tag in ("fraction", "exponent", "sign", "string")] + [
    S("r170-i-exponent-e0", POLICY, "s2.2 Numeric forms (1)",
      "a fraction (`1024.0`), an exponent (`1.024e3`, `1024e0`), a sign (`-1024`) or a JSON string "
      "(`\"1024\"`) is not that token, and X-9 holds, in every binding state.",
      [("refusals", ["X-9"]), ("state", "S4"), ("draft", ["X-9"])]),
    S("r170-i-fraction-s1", POLICY, "s2.2 Numeric forms (1) (every binding state)",
      "is not that token, and X-9 holds, in every binding state.",
      [("refusals", ["X-1", "X-9"]), ("state", "S1"), ("draft", ["X-1", "X-9"])]),
    S("r170-i-fraction-s2", POLICY, "s2.2 Numeric forms (1) (every binding state)",
      "is not that token, and X-9 holds, in every binding state.",
      [("refusals", ["X-2", "X-9"]), ("state", "S2"), ("draft", ["X-2", "X-9"])]),
] + [S("r170-j-" + nm, POLICY, "s11 failure input (j) record 170",
       "carries one SHA-256 member (a listed file's, or the `completionSha256` of its candidate or "
       "a role entry) as 64 lowercase hex with no prefix, or with upper-case hex: the completion "
       "does not read strictly (§2.1, \"Hash forms\"), contributes nothing to X-1, and the decision "
       "run is unbound: S2, exactly [`X-2`, `X-9`] while DRAFT and [`X-2`] once accepted.",
       [("refusals", ["X-2"]), ("state", "S2"), ("draft", ["X-2", "X-9"])])
     for nm in ("listed-bare", "listed-upper", "candidate-bare", "role-bare", "role-upper")] + [
    S("rc23-hash-written-form", POLICY, "s11 failure input (j) record 170 (upper-case hex, "
      "candidate entry)",
      "as 64 lowercase hex with no prefix, or with upper-case hex: the completion does not read "
      "strictly", [("refusals", ["X-2"]), ("state", "S2"), ("draft", ["X-2", "X-9"])]),
    S("r170-j-cc-upper", POLICY, "s2.1 Hash forms (Cc)",
      "a recorded value in Cc is read by `openCandidate`, which refuses any other form, so the "
      "candidate run is unbound", [("refusals", ["X-2"]), ("state", "S2")]),
    S("r170-j-s1-two-entries", POLICY, "s2.1 Hash forms (S1)",
      "Either way X-2's condition holds: S2, with X-2 listed, or S1 when X-1 holds on the other "
      "decision-slot entries (§11).", [("refusals", ["X-1"]), ("state", "S1")]),
] + [S("r170-k-" + st, POLICY, "s11 failure input (k) record 170",
       "its relative read reports it as such, it is not opened, and the completion does not read "
       "strictly: S2, the listing of (j).",
       [("refusals", ["X-2"]), ("state", "S2"), ("draft", ["X-2", "X-9"])])
     for st in ("segment-fifo", "segment-regular", "segment-other")] + [
    S("r170-l-" + st, POLICY, "s11 failure input (l) record 170",
      "the completion does not read strictly (no failed open makes a file absent): S2, the listing "
      "of (j).", [("refusals", ["X-2"]), ("state", "S2"), ("draft", ["X-2", "X-9"])])
    for st in ("open-fails", "second-read-fails", "second-read-differs", "channel-read-fails",
               "segment-open-fails")] + [
    S("r170-m-rundir-" + rd, POLICY, "s11 failure input (m) record 170",
      "The decision entry's completion is present and lists no file, and its run directory does "
      "not open or gives no `SecureDirectoryStream`: the completion does not read strictly (§2.1, "
      "step (i)): S2, the listing of (j).",
      [("refusals", ["X-2"]), ("state", "S2"), ("draft", ["X-2", "X-9"])])
    for rd in ("no-open", "not-secure")] + [
    S("rc44-state-open-fails", POLICY, "s2.1 classification table (A13 RC-53)",
      "| (iii) File, open | Fails (any exception, including one caused by a link or a missing "
      "name that the open finds) | Not strict |", [("refusals", ["X-2"]), ("state", "S2")]),
    S("rc44-state-segment-open-fails", POLICY, "s2.1 classification table (A13 RC-53)",
      "| (ii) Segment, open | Fails (any exception, including one caused by a link or a missing "
      "name that the open finds) | Not strict |", [("refusals", ["X-2"]), ("state", "S2")]),
    S("rc44-state-segment-symlink", POLICY, "s2.1 classification table (A13 RC-53)",
      "| (ii) Segment, relative read | Fails with `NoSuchFileException` (no file of that name), or "
      "reports a symbolic link | Absent |", [("refusals", ["X-1"]), ("state", "S1")]),
    S("rc44-state-channel-read-fails", POLICY, "s2.1 classification table (A13 RC-53)",
      "| (v) Channel read | Fails (any exception) before the channel's last byte is read, or "
      "reads more bytes than the gate's declared byte bound", [("refusals", ["X-2"]),
                                                               ("state", "S2")]),
    S("rc44-state-second-read-missing", POLICY, "s2.1 classification table (A13 RC-53)",
      "| (iii) File, second read | Fails (any exception, `NoSuchFileException` included)",
      [("refusals", ["X-2"]), ("state", "S2")]),
    S("x14-work-work-llm", POLICY, "s11 X-14 (every kind)",
      "It applies to decision records of both pair kinds; a MENTION_RESEARCHER record carries a "
      "null `matchPath` (§3.1) and never raises it", [("refusals", ["X-14"]), ("state", "S4")]),
    S("x14-matchpath-missing", POLICY, "s9 #6 (A13)",
      "a required member of every pair record (MENTION_MENTION and WORK_WORK), so a pair line "
      "without it does not decode (X-7)", [("refusals", ["X-4", "X-7"]), ("state", "S4")]),
    # record 96
    S("r96-a", R96, "(a)",
      "| (a) | d1, o1 (`A1`), (d1,o1) ACC | 2 MAPPED, `scr1:H(OPENALEX, A1)`, "
      "S-4.2/SOURCE_AUTHOR_KEY, obs [o1's], group null; T-1 2+0+0+0+0 = 2; rate 0/2 | 1 |",
      [("row:ALL:mentionsMapped", "2"), ("rid:d1", "scr1(A1)"), ("rules:o1", RUNG2),
       ("obs:d1", ["o1/openalex-author/A1"]), ("group:d1", None), ("row:ALL:mentions", "2"),
       ("row:ALL:unresolvedRate", "0/2"), ("researchers", "1")]),
    S("r96-b", R96, "(b)",
      "2 UNRESOLVED [`UNANCHORED_COMPONENT`]; `componentsUnanchored` 1; "
      "`componentsWithSingleAssertedOrcid` 1; rate 2/2 | 0 |",
      [("row:ALL:mentionsUnresolved", "2"), ("reasons:d2", ["UNANCHORED_COMPONENT"]),
       ("row:ALL:componentsUnanchored", "1"), ("row:ALL:componentsWithSingleAssertedOrcid", "1"),
       ("row:ALL:unresolvedRate", "2/2"), ("researchers", "0")]),
    S("r96-c", R96, "(c)",
      "3 CONFLICT [C-5]; 1 review item (`openalex-author`, 2); rate 3/3 | 0 |",
      [("row:ALL:mentionsConflict", "3"), ("reasons:o4", C5), ("items", "1"),
       ("itemfact:d3:C-5", ["openalex-author", "2"]), ("row:ALL:unresolvedRate", "3/3"),
       ("researchers", "0")]),
    S("r96-d", R96, "(d)",
      "both in M0, C-7 fires on both: 4 CONFLICT [C-7]; 2 review items each citing the other's "
      "digest; rate 4/4 | 0 |",
      [("row:ALL:mentionsConflict", "4"), ("reasons:d5", C7), ("items", "2"),
       ("itemfact:d5:C-7", [["openalex-author", ["{d6,o6}"]]]),
       ("itemfact:d6:C-7", [["openalex-author", ["{d5,o5}"]]]),
       ("row:ALL:unresolvedRate", "4/4"), ("researchers", "0")]),
    S("r96-e", R96, "(e)", "3 CONFLICT [C-8]; fact (`homonymSuffix`, 2).",
      [("row:ALL:mentionsConflict", "3"), ("reasons:d7", C8),
       ("itemfact:o7:C-8", ["homonymSuffix", "2"]), ("researchers", "0")]),
    S("r96-e-contrast", R96, "(e) contrast", "Contrast: d8 suffix empty → 1 researcher",
      [("researchers", "1"), ("rid:d8", "scr1(A7)")]),
    S("r96-f", R96, "(f)",
      "4 MAPPED; `orcidsSplitAcrossResearchers` 1; `componentsWithSingleAssertedOrcid` 2 | 2 |",
      [("row:ALL:mentionsMapped", "4"), ("row:ALL:orcidsSplitAcrossResearchers", "1"),
       ("row:ALL:componentsWithSingleAssertedOrcid", "2"), ("researchers", "2")]),
    S("r96-g", R96, "(g) setup",
      "23 mentions (12 DBLP, 11 OpenAlex), 12 candidates, 12 effective decisions (10 ACC, 1 REJ, "
      "1 UNRESOLVED)",
      [("row:ALL:mentions", "23"), ("row:DBLP:mentions", "12"), ("row:OPENALEX:mentions", "11"),
       ("cands", "12"), ("eff", "12"), ("header:NOT_NORMALIZED_ORCID", NR),
       ("header:NOT_NORMALIZED_OPENALEX_AUTHOR", "0"), ("header:PARTNERS_WITH_WITHHELD", "0"),
       ("header:options", OPTIONS_IN_FORCE), ("header:maxClusterMembers", "1024")]),
    S("r96-g", R96, "(g) DBLP row",
      "| DBLP | 12 | 11 | 3 | 5 | 2 | 1 | 1 | 3 | 11/12 | 3/12 | 7/11 | 9/12 |",
      [("row:DBLP:%s" % c, v) for c, v in zip(
          ["mentions", "mentionsWithPublishedCandidate", "mentionsMapped", "mentionsConflict",
           "mentionsUnresolved", "mentionsCoveredAllRejected", "mentionsUncovered",
           "distinctResolvedResearchers", "candidateCoverage", "resolutionCoverage",
           "unresolvedRate", "notMappedRate"],
          ["12", "11", "3", "5", "2", "1", "1", "3", "11/12", "3/12", "7/11", "9/12"])]),
    S("r96-g", R96, "(g) OPENALEX row",
      "| OPENALEX | 11 | 11 | 3 | 5 | 2 | 1 | 0 | 3 | 11/11 | 3/11 | 7/11 | 8/11 |",
      [("row:OPENALEX:%s" % c, v) for c, v in zip(
          ["mentions", "mentionsWithPublishedCandidate", "mentionsMapped", "mentionsConflict",
           "mentionsUnresolved", "mentionsCoveredAllRejected", "mentionsUncovered",
           "distinctResolvedResearchers", "candidateCoverage", "resolutionCoverage",
           "unresolvedRate", "notMappedRate"],
          ["11", "11", "3", "5", "2", "1", "0", "3", "11/11", "3/11", "7/11", "8/11"])]),
    S("r96-g", R96, "(g) ALL row",
      "| ALL | 23 | 22 | 6 | 10 | 4 | 2 | 1 | 3 | 22/23 | 6/23 | 14/22 | 17/23 |",
      [("row:ALL:%s" % c, v) for c, v in zip(
          ["mentions", "mentionsWithPublishedCandidate", "mentionsMapped", "mentionsConflict",
           "mentionsUnresolved", "mentionsCoveredAllRejected", "mentionsUncovered",
           "distinctResolvedResearchers", "candidateCoverage", "resolutionCoverage",
           "unresolvedRate", "notMappedRate"],
          ["23", "22", "6", "10", "4", "2", "1", "3", "22/23", "6/23", "14/22", "17/23"])]),
    S("r96-g", R96, "(g) ALL-row breakdowns",
      "ALL row: CONFLICT by check C-5 3, C-7 4, C-8 3 (sum 10); UNRESOLVED by reason "
      "`UNANCHORED_COMPONENT` 2, `DECISION_UNRESOLVED` 2; components minted 3, blocked 4, "
      "unanchored 1 (= 8 components of ≥ 2); `componentsWithSingleAssertedOrcid` 3; "
      "`orcidsSplitAcrossResearchers` 1; histogram {2: 3}; review items 4.",
      [("rowsub:ALL:mentionsConflictByCheck:C-5", "3"),
       ("rowsub:ALL:mentionsConflictByCheck:C-7", "4"),
       ("rowsub:ALL:mentionsConflictByCheck:C-8", "3"),
       ("rowsub:ALL:mentionsUnresolvedByReason:UNANCHORED_COMPONENT", "2"),
       ("rowsub:ALL:mentionsUnresolvedByReason:DECISION_UNRESOLVED", "2"),
       ("row:ALL:componentsMinted", "3"), ("row:ALL:componentsBlocked", "4"),
       ("row:ALL:componentsUnanchored", "1"),
       ("row:ALL:componentsWithSingleAssertedOrcid", "3"),
       ("row:ALL:orcidsSplitAcrossResearchers", "1"),
       # record 96 predates A13 RC-47, when COMPONENT_BLOCKED was the only kind: its "review
       # items 4" are the blocked items; (f)'s ORCID-X now adds one split item (ADVERSARIAL)
       ("row:ALL:clusterSizeHistogram", [["2", "3"]]), ("blockeditems", "4")]),
    S("r96-g", R96, "(g) invariants",
      "T-3 1 = 1+0+0; T-4 23 = 12+11 = `SIDES_MENTION`; T-5 12 = 12; T-6 6",
      [("failed", []), ("refusals", []),
       ("rowsub:ALL:mentionsUncoveredByReason:NO_CROSS_SOURCE_PARTNER", "1"),
       ("row:ALL:mentionsSeen", "23"), ("mappingDecisions", "6"),
       ("rid:o1", "scr1(A1)"), ("rid:o9", "scr1(A9)"), ("rid:o10", "scr1(A10)"),
       ("group:o1", None), ("group:o9", None), ("group:o10", None)]),
] + [
    # A14 (record 209): s11 failure inputs (q)-(u) of record 204, and the rules they rest on
    S("r204-q-" + st, POLICY, "s11 failure input (q) record 204 (A14 RC-59)",
      "the completion does not read strictly. Either way it contributes nothing to X-1, and "
      "the decision run is unbound: S2, exactly [`X-2`, `X-9`] while DRAFT and [`X-2`] once "
      "accepted.", [("refusals", ["X-2"]), ("state", "S2"), ("draft", ["X-2", "X-9"]),
                    ("draftstate", "S2")])
    for st in COMPLETION_NOT_STRICT] + [
    S("r204-q-" + nm, POLICY, "s11 failure input (q) record 204 (A14 RC-59)",
      "the completion's name in it is a FIFO with no writer, a symbolic link (to a regular file "
      "inside or outside the run tree), a directory, or another file that is not a regular file: "
      "its first relative read reports it as such, it is never opened (so a FIFO there does not "
      "block, PE-15), and the completion does not read strictly",
      [("refusals", ["X-2"]), ("state", "S2"), ("draft", ["X-2", "X-9"])])
    for nm in ("symlink-outside", "fifo-with-p2", "symlink-with-p2")] + [
    S("r204-q-prime-" + nm, POLICY, "s11 failure input (q′) record 204 (A14 RC-59)",
      "(q′) No file of the completion's name is in the run directory (the completion is "
      "absent), or the run directory does not open, whether or not a completion file exists: the "
      "listing of (q).", [("refusals", ["X-2"]), ("state", "S2"), ("draft", ["X-2", "X-9"])])
    for nm in ("absent", "rundir-no-open-no-completion", "rundir-not-secure-no-completion",
               "rundir-no-open-fifo")] + [
    S("r204-q-prime-rundir-no-open-no-completion", POLICY, "s11 record 204 closing note (A14)",
      "A decision-slot entry whose run directory does not open and which has no completion file "
      "was absent and is now not strict; both leave the decision run unbound and contribute "
      "nothing to X-1, so no listing changes.",
      [("completion", ["not-strict"]), ("refusals", ["X-2"])]),
    S("r204-q-prime-absent", POLICY, "s2.1 classification table (c) (A14 RC-59)",
      "| (c) Completion, first read | Fails with `NoSuchFileException` (no file of that name) | "
      "Absent |", [("completion", ["absent"]), ("refusals", ["X-2"])]),
    S("r204-q-symlink", POLICY, "s2.1 classification table (c) (A14 RC-59)",
      "| (c) Completion, first read | Fails with any other exception, or reports anything else (a "
      "symbolic link, a directory, a FIFO, a device or other, or a regular file with a null "
      "`fileKey`) | Not strict (never opened) |",
      [("completion", ["not-strict"]), ("refusals", ["X-2"])]),
    S("r204-q-control-regular", POLICY, "s11 baseline item (2) (A14: present by the completion "
      "read)",
      "the completion is a regular file directly in that directory and is present by the "
      "completion read of §2.1", [("completion", ["present"]), ("refusals", []),
                                   ("draft", ["X-9"])]),
] + [
    S("r204-r-%s-%s" % (name.lower().replace("_", "-"), tag), POLICY,
      "s11 failure input (r) record 204; s7.1 (A14 RC-61)",
      "once accepted no rule holds, the run is not refused, and the header writes that counter as "
      "`NOT_RECORDED` (§7.1).", [("refusals", []), ("state", "S4"), ("draft", ["X-9"]),
                                 ("header:" + name, NR)])
    for name, tag, _ in HEADER_COUNTER_FORMS] + [
    S("r204-r-control-digits", POLICY, "s7.1 'Header-only counter in another form' (A14 RC-61)",
      "A header-only counter is copied only when it is recorded as a number in the one form of "
      "§2.2", [("refusals", []), ("header:NOT_NORMALIZED_ORCID", "3"),
               ("header:NOT_NORMALIZED_OPENALEX_AUTHOR", "3"),
               ("header:PARTNERS_WITH_WITHHELD", "3")]),
] + [
    S("r204-r-prime-" + nm, POLICY, "s11 failure input (r′) record 204 (A14 RC-62)",
      "`openCandidate` opens the run (§2.2, \"Numeric forms\", item (2)), and T-4, or T-3, fails: "
      "S4, exactly [`X-9`] while DRAFT (X-10 is not evaluated) and [`X-10`] once accepted.",
      [("refusals", ["X-10"]), ("state", "S4"), ("draft", ["X-9"]), ("failed", [t])])
    for nm, t in (("sides-string", "T-4"), ("sides-sign", "T-4"), ("sides-exponent", "T-4"),
                  ("over-cap-fraction", "T-3"), ("withheld-minus-zero", "T-3"))] + [
    S("r204-s-" + tag, POLICY, "s11 failure input (s) record 204 (A14 RC-63)",
      "the line does not decode, is not a record and raises X-7; X-14 is not evaluated on it; its "
      "candidate is cited by no record, so X-4 holds: S4, exactly [`X-4`, `X-7`, `X-9`] while "
      "DRAFT and [`X-4`, `X-7`] once accepted.",
      [("refusals", ["X-4", "X-7"]), ("state", "S4"), ("draft", ["X-4", "X-7", "X-9"])])
    for tag in [t for t, _ in MATCHPATH_BAD] + ["manual-rejected", "llm-lower-unresolved",
                                                 "null-conflict"]] + [
    S("r204-s-not-only-line", POLICY, "s11 'Per record' (a line that is not a record raises X-7 "
      "only)", "A line that does not decode under its record contract, and a decision line that is "
      "not canonical (§3), is not a record, a mention line or a `works` line for any rule: the "
      "line raises X-7 only", [("refusals", ["X-7"]), ("state", "S4")]),
] + [
    S("r204-t-" + tag, POLICY, "s11 failure input (t) record 204 (A14 RC-65)",
      "every published candidate is still cited by its baseline record, so X-4 does not hold, and "
      "X-3, X-11 and X-13 are not evaluated on it: S4, exactly [`X-7`, `X-9`] while DRAFT and "
      "[`X-7`] once accepted.", [("refusals", ["X-7"]), ("state", "S4"),
                                 ("draft", ["X-7", "X-9"])])
    for tag in ("mention-accepted", "mention-rejected", "mention-unresolved", "mention-conflict",
                "openalex-accepted", "work-dblp-accepted", "work-openalex-rejected")] + [
    S("x5-refused-reversed", POLICY, "s11 record 204 (A14 RC-65: a reversed pair still decodes)",
      "A reversed pair record still decodes and raises X-11, as §10 X5's refused variant states.",
      [("refusals", ["X-11"]), ("state", "S4")]),
] + [
    S("r204-u-" + tag, POLICY, "s11 failure input (u) record 204 (A14 RC-64)",
      "it does not validate as `MatchDecisionV2Id` (§9, \"ID type, no reserved prefix\"), so the "
      "line does not decode: the listing of (s).",
      [("refusals", ["X-4", "X-7"]), ("state", "S4"), ("draft", ["X-4", "X-7", "X-9"])])
    for tag, _ in MD2_BAD_FORMS] + [
    S("r204-u-control-other-valid-id", POLICY, "s11 (w‴) record 226 (A15 RC-70; this A14 "
      "control now meets (w‴))",
      "is as its baseline record but its `decisionId` is a grammatical `md2:` value that is not "
      "the `md2` function of its members (§9 #3): the listing of (w″)",
      [("refusals", ["X-4", "X-7"]), ("state", "S4"), ("draft", ["X-4", "X-7", "X-9"])]),
] + [
    # A15 / A15b (records 226, 240): the s11 failure inputs (v)-(af) and their listings
    S(nm, POLICY, "s11 failure input (v) record 226 (A15)",
      "exactly [`X-3`, `X-5`, `X-9`] while DRAFT and [`X-3`, `X-5`] once accepted",
      [("refusals", ["X-3", "X-5"]), ("state", "S4"), ("draft", ["X-3", "X-5", "X-9"])])
    for nm in ("r226-v", "r226-v-rejected", "r226-v-unresolved", "r226-v-conflict",
               "r226-v-orcid-target")] + [
    S("r226-v-prime", POLICY, "s11 failure input (v-prime) record 240 (A15b RC-116)",
      "S1, exactly [`X-1`, `X-9`] while DRAFT and [`X-1`] once accepted (A15b",
      [("refusals", ["X-1"]), ("state", "S1"), ("draft", ["X-1", "X-9"])]),
    S("r226-w", POLICY, "s11 failure input (w) record 226 (A15 RC-69)",
      "it does not decode (§3.1), so it raises X-7 only: exactly [`X-7`, `X-9`] while DRAFT and "
      "[`X-7`] once accepted", [("refusals", ["X-7"]), ("state", "S4"), ("draft", ["X-7", "X-9"])]),
    S("r226-w-prime", POLICY, "s11 failure input (w-prime) record 226 (A15 RC-69)",
      "The further line is instead a MENTION_MENTION line whose `rightId` is a `WorkId`, otherwise "
      "as a baseline record: it does not decode: the listing of (w)",
      [("refusals", ["X-7"]), ("draft", ["X-7", "X-9"])]),
    S("r226-w-dprime", POLICY, "s11 failure input (w-double-prime) record 226 (A15 RC-69)",
      "with a null `candidateId`: it does not decode, and its candidate is cited by no record: "
      "exactly [`X-4`, `X-7`, `X-9`] while DRAFT and [`X-4`, `X-7`] once accepted",
      [("refusals", ["X-4", "X-7"]), ("draft", ["X-4", "X-7", "X-9"])]),
    S("r226-w-tprime", POLICY, "s11 failure input (w-triple-prime) record 226 (A15 RC-70)",
      "the listing of (w″) (A14: not refused once accepted, [`X-9`] while DRAFT, because A14 did "
      "not require the ID to be that function; A14 did not state this input; record 216 F-3; §3.1 "
      "case (4))",
      [("refusals", ["X-4", "X-7"]), ("draft", ["X-4", "X-7", "X-9"])])] + [
    S(nm, POLICY, "s11 failure input (x) record 226 (A15 RC-68)",
      "or a MENTION_RESEARCHER line with a non-null `matchPath` or `candidateId`, otherwise as in "
      "(v) or as a baseline record: it does not decode: the listing of (w)",
      [("refusals", ["X-7"]), ("draft", ["X-7", "X-9"])])
    for nm in ("r226-x-pair-cited", "r226-x-pair-anchor-obs", "r226-x-pair-anchor-group",
               "r226-x-mr-matchpath-probabilistic", "r226-x-mr-matchpath-llm-adjudicated",
               "r226-x-mr-candidate")] + [
    S(nm, POLICY, "s11 failure input (y) record 226 (A15 RC-75)",
      "once accepted, X-15 holds and X-10 is not evaluated: exactly [`X-15`]",
      [("refusals", ["X-15"]), ("state", "S4"), ("draft", ["X-9"])])
    for nm in ("r226-y", "r226-y-case-punct", "r226-y-name-variant")] + [
    S(nm, POLICY, "s11 failure input (aa) record 226 (A15 RC-79)",
      "(aa) The decision entry's completion lists a path with a segment containing U+0000, or the "
      "path `decision-run-completion.json`: it does not read strictly",
      [("refusals", ["X-2"]), ("state", "S2"), ("draft", ["X-2", "X-9"])])
    for nm in ("r226-aa-nul", "r226-aa-nul-segment", "r226-aa-own-name")] + [
    S(nm, POLICY, "s11 failure input (ab) record 226 (A15 RC-80)",
      "(ab) The decision-run gate declares a byte bound, and the completion, or one listed file, "
      "has more bytes than that bound", [("refusals", ["X-2"]), ("state", "S2")])
    for nm in ("r226-ab-completion", "r226-ab-file")] + [
    S(nm, POLICY, "s11 failure input (ac) record 240 (A15b RC-89)",
      "the outcome read sorts it as not strict (§2.1, rows (o)), so Dc does not read strictly, "
      "contributes nothing to X-1, and the decision run is unbound: S2, exactly [`X-2`, `X-9`] while DRAFT and [`X-2`] once accepted",
      [("refusals", ["X-2"]), ("state", "S2"), ("draft", ["X-2", "X-9"])])
    for nm in ("r240-ac-state-missing", "r240-ac-state-fifo", "r240-ac-state-symlink",
               "r240-ac-state-other", "r240-ac-revocation-failed", "r240-ac-failed",
               "r240-ac-other-run", "r240-ac-other-snapshot")] + [
    S("r240-ac-prime", POLICY, "s11 failure input (ac-prime) record 240 (A15b RC-117)",
      "As record 121 (F1c), with the listed file holding records under P1 and P2, but with the "
      "outcome of (ac): Dc contributes nothing, so X-1 does not hold: the listing of (ac)",
      [("refusals", ["X-2"]), ("state", "S2")])] + [
    S(nm, POLICY, "s11 failure input (ad) record 240 (A15b RC-90)",
      "or carries `producer` other than `MatchDecisionJob`: it does not read strictly",
      [("refusals", ["X-2"]), ("state", "S2")])
    for nm in ("r240-ad-top-comment", "r240-ad-identifier-policy-version",
               "r240-ad-no-producer", "r240-ad-file-no-bytes", "r240-ad-producer-other")] + [
    S("r240-ad-prime", POLICY, "s11 failure input (ad-prime) record 240 (A15b RC-90)",
      "no rule reads `bytes`, and binding is decided without it (§2.1): S4, exactly [`X-9`] while "
      "DRAFT, and once accepted no rule holds and the run is not refused",
      [("refusals", []), ("state", "S4"), ("draft", ["X-9"])])] + [
    S(nm, POLICY, "s11 failure input (ae) record 240 (A15b RC-100)",
      "Either way it is not a record, and its candidate is cited by no record: exactly [`X-4`, "
      "`X-7`, `X-9`] while DRAFT and [`X-4`, `X-7`] once accepted",
      [("refusals", ["X-4", "X-7"]), ("state", "S4"), ("draft", ["X-4", "X-7", "X-9"])])
    for nm in ("r240-ae-lone-surrogate", "r240-ae-snapshot-space", "r240-ae-no-features",
               "r240-ae-reordered")] + [
    S("r240-ae-escaped-matchpath", POLICY, "s9 #6 (A15 RC-81)",
      "a line that spells a valid value with JSON escapes (for example `\"\\u0045XACT_ID\"`) "
      "decodes to that value but is not the canonical encoding of its record (§3), so it is not "
      "a decision record and raises X-7", [("refusals", ["X-4", "X-7"])]),
    S("r240-af-lone-surrogate", POLICY, "s11 failure input (af) record 240 (A15b RC-95)",
      "(af) The decision entry's completion lists a path that, as decoded from JSON, holds a lone "
      "surrogate: it does not read strictly (§2.1, lexical codec checks): the listing of (ac)",
      [("refusals", ["X-2"]), ("state", "S2"), ("draft", ["X-2", "X-9"])]),
    S("r240-acc-other-revision", POLICY, "s11 X-9 (A15b RC-115)",
      "the SHA-256 of P (this file's exact bytes, the value that the header and the completion "
      "record, §7.1, §7.6) is not in ACC", [("refusals", ["X-9"]), ("draft", ["X-9"])]),
    # order 479 (5A-TE-22): the A17 failure inputs (g''), (am), (an), (an') and (ao)
    S("a17-g-double-prime", POLICY, "s11 failure input (g'') (A17, record 421 W-d4)",
      "so the decision record raises X-5 (§11, \"Per record\"); the record still cites its "
      "published candidate, so X-3 and X-4 do not hold: S4, exactly [`X-5`, `X-7`, `X-9`] "
      "while DRAFT and [`X-5`, `X-7`] once accepted",
      [("refusals", ["X-5", "X-7"]), ("state", "S4"), ("draft", ["X-5", "X-7", "X-9"])]),
    S("a17-am-dc-outcome-jobs-repeated", POLICY, "s7.6 'A repeated job name makes an outcome "
      "invalid' (A17 Q-3, A17c)",
      "The outcome read (o) sorts an outcome that breaks it by the row (o) \"the bytes fail the "
      "outcome rule\" of §2.1, so in the gate pass Dc is not strict, contributes nothing to X-1 "
      "(§2.2, DL(e)), and the decision run is unbound, and X-2's condition holds: S2, exactly "
      "[`X-2`, `X-9`] while DRAFT and [`X-2`] once accepted",
      [("refusals", ["X-2"]), ("state", "S2"), ("draft", ["X-2", "X-9"])]),
    S("a17-an-two-candidates", POLICY, "s11 failure input (an) (A17, record 380 choice 4)",
      "no other rule holds: S4, exactly [`X-3`, `X-4`, `X-9`] while DRAFT and [`X-3`, `X-4`] "
      "once accepted",
      [("refusals", ["X-3", "X-4"]), ("state", "S4"), ("draft", ["X-3", "X-4", "X-9"])]),
    S("a17-an-two-candidates-cites-second", POLICY, "s11 failure input (an) (A17)",
      "the decision run holds exactly one record on that pair, whose `candidateId` is one of "
      "those IDs: the record cites no candidate, so X-3 holds, and neither candidate is cited by "
      "any record, so X-4 holds", [("listed:X-3", True), ("listed:X-4", True)]),
    S("a17-an-byte-identical", POLICY, "s11 failure input (an), byte-identical variant (A17b, "
      "record 467 (c))",
      "no other rule holds: S4, exactly [`X-3`, `X-4`, `X-9`] while DRAFT and [`X-3`, `X-4`] "
      "once accepted. With the two candidates byte-identical instead (one candidate ID, two "
      "published lines) and the record's `candidateId` that ID, the listing is the same",
      [("refusals", ["X-3", "X-4"]), ("state", "S4"), ("draft", ["X-3", "X-4", "X-9"])]),
    S("a17-an-prime-no-record", POLICY, "s11 failure input (an') (A17)",
      "X-4 holds, and X-3 does not: S4, exactly [`X-4`, `X-9`] while DRAFT and [`X-4`] once "
      "accepted", [("refusals", ["X-4"]), ("state", "S4"), ("draft", ["X-4", "X-9"])]),
    S("a17-ao-two-groups", POLICY, "s11 failure input (ao) (A17, record 380 choice 2; A17b)",
      "with no exact failing set stated for that output: S4, exactly [`X-9`] while DRAFT (X-10 "
      "is not evaluated) and [`X-10`] once accepted",
      [("refusals", ["X-10"]), ("state", "S4"), ("draft", ["X-9"])]),
    # order 489 (5A-TE-23): the A17d input (ao') (record 486 F-1)
    S("a17-ao-prime-repeated-group-line", POLICY, "s11 failure input (ao') (A17d, record 486 "
      "F-1; s2.2 GRP)",
      "the two lines carry one group ID and are one group (§2.2 GRP), so the component's "
      "recomputed `anchorGroupId` is that group's ID, as in X8, the outputs are computed as in "
      "X8, and T-1 to T-14 hold: no rule other than X-9 holds: S4, exactly [`X-9`] while DRAFT, "
      "and once accepted no rule holds and the run is not refused",
      [("refusals", []), ("state", "S4"), ("draft", ["X-9"]),
       ("group:o81", "group(openalex-author,A1801)"),
       ("group:d81", "group(openalex-author,A1801)"), ("researchers", "1")]),
]

# ---- order 432 (5A-TE-20; record 426 owner risk): audit of every STATED full-listing item
# A `refusals` or `draft` item states the full s11 listing of its input, and s0 :32 says "A
# listing is stated only in the form "exactly [...]", and each such statement is the full s11
# listing of its input". Such an item is kept only where its quote states that listing (an
# "exactly [...]" list equal to it, or, for the empty listing once accepted, "no rule holds" or
# "not refused"), or where LISTING_BASIS names the statement in the cited text that does: the
# same input's own listing sentence, or that of the input the quote refers to ("the listing of
# (x)", "the same listing", "As (d)"). Every other full-listing item is replaced, through
# LISTING_CONVERTED, by "X-n is in the listing" items (listed:X-n and draftlisted:X-n, True, or
# False where the quote or its table row says the rule does not hold or is not evaluated) for
# exactly the rules the quote or its row names, and is dropped where they name none. Two policy
# examples that state no refusal are re-cited to the s11 example rule (LISTING_RECITED), which
# states their listings. selftest section 3b checks that every remaining full-listing item is
# stated. Keys are (vector, ref, first 48 characters of the quote), each matching one entry.
LISTING_BASIS_TEXT = {
    'AA': ("(aa) The decision entry's completion lists a path with a segment containing U+0000",
          'S2, exactly [`X-2`, `X-9`] while DRAFT and [`X-2`] once accepted'),
    'AC': ("(ac) The decision run's `run-outcome.json` is absent",
          'S2, exactly [`X-2`, `X-9`] while DRAFT and [`X-2`] once accepted'),
    'BASE': ('the completion is a regular file directly in that directory and is present by the completion read of §2.1',
          'Under the baseline alone the listing is exactly [`X-9`] while DRAFT, and once accepted no rule holds and the run is not refused.'),
    'D': ('(d) The bound J01 run holds work `dW1` with `year` 2023',
          'The state is S4: exactly [`X-9`] while DRAFT, so nothing is written; once accepted, no rule holds'),
    'E': ('(e) One decision-slot entry R whose completion lists `decisions/part-0` and `decisions/alias`',
          'S2, exactly [`X-2`, `X-9`] while DRAFT and [`X-2`] once accepted'),
    'J': ("(j) The decision entry's completion carries one SHA-256 member",
          'S2, exactly [`X-2`, `X-9`] while DRAFT and [`X-2`] once accepted'),
    'Q': ("(q) The decision entry's run directory opens and gives a `SecureDirectoryStream`",
          'S2, exactly [`X-2`, `X-9`] while DRAFT and [`X-2`] once accepted'),
    'R': ("(r) The bound identifier run's `run-outcome.json` records",
          'S4, exactly [`X-9`] while DRAFT; once accepted no rule holds, the run is not refused'),
    'S': ('(s) One decision line, the only one citing its published candidate, is as its baseline record but carries `matchPath`',
          'S4, exactly [`X-4`, `X-7`, `X-9`] while DRAFT and [`X-4`, `X-7`] once accepted'),
    'S1C': ('**Failure inputs closed (S1, record 105):**',
          'the listing is exactly [`X-1`, `X-9`] while this file is DRAFT, and exactly [`X-1`] once it is accepted'),
    'W': ('(w) As (v), but the line names the researcher first',
          'exactly [`X-7`, `X-9`] while DRAFT and [`X-7`] once accepted'),
    'W2': ('(w″) One decision line, the only one citing its published candidate, is as its baseline record but with a null `candidateId`',
          'exactly [`X-4`, `X-7`, `X-9`] while DRAFT and [`X-4`, `X-7`] once accepted'),
    'Y': ('(y) The run is as the baseline and as X1',
          'while DRAFT X-9 holds, X-15 is not evaluated, and the listing is exactly [`X-9`]; once accepted, X-15 holds and X-10 is not evaluated: exactly [`X-15`]'),
}
LISTING_BASIS = {
    ('x1-failure-a-accepted', 's11 X-1 failure input (A) :414 (A3)', '(A) candidate run C and decision runs R1 and R2,'): ('S1C', None),
    ('x1-failure-b-accepted', 's11 X-1 failure input (B) :414 (A3)', "(B) as (A), but R2 decides only half of C's publ"): ('S1C', None),
    ('x1-failure-c-accepted', 's11 X-1 failure input (C) :414 (A3)', '(C) R1 and R2 whose completions record different'): ('S1C', None),
    ('r133-d-prime', "s11 failure input (d') :541", "As (d) with `dW1`'s `year` null: the line's `yea"): ('D', 'As (d)'),
    ('r133-e-symlink', 's11 failure input (e) :541 (A7)', 'but a listed file is absent, so R is unbound: S2'): ('E', 'the same listing'),
    ('rc23-hash-written-form', 's11 failure input (j) record 170 (upper-case hex, candidate entry)', 'as 64 lowercase hex with no prefix, or with uppe'): ('J', None),
    ('r170-k-segment-fifo', 's11 failure input (k) record 170', 'its relative read reports it as such, it is not '): ('J', 'the listing of (j)'),
    ('r170-k-segment-regular', 's11 failure input (k) record 170', 'its relative read reports it as such, it is not '): ('J', 'the listing of (j)'),
    ('r170-k-segment-other', 's11 failure input (k) record 170', 'its relative read reports it as such, it is not '): ('J', 'the listing of (j)'),
    ('r170-l-open-fails', 's11 failure input (l) record 170', 'the completion does not read strictly (no failed'): ('J', 'the listing of (j)'),
    ('r170-l-second-read-fails', 's11 failure input (l) record 170', 'the completion does not read strictly (no failed'): ('J', 'the listing of (j)'),
    ('r170-l-second-read-differs', 's11 failure input (l) record 170', 'the completion does not read strictly (no failed'): ('J', 'the listing of (j)'),
    ('r170-l-channel-read-fails', 's11 failure input (l) record 170', 'the completion does not read strictly (no failed'): ('J', 'the listing of (j)'),
    ('r170-l-segment-open-fails', 's11 failure input (l) record 170', 'the completion does not read strictly (no failed'): ('J', 'the listing of (j)'),
    ('r170-m-rundir-no-open', 's11 failure input (m) record 170', "The decision entry's completion is present and l"): ('J', 'the listing of (j)'),
    ('r170-m-rundir-not-secure', 's11 failure input (m) record 170', "The decision entry's completion is present and l"): ('J', 'the listing of (j)'),
    ('r204-q-symlink-outside', 's11 failure input (q) record 204 (A14 RC-59)', "the completion's name in it is a FIFO with no wr"): ('Q', None),
    ('r204-q-fifo-with-p2', 's11 failure input (q) record 204 (A14 RC-59)', "the completion's name in it is a FIFO with no wr"): ('Q', None),
    ('r204-q-symlink-with-p2', 's11 failure input (q) record 204 (A14 RC-59)', "the completion's name in it is a FIFO with no wr"): ('Q', None),
    ('r204-q-prime-absent', 's11 failure input (q′) record 204 (A14 RC-59)', "(q′) No file of the completion's name is in the "): ('Q', 'the listing of (q)'),
    ('r204-q-prime-rundir-no-open-no-completion', 's11 failure input (q′) record 204 (A14 RC-59)', "(q′) No file of the completion's name is in the "): ('Q', 'the listing of (q)'),
    ('r204-q-prime-rundir-not-secure-no-completion', 's11 failure input (q′) record 204 (A14 RC-59)', "(q′) No file of the completion's name is in the "): ('Q', 'the listing of (q)'),
    ('r204-q-prime-rundir-no-open-fifo', 's11 failure input (q′) record 204 (A14 RC-59)', "(q′) No file of the completion's name is in the "): ('Q', 'the listing of (q)'),
    ('r204-q-control-regular', 's11 baseline item (2) (A14: present by the completion read)', 'the completion is a regular file directly in tha'): ('BASE', None),
    ('r204-r-not-normalized-orcid-string', 's11 failure input (r) record 204; s7.1 (A14 RC-61)', 'once accepted no rule holds, the run is not refu'): ('R', None),
    ('r204-r-not-normalized-orcid-fraction', 's11 failure input (r) record 204; s7.1 (A14 RC-61)', 'once accepted no rule holds, the run is not refu'): ('R', None),
    ('r204-r-not-normalized-orcid-exponent', 's11 failure input (r) record 204; s7.1 (A14 RC-61)', 'once accepted no rule holds, the run is not refu'): ('R', None),
    ('r204-r-not-normalized-orcid-sign', 's11 failure input (r) record 204; s7.1 (A14 RC-61)', 'once accepted no rule holds, the run is not refu'): ('R', None),
    ('r204-r-not-normalized-orcid-leading-zero', 's11 failure input (r) record 204; s7.1 (A14 RC-61)', 'once accepted no rule holds, the run is not refu'): ('R', None),
    ('r204-r-not-normalized-orcid-null', 's11 failure input (r) record 204; s7.1 (A14 RC-61)', 'once accepted no rule holds, the run is not refu'): ('R', None),
    ('r204-r-not-normalized-openalex-author-string', 's11 failure input (r) record 204; s7.1 (A14 RC-61)', 'once accepted no rule holds, the run is not refu'): ('R', None),
    ('r204-r-not-normalized-openalex-author-fraction', 's11 failure input (r) record 204; s7.1 (A14 RC-61)', 'once accepted no rule holds, the run is not refu'): ('R', None),
    ('r204-r-not-normalized-openalex-author-sign', 's11 failure input (r) record 204; s7.1 (A14 RC-61)', 'once accepted no rule holds, the run is not refu'): ('R', None),
    ('r204-r-partners-with-withheld-string', 's11 failure input (r) record 204; s7.1 (A14 RC-61)', 'once accepted no rule holds, the run is not refu'): ('R', None),
    ('r204-r-partners-with-withheld-fraction', 's11 failure input (r) record 204; s7.1 (A14 RC-61)', 'once accepted no rule holds, the run is not refu'): ('R', None),
    ('r204-r-partners-with-withheld-sign', 's11 failure input (r) record 204; s7.1 (A14 RC-61)', 'once accepted no rule holds, the run is not refu'): ('R', None),
    ('r204-u-md1-prefix', 's11 failure input (u) record 204 (A14 RC-64)', 'it does not validate as `MatchDecisionV2Id` (§9,'): ('S', 'the listing of (s)'),
    ('r204-u-upper-hex', 's11 failure input (u) record 204 (A14 RC-64)', 'it does not validate as `MatchDecisionV2Id` (§9,'): ('S', 'the listing of (s)'),
    ('r204-u-hex-31', 's11 failure input (u) record 204 (A14 RC-64)', 'it does not validate as `MatchDecisionV2Id` (§9,'): ('S', 'the listing of (s)'),
    ('r204-u-hex-33', 's11 failure input (u) record 204 (A14 RC-64)', 'it does not validate as `MatchDecisionV2Id` (§9,'): ('S', 'the listing of (s)'),
    ('r204-u-prefix-upper', 's11 failure input (u) record 204 (A14 RC-64)', 'it does not validate as `MatchDecisionV2Id` (§9,'): ('S', 'the listing of (s)'),
    ('r204-u-non-hex', 's11 failure input (u) record 204 (A14 RC-64)', 'it does not validate as `MatchDecisionV2Id` (§9,'): ('S', 'the listing of (s)'),
    ('r204-u-trailing-space', 's11 failure input (u) record 204 (A14 RC-64)', 'it does not validate as `MatchDecisionV2Id` (§9,'): ('S', 'the listing of (s)'),
    ('r204-u-bare-hex', 's11 failure input (u) record 204 (A14 RC-64)', 'it does not validate as `MatchDecisionV2Id` (§9,'): ('S', 'the listing of (s)'),
    ('r204-u-empty', 's11 failure input (u) record 204 (A14 RC-64)', 'it does not validate as `MatchDecisionV2Id` (§9,'): ('S', 'the listing of (s)'),
    ('r204-u-control-other-valid-id', 's11 (w‴) record 226 (A15 RC-70; this A14 control now meets (w‴))', 'is as its baseline record but its `decisionId` i'): ('W2', 'the listing of (w″)'),
    ('r226-w-prime', 's11 failure input (w-prime) record 226 (A15 RC-69)', 'The further line is instead a MENTION_MENTION li'): ('W', 'the listing of (w)'),
    ('r226-w-tprime', 's11 failure input (w-triple-prime) record 226 (A15 RC-70)', 'the listing of (w″) (A14: not refused once accep'): ('W2', 'the listing of (w″)'),
    ('r226-x-pair-cited', 's11 failure input (x) record 226 (A15 RC-68)', 'or a MENTION_RESEARCHER line with a non-null `ma'): ('W', 'the listing of (w)'),
    ('r226-x-pair-anchor-obs', 's11 failure input (x) record 226 (A15 RC-68)', 'or a MENTION_RESEARCHER line with a non-null `ma'): ('W', 'the listing of (w)'),
    ('r226-x-pair-anchor-group', 's11 failure input (x) record 226 (A15 RC-68)', 'or a MENTION_RESEARCHER line with a non-null `ma'): ('W', 'the listing of (w)'),
    ('r226-x-mr-matchpath-probabilistic', 's11 failure input (x) record 226 (A15 RC-68)', 'or a MENTION_RESEARCHER line with a non-null `ma'): ('W', 'the listing of (w)'),
    ('r226-x-mr-matchpath-llm-adjudicated', 's11 failure input (x) record 226 (A15 RC-68)', 'or a MENTION_RESEARCHER line with a non-null `ma'): ('W', 'the listing of (w)'),
    ('r226-x-mr-candidate', 's11 failure input (x) record 226 (A15 RC-68)', 'or a MENTION_RESEARCHER line with a non-null `ma'): ('W', 'the listing of (w)'),
    ('r226-y', 's11 failure input (y) record 226 (A15 RC-75)', 'once accepted, X-15 holds and X-10 is not evalua'): ('Y', None),
    ('r226-y-case-punct', 's11 failure input (y) record 226 (A15 RC-75)', 'once accepted, X-15 holds and X-10 is not evalua'): ('Y', None),
    ('r226-y-name-variant', 's11 failure input (y) record 226 (A15 RC-75)', 'once accepted, X-15 holds and X-10 is not evalua'): ('Y', None),
    ('r226-aa-nul', 's11 failure input (aa) record 226 (A15 RC-79)', "(aa) The decision entry's completion lists a pat"): ('AA', None),
    ('r226-aa-nul-segment', 's11 failure input (aa) record 226 (A15 RC-79)', "(aa) The decision entry's completion lists a pat"): ('AA', None),
    ('r226-aa-own-name', 's11 failure input (aa) record 226 (A15 RC-79)', "(aa) The decision entry's completion lists a pat"): ('AA', None),
    ('r226-ab-completion', 's11 failure input (ab) record 226 (A15 RC-80)', '(ab) The decision-run gate declares a byte bound'): ('AA', 'the listing of (aa)'),
    ('r226-ab-file', 's11 failure input (ab) record 226 (A15 RC-80)', '(ab) The decision-run gate declares a byte bound'): ('AA', 'the listing of (aa)'),
    ('r240-ac-prime', 's11 failure input (ac-prime) record 240 (A15b RC-117)', 'As record 121 (F1c), with the listed file holdin'): ('AC', 'the listing of (ac)'),
    ('r240-ad-top-comment', 's11 failure input (ad) record 240 (A15b RC-90)', 'or carries `producer` other than `MatchDecisionJ'): ('AC', 'the listing of (ac)'),
    ('r240-ad-identifier-policy-version', 's11 failure input (ad) record 240 (A15b RC-90)', 'or carries `producer` other than `MatchDecisionJ'): ('AC', 'the listing of (ac)'),
    ('r240-ad-no-producer', 's11 failure input (ad) record 240 (A15b RC-90)', 'or carries `producer` other than `MatchDecisionJ'): ('AC', 'the listing of (ac)'),
    ('r240-ad-file-no-bytes', 's11 failure input (ad) record 240 (A15b RC-90)', 'or carries `producer` other than `MatchDecisionJ'): ('AC', 'the listing of (ac)'),
    ('r240-ad-producer-other', 's11 failure input (ad) record 240 (A15b RC-90)', 'or carries `producer` other than `MatchDecisionJ'): ('AC', 'the listing of (ac)'),
    ('r240-af-lone-surrogate', 's11 failure input (af) record 240 (A15b RC-95)', "(af) The decision entry's completion lists a pat"): ('AC', 'the listing of (ac)'),
}
LISTING_CONVERTED = {
    ('s2-consequence', 's2 :62 (A9)', 'C-4 does not fire and no other check fires, the '):
        [],
    ('s8-2-k2000-scope', 's8.2 :393 (A10)', '**a resolution run over k=2000 is refused under '):
        [('listed:X-2', True), ('draftlisted:X-2', True)],
    ('s8-2-two-decision-entries', 's8.2 :393 (A10)', 'X-1 instead when X-1 holds, for example when two'):
        [('listed:X-1', True), ('draftlisted:X-1', True)],
    ('s8-3-candidate-a-scope', 's8.3 :308', '**No decision run exists**, so under this policy'):
        [('listed:X-2', True)],
    ('adv-p1-violation-minted', 'B-4 :37 (A3)', 'is refused (X-13), whether or not its component '):
        [('listed:X-13', True)],
    ('adv-p1-violation-minted', 'B-4 :37 (A3)', 'T-8 stays as a check on minted researchers.'):
        [('listed:X-13', True)],
    ('adv-p1-violation-unanchored', 'B-4 :37 (A2)', 'is refused (X-13), whether or not its component '):
        [('listed:X-13', True)],
    ('x13-dblp-dblp-accepted-blocked', 'B-4 :37 (A2)', 'is refused (X-13), whether or not its component '):
        [('listed:X-13', True)],
    ('x13-dblp-dblp-accepted-minted', 's11 X-13 :412', '| X-13 | A MENTION–MENTION decision record, of a'):
        [('listed:X-13', True)],
    ('x13-dblp-dblp-rejected', 's11 X-13 :412', 'decision record, of any outcome'):
        [('listed:X-13', True)],
    ('x13-dblp-dblp-unresolved', 's11 X-13 :412', 'decision record, of any outcome'):
        [('listed:X-13', True)],
    ('x13-dblp-dblp-conflict', 's11 X-13 :412', 'decision record, of any outcome'):
        [('listed:X-13', True)],
    ('x13-openalex-openalex-accepted', 's11 X-13 :412', 'DBLP–DBLP or OpenAlex–OpenAlex'):
        [('listed:X-13', True)],
    ('x13-openalex-openalex-rejected', 's11 X-13 :412', 'DBLP–DBLP or OpenAlex–OpenAlex'):
        [('listed:X-13', True)],
    ('x13-work-work-not-refused', 's11 X-13 :412', '| X-13 | A MENTION–MENTION decision record'):
        [('listed:X-13', False)],
    ('x13-with-other-refusals', 's11 refusal listing :511', 'names every rule of this table that is evaluated'):
        [('listed:X-9', True), ('listed:X-11', True), ('listed:X-13', True)],
    ('x13-with-other-refusals', 's0 Refuse :29 (A3)', 'names every rule that the refusal listing of §11'):
        [('listed:X-9', True), ('listed:X-11', True), ('listed:X-13', True)],
    ('x13-duplicate-records', 's11 refusal listing :511', 'as distinct IDs'):
        [('listed:X-13', True)],
    ('refuse-x2-zero-decision-runs', 's11 refusal listing :511', 'X-1 means two or more decision-slot entries or d'):
        [('listed:X-2', True), ('listed:X-1', False)],
    ('refuse-x1-two-decision-runs', 's11 refusal listing :511', 'X-1 means two or more decision-slot entries or d'):
        [('listed:X-1', True)],
    ('s8-3-candidate-a-scope', 's11 evaluation scope S2 :518', '| S2 | X-1 does not hold, and at least one of th'):
        [('listed:X-2', True), ('listed:X-3', False), ('listed:X-4', False), ('listed:X-5', False), ('listed:X-7', False), ('listed:X-8', False), ('listed:X-10', False), ('listed:X-11', False), ('listed:X-12', False), ('listed:X-13', False), ('listed:X-14', False), ('listed:X-15', False)],
    ('x13-same-source-candidate-no-decision', 's11 X-4 :500', '| X-4 | A published candidate of the bound candi'):
        [('listed:X-4', True)],
    ('adv-p1-violation-minted', 's11 Per record :545', 'X-15 and X-10 are decided only after computation'):
        [('listed:X-10', False), ('listed:X-15', False)],
    ('adv-not-recorded-sides-mention', 's11 Per record :545', 'X-15 and X-10 are decided only after computation'):
        [('listed:X-10', True)],
    ('x1-scope-only-x1', 's11 evaluation scope S1 :517 (A4)', '| S1 | X-1 holds. Nothing is bound (B-2 item 1) '):
        [('listed:X-1', True)],
    ('x1-scope-only-x1', 's11 evaluation scope S1 :517 (A4)', "X-9: the run configuration, and this file's SHA-"):
        [('listed:X-2', False), ('listed:X-3', False), ('listed:X-4', False), ('listed:X-5', False), ('listed:X-7', False), ('listed:X-8', False), ('listed:X-10', False), ('listed:X-11', False), ('listed:X-12', False), ('listed:X-13', False), ('listed:X-14', False), ('listed:X-15', False)],
    ('x1-scope-with-x6-x9', 's11 evaluation scope S1 :517 (A4)', 'X-6: the presented inputs against the five slots'):
        [('listed:X-1', True), ('listed:X-6', True), ('listed:X-9', True)],
    ('x1-scope-two-policy-versions', 's11 X-1 :497 (A5)', 'or the versions X-1 reads (§2.2) together name t'):
        [('listed:X-1', True)],
    ('adv-e5c-config-and-decision', 's11 Per record (A15 RC-69)', 'a line of that declared kind that fails §3.1 (fo'):
        [('listed:X-7', True)],
    ('rc5-one-record-three-rules', 's11 Per record :545', 'In S4, X-3, X-5, X-11, X-12, X-13 and X-14 are e'):
        [('listed:X-3', True), ('listed:X-11', True), ('listed:X-13', True)],
    ('rc6-researcher-endpoint-reversed', 's11 Per record :545 (A4 RC-20)', 'X-11 applies to pair records (declared kind MENT'):
        [('listed:X-11', False)],
    ('rc6-researcher-endpoint-reversed', 's3.1 table, s11 (w) (A15 RC-69)', 'Fixed by type: the mention is `leftId` and the r'):
        [],
    ('rc6-work-work-reversed', 's11 X-11 :507 (A4 RC-20)', '| X-11 | A pair decision record, that is a recor'):
        [('listed:X-11', True)],
    ('x13-unknown-endpoint', 's11 Per record :545', 'X-13 holds only when both endpoints are mention '):
        [('listed:X-5', True), ('listed:X-13', False)],
    ('x13-unknown-endpoint-unpublished', 's11 Per record :545', 'a record with an endpoint outside B-3 raises X-5'):
        [('listed:X-5', True), ('listed:X-13', False)],
    ('x13-work-work-not-refused', 's11 Per record :545 (A4 NIT 4)', 'A same-source WORK–WORK record is not refused by'):
        [('listed:X-13', False)],
    ('rc8-work-work-openalex-not-refused', 's11 Per record :545', 'D-2 never reads a WORK–WORK record for clusterin'):
        [('listed:X-13', False)],
    ('rc8-work-work-openalex-not-refused', 'B-4 :37 (A3)', 'WORK–WORK records are outside this enforcement, '):
        [('listed:X-13', False)],
    ('x7', 's10 X7 :464 (A9)', 'split copied from its J06 counter, which is 1 (§'):
        [],
    ('r129-a-absolute', 's2.2 DL(e) :94', 'a Dc(e) that lists a path with an empty, `.` or '):
        [],
    ('rc44-rundir-through-link', 's2.1 mechanism (i) :84 (A12)', 'so a symbolic link at or above the run directory'):
        [],
    ('assumption-a13-x2-mismatch-with-x13', 's11 evaluation scope S2 :518 (A4)', '| S2 | X-1 does not hold, and at least one of th'):
        [('listed:X-2', True), ('draftlisted:X-2', True), ('listed:X-1', False)],
    ('refuse-x2-identifier-rejects', 's11 evaluation scope S3 :519 (A4)', '| S3 | All five runs are bound, and the bound id'):
        [('listed:X-2', True)],
    ('rc11-s3-rejected-with-x13', 's11 evaluation scope S3 :519 (A4)', 'it abstains as S2 does'):
        [('listed:X-2', True), ('draftlisted:X-2', True), ('listed:X-13', False)],
    ('r170-i-exponent-e0', 's2.2 Numeric forms (1)', 'a fraction (`1024.0`), an exponent (`1.024e3`, `'):
        [('listed:X-9', True), ('draftlisted:X-9', True)],
    ('r170-i-fraction-s1', 's2.2 Numeric forms (1) (every binding state)', 'is not that token, and X-9 holds, in every bindi'):
        [('listed:X-9', True), ('draftlisted:X-9', True)],
    ('r170-i-fraction-s2', 's2.2 Numeric forms (1) (every binding state)', 'is not that token, and X-9 holds, in every bindi'):
        [('listed:X-9', True), ('draftlisted:X-9', True)],
    ('r170-j-cc-upper', 's2.1 Hash forms (Cc)', 'a recorded value in Cc is read by `openCandidate'):
        [('listed:X-2', True)],
    ('r170-j-s1-two-entries', 's2.1 Hash forms (S1)', "Either way X-2's condition holds: S2, with X-2 l"):
        [('listed:X-1', True)],
    ('rc44-state-open-fails', 's2.1 classification table (A13 RC-53)', '| (iii) File, open | Fails (any exception, inclu'):
        [],
    ('rc44-state-segment-open-fails', 's2.1 classification table (A13 RC-53)', '| (ii) Segment, open | Fails (any exception, inc'):
        [],
    ('rc44-state-segment-symlink', 's2.1 classification table (A13 RC-53)', '| (ii) Segment, relative read | Fails with `NoSu'):
        [],
    ('rc44-state-channel-read-fails', 's2.1 classification table (A13 RC-53)', '| (v) Channel read | Fails (any exception) befor'):
        [],
    ('rc44-state-second-read-missing', 's2.1 classification table (A13 RC-53)', '| (iii) File, second read | Fails (any exception'):
        [],
    ('x14-work-work-llm', 's11 X-14 (every kind)', 'It applies to decision records of both pair kind'):
        [('listed:X-14', True)],
    ('x14-matchpath-missing', 's9 #6 (A13)', 'a required member of every pair record (MENTION_'):
        [('listed:X-7', True)],
    ('r96-g', '(g) invariants', 'T-3 1 = 1+0+0; T-4 23 = 12+11 = `SIDES_MENTION`;'):
        [],
    ('r204-q-prime-rundir-no-open-no-completion', 's11 record 204 closing note (A14)', 'A decision-slot entry whose run directory does n'):
        [('listed:X-1', False)],
    ('r204-q-prime-absent', 's2.1 classification table (c) (A14 RC-59)', '| (c) Completion, first read | Fails with `NoSuc'):
        [],
    ('r204-q-symlink', 's2.1 classification table (c) (A14 RC-59)', '| (c) Completion, first read | Fails with any ot'):
        [],
    ('r204-r-control-digits', "s7.1 'Header-only counter in another form' (A14 RC-61)", 'A header-only counter is copied only when it is '):
        [],
    ('r204-s-not-only-line', "s11 'Per record' (a line that is not a record raises X-7 only)", 'A line that does not decode under its record con'):
        [('listed:X-7', True)],
    ('x5-refused-reversed', 's11 record 204 (A14 RC-65: a reversed pair still decodes)', 'A reversed pair record still decodes and raises '):
        [('listed:X-11', True)],
    ('r240-ae-escaped-matchpath', 's9 #6 (A15 RC-81)', 'a line that spells a valid value with JSON escap'):
        [('listed:X-7', True)],
    ('r240-acc-other-revision', 's11 X-9 (A15b RC-115)', "the SHA-256 of P (this file's exact bytes, the v"):
        [('listed:X-9', True), ('draftlisted:X-9', True)],
}
LISTING_RECITED = [
    S('s2-consequence', POLICY, "s11 example rule item 3 :712 (order 432 re-citation)",
      "While this file is DRAFT, X-9 holds in every binding state, so every example's run is "
      "refused, writes nothing and computes nothing; with no other change that refuses it, "
      "its listing is exactly [`X-9`].", [("draft", ["X-9"])]),
    S('s2-consequence', POLICY, "s11 'Every example that states no refusal' :718 (order 432 "
      "re-citation)", "Every example that states no refusal is, once accepted, not refused",
      [("refusals", [])]),
    S('x7', POLICY, "s11 example rule item 3 :712 (order 432 re-citation)",
      "While this file is DRAFT, X-9 holds in every binding state, so every example's run is "
      "refused, writes nothing and computes nothing; with no other change that refuses it, "
      "its listing is exactly [`X-9`].", [("draft", ["X-9"])]),
    S('x7', POLICY, "s11 'Every example that states no refusal' :718 (order 432 "
      "re-citation)", "Every example that states no refusal is, once accepted, not refused",
      [("refusals", [])]),
]


def _audit_listings(stated):
    """Apply LISTING_CONVERTED; every key of both tables must match exactly one entry."""
    keys = [(s["vector"], s["ref"], s["quote"][:48]) for s in stated]
    for k in list(LISTING_BASIS) + list(LISTING_CONVERTED):
        if keys.count(k) != 1:
            raise AssertionError("listing audit key matches %d entries: %r" % (keys.count(k), k))
    out = []
    for s, k in zip(stated, keys):
        if k in LISTING_CONVERTED:
            s = dict(s)
            s["items"] = [(p, v) for p, v in s["items"] if p.split(":")[0] not in
                          ("refusals", "draft")] + list(LISTING_CONVERTED[k])
        out.append(s)
    return out + LISTING_RECITED


STATED = _audit_listings(STATED)


# Expected outcomes the reference must produce for the adversarial vectors (derived from rules;
# not policy numbers).
ADVERSARIAL = [
    ("x4-contrast-one-anchor", [("researchers", "1"), ("row:ALL:componentsMinted", "1"),
                                ("row:ALL:componentsUnanchored", "1")]),
    ("x9-contrast-empty", [("blocking:d91", None)]),
    ("adv-c8-same-and-empty", [("researchers", "1"), ("blocking:d93", None)]),
    ("adv-c8-exact-bytes", [("reasons:d91", C8), ("itemfact:d91:C-8", ["homonymSuffix", "2"])]),
    ("adv-c8-openalex-suffix-ignored", [("researchers", "1"), ("blocking:o91", None)]),
    ("adv-c7-two-components-and-blocked-third",
     [("itemfact:d1:C-7", [["openalex-author", ["{d2,o2}"]]]), ("itemfacts:d3", ["C-4"]),
      ("reasons:o3", C4)]),
    ("adv-two-observations-same-value",
     [("obs:d1", sorted(["o1/openalex-author/A1", "o1/openalex-author/A1"])),
      ("group:d1", None), ("researchers", "2")]),
    ("adv-not-recorded-header-only",
     [("header:NOT_NORMALIZED_ORCID", NR), ("header:NOT_NORMALIZED_OPENALEX_AUTHOR", NR),
      ("header:PARTNERS_WITH_WITHHELD", NR), ("refusals", []), ("researchers", "1")]),
    ("adv-not-recorded-sides-mention", [("refusals", ["X-10"]), ("failed", ["T-4"])]),
    ("adv-not-recorded-j06", [("refusals", ["X-10"]), ("failed", ["T-3"])]),
    ("adv-sides-mention-mismatch", [("refusals", ["X-10"]), ("failed", ["T-4"])]),
    ("adv-j06-split-moved", [("refusals", []),
                             ("rowsub:ALL:mentionsUncoveredByReason:OVER_CAP", "1"),
                             ("rowsub:ALL:mentionsUncoveredByReason:NO_CROSS_SOURCE_PARTNER",
                              "0")]),
    ("adv-j06-mismatch", [("refusals", ["X-10"]), ("failed", ["T-3"])]),
    ("adv-dup-disagree-with-repeat",
     [("reasons:d1", ["DUPLICATE_DISAGREES"]), ("row:ALL:duplicateDecisionsDisagreeing", "1"),
      ("row:ALL:duplicateDecisionsCollapsed", "0")]),
    ("adv-dup-both-conflict-origins",
     [("reasons:d1", ["DUPLICATE_DISAGREES", "PAIR_CONFLICT"]), ("reasons:o1", ["PAIR_CONFLICT"]),
      ("reasons:o2", ["DUPLICATE_DISAGREES"]), ("row:ALL:duplicateDecisionsCollapsed", "1"),
      ("row:ALL:duplicateDecisionsDisagreeing", "1"),
      ("rowsub:ALL:mentionsConflictByReason:PAIR_CONFLICT", "2")]),
    ("adv-dup-disagree-inside-component",
     [("reasons:d1", ["COMPONENT_CONTRADICTION(C-2)"]), ("itemfact:d1:C-2", "2"),
      ("itemaccepted:d1", "3")]),
    ("adv-oversize-1025", [("row:ALL:mentionsConflict", "1025"),
                           ("rowsub:ALL:mentionsConflictByCheck:C-6", "1025"),
                           ("row:ALL:componentsBlocked", "1"), ("items", "1")]),
    ("adv-oversize-1024", [("row:ALL:mentionsMapped", "1024"),
                           ("row:ALL:clusterSizeHistogram", [["1024", "1"]]),
                           ("row:ALL:maxClusterSize", "1024")]),
    ("adv-oversize-small-bound", [("refusals", ["X-9"])]),
    ("adv-e5c-config", [("refusals", ["X-9"])]),
    ("adv-e5c-config-and-decision", [("refusals", ["X-7", "X-9"])]),
    ("refuse-x1-two-decision-runs", [("refusals", ["X-1"])]),
    ("refuse-x1-two-policy-versions", [("refusals", ["X-1"])]),
    ("refuse-x2-identifier-rejects", [("refusals", ["X-2"])]),
    ("refuse-x2-binding-mismatch", [("refusals", ["X-2"])]),
    ("refuse-x6-forbidden-input", [("refusals", ["X-6"])]),
    ("refuse-x8-mixed-classes", [("refusals", ["X-8"])]),
    ("refuse-x9-draft", [("refusals", ["X-9"])]),
    ("refuse-x9-max-members-1025", [("refusals", ["X-9"])]),
    ("refuse-x3-uncited-pair", [("refusals", ["X-3"])]),
    ("refuse-x4-missing-decision", [("refusals", ["X-4"])]),
    ("refuse-x5-unknown-subject", [("refusals", ["X-5"])]),
    ("refuse-x7-shared-slot", [("refusals", ["X-7"])]),
    ("adv-p1-violation-minted", [("refusals", ["X-13"]), ("failed", [])]),
    ("adv-p1-violation-unanchored", [("refusals", ["X-13"])]),
    ("x13-unknown-endpoint", [("refusals", ["X-5"])]),
    ("x13-dblp-dblp-accepted-minted", [("failed", [])]),
    ("adv-internal-unresolved", [("researchers", "1"),
                                 ("row:ALL:componentsWithInternalUnresolved", "1")]),
    ("adv-conflict-outside-component", [("class:d1", "MAPPED"),
                                        ("reasons:o2", ["PAIR_CONFLICT"])]),
    ("adv-work-decision-ignored", [("eff", "2"), ("cands", "2"), ("researchers", "1"),
                                   ("failed", [])]),
    ("adv-display-name-tie", [("display", [("Ann A", ["Zed B"])])]),
    ("adv-c1-and-c3", [("reasons:d1", ["COMPONENT_CONTRADICTION(C-1)",
                                       "COMPONENT_CONTRADICTION(C-3)"]),
                       ("blocking:o2", ["C-1", "C-3"])]),
    ("adv-c4-blocks-anchored", [("reasons:d11", C4), ("researchers", "0")]),
    # A3 pass, as changed by A4 (RC-16: a single provenance entry of another sourceType is X-7)
    ("rc3-provenance-decoy-x1", [("refusals", ["X-7"]), ("state", "S4")]),
    ("rc3-provenance-decoy-same-source", [("refusals", ["X-7", "X-13"])]),
    ("rc3-provenance-decoy-cross-source", [("refusals", ["X-7"])]),
    ("x1-scope-two-policy-versions", [("refusals", ["X-1", "X-6"]), ("state", "S1")]),
    ("assumption-a13-x2-mismatch-with-x13", [("refusals", ["X-2"]), ("state", "S2")]),
    # A4-A12 adversarial inputs (derived from the rules; the text states no result for them)
    ("rc9-two-j01-entries-one-run", [("refusals", ["X-2"]), ("state", "S2")]),
    ("rc9-dc-role-member-absent", [("refusals", ["X-2"]), ("state", "S2")]),
    ("rc9-cc-role-entry-absent", [("refusals", ["X-2"]), ("state", "S2")]),
    ("rc23-identifier-policy-not-compared",
     [("refusals", []), ("headerrun:identifier:policyLabel", "synthetic-identifier-other")]),
    # A13 RC-55: upper-case hex is no longer accepted (was [] S4 under A12, assumption A-19)
    ("rc23-hash-written-form", [("refusals", ["X-2"]), ("state", "S2")]),
    ("rc12-two-entries-one-run", [("refusals", ["X-1"]), ("state", "S1")]),
    ("rc12-dc-names-p2-records-p1", [("refusals", ["X-1"]), ("state", "S1")]),
    ("rc22-dc-other-runid", [("refusals", ["X-2"]), ("state", "S2")]),
    ("rc22-dc-other-snapshot", [("refusals", ["X-2"]), ("state", "S2")]),
    ("rc22-dc-absent", [("refusals", ["X-2"]), ("state", "S2")]),
    ("rc22-listed-file-absent", [("refusals", ["X-2"]), ("state", "S2")]),
    ("rc22-listed-sha-mismatch", [("refusals", ["X-2"]), ("state", "S2")]),
    ("rc13-candidate-id-mismatch", [("refusals", ["X-3"])]),
    ("rc15-crossref-j02-in-slot", [("refusals", ["X-2"]), ("state", "S2")]),
    ("rc16-slot-shared-across-runs", [("refusals", ["X-7"])]),
    ("rc19-mention-in-both-runs", [("refusals", ["X-7"])]),
    ("rc17-two-real-classes", [("refusals", []), ("header:evidenceClass", "REAL_SAMPLE_DERIVED")]),
    ("rc30-decision-class-real", [("refusals", ["X-8"])]),
    ("rc18-options-repeated", [("refusals", ["X-9"])]),
    ("rc18-options-missing-one", [("refusals", ["X-9"])]),
    ("rc18-max-members-string", [("refusals", ["X-9"])]),
    ("rc24-two-labels-j01", [("refusals", ["X-2"]), ("state", "S2")]),
    ("rc24-label-not-accepted", [("refusals", ["X-2"]), ("state", "S2")]),
    ("rc24-undecodable-line-other-label", [("refusals", ["X-7"]), ("state", "S4")]),
    ("rc26-noncanonical-p2-not-x1", [("refusals", ["X-7"]), ("state", "S4")]),
    ("rc26-invalid-utf8-line", [("refusals", ["X-7"])]),
    ("rc26-blank-line", [("refusals", ["X-7"])]),
    ("rc26-no-final-lf", [("refusals", []), ("rid:d11", "scr1(A1101)")]),
    ("rc29-undecodable-observation", [("refusals", ["X-7"])]),
    ("rc29-undecodable-group", [("refusals", ["X-7"])]),
    ("rc31-unread-members", [("refusals", []), ("rid:d11", "scr1(A1101)")]),
    ("rc42-hardlink-plus-p2", [("refusals", ["X-2"]), ("state", "S2")]),
    ("rc44-rundir-no-open", [("refusals", ["X-2"]), ("state", "S2")]),
    ("rc44-rundir-not-secure", [("refusals", ["X-2"]), ("state", "S2")]),
    # A13 (record 176) adversarial inputs, derived from the rules
    ("r96-g", [("items", "5"), ("splititems", "1"), ("row:ALL:orcidsSplitAcrossResearchers", "1")]),
    ("r96-f", [("splititems", "1"), ("splititem:0:rids", ["scr1(A10)", "scr1(A9)"]),
               ("splititem:0:obs", ["d10/orcid", "d9/orcid"])]),
    ("r170-h-prime-unresolved", [("class:d11", "UNRESOLVED"),
                                 ("reasons:o11", ["DECISION_UNRESOLVED"])]),
    ("r170-h-prime-rejected", [("class:d11", "COVERED_ALL_REJECTED")]),
    ("x14-conflict-llm", [("refusals", []), ("reasons:d11", ["PAIR_CONFLICT"])]),
    ("x14-accepted-other-paths", [("refusals", []), ("researchers", "2")]),
    ("x14-author-mention-researcher-llm", [("refusals", ["X-7"])]),
    ("x14-per-record-with-x11-x13", [("refusals", ["X-11", "X-13", "X-14"])]),
    ("x14-collision-with-llm", [("refusals", ["X-12", "X-14"])]),
    ("x14-not-evaluated-s2", [("refusals", ["X-2"]), ("state", "S2")]),
    ("x14-not-evaluated-s1", [("refusals", ["X-1"]), ("state", "S1")]),
    ("r170-j-upper-with-p2", [("refusals", ["X-2"]), ("state", "S2")]),
    ("r170-m-rundir-secure", [("refusals", []), ("state", "S4"), ("class:d71", "UNCOVERED")]),
    ("num-sides-mention-fraction", [("refusals", ["X-10"]), ("failed", ["T-4"])]),
    ("num-j06-string", [("refusals", ["X-10"]), ("failed", ["T-3"])]),
    ("num-j06-leading-zero", [("refusals", ["X-10"]), ("failed", ["T-3"])]),
    ("adv-orcid-split-items",
     [("refusals", []), ("researchers", "5"), ("row:ALL:componentsUnanchored", "1"),
      ("row:ALL:orcidsSplitAcrossResearchers", "2"),
      ("row:ALL:componentsWithSingleAssertedOrcid", "6"), ("splititems", "2"),
      ("blockeditems", "0"),
      ("splitall", [[["scr1(A1)", "scr1(A2)", "scr1(A3)"], ["d1/orcid", "d2/orcid", "o3/orcid"]],
                    [["scr1(A5)", "scr1(A6)"], ["d5/orcid", "o6/orcid"]]])]),
] + [("r170-j-" + nm, [("refusals", ["X-2"]), ("state", "S2")])
     for nm in ("candidate-mixed-case", "candidate-prefix-case", "candidate-whitespace",
                "candidate-short", "candidate-not-string")] + [
    ("num-rejected-records-" + nm, [("refusals", ["X-2"]), ("state", "S2")])
    for nm in ("fraction", "string", "minus-zero")] + [("rc9-%s-gate-refuses" % sl, [("refusals", ["X-2"]), ("state", "S2")])
     for sl in ("candidate", "identifier", "j01", "j02")] + [
    ("rc9-candidate-%s-differs" % f, [("refusals", ["X-2"]), ("state", "S2")])
    for f in ("runId", "snapshot", "blockingPolicyVersion", "featureSetVersion", "evidenceClass",
              "completionSha256")] + [
    ("rc9-%s-%s-differs-%s" % (sl, f, side), [("refusals", ["X-2"]), ("state", "S2")])
    for sl in ("identifier", "j01", "j02") for side in ("cc", "dc")
    for f in ("runId", "snapshot", "evidenceClass", "completionSha256")
    + (("policyVersion",) if sl != "identifier" else ())] + [
    ("rc36-path-" + nm, [("refusals", ["X-2"]), ("state", "S2")])
    for nm in ("dot-segment", "dotdot-inside", "trailing-slash", "double-slash", "empty")] + [
    # s2.1: an absent listed file leaves Dc strict, so X-1 reads the P2 file (S1); a file whose
    # status and identity are not determined makes Dc not strict, so nothing is read (S2)
    ("rc44-state-" + st, [("refusals", ["X-1"]), ("state", "S1")]) for st in ABSENT_STATES] + [
    ("rc44-state-" + st, [("refusals", ["X-2"]), ("state", "S2")]) for st in NOT_STRICT_STATES] + [
    # A14 (record 209) adversarial inputs, derived from the rules
    ("r204-q-" + st, [("completion", ["not-strict"])]) for st in COMPLETION_NOT_STRICT] + [
    ("r204-q-fifo-with-p2", [("completion", ["not-strict"]), ("refusals", ["X-2"])]),
    ("r204-q-symlink-with-p2", [("completion", ["not-strict"]), ("refusals", ["X-2"])]),
    ("r204-q-s1-second-entry-fifo", [("completion", ["present", "not-strict"]),
                                     ("refusals", ["X-1"]), ("state", "S1")]),
    ("r204-q-prime-rundir-not-secure-no-completion", [("completion", ["not-strict"])]),
    ("r204-q-prime-rundir-no-open-fifo", [("completion", ["not-strict"])]),
    ("rc22-dc-absent", [("completion", ["absent"]), ("refusals", ["X-2"])]),
    ("rc44-rundir-no-open", [("completion", ["not-strict"])]),
    ("r121-f1b", [("completion", ["present"]), ("refusals", ["X-2"])]),
    ("r204-r-control-digits", [("researchers", "1"), ("rid:d11", "scr1(A1101)")]),
    ("r204-u-control-other-valid-id", [("refusals", ["X-4", "X-7"]), ("researchers", "REFUSED")]),
    ("r204-q-control-regular", [("researchers", "1"), ("rid:d11", "scr1(A1101)")]),
]

# A14 RC-59: rule mutations that change only a completion's result label (absent or not strict),
# never a listing; checked in selftest through evaluate().dcReads.
# (rule, target vector, label of entry 0 under the mutation)
COMPLETION_LABEL_MUTATIONS = [
    ("completion_before_rundir", "r204-q-prime-rundir-no-open-no-completion", "absent"),
    ("completion_before_rundir", "r204-q-prime-rundir-not-secure-no-completion", "absent"),
    ("completion_symlink_absent", "r204-q-symlink", "absent"),
    ("completion_symlink_absent", "r204-q-symlink-outside", "absent"),
]

RULE_MUTATIONS = [
    ("c1", False, "x2"), ("c2", False, "adv-dup-disagree-inside-component"),
    ("c3", False, "x4"), ("c4", False, "x3"), ("c5", False, "r96-c"),
    ("c6", False, "adv-oversize-1025"), ("c6_ge", True, "adv-oversize-1024"),
    ("c7", False, "x8-contrast"), ("c7_all_components", True, "c7-failure-b"),
    ("c7_orcid_in_force", True, "x10"), ("c8", False, "x9"),
    ("c8_compare_empty", True, "x9-contrast-empty"),
    ("c8_read_openalex", True, "adv-c8-openalex-suffix-ignored"),
    ("d4_later_wins", True, "x5"), ("d3_count_repeats", False, "x5"),
    ("rung1_orcid", True, "r96-b"), ("rung3_scc1", True, "x1-no-anchor"),
    ("unresolved_blocks", True, "adv-internal-unresolved"),
    ("group_always_null", True, "x8"), ("obs_first_only", True, "t9-failure-b"),
    # A7 RC-39: the authorship-v1 year
    ("year_null", True, "r133-d"),
    # A13 RC-47: the ORCID split review items
    ("split_items", False, "x10"), ("split_items", False, "r96-g"),
    # A2 pass: s7.3 R4 and R5
    ("hist_per_source", True, "x9-contrast-empty"), ("breakdown_all_only", True, "x1"),
    ("breakdown_omit_zero", True, "x1"),
]

# Refusal-rule mutations (s11, A2): each must change the full derivation (refusals or outputs)
# of its target vector. (rule, value, target, expected refusals of the target under the mutation)
REFUSAL_MUTATIONS = [
    ("x13", False, "x13-dblp-dblp-accepted-minted", []),
    ("x13", False, "adv-p1-violation-minted", ["X-10"]),
    ("x13", False, "adv-p1-violation-unanchored", []),
    ("x13", False, "x13-openalex-openalex-accepted", []),
    ("x13", False, "x13-dblp-dblp-rejected", []),
    ("x13_accepted_only", True, "x13-dblp-dblp-rejected", []),
    ("x13_accepted_only", True, "x13-openalex-openalex-rejected", []),
    ("x13_dblp_only", True, "x13-openalex-openalex-accepted", []),
    ("x13_any_kind", True, "x13-work-work-not-refused", ["X-13"]),
    ("refusal_first_only", True, "x13-with-other-refusals", ["X-9"]),
    ("refusal_lexical_order", True, "x13-with-other-refusals", ["X-11", "X-13", "X-9"]),
    ("x3_skip_on_x5", True, "r226-v", ["X-5"]),
    # A3 (RC-1): with X-1 counted on zero runs, the X-1 scope then drops X-2 (was ["X-1", "X-2"])
    ("x1_zero_runs", True, "refuse-x2-zero-decision-runs", ["X-1"]),
    # A3 RC-1 / A4 RC-11: the S1 evaluation scope. Scope-free, X-2 is listed too (nothing is
    # bound in S1) and the shared md2 IDs of R1 and R2 (different run provenance) raise X-12
    ("x1_scope_all", True, "x1-failure-a-accepted", ["X-1", "X-2", "X-12"]),
    ("x1_scope_all", True, "x1-failure-a-draft", ["X-1", "X-2", "X-9", "X-12"]),
    ("x1_scope_all", True, "x1-failure-b-accepted", ["X-1", "X-2", "X-12"]),
    ("x1_scope_all", True, "x1-failure-b-draft", ["X-1", "X-2", "X-9", "X-12"]),
    ("x1_scope_all", True, "x1-failure-c-accepted", ["X-1", "X-2"]),
    ("x1_scope_all", True, "x1-failure-c-draft", ["X-1", "X-2", "X-9"]),
    ("x1_scope_all", True, "x1-scope-only-x1", ["X-1", "X-2", "X-3", "X-4", "X-5", "X-7", "X-8", "X-11", "X-12", "X-13"]),
    ("x1_scope_reviewer", True, "x1-scope-only-x1", ["X-1", "X-2", "X-5", "X-7", "X-8"]),
    ("x1_scope_reviewer", True, "x1-failure-c-accepted", ["X-1", "X-2"]),
    ("x1_scope_keep", "X-2", "x1-scope-only-x1", ["X-1", "X-2"]),
    ("x1_scope_keep", "X-3", "x1-scope-only-x1", ["X-1", "X-3"]),
    ("x1_scope_keep", "X-4", "x1-scope-only-x1", ["X-1", "X-4"]),
    ("x1_scope_keep", "X-5d", "x1-scope-only-x1", ["X-1", "X-5"]),
    ("x1_scope_keep", "X-5o", "x1-scope-only-x1", ["X-1", "X-5"]),
    ("x1_scope_keep", "X-7s", "x1-scope-only-x1", ["X-1", "X-7"]),
    ("x1_scope_keep", "X-7p", "x1-scope-only-x1", ["X-1", "X-7"]),
    ("x1_scope_keep", "X-8", "x1-scope-only-x1", ["X-1", "X-8"]),
    ("x1_scope_keep", "X-11", "x1-scope-only-x1", ["X-1", "X-11"]),
    ("x1_scope_keep", "X-12", "x1-scope-only-x1", ["X-1", "X-12"]),
    ("x1_scope_keep", "X-13", "x1-scope-only-x1", ["X-1", "X-13"]),
    ("x1_scope_drop", "X-6", "x1-scope-with-x6-x9", ["X-1", "X-9"]),
    ("x1_scope_drop", "X-9", "x1-scope-with-x6-x9", ["X-1", "X-6"]),
    ("x1_scope_drop", "X-9", "x1-failure-a-draft", ["X-1"]),
    ("x1_scope_drop", "X-6", "x1-scope-two-policy-versions", ["X-1"]),
    # A3 RC-3: the source is the run of origin, never provenance.sources; A4 RC-16 also refuses
    # a single entry of another sourceType (X-7), so the A3 behaviour needs both mutations
    ("source_from_provenance", True, "rc3-provenance-decoy-cross-source", ["X-7", "X-13"]),
    ("source_from_provenance", True, "rc3-provenance-decoy-same-source", ["X-7"]),
    ({"source_from_provenance": True, "x7_source_type": False}, None,
     "rc3-provenance-decoy-cross-source", ["X-13"]),
    ({"source_from_provenance": True, "x7_source_type": False}, None,
     "rc3-provenance-decoy-same-source", ["X-10"]),
    # A15: T-14 now checks every membership member, `source` included, so reading the source
    # from provenance.sources is caught on the outputs too (was [] under A14)
    ({"source_from_provenance": True, "x7_source_type": False}, None,
     "rc3-provenance-decoy-x1", ["X-10"]),
    ("x7_source_type", False, "rc3-provenance-decoy-x1", []),
    ("x7_source_type", False, "rc3-provenance-decoy-cross-source", []),
    ("x7_source_type", False, "rc3-provenance-decoy-same-source", ["X-13"]),
    # A3 RC-4: X-7 on provenance.sources entry count
    # 5A-TE-19 (record 421): rc4-provenance-sources-empty and rc4-provenance-sources-two-same no
    # longer show this mutation: without the sources clause their d11 line still does not decode
    # under provenance-v1 (X-7 by the decode clause) and names no mention line (X-5), so the
    # listing does not move; rc4-provenance-sources-two (two distinct entries, decodes) shows it
    ("x7_provenance", False, "rc4-provenance-sources-two", []),
    # A3 RC-5, RC-6, RC-8
    ("refusal_first_only", True, "rc5-one-record-three-rules", ["X-3"]),
    ("x3_skip_on_x5", True, "x13-unknown-endpoint-unpublished", ["X-5"]),
    ("x13_any_kind", True, "rc8-work-work-openalex-not-refused", ["X-13"]),
    # A4-A12: RC-9 .. RC-44 (each expected listing derived from the mutated reading by hand)
    ("slot_first_entry", True, "rc9-two-j01-entries-one-run", []),
    ("s2_evaluate_records", True, "assumption-a13-x2-mismatch-with-x13", ["X-2", "X-13"]),
    ("s2_evaluate_records", True, "rc11-s3-rejected-with-x13", ["X-2", "X-13"]),
    ("x2_in_s1", True, "x1-failure-a-accepted", ["X-1", "X-2"]),
    ("x2_in_s1", True, "x1-failure-c-draft", ["X-1", "X-2", "X-9"]),
    ("x1_distinct_runs", True, "rc12-two-entries-one-run", ["X-2"]),
    ("x1_dc_version_only", True, "r121-f1c", ["X-2"]),
    ("x1_records_only", True, "rc12-dc-names-p2-records-p1", []),
    ("x3_by_candidate_id", True, "rc13-candidate-id-mismatch", ["X-3", "X-4"]),
    ("x5_work_universe_from_mentions", True, "r133-d2-5-absent", ["X-3", "X-7"]),
    ("x5_work_universe_from_mentions", True, "r133-d2-5-undecodable", ["X-3", "X-7"]),
    ("x5_any_works_line", True, "r137-g", ["X-7"]),
    ("x5_any_works_line", True, "r133-d2-5-undecodable", ["X-3", "X-7"]),
    ("x6_forbidden_kind_in_slot", True, "rc15-crossref-j02-in-slot", ["X-2", "X-6"]),
    ("x7_slot_per_run", True, "rc16-slot-shared-across-runs", []),
    ("x7_decision_lines", False, "r121-f3", []),
    ("x7_identifier_lines", False, "rc29-undecodable-observation", []),
    ("x7_identifier_lines", False, "rc29-undecodable-group", []),
    # A13: with X-7's works-per-mention part off, T-12 (no single works line to recompute the
    # year from) now refuses through X-10 (was [] under A12, when no invariant read the year)
    ("x7_works_per_mention", False, "r133-d2-1-equal", ["X-10"]),
    ("x7_works_per_mention", False, "r133-d2-4-absent", ["X-10"]),
    ("x8_any_difference", True, "rc17-two-real-classes", ["X-8"]),
    ("x8_skip_decision", True, "rc30-decision-class-real", []),
    ("x9_set_compare", True, "rc18-options-repeated", []),
    ("x9_int_lenient", True, "rc18-max-members-string", []),
    ("x13_first_origin", True, "rc19-mention-in-both-runs", ["X-7", "X-13"]),
    ("x1_read_tree", True, "r121-f1a", ["X-1"]),
    ("x1_require_sha", True, "r121-f1c", ["X-2"]),
    ("dc_ignore_entry_ids", True, "rc22-dc-other-runid", []),
    ("dc_ignore_entry_ids", True, "rc22-dc-other-snapshot", []),
    ("ignore_listed_sha", True, "rc22-listed-sha-mismatch", []),
    ("absent_ok", True, "rc22-listed-file-absent", []),
    ("absent_ok", True, "r133-e-symlink", []),
    ("compare_identifier_policy", True, "rc23-identifier-policy-not-compared", ["X-2"]),
    ("j_policy_from_manifest", True, "r121-f2", ["X-2"]),
    ("label_include_undecodable", True, "rc24-undecodable-line-other-label", ["X-2"]),
    ("label_any", True, "rc24-label-not-accepted", []),
    ("x1_reads_noncanonical", True, "rc26-noncanonical-p2-not-x1", ["X-1"]),
    ("label_from_cc", True, "r129-c-zero-works-j02", []),
    ("path_rule_off", True, "r129-a-p1", ["X-3"]),
    ("path_rule_off", True, "r129-a-p2", ["X-1"]),
    ({"path_rule_off": True, "identity_off": True}, None, "r129-b-same-sha", []),
    ("follow_links", True, "r133-f-file", []),
    ("follow_links", True, "r133-f-segment", []),
    ("identity_off", True, "r133-e-hardlink", []),
    ("identity_off", True, "rc42-hardlink-plus-p2", ["X-1"]),
    ("insecure_dir_ok", True, "rc44-rundir-no-open", ["X-1"]),
    ("insecure_dir_ok", True, "rc44-rundir-not-secure", ["X-1"]),
    # A13 (record 176): RC-48 X-14, RC-52, RC-53, RC-55, RC-56
    ("open_fail_absent", True, "rc44-state-open-fails", ["X-1"]),
    ("segment_open_fail_absent", True, "rc44-state-segment-open-fails", ["X-1"]),
    ("channel_fail_absent", True, "rc44-state-channel-read-fails", ["X-1"]),
    ("rundir_only_with_files", True, "r170-m-rundir-no-open", []),
    ("rundir_only_with_files", True, "r170-m-rundir-not-secure", []),
    ("hex_case_insensitive", True, "rc23-hash-written-form", []),
    ("hex_case_insensitive", True, "r170-j-listed-upper", []),
    ("hex_case_insensitive", True, "r170-j-role-upper", []),
    ("hex_case_insensitive", True, "r170-j-candidate-mixed-case", []),
    ("hex_case_insensitive", True, "r170-j-cc-upper", []),
    ("hex_case_insensitive", True, "r170-j-upper-with-p2", ["X-1"]),
    ("bare_hex_ok", True, "r170-j-listed-bare", []),
    ("bare_hex_ok", True, "r170-j-candidate-bare", []),
    ("bare_hex_ok", True, "r170-j-role-bare", []),
    ("dc_hash_form_off", True, "r170-j-upper-with-p2", ["X-1"]),
    ("x9_numeric_value", True, "r170-i-fraction", []),
    ("x9_numeric_value", True, "r170-i-exponent", []),
    ("x9_numeric_value", True, "r170-i-exponent-e0", []),
    ("x9_int_lenient", True, "r170-i-string", []),
    ("count_lenient", True, "num-sides-mention-fraction", []),
    ("count_lenient", True, "num-j06-string", []),
    ("count_lenient", True, "num-rejected-records-fraction", []),
    ("count_lenient", True, "num-rejected-records-string", []),
    ("x14", False, "r170-h-accepted-llm", []),
    ("x14", False, "x14-work-work-llm", []),
    ("x14", False, "x14-per-record-with-x11-x13", ["X-11", "X-13"]),
    ("x14_any_outcome", True, "r170-h-prime-unresolved", ["X-14"]),
    ("x14_any_outcome", True, "r170-h-prime-rejected", ["X-14"]),
    ("x14_any_outcome", True, "x14-conflict-llm", ["X-14"]),
    ("x14_mention_only", True, "x14-work-work-llm", []),
    # A15 / A15b (records 228, 243)
    ("dc_extra_member_ok", True, "r240-ad-top-comment", []),
    ("dc_extra_member_ok", True, "r240-ad-file-extra-member", []),
    ("outcome_read_skipped", True, "r240-ac-revocation-failed", []),
    ("outcome_read_skipped", True, "r240-ac-state-fifo", []),
    ("outcome_read_skipped", True, "r240-ac-prime", ["X-1"]),
    ("byte_bound_off", True, "r226-ab-completion", []),
    ("byte_bound_off", True, "r226-ab-file", []),
    ("byte_bound_off", True, "r226-ab-outcome", []),
    ("path_nul_ok", True, "r226-aa-nul", []),
    ("path_own_name_ok", True, "r226-aa-own-name", []),
    ("path_surrogate_ok", True, "r240-af-lone-surrogate", []),
    ("mr_matchpath_any", True, "r226-x-mr-matchpath-probabilistic", ["X-3", "X-5"]),
    ("mr_matchpath_any", True, "r226-x-mr-matchpath-llm-adjudicated", ["X-3", "X-5", "X-14"]),
    ("md2_formula_unchecked", True, "r226-w-tprime", []),
    ("md2_formula_unchecked", True, "r204-u-control-other-valid-id", []),
    ("record_strings_unchecked", True, "r240-ae-snapshot-space", []),
    ("x15", False, "r226-y", []),
    ("x15", False, "r226-y-name-variant", []),
    # A15c / A15d (records 249, 259): D-3, the copy pass, s3.1 lists and CandidateFeature
    ("encoder_refusal_x10", True, "r259-d3-encoder-refuses", ["X-10"]),
    ("encoder_suppresses_x15", True, "r259-d3-x15-and-encoder", []),
    ("copy_trusts_own_dc", True, "r259-copy-dc-subset", []),
    ("copy_trusts_own_dc", True, "r259-copy-dc-rewritten", []),
    ("copy_stop_refuses", True, "r259-copy-file-missing", ["X-2"]),
    ("copy_stop_refuses", True, "r259-copy-completion-changed-unread-member", ["X-2"]),
    ("copy_stop_refuses", True, "r259-copy-outcome-revocation-failed", ["X-2"]),
    ("list_sorted_distinct", True, "r257-list-rules-fired-unsorted", ["X-4", "X-7"]),
    ("list_sorted_distinct", True, "r257-list-rules-fired-repeated", ["X-4", "X-7"]),
    ("list_sorted_distinct", True, "r257-list-reason-codes-unsorted-repeated", ["X-4", "X-7"]),
    ("list_sorted_distinct", True, "r257-list-features-unsorted-repeated", ["X-4", "X-7"]),
    # the (v) line's rulesFired is RUNG2 in its s7.5 order, which is not sorted under UnsignedUtf8
    ("list_sorted_distinct", True, "r226-v", ["X-7"]),
    ("feature_value_any", True, "r257-feature-over-max", []),
    ("feature_value_any", True, "r257-feature-negative", []),
    ("feature_value_any", True, "r257-feature-fraction", []),
    # A14 (record 209): RC-59 completion read, RC-61 header-only counters, RC-63 matchPath,
    # RC-64 MatchDecisionV2Id, RC-65 self-pairs. A blocked run (a FIFO opened) lists nothing.
    ("completion_open_fifo", True, "r204-q-fifo", []),
    ("completion_open_fifo", True, "r204-q-fifo-with-p2", []),
    ("completion_by_path", True, "r204-q-symlink", []),
    ("completion_by_path", True, "r204-q-symlink-outside", []),
    ("completion_by_path", True, "r204-q-symlink-with-p2", ["X-1"]),
    ("completion_by_path", True, "r204-q-second-read-differs", []),
    ("completion_by_path", True, "r204-q-null-filekey", []),
    # A15: T-14 recomputes every header value, so a verbatim copy is now caught (was [])
    ("header_counter_verbatim", True, "r204-r-not-normalized-orcid-string", ["X-10"]),
    ("header_counter_verbatim", True, "r204-r-partners-with-withheld-sign", ["X-10"]),
    ("matchpath_any_string", True, "r204-s-llm-lower", []),
    ("matchpath_any_string", True, "r204-s-manual-rejected", []),
    ("matchpath_any_string", True, "r204-s-not-only-line", []),
    ("md2_id_unchecked", True, "r204-u-md1-prefix", []),
    ("md2_id_unchecked", True, "r204-u-empty", []),
    ("md2_prefix_only", True, "r204-u-upper-hex", []),
    ("md2_prefix_only", True, "r204-u-hex-31", []),
    ("self_pair_decodes", True, "r204-t-mention-accepted", ["X-3", "X-11", "X-13"]),
    ("self_pair_decodes", True, "r204-t-openalex-accepted", ["X-3", "X-11", "X-13"]),
    ("self_pair_decodes", True, "r204-t-work-dblp-accepted", ["X-3", "X-11"]),
] + [("segment_nondir_absent", True, "rc44-state-" + st, ["X-1"])
     for st in ("segment-regular", "segment-fifo", "segment-other")] + [("compare_skip", f, "rc9-candidate-%s-differs" % f, [])
     for f in ("runId", "snapshot", "blockingPolicyVersion", "featureSetVersion", "evidenceClass",
               "completionSha256")] + [
    ("compare_skip", f, "rc9-%s-%s-differs-%s" % (sl, f, side), [])
    for sl in ("identifier", "j01", "j02") for side in ("cc", "dc")
    for f in ("runId", "snapshot", "evidenceClass", "completionSha256")
    + (("policyVersion",) if sl != "identifier" else ())] + [
    ("ignore_gate", True, "rc9-%s-gate-refuses" % sl, [])
    for sl in ("candidate", "identifier", "j01", "j02")] + [
    ("path_rule_off", True, "rc36-path-" + nm, [])
    for nm in ("dot-segment", "dotdot-inside", "trailing-slash", "double-slash", "empty")] + [
    ("nonregular_absent", True, "rc44-state-" + st, ["X-1"]) for st in FIRST_READ_NOT_STRICT] + [
    ("second_read_skip", True, "rc44-state-" + st, ["X-1"]) for st in SECOND_READ_NOT_STRICT]


def same_source_decision(run):
    """Independent scan: a MENTION-MENTION record, on any line of any regular file of any decision
    entry's tree that is its own canonical JSON, whose two endpoints are mention lines of one single
    run of origin (written apart from evaluate on purpose)."""
    origins = {}
    for m in run["mentions"]:
        origins.setdefault(m["mentionId"], set()).add(m["runOfOrigin"])
    for e in run["slots"]["decision"]:
        for node in e["tree"].values():
            for ln in node.get("lines", []):
                if isinstance(ln, dict):
                    continue
                try:
                    d = json.loads(ln)
                except ValueError:
                    continue
                if not isinstance(d, dict) or d.get("subjectKind") != MM \
                        or encode_record(d).decode("utf-8", "surrogatepass") != ln:
                    continue
                # s3 'Producer and decoder' (A14 RC-65): a self-pair does not decode, so it is
                # no record and raises no X-13
                if d.get("leftId") == d.get("rightId"):
                    continue
                a, b = origins.get(d["leftId"], set()), origins.get(d["rightId"], set())
                if len(a) == 1 and a == b:
                    return True
    return False


def output_mutations():
    """(vector, description, mutate(out, ctx), expected invariant)."""
    def k(ctx, *keys):
        return [ctx["keymap"][x] for x in keys]

    def group_null(out, ctx):
        for coll in ("membership", "mappingDecisions", "researchers"):
            for r in out[coll]:
                if r.get("anchorGroupId"):
                    r["anchorGroupId"] = None

    def drop_obs(out, ctx):
        for coll in ("membership", "mappingDecisions", "researchers"):
            for r in out[coll]:
                if r.get("anchorObservationIds"):
                    r["anchorObservationIds"] = r["anchorObservationIds"][:1]

    def as_orcid(out, ctx):
        new = "orcid:" + orcid_value("X")
        for coll in ("membership", "mappingDecisions", "researchers", "authorship"):
            for r in out[coll]:
                for fld in ("researcherId", "rightId"):
                    v = r.get(fld)
                    if v and v.startswith("scr1:"):
                        r[fld] = new
                if r.get("rulesFired"):
                    r["rulesFired"] = list(RUNG1_INACTIVE)

    def scc1(out, ctx):
        members = k(ctx, "d11", "o11")
        rid = "scc1:" + component_digest(members)[:32]
        for r in out["membership"]:
            r.update({"class": "MAPPED", "reasons": [], "researcherId": rid,
                      "rulesFired": list(RUNG3_INACTIVE), "anchorObservationIds": [],
                      "anchorGroupId": None})
        for a in out["authorship"]:
            a.update({"resolution": "ACCEPTED", "researcherId": rid})
        out["researchers"].append({"schemaVersion": "researcher-v1", "researcherId": rid,
                                   "displayName": "Synthetic Author d11", "nameVariants": [],
                                   "externalIds": [], "identityBasis": "SOURCE_AUTHOR_KEY",
                                   "anchorKey": None, "identityConfidence": None,
                                   "supersededIds": [], "provenance": None})
        for m in members:
            out["mappingDecisions"].append({"leftId": m, "rightId": rid, "outcome": "ACCEPTED",
                                            "rulesFired": list(RUNG3_INACTIVE),
                                            "anchorObservationIds": [], "anchorGroupId": None})

    def rung1_tokens(out, ctx):
        for coll in ("membership", "mappingDecisions", "researchers"):
            for r in out[coll]:
                if r.get("rulesFired"):
                    r["rulesFired"] = list(RUNG1_INACTIVE)

    def combined_token(out, ctx):
        out["membership"][0]["reasons"] = ["COMPONENT_CONTRADICTION(C-1,C-3)"]

    def drop_check(out, ctx):
        for r in out["membership"]:
            if r["blockingChecks"]:
                r["blockingChecks"] = r["blockingChecks"][:1]

    def wrong_class(out, ctx):
        for r in out["membership"]:
            if r["mentionId"] == ctx["keymap"]["d62"]:
                r["class"], r["reasons"] = "COVERED_ALL_REJECTED", []

    def withcand(out, ctx):
        row = out["table"]["rows"]["ALL"]
        row["mentionsWithPublishedCandidate"] = dec(int(row["mentionsWithPublishedCandidate"]) + 1)

    def split(out, ctx):
        for e in out["table"]["rows"]["ALL"]["mentionsUncoveredByReason"]:
            if e["token"] == "OVER_CAP":
                e["value"] = "1"

    def seen(out, ctx):
        out["table"]["rows"]["ALL"]["mentionsSeen"] = "4"

    def drop_eff(out, ctx):
        out["effectiveDecisions"] = out["effectiveDecisions"][1:]

    def member_count(out, ctx):
        # a researcher's member count is its membership rows; mentionsMapped written one higher
        row = out["table"]["rows"]["ALL"]
        row["mentionsMapped"] = dec(int(row["mentionsMapped"]) + 1)

    def dup_row(out, ctx):
        out["membership"].append(copy.deepcopy(out["membership"][0]))

    def drop_dblp(out, ctx):
        for r in out["membership"]:
            if r["mentionId"] == ctx["keymap"]["d11"]:
                r["researcherId"] = None

    def rid_on_conflict(out, ctx):
        out["authorship"][0]["researcherId"] = "scr1:" + "0" * 32

    def drop_mapping(out, ctx):
        out["mappingDecisions"] = out["mappingDecisions"][1:]

    def dup_mapping(out, ctx):
        out["mappingDecisions"].append(copy.deepcopy(out["mappingDecisions"][0]))

    def set_all(col, v):
        def fn(out, ctx):
            out["table"]["rows"]["ALL"][col] = v
        return fn

    def set_year(key, v):
        def fn(out, ctx):
            for a in out["authorship"]:
                if a["mentionId"] == ctx["keymap"][key]:
                    a["year"] = v
        return fn

    def extra_line(out, ctx):
        a = copy.deepcopy(out["authorship"][0])
        a.update({"mentionId": "mnt1:" + "f" * 32, "resolution": None, "researcherId": None,
                  "year": DEFAULT_YEAR})
        out["authorship"].append(a)

    # --- s11 (o) of record 204 (A14 RC-57): T-12 output failures, per class and per member
    def first_of(out, cls):
        rows = sorted((r for r in out["membership"] if r["class"] == cls),
                      key=lambda r: u8(r["mentionId"]))
        return rows[0]["mentionId"]

    def line_of(out, cls):
        mid = first_of(out, cls)
        return [a for a in out["authorship"] if a["mentionId"] == mid][0]

    def drop_line(cls):
        def fn(out, ctx):
            mid = first_of(out, cls)
            out["authorship"] = [a for a in out["authorship"] if a["mentionId"] != mid]
        return fn

    def dup_line(cls, change=None):
        def fn(out, ctx):
            a = copy.deepcopy(line_of(out, cls))
            if change:
                a.update(change)
            out["authorship"].append(a)
        return fn

    def extra_full(mid_fn):
        def fn(out, ctx):
            a = copy.deepcopy(out["authorship"][0])
            a["mentionId"] = mid_fn(out, ctx)
            out["authorship"].append(a)
        return fn

    def set_line(cls, fld, value_fn):
        def fn(out, ctx):
            a = line_of(out, cls)
            a[fld] = value_fn(a, out, ctx)
        return fn

    def del_member(cls, fld):
        def fn(out, ctx):
            del line_of(out, cls)[fld]
        return fn

    def other_work(a, out, ctx):
        return [r["workId"] for r in out["membership"] if r["workId"] != a["workId"]][0]

    def const(v):
        return lambda a, out, ctx: v

    # --- s11 (p) of record 204 (A14 RC-58): T-13 output failures
    def blocked(out):
        return [it for it in out["reviewItems"] if it["kind"] == "COMPONENT_BLOCKED"]

    def splits(out):
        return [it for it in out["reviewItems"] if it["kind"] == "ORCID_SPLIT_ACROSS_RESEARCHERS"]

    def drop_item(kind_fn):
        def fn(out, ctx):
            victim = kind_fn(out)[0]
            out["reviewItems"] = [it for it in out["reviewItems"] if it is not victim]
        return fn

    def dup_item(out, ctx):
        out["reviewItems"].append(copy.deepcopy(blocked(out)[0]))

    def edit_item(kind_fn, edit):
        def fn(out, ctx):
            edit(kind_fn(out)[0], out, ctx)
        return fn

    def e_kind(it, out, ctx):
        it["kind"] = "ORCID_SPLIT_ACROSS_RESEARCHERS"

    def e_digest(it, out, ctx):
        it["componentDigest"] = "0" * 64

    def e_drop_member(it, out, ctx):
        it["memberMentionIds"] = it["memberMentionIds"][1:]

    def e_unsorted_members(it, out, ctx):
        it["memberMentionIds"] = list(reversed(it["memberMentionIds"]))

    def e_drop_accepted(it, out, ctx):
        it["acceptedDecisionIds"] = it["acceptedDecisionIds"][1:]

    def e_add_check(it, out, ctx):
        it["firedChecks"] = sorted(it["firedChecks"] + ["C-3"], key=lambda c: int(c[2:]))

    def e_item_id(it, out, ctx):
        it["reviewItemId"] = review_item_id("COMPONENT_BLOCKED", "0" * 64)

    def e_fact(check, value_fn):
        def ed(it, out, ctx):
            for x in it["facts"]:
                if x["check"] == check:
                    value_fn(x)
        return ed

    def fset(member, fn):
        def g(x):
            x[member] = fn(x[member])
        return g

    def e_rids(it, out, ctx):
        it["researcherIds"] = it["researcherIds"][1:]

    def e_obs(it, out, ctx):
        it["orcidObservationIds"] = it["orcidObservationIds"][1:]

    def extra_blocked_item(out, ctx):
        # an item for a component that is not blocked (x1's minted {d11, o11})
        rows = [r for r in out["membership"] if r["class"] == "MAPPED"]
        dg = rows[0]["componentDigest"]
        iid = review_item_id("COMPONENT_BLOCKED", dg)
        out["reviewItems"].append({
            "schemaVersion": "review-queue-item-v1", "reviewItemId": iid,
            "kind": "COMPONENT_BLOCKED", "componentDigest": dg,
            "memberMentionIds": usort(r["mentionId"] for r in rows),
            "acceptedDecisionIds": usort(x for r in rows for x in r["acceptedDecisionIds"]),
            "firedChecks": [], "facts": [], "researcherIds": None, "orcidObservationIds": None,
            "provenance": out_provenance(ctx["run"], pointer=iid)})

    def extra_split_item(out, ctx):
        # an item for an ORCID value that is not split: one researcher only
        rid = [out["researchers"][0]["researcherId"]]
        iid = review_item_id("ORCID_SPLIT_ACROSS_RESEARCHERS", rid)
        out["reviewItems"].append({
            "schemaVersion": "review-queue-item-v1", "reviewItemId": iid,
            "kind": "ORCID_SPLIT_ACROSS_RESEARCHERS", "componentDigest": None,
            "memberMentionIds": None, "acceptedDecisionIds": None, "firedChecks": None,
            "facts": None, "researcherIds": rid,
            "orcidObservationIds": splits(out)[0]["orcidObservationIds"][:1],
            "provenance": out_provenance(ctx["run"], pointer=iid)})

    a14_o = [
        ("combined-x1-x2-x6-x7", "(o) T-12 (a) missing: no line for a %s mention" % c, drop_line(c),
         "T-12") for c in CLASSES] + [
        ("combined-x1-x2-x6-x7", "(o) T-12 (b) duplicate: a second, byte-equal line for an "
         "UNCOVERED mention", dup_line("UNCOVERED"), "T-12"),
        ("combined-x1-x2-x6-x7", "(o) T-12 (b) duplicate: a second, byte-equal line for a MAPPED "
         "mention", dup_line("MAPPED"), "T-12"),
        ("combined-x1-x2-x6-x7", "(o) T-12 (b) duplicate: a second line, of other bytes, for a "
         "CONFLICT mention", dup_line("CONFLICT", {"year": DEFAULT_YEAR + 1}), "T-12"),
        ("combined-x1-x2-x6-x7", "(o) T-12 (c) extra: a line whose mentionId is no mention of B-3",
         extra_full(lambda out, ctx: "mnt1:" + "f" * 32), "T-12"),
        ("combined-x1-x2-x6-x7", "(o) T-12 (c) extra: a line whose mentionId is a workId",
         extra_full(lambda out, ctx: out["membership"][0]["workId"]), "T-12"),
        ("combined-x1-x2-x6-x7", "(o) T-12 (d) workId: a MAPPED line carries another mention's "
         "workId", set_line("MAPPED", "workId", other_work), "T-12"),
        ("combined-x1-x2-x6-x7", "(o) T-12 (d) position: a CONFLICT line carries position 1",
         set_line("CONFLICT", "position", const(1)), "T-12"),
        ("combined-x1-x2-x6-x7", "(o) T-12 (d) position: an UNCOVERED line carries the position as "
         "the string \"0\"", set_line("UNCOVERED", "position", const("0")), "T-12"),
        ("combined-x1-x2-x6-x7", "(o) T-12 (d) year: an UNRESOLVED line carries null for a work of "
         "year 2020", set_line("UNRESOLVED", "year", const(None)), "T-12"),
        ("combined-x1-x2-x6-x7", "(o) T-12 (d) year: a COVERED_ALL_REJECTED line carries the year "
         "2021", set_line("COVERED_ALL_REJECTED", "year", const(DEFAULT_YEAR + 1)), "T-12"),
        ("combined-x1-x2-x6-x7", "(o) T-12 (d) resolution: a CONFLICT line carries UNRESOLVED",
         set_line("CONFLICT", "resolution", const("UNRESOLVED")), "T-12"),
        ("combined-x1-x2-x6-x7", "(o) T-12 (d) resolution: an UNCOVERED line carries REJECTED",
         set_line("UNCOVERED", "resolution", const("REJECTED")), "T-12"),
        ("combined-x1-x2-x6-x7", "(o) T-12 (d) resolution: a COVERED_ALL_REJECTED line carries "
         "null", set_line("COVERED_ALL_REJECTED", "resolution", const(None)), "T-12"),
        ("combined-x1-x2-x6-x7", "(o) T-12 (d) resolution: an UNRESOLVED line carries CONFLICT",
         set_line("UNRESOLVED", "resolution", const("CONFLICT")), "T-12"),
        ("combined-x1-x2-x6-x7", "(o) T-12 (d) resolution: a MAPPED line carries REJECTED",
         set_line("MAPPED", "resolution", const("REJECTED")), "T-12"),
        ("combined-x1-x2-x6-x7", "(o) T-12 (d) researcherId: a MAPPED line carries another scr1 ID",
         set_line("MAPPED", "researcherId", const("scr1:" + "0" * 32)), "T-12"),
        ("combined-x1-x2-x6-x7", "(o) T-12 (d) researcherId: a COVERED_ALL_REJECTED line carries a "
         "researcher ID", set_line("COVERED_ALL_REJECTED", "researcherId",
                                   lambda a, out, ctx: out["researchers"][0]["researcherId"]),
         "T-12"),
        ("combined-x1-x2-x6-x7", "(o) T-12 (d) member absent: an UNRESOLVED line has no workId",
         del_member("UNRESOLVED", "workId"), "T-12"),
    ]
    a14_p = [
        ("x2", "(p) T-13 missing: the COMPONENT_BLOCKED item is not written", drop_item(blocked),
         "T-13"),
        ("x10", "(p) T-13 missing: the ORCID_SPLIT_ACROSS_RESEARCHERS item is not written",
         drop_item(splits), "T-13"),
        ("r96-g", "(p) T-13 missing: the one split item of a run that also has blocked items",
         drop_item(splits), "T-13"),
        ("x1", "(p) T-13 extra: a COMPONENT_BLOCKED item for a minted component",
         extra_blocked_item, "T-13"),
        ("x10", "(p) T-13 extra: a split item for a value carried by one researcher only",
         extra_split_item, "T-13"),
        ("x2", "(p) T-13 duplicate: two items carry one ID", dup_item, "T-13"),
        ("x2", "(p) T-13 extra and missing: the blocked item written under another ID",
         edit_item(blocked, e_item_id), "T-13"),
        ("x2", "(p) T-13 differing: kind", edit_item(blocked, e_kind), "T-13"),
        ("x2", "(p) T-13 differing: key (componentDigest) under the recomputed ID",
         edit_item(blocked, e_digest), "T-13"),
        ("x2", "(p) T-13 differing: one member mention ID missing",
         edit_item(blocked, e_drop_member), "T-13"),
        ("x2", "(p) T-13 differing: member mention IDs not sorted",
         edit_item(blocked, e_unsorted_members), "T-13"),
        ("x2", "(p) T-13 differing: one accepted decision ID missing",
         edit_item(blocked, e_drop_accepted), "T-13"),
        ("x2", "(p) T-13 differing: a check that does not fire is listed",
         edit_item(blocked, e_add_check), "T-13"),
        ("x2", "(p) T-13 differing: C-1 fact without one REJECTED record ID",
         edit_item(blocked, e_fact("C-1", fset("decisionIds",
                                               lambda v: v[1:] or ["md2:" + "0" * 32]))), "T-13"),
        ("adv-dup-disagree-inside-component", "(p) T-13 differing: C-2 fact without one record ID",
         edit_item(blocked, e_fact("C-2", fset("decisionIds", lambda v: v[1:]))), "T-13"),
        ("x4", "(p) T-13 differing: C-3 fact positions",
         edit_item(blocked, e_fact("C-3", fset("works", lambda v: [
             dict(e, positions=e["positions"] + [99]) for e in v]))), "T-13"),
        ("x3", "(p) T-13 differing: C-4 fact count",
         edit_item(blocked, e_fact("C-4", fset("distinctValues", lambda v: v + 1))), "T-13"),
        ("r96-c", "(p) T-13 differing: C-5 fact count",
         edit_item(blocked, e_fact("C-5", fset("distinctValues", lambda v: v + 1))), "T-13"),
        ("adv-oversize-1025", "(p) T-13 differing: C-6 fact maxClusterMembers",
         edit_item(blocked, e_fact("C-6", fset("maxClusterMembers", lambda v: 1025))), "T-13"),
        ("c7-failure-a", "(p) T-13 differing: C-7 fact without one digest",
         edit_item(blocked, e_fact("C-7", fset("entries", lambda v: [
             dict(e, componentDigests=e["componentDigests"][1:]) for e in v]))), "T-13"),
        ("x9", "(p) T-13 differing: C-8 fact count",
         edit_item(blocked, e_fact("C-8", fset("distinctValues", lambda v: v + 1))), "T-13"),
        ("x10", "(p) T-13 differing: split item without one researcher ID",
         edit_item(splits, e_rids), "T-13"),
        ("x10", "(p) T-13 differing: split item without one observation ID",
         edit_item(splits, e_obs), "T-13"),
    ]

    base = [
        # s11 failure input (n) of record 170 (A13 RC-46, RC-49): outputs that differ from their
        # recomputation only in one T-11 diagnostic or one authorship year
        ("x10", "(n) T-11: componentsWithSingleAssertedOrcid written 3 (recomputed 2)",
         set_all("componentsWithSingleAssertedOrcid", "3"), "T-11"),
        ("x10", "(n) T-11: orcidsSplitAcrossResearchers written 0 (recomputed 1)",
         set_all("orcidsSplitAcrossResearchers", "0"), "T-11"),
        ("s2-consequence", "(n) T-11: componentsWithSingleAssertedOrcid written 0 (recomputed 1)",
         set_all("componentsWithSingleAssertedOrcid", "0"), "T-11"),
        ("r133-d", "(n) T-12: year 2024 written for a work of year 2023", set_year("d1", 2024),
         "T-12"),
        ("r133-d", "(n) T-12: null written for a work that has a year", set_year("d1", None),
         "T-12"),
        ("r133-d-prime", "(n) T-12: a year written for a work that has none",
         set_year("d1", DEFAULT_YEAR), "T-12"),
        ("r133-d", "(n) T-12: the year written as the string \"2023\" (not the decoded value)",
         set_year("d1", "2023"), "T-12"),
        ("x1", "(n) T-12: an authorship line whose mentionId is no mention of B-3", extra_line,
         "T-12"),
        ("x8", "T-9 failure input (A): anchorGroupId null although the group exists", group_null,
         "T-9"),
        ("t9-failure-b", "T-9 failure input (B): anchorObservationIds not all of Q", drop_obs,
         "T-9"),
        ("x1-orcid", "T-9 failure input (C): orcid: ID with the rung 1 tokens", as_orcid, "T-9"),
        ("x1-no-anchor", "T-9 failure input (D): scc1 ID with the rung 3 tokens", scc1, "T-9"),
        ("x1", "T-9 failure input (E): scr1 ID with the rung 1 tokens", rung1_tokens, "T-9"),
        ("x2", "T-1: one combined reason token", combined_token, "T-1"),
        ("adv-c1-and-c3", "T-1: blockingChecks a subset", drop_check, "T-1"),
        ("x6", "T-1: a class that is not the first matching class", wrong_class, "T-1"),
        ("combined-x1-x2-x6-x7", "T-2: withPublishedCandidate off by one", withcand, "T-2"),
        ("x7", "T-3: split not as recorded", split, "T-3"),
        ("x8", "T-4: mentionsSeen not SIDES_MENTION", seen, "T-4"),
        ("x5", "T-5: an effective decision missing", drop_eff, "T-5"),
        ("x10", "T-6: memberCount wrong", member_count, "T-6"),
        ("x1", "T-7: two membership rows for one mention", dup_row, "T-7"),
        ("x1", "T-8: researcher without a DBLP member", drop_dblp, "T-8"),
        ("x2", "T-10: researcherId on a CONFLICT authorship line", rid_on_conflict, "T-10"),
        ("x1", "T-10: a MAPPED mention without its mapping decision", drop_mapping, "T-10"),
        ("x1", "T-10: a MAPPED mention in two mapping decisions", dup_mapping, "T-10"),
    ]
    # --- s11 (z), (ag), (ah) of record 226/240 (A15): members A14 did not check, the completion
    # value, an unencodable computed record, and an unbuildable computed researcher row
    def first_mapped_line(out):
        return line_of(out, "MAPPED")

    def set_path(coll, pick, path, value):
        def fn(out, ctx):
            obj = pick(out, ctx) if callable(pick) else out[coll][pick]
            for p_ in path[:-1]:
                obj = obj[p_]
            obj[path[-1]] = value(obj[path[-1]]) if callable(value) else copy.deepcopy(value)
        return fn

    def mrow(cls):
        def pick(out, ctx):
            return [r for r in out["membership"] if r["mentionId"] == first_of(out, cls)][0]
        return pick

    def table_all(out, ctx):
        return out["table"]["rows"]["ALL"]

    def other_run(v):
        return run_id("bad")

    def drop_researcher(out, ctx):
        out["researchers"] = out["researchers"][1:]

    def dup_researcher(out, ctx):
        out["researchers"].append(copy.deepcopy(out["researchers"][0]))

    def extra_researcher(out, ctx):
        x = copy.deepcopy(out["researchers"][0])
        x["researcherId"] = researcher_id_openalex("A999999")
        x["anchorKey"]["sourceAuthorId"] = "A999999"
        x["provenance"]["sourcesPointer"] = x["researcherId"]
        out["researchers"].append(x)

    def extra_membership(out, ctx):
        r = copy.deepcopy(out["membership"][0])
        r["mentionId"] = "mnt1:" + "f" * 32
        out["membership"].append(r)

    def extra_derived(out, ctx):
        d = copy.deepcopy(out["mappingDecisions"][0])
        d["leftId"] = [r["mentionId"] for r in out["membership"] if r["class"] != "MAPPED"][0]
        d["decisionId"] = md2_of_record(d)
        out["mappingDecisions"].append(d)

    def cited_drop(out, ctx):
        d = out["mappingDecisions"][0]
        d["citedDecisionIds"] = d["citedDecisionIds"][1:]
        d["decisionId"] = md2_of_record(d)

    def standin_item_id(out, ctx):
        it = out["reviewItems"][0]
        it["reviewItemId"] = hid("rqi1", "test-engineer.synthetic-review-queue-item",
                                 [it["kind"], it["componentDigest"]])

    def researcher_name_is_anchor(out, ctx):
        # the implementation's computed row for o11's researcher with displayName A1101 (its
        # anchor): it cannot be built, while the row as T-14 recomputes it can (s11 (ah))
        out["researchers"][0]["displayName"] = "A1101"

    def completion_set(path, value):
        def fn(out, ctx):
            obj = out["completion"]
            for p_ in path[:-1]:
                obj = obj[p_]
            obj[path[-1]] = value(obj[path[-1]]) if callable(value) else copy.deepcopy(value)
        return fn

    def upstream(role):
        return [i for i, r in enumerate(UPSTREAM_ROLES) if r == role][0]

    def art(tok):
        return [i for i, (t, _, _) in enumerate(ARTIFACTS) if t == tok][0]

    def schema_other(out, ctx):
        out["membership"][0]["schemaVersion"] = "researcher-membership-v9"

    a15 = [
        # (z) T-12
        ("combined-x1-x2-x6-x7", "(z) T-12 confidence: a MAPPED line carries confidence 0.9",
         set_line("MAPPED", "confidence", const(0.9)), "T-12"),
        ("combined-x1-x2-x6-x7", "(z) T-12 confidence: an UNCOVERED line carries confidence 0.0",
         set_line("UNCOVERED", "confidence", const(0.0)), "T-12"),
        ("combined-x1-x2-x6-x7", "(z) T-12 provenance: a CONFLICT line names another runId",
         set_line("CONFLICT", "provenance", lambda a, o, c: dict(a["provenance"],
                                                                  runId=run_id("bad"))), "T-12"),
        ("combined-x1-x2-x6-x7", "(z) T-12 provenance: a MAPPED line has no source entry",
         set_line("MAPPED", "provenance", lambda a, o, c: dict(a["provenance"], sources=[])),
         "T-12"),
        ("combined-x1-x2-x6-x7", "(z) T-12 provenance: an UNRESOLVED line names another producer",
         set_line("UNRESOLVED", "provenance", lambda a, o, c: dict(a["provenance"],
                                                                    producer="MatchDecisionJob")),
         "T-12"),
        # (z) T-10
        ("x1", "(z) T-10 matchPath: the derived decision carries matchPath PROBABILISTIC",
         set_path("mappingDecisions", 0, ["matchPath"], "PROBABILISTIC"), "T-10"),
        ("x1", "(z) T-10 candidateId: the derived decision carries a candidate ID",
         set_path("mappingDecisions", 0, ["candidateId"], "mc1:" + "0" * 32), "T-10"),
        ("t9-failure-b", "(z) T-10 citedDecisionIds: one cited accepted decision missing (ID "
         "recomputed over it)", cited_drop, "T-10"),
        ("x1", "(z) T-10 inputDigest: another 64-hex digest",
         set_path("mappingDecisions", 0, ["inputDigest"], "0" * 64), "T-10"),
        ("x1", "(z) T-10 decisionId: a grammatical md2 that is not the s9 #3 function",
         set_path("mappingDecisions", 0, ["decisionId"], "md2:" + "0" * 32), "T-10"),
        ("x1", "(z) T-10 provenance: another runId",
         set_path("mappingDecisions", 0, ["provenance", "runId"], run_id("bad")), "T-10"),
        ("x1", "(z) T-10 snapshot: dblpSnapshot is the decision run's snapshot",
         set_path("mappingDecisions", 0, ["dblpSnapshot"], SNAPSHOTS["decision"]), "T-10"),
        ("x1", "(z) T-10 decisionPolicyVersion: the bound scoring version",
         set_path("mappingDecisions", 0, ["decisionPolicyVersion"], DECISION_POLICY), "T-10"),
        ("x1", "(z) T-10 scoring member: score 1.0", set_path("mappingDecisions", 0, ["score"], 1.0),
         "T-10"),
        ("combined-x1-x2-x6-x7", "(z) T-10 (c) extra: a derived decision for a mention that is not "
         "MAPPED", extra_derived, "T-10"),
        # (z) T-14 membership and researcher rows, table
        ("x2", "(z) T-14 componentDigest: a CONFLICT member row carries another digest",
         set_path(None, mrow("CONFLICT"), ["componentDigest"], "0" * 64), "T-14"),
        ("x1", "(z) T-14 acceptedDecisionIds: a MAPPED row carries none",
         set_path(None, mrow("MAPPED"), ["acceptedDecisionIds"], []), "T-14"),
        ("combined-x1-x2-x6-x7", "(z) T-14 provenance: an UNCOVERED row names another runId",
         set_path(None, mrow("UNCOVERED"), ["provenance", "runId"], run_id("bad")), "T-14"),
        ("x1", "(z) T-14 extra: a membership row for a mentionId outside B-3", extra_membership,
         "T-14"),
        ("t9-failure-b", "(z) T-14 nameVariants: not in UnsignedUtf8 order",
         set_path("researchers", 0, ["nameVariants"], lambda v: list(reversed(v))), "T-14"),
        ("x1", "(z) T-14 displayName: another member's rawName",
         set_path("researchers", 0, ["displayName"], "Synthetic Author o11"), "T-14"),
        ("x1", "(z) T-14 externalIds: the asserted ORCID listed",
         set_path("researchers", 0, ["externalIds"], [{"namespace": "orcid",
                                                         "value": orcid_value("X")}]), "T-14"),
        ("x1", "(z) T-14 identityConfidence: 1.0",
         set_path("researchers", 0, ["identityConfidence"], 1.0), "T-14"),
        ("x1", "(z) T-14 provenance: the researcher row points to its first member",
         set_path("researchers", 0, ["provenance", "sourcesPointer"],
                  lambda v: "mnt1:" + "0" * 32), "T-14"),
        ("x1", "(z) T-14 duplicate: two researcher rows carry one researcherId", dup_researcher,
         "T-14"),
        ("x1", "(z) T-14 extra: a researcher row for no recomputed researcher", extra_researcher,
         "T-14"),
        ("t9-failure-b", "(z) T-14 histogram: member count 2 written for a researcher of 3",
         set_path(None, table_all, ["clusterSizeHistogram"],
                  [{"memberCount": "2", "researchers": "1"}]), "T-14"),
        ("x1", "(z) T-14 header: maxClusterMembers written as the JSON number 1024",
         set_path("table", "header", ["maxClusterMembers"], 1024), "T-14"),
        ("x1", "(z) T-14 header: this file's SHA-256 written as bare hex",
         set_path("table", "header", ["resolution", "policySha256"], POLICY_SHA256), "T-14"),
        ("x1", "(z) T-14 header: the resolution RunId is another run's",
         set_path("table", "header", ["resolution", "runId"], run_id("bad")), "T-14"),
        ("x1", "(z) T-14 header: the identifier label is not Cc's IDENTIFIER policyVersion",
         set_path("table", "header", ["upstreams", 3, "policyVersion"], "other-label-v1"), "T-14"),
        ("x1", "(z) T-14 count cell: ALL candidateCoverage written as another ratio",
         set_path(None, table_all, ["candidateCoverage"], "1/2"), "T-14"),
        ("x1", "(z) T-14 count cell: ALL componentsMinted written as the JSON number 1",
         set_path(None, table_all, ["componentsMinted"], 1), "T-14"),
        ("x1", "(z) T-14 count cell: DBLP mentionsMapped written as the JSON number 1",
         set_path("table", "rows", ["DBLP", "mentionsMapped"], 1), "T-14"),
        ("x1", "(z) T-14 table provenance: sourcesPointer is the RunId as relation:<id>",
         set_path("table", "provenance", ["sourcesPointer"],
                  lambda v: "relation:" + v), "T-14"),
        # (z) T-13
        ("x2", "(z) T-13 review item ID in the A-25 stand-in form", standin_item_id, "T-13"),
        ("x2", "(z) T-13 provenance: sourcesPointer is not the item ID",
         set_path("reviewItems", 0, ["provenance", "sourcesPointer"], "rqi1:" + "0" * 32), "T-13"),
        ("x3", "(z) T-13 C-4 fact count written as the string \"2\"",
         edit_item(blocked, e_fact("C-4", fset("distinctValues", lambda v: str(v)))), "T-13"),
        # (ag) the completion value
        ("x1", "(ag) T-14 completion runId is not RID",
         completion_set(["runId"], run_id("bad")), "T-14"),
        ("x1", "(ag) T-14 completion producer is MatchDecisionJob",
         completion_set(["producer"], "MatchDecisionJob"), "T-14"),
        ("x1", "(ag) T-14 completion evidenceClass is REAL_SAMPLE_DERIVED",
         completion_set(["evidenceClass"], "REAL_SAMPLE_DERIVED"), "T-14"),
        ("x1", "(ag) T-14 completion snapshot is the J01 snapshot",
         completion_set(["snapshot"], SNAP_DBLP), "T-14"),
        ("x1", "(ag) T-14 completion policySha256 is bare hex",
         completion_set(["policySha256"], POLICY_SHA256), "T-14"),
        ("x1", "(ag) T-14 completion decisionGateByteBound is another bound",
         completion_set(["decisionGateByteBound"], GB // 2), "T-14"),
        ("x1", "(ag) T-14 completion upstream IDENTIFIER completionSha256 is not that run's own",
         completion_set(["upstreams", upstream("IDENTIFIER"), "completionSha256"],
                        sha_form("1" * 64)), "T-14"),
        ("x1", "(ag) T-14 completion upstream DECISION completionSha256 is bare hex",
         completion_set(["upstreams", upstream("DECISION"), "completionSha256"],
                        lambda v: v[len(SHA_PREFIX):]), "T-14"),
        ("x1", "(ag) T-14 completion upstream SOURCE_NORMALIZE policyVersion is Cc's other label",
         completion_set(["upstreams", upstream("SOURCE_NORMALIZE"), "policyVersion"],
                        "openalex-slice-v2"), "T-14"),
        ("x1", "(ag) T-14 completion artifact MEMBERSHIP records off by one",
         completion_set(["artifacts", art("MEMBERSHIP"), "records"], lambda v: v + 1), "T-14"),
        ("x1", "(ag) T-14 completion artifact COUNTS records 0",
         completion_set(["artifacts", art("COUNTS"), "records"], 0), "T-14"),
        ("x2", "(ag) T-10 an emitted record its encoder refuses: a derived-kind field on a run "
         "with no MAPPED mention (an extra derived decision)",
         lambda out, ctx: out["mappingDecisions"].append(dict(
             new_record(MR, out["membership"][0]["mentionId"], researcher_id_openalex("A1"),
                        "ACCEPTED", "PROBABILISTIC", None, LABEL, "0" * 64, RESOLUTION_RUN_ID),
             schemaVersion=MD2_SCHEMA)), "T-10"),
        # (ah) a computed researcher row that cannot be built while the recomputed row can
        ("x1", "(ah) T-14 the computed researcher row is missing (the implementation could not "
         "build it)", drop_researcher, "T-14"),
        ("x1", "(ah) T-14 the computed researcher row's displayName squashes to its anchor",
         researcher_name_is_anchor, "T-14"),
        # members that no invariant recomputes (s2.2 'Closed'): no invariant fails
        ("x1", "(closed) the completion's upstream runDir differs (not compared, B-2)",
         completion_set(["upstreams", 0, "runDir"], "/elsewhere"), None),
        ("x1", "(closed) the completion's artifact files differ (gate and codec only)",
         completion_set(["artifacts", 0, "files"], []), None),
        ("x1", "(closed) the completion's jobs differ (hadoop-engineer's)",
         completion_set(["jobs"], [{"job": "x"}]), None),
        ("x1", "(closed) a membership row's schemaVersion differs (the codec's)", schema_other,
         None),
    ]
    # A15c / A15d (records 249, 259): D-3 (RC-126, RC-132), the completion encoder decided by the
    # invariants; and s3.1 list order (RC-141). A "(d3) encoder refuses" input's computed
    # completion value is refused by its encoder (abstract, A-37); every other input's is accepted.
    def both(*fns):
        def fn(out, ctx):
            for f_ in fns:
                f_(out, ctx)
        return fn

    def nothing(out, ctx):
        return None

    def extra_derived(out, ctx):
        out["mappingDecisions"].append(dict(
            new_record(MR, out["membership"][0]["mentionId"], researcher_id_openalex("A1"),
                       "ACCEPTED", "PROBABILISTIC", None, LABEL, "0" * 64, RESOLUTION_RUN_ID),
            schemaVersion=MD2_SCHEMA))

    def rules_fired_reversed(out, ctx):
        d = out["mappingDecisions"][0]
        d["rulesFired"] = list(reversed(d["rulesFired"]))

    records_off = completion_set(["artifacts", art("MEMBERSHIP"), "records"], lambda v: v + 1)
    rundir_relative = completion_set(["upstreams", 0, "runDir"], "runs/j01")
    jobs_other = completion_set(["jobs"], [{"job": "x"}])
    a15d = [
        ("x1", "(d3) encoder refuses; no invariant fails: the computed completion value equals its "
         "recomputation (the refused member is not named)", nothing, None),
        ("x1", "(d3) encoder refuses; no invariant fails: an upstream runDir of the completion is "
         "not absolute (record 257 (3))", rundir_relative, None),
        ("x1", "(d3) encoder refuses; no invariant fails: the completion's jobs are not of "
         "hadoop-engineer's shape", jobs_other, None),
        ("x1", "(d3) encoder refuses and T-14 fails: artifact MEMBERSHIP records off by one, and an "
         "upstream runDir not absolute (record 257 (3) counter-example)",
         both(records_off, rundir_relative), "T-14"),
        ("x1", "(d3) encoder refuses and T-14 fails: the completion runId is not RID",
         completion_set(["runId"], run_id("bad")), "T-14"),
        ("x1", "(d3) encoder refuses and T-14 fails: the computed researcher row is missing",
         drop_researcher, "T-14"),
        ("x2", "(d3) encoder refuses and T-10 fails: an extra derived decision, and the "
         "completion's jobs not of hadoop-engineer's shape", both(extra_derived, jobs_other),
         "T-10"),
        ("combined-x1-x2-x6-x7", "(d3) encoder refuses and T-12 fails: a MAPPED authorship line "
         "carries confidence 0.9", set_line("MAPPED", "confidence", const(0.9)), "T-12"),
        ("x1", "(d3) encoder accepts and T-14 fails: artifact MEMBERSHIP records off by one, and an "
         "upstream runDir not absolute", both(records_off, rundir_relative), "T-14"),
        ("x1", "(list) T-10 an emitted MENTION_RESEARCHER decision whose rulesFired is in the "
         "other order (s3.1: the encoder keeps the stored order; the values are T-9's and "
         "T-10's)", rules_fired_reversed, "T-10"),
    ]
    # A17 (human order 453 s1; s11 failure inputs (ak), (al), record 433 W-e6, record 461 item 4):
    # outputs that differ from the computed ones as each input states; (aj) is (z) T-14 extra
    # (#77), a copy of d11's row (membership[0] of x1) under mnt1: followed by 32 f characters;
    # (ai) is (z) T-10 (c) extra (#73), whose decisionId is the s9 #3 function of its members (a
    # copied decisionId would make the record one its encoder refuses, which (ai) does not state)

    def a17_ak(out, ctx):
        row = [r for r in out["membership"] if r["mentionId"] == ctx["keymap"]["d11"]][0]
        out["membership"].append(copy.deepcopy(row))

    def a17_al(out, ctx):
        for r in out["membership"]:
            if r["mentionId"] == ctx["keymap"]["d11"]:
                r.update({"class": "UNRESOLVED", "reasons": ["DECISION_UNRESOLVED"],
                          "researcherId": None, "rulesFired": None,
                          "anchorObservationIds": None, "anchorGroupId": None})

    def a17_al_o11(out, ctx):
        # record 461 item 4: as (al), but the anchor carrier o11's row is the one written
        # UNRESOLVED, so the researcher's only written member is d11, whose members carry no
        # openalex-author value: T-9 recomputes rung 4 from the written members (s7.4 T-9 'Scope')
        for r in out["membership"]:
            if r["mentionId"] == ctx["keymap"]["o11"]:
                r.update({"class": "UNRESOLVED", "reasons": ["DECISION_UNRESOLVED"],
                          "researcherId": None, "rulesFired": None,
                          "anchorObservationIds": None, "anchorGroupId": None})

    def a17_e6(out, ctx):
        d = [x for x in out["mappingDecisions"] if x["leftId"] == ctx["keymap"]["o11"]][0]
        d["rightId"] = researcher_id_openalex("A999999")
        d["decisionId"] = md2_of_record(d)

    a17 = [
        ("x1", "(ak) T-6, T-7, T-14: a second membership row byte-equal to d11's", a17_ak, "T-7"),
        ("x1", "(al) T-1, T-6, T-8, T-10, T-14: d11's row written UNRESOLVED [DECISION_UNRESOLVED] "
         "with researcherId, rulesFired, anchorObservationIds and anchorGroupId null", a17_al,
         "T-1"),
        ("x1", "(W-e6) T-9, T-10: the emitted decision of the written member o11 carries another "
         "researcher ID as rightId (decisionId recomputed over it)", a17_e6, "T-9"),
        ("x1", "(r461-4) T-1, T-6, T-8, T-9, T-10, T-14: o11's row (the anchor carrier) written "
         "UNRESOLVED [DECISION_UNRESOLVED] with researcherId, rulesFired, anchorObservationIds "
         "and anchorGroupId null", a17_al_o11, "T-9"),
    ]
    return base + a14_o + a14_p + a15 + a15d + a17


# Record 450 NIT-1 (order 479): the listing-audit mode counts of selftest section 3b, pinned:
# (draft items, refusals items in a DRAFT-state vector, accepted non-empty, accepted empty). Order
# 442 printed 173, 3, 158, 23; order 479 adds six draft and six accepted non-empty A17 items;
# order 489 adds the (ao') draft item and its accepted empty item (A17d).
LISTING_MODE_COUNTS = (180, 3, 164, 24)


def selftest():
    t = Tally()
    root = os.getcwd()
    # 1 policy pin and status
    with open(os.path.join(root, POLICY_PATH), "rb") as fh:
        pbytes = fh.read()
    t.check("policy sha256 pinned", sha256hex(pbytes) == POLICY_SHA256, sha256hex(pbytes))
    ptext = pbytes.decode("utf-8")
    with open(os.path.join(root, RECORD96_PATH), "rb") as fh:
        rtext = fh.read().decode("utf-8")
    # order 574 (human order 556 s2): the live file is the accepted bytes, which the acceptance
    # record cites; the DRAFT state reads the pinned DRAFT fixture, whose bytes differ from the
    # accepted bytes in exactly the Status row and s12's opening sentence, and no rule reads the
    # Status row, so no rule, listing or output of this reference depends on the change
    plines = ptext.split("\n")
    t.check("policy status ACCEPTED, citing the human acceptance record",
            len(plines) > 6 and plines[6].startswith(ACCEPTED_STATUS_ROW)
            and DRAFT_STATUS_ROW not in ptext)
    with open(os.path.join(root, ACCEPTANCE_RECORD_PATH), "rb") as fh:
        atext = fh.read().decode("utf-8")
    t.check("acceptance record names this policy and cites its SHA-256",
            "`modules/entity-resolution/policy/researcher-resolution-v1.md`" in atext
            and ("**`%s`**" % POLICY_SHA256) in atext and DRAFT_SHA256 in atext)
    with open(os.path.join(root, DRAFT_FIXTURE_PATH), "rb") as fh:
        dbytes = fh.read()
    t.check("DRAFT fixture sha256 pinned (%s)" % DRAFT_FIXTURE_PATH,
            sha256hex(dbytes) == DRAFT_SHA256 and draft_policy_sha() == DRAFT_SHA256,
            sha256hex(dbytes))
    dlines = dbytes.decode("utf-8").split("\n")
    t.check("DRAFT fixture status DRAFT (X-9 refuses its runs)",
            len(dlines) > 6 and dlines[6].startswith(DRAFT_STATUS_ROW))
    changed = [i + 1 for i, (a, b) in enumerate(zip(dlines, plines)) if a != b]
    t.check("accepted bytes are the DRAFT fixture with exactly lines %r changed"
            % ACCEPTANCE_CHANGED_LINES,
            len(dlines) == len(plines) and changed == ACCEPTANCE_CHANGED_LINES, "%r" % changed)
    t.check("accepted Status row: no rule reads this row (s2.2, s11)",
            "and no rule reads this row (§2.2, §11)" in plines[6])
    t.check("DRAFT and accepted SHA-256 differ (a DRAFT run is never in an accepted ACC)",
            DRAFT_SHA256 != POLICY_SHA256)
    for s in ["`E5-A`, `E6.1-A`, `E6.2-A`, `E7-B`", "`maxClusterMembers` = 1024",
              "`researcher-resolution-v1/S-4.2`, `SOURCE_AUTHOR_KEY`",
              "`scholarchain.researcher-mapping-input`", "12 ASCII characters `NOT_RECORDED`",
              "followed by one LF byte (0x0A)", "`UNCOVERED_REASON_RUN_LEVEL_ONLY`",
              "`DIFFERENT_HOMONYM_SUFFIXES`",
              # A13 (record 176)
              "the 7 ASCII bytes `sha256:` followed by 64 lowercase hexadecimal characters (`0` "
              "to `9`, `a` to `f`), 71 bytes in all, as a JSON string",
              "is the integer 1024 only as the JSON integer token `1024`",
              "| X-14 | A decision record of the bound decision run whose `outcome` is ACCEPTED has "
              "`matchPath` `LLM_ADJUDICATED`",
              "| X-10 | Any invariant T-1 to T-14 fails after computation, on the computed "
              "outputs and the computed completion value (T-14).",
              # A14 (record 209)
              "The run writes exactly one `authorship-v1` line for every mention of B-3, of every "
              "class (MAPPED, CONFLICT, UNRESOLVED, COVERED_ALL_REJECTED and UNCOVERED), and no "
              "other line.",
              "Each recomputed item's ID is the review-item ID of §4.4 (\"Review-item ID\"), with "
              "exactly those preimage bytes, applied to its recomputed key",
              # A15 / A15b (records 228, 243)
              "`30:scholarchain.review-queue-item,2:v1,17:COMPONENT_BLOCKED,64:<componentDigest>,`",
              "`30:scholarchain.review-queue-item,2:v1,30:ORCID_SPLIT_ACROSS_RESEARCHERS,1:2,37:<r1>,"
              "37:<r2>,`",
              "the tag is `scholarchain.match-decision-v2`, the scheme `v1`, and the subject-kind "
              "field one of the exact ASCII tokens `MENTION_MENTION`, `WORK_WORK` and "
              "`MENTION_RESEARCHER`",
              "`schemaVersion`, `decisionId`, `subjectKind`, `leftId`, `rightId`, `outcome`, "
              "`matchPath`, `candidateId`, `decisionPolicyVersion`, `dblpSnapshot`, "
              "`openalexSnapshot`, `inputDigest`, `rulesFired`, `reasonCodes`, `features`, `score`, "
              "`thresholdSetVersion`, `adjudicationRef`, `exactGroupIds`, `exactConflictIds`, "
              "`citedDecisionIds`, `anchorObservationIds`, `anchorGroupId`, `provenance`",
              "**PRD**: the constant `ResearcherResolutionJob`",
              "**GB**: the decision-run gate's declared byte bound (§2.1, \"Byte bound\"), 67,108,864 "
              "for the planned gate.",
              "with `producer` exactly `MatchDecisionJob`",
              "`SYNTHETIC` when any of the five bound runs' own classes (§2.1) is `SYNTHETIC`, "
              "otherwise `REAL_SAMPLE_DERIVED`",
              "| X-15 | `RESEARCHER_ROW_UNREPRESENTABLE`",
              "the SHA-256 of P (this file's exact bytes, the value that the header and the "
              "completion record, §7.1, §7.6) is not in ACC",
              "(`CANDIDATE`, `DBLP_EXTRACT`, `DECISION`, `IDENTIFIER`, `SOURCE_NORMALIZE`)",
              "is written in the one form of §2.1 (\"Hash forms\"): `sha256:` followed by 64 "
              "lowercase hexadecimal characters, 71 bytes, never bare hex",
              "it is written as the token `NOT_RECORDED`, exactly as a counter the bound run did not "
              "record, no rule reads it, and the run proceeds.",
              "(`md2` is not added to `IdGrammar.ReservedPrefixes`)",
              "the producer refuses it, and the decoder rejects it, so a line holding one does not "
              "decode, is not a record for any rule (X-11 and X-3 included), and raises X-7 only",
              "`ORCID_SPLIT_ACROSS_RESEARCHERS`",
              "So a listed file is absent only when the first relative read of one of its "
              "directory segments, or of the file itself, finds no file of that name or a symbolic "
              "link",
              "`matchPath` (EXACT_ID, DETERMINISTIC_BIBLIOGRAPHIC, PROBABILISTIC, LLM_ADJUDICATED), "
              "a required member of every pair record (MENTION_MENTION and WORK_WORK), so a pair "
              "line without it does not decode (X-7)"]:
        t.check("policy constant present: " + s, s in ptext)
    # 2 framing against frozen id vectors (DATA)
    with open(os.path.join(root, ID_VECTORS_PATH), "rb") as fh:
        idv = json.loads(fh.read().decode("utf-8"))
    n = 0
    for v in idv["vectors"]:
        if v["kind"] in ("mention", "researcher-anchor"):
            got = hid(v["id"].split(":")[0], v["tag"], v["fields"])
            t.check("framing id-vector " + v["name"], got == v["id"], got)
            n += 1
    for v in idv["openalexAnchors"]:
        got = researcher_id_openalex(v["sourceAuthorId"])
        t.check("framing openalexAnchor " + v["sourceAuthorId"][:16], got == v["id"], got)
    t.check("field('') is 0:, and field('é') is 2:é,",
            field("") == b"0:," and field("é") == b"2:\xc3\xa9,")
    # 3 transcriptions still present in their sources
    for s in STATED:
        text = ptext if s["src"] == POLICY else rtext
        t.check("transcription present (%s %s)" % (s["src"], s["ref"]), s["quote"] in text,
                s["quote"][:60])
    # 3b order 432 listing audit (s0 :32): every remaining full-listing item is stated by its quote
    # or by its LISTING_BASIS statement of the cited text. Order 442 (record 441 F-4): a listing
    # is read with its qualifier, so the DRAFT listing ("exactly [...] while DRAFT") and the
    # accepted listing ("[...] once accepted", or "exactly [...]" in a clause that opens "once
    # accepted") are told apart. A `draft` item is compared with the DRAFT listing; a `refusals`
    # item with the listing of the vector's own state: the DRAFT listing when its ACC lacks this
    # file's SHA-256 (draft_of, s2.2 ACC), the accepted listing otherwise. The empty accepted
    # listing is accepted only on a full statement ("once accepted, no rule holds", "no rule holds
    # once accepted", "once accepted, not refused"), never on a substring such as "not refused by
    # X-13", and only where the text states no non-empty accepted listing.
    list_re = re.compile(r"\[(`X-\d+`(?:, `X-\d+`)*)\]")
    acc_word = r"once (?:it is )?accepted\b"
    draft_word = r"[Ww]hile (?:this file is )?DRAFT\b"
    empty_acc_re = re.compile(
        r"once (?:it is )?accepted,? (?:no rule holds|not refused)(?![ ](?:by|other|for)\b)"
        r"|(?:no rule holds|not refused) once (?:it is )?accepted\b")

    def qualified_listings(text):
        """(DRAFT listings, accepted listings) stated in the form "exactly [...]" (s0 :32)."""
        draft, acc = [], []
        for m in list_re.finditer(text):
            ids = [x.strip("`") for x in m.group(1).split(", ")]
            before, after = text[:m.start()], text[m.end():]
            sentence = before[before.rfind(". ") + 1:]
            clause = sentence[sentence.rfind(";") + 1:]
            exactly = before.endswith("exactly ")
            if exactly and re.match(r"\s*" + draft_word + r" and " + acc_word, after):
                draft.append(ids)      # "exactly [L] while DRAFT and once accepted"
                acc.append(ids)
            elif exactly and re.match(r"\s*" + draft_word, after):
                draft.append(ids)      # "exactly [L] while DRAFT"
            elif re.match(r"\s*" + acc_word, after) and "exactly [" in sentence:
                acc.append(ids)        # "exactly [D] while DRAFT and [A] once accepted"
            elif exactly and re.search(acc_word, clause):
                acc.append(ids)        # "; once accepted, ...: exactly [A]"
            elif exactly and re.search(draft_word, sentence) and "accepted" not in clause:
                draft.append(ids)      # "While this file is DRAFT, ... exactly [D]"
        return draft, acc

    def listing_stated(text, path, want, mode):
        draft, acc = qualified_listings(text)
        if path == "draft" or mode == "draft":
            return want in draft
        if want == []:
            return not acc and empty_acc_re.search(text) is not None
        return want in acc

    stated_ctx = {}

    def vector_mode(name):
        # the vector's own state: DRAFT when its ACC lacks this file's SHA-256 (s2.2 ACC)
        if not stated_ctx:
            stated_ctx[None] = {x["name"]: x for x in specs()}
        if name not in stated_ctx:
            run = expand(stated_ctx[None][name])[0]
            stated_ctx[name] = ("accepted" if accepts(run) else "draft")
        return stated_ctx[name]

    for name, (anchor, phrase) in sorted(LISTING_BASIS_TEXT.items()):
        a = ptext.find(anchor)
        b = ptext.find(phrase, a) if a >= 0 else -1
        t.check("listing basis %s: the listing statement follows its input's anchor in one "
                "paragraph" % name, a >= 0 and ptext.count(anchor) == 1 and b >= 0 and
                "\n" not in ptext[a:b] and b - a < 4000, anchor[:60])

    def refers_ok(quote, refers):
        # the reference ("the listing of (x)") is in the quote, or follows it in the same input
        if refers is None or refers in quote:
            return True
        i = ptext.find(quote)
        tail = ptext[i + len(quote):i + len(quote) + 400] if i >= 0 else ""
        return refers in tail and "\n" not in tail[:tail.find(refers)]

    n_full = n_quote = n_basis = 0
    n_mode = {"draft": 0, "refusals/draft": 0, "refusals/accepted": 0, "refusals/empty": 0}
    for s in STATED:
        k = (s["vector"], s["ref"], s["quote"][:48])
        for path, want in s["items"]:
            if path not in ("refusals", "draft"):
                continue
            n_full += 1
            mode = "draft" if path == "draft" else vector_mode(s["vector"])
            n_mode["draft" if path == "draft" else "refusals/" + (
                "empty" if mode == "accepted" and want == [] else mode)] += 1
            if listing_stated(s["quote"], path, want, mode):
                n_quote += 1
                continue
            basis = LISTING_BASIS.get(k)
            ok = basis is not None and listing_stated(LISTING_BASIS_TEXT[basis[0]][1], path,
                                                       want, mode) and refers_ok(s["quote"],
                                                                                 basis[1])
            n_basis += 1 if ok else 0
            t.check("stated full listing %s [%s] %s = %r (%s listing) is stated by the cited "
                    "text" % (s["vector"], s["ref"], path, want, mode), ok,
                    "no 'exactly [...]' statement of the %s listing (s0 :32)" % mode)
    t.check("listing audit counts: %d full-listing items, %d stated by the quote, %d by "
            "LISTING_BASIS" % (n_full, n_quote, n_basis), n_full == n_quote + n_basis)
    t.check("listing audit modes: %d draft items; refusals items: %d in a DRAFT-state vector, "
            "%d accepted non-empty, %d accepted empty" % (
                n_mode["draft"], n_mode["refusals/draft"], n_mode["refusals/accepted"],
                n_mode["refusals/empty"]), sum(n_mode.values()) == n_full
            # record 450 NIT-1 (order 479): the counts are pinned, so a shift between modes fails
            and (n_mode["draft"], n_mode["refusals/draft"], n_mode["refusals/accepted"],
                 n_mode["refusals/empty"]) == LISTING_MODE_COUNTS)
    # the qualifier reading itself (record 441 F-4): each case is a wrong reading the old
    # substring check accepted, or a form the policy uses
    for text, path, want, mode, expect in [
            ("S2, exactly [`X-2`, `X-9`] while DRAFT and [`X-2`] once accepted", "refusals",
             ["X-2", "X-9"], "accepted", False),
            ("S2, exactly [`X-2`, `X-9`] while DRAFT and [`X-2`] once accepted", "draft",
             ["X-2"], "draft", False),
            ("S2, exactly [`X-2`, `X-9`] while DRAFT and [`X-2`] once accepted", "refusals",
             ["X-2"], "accepted", True),
            ("S2, exactly [`X-2`, `X-9`] while DRAFT and [`X-2`] once accepted", "refusals",
             ["X-2", "X-9"], "draft", True),
            ("the run is not refused by X-13", "refusals", [], "accepted", False),
            ("exactly [`X-9`] while DRAFT; X-13 does not hold, so it is not refused by X-13",
             "refusals", [], "accepted", False),
            ("no rule other than X-9 holds", "refusals", [], "accepted", False),
            ("exactly [`X-9`] while DRAFT, and once accepted no rule holds and the run is not "
             "refused.", "refusals", [], "accepted", True),
            ("exactly [`X-9`] while DRAFT and once accepted.", "refusals", ["X-9"], "accepted",
             True),
            ("exactly [`X-9`] while DRAFT (X-10 is not evaluated) and [`X-10`] once accepted.",
             "refusals", ["X-9"], "accepted", False),
            ("while DRAFT X-9 holds, and the listing is exactly [`X-9`]; once accepted, X-15 "
             "holds: exactly [`X-15`]", "draft", ["X-15"], "draft", False),
            ("while DRAFT X-9 holds, and the listing is exactly [`X-9`]; once accepted, X-15 "
             "holds: exactly [`X-15`]", "refusals", ["X-15"], "accepted", True),
            ("exactly [`X-1`, `X-9`] while this file is DRAFT, and exactly [`X-1`] once it is "
             "accepted", "refusals", ["X-1"], "accepted", True)]:
        t.check("listing qualifier reading: %r %s %r (%s) -> %s" % (text[:50], path, want, mode,
                                                                   expect),
                listing_stated(text, path, want, mode) == expect)
    # 4 stated numbers against the derivation
    cache = {}

    def ctx(name):
        if name not in cache:
            cache[name] = ctx_for(name)
        return cache[name]

    for s in STATED:
        c = ctx(s["vector"])
        for path, want in s["items"]:
            got = q(c, path)
            if path.startswith("obs:") and isinstance(got, list):
                got = sorted(got)
            ok = t.check("stated %s [%s %s] %s = %r" % (s["vector"], s["src"], s["ref"], path,
                                                        want), got == want, "derived %r" % (got,))
            if not ok:
                t.findings.append("%s %s %s: stated %r, derived %r" % (s["src"], s["ref"], path,
                                                                     want, got))
    # 5 adversarial expectations derived from the rules
    for name, items in ADVERSARIAL:
        c = ctx(name)
        for path, want in items:
            got = q(c, path)
            if path.startswith("obs:") and isinstance(got, list):
                got = sorted(got)
            t.check("adversarial %s %s = %r" % (name, path, want), got == want,
                    "derived %r" % (got,))
    # 6 every non-refused vector satisfies T-1..T-10 on its own outputs; every refusal is listed
    for v in specs():
        c = ctx(v["name"])
        res = c["res"]
        if res["refused"]:
            t.check("vector %s refuses %s" % (v["name"], res["refusals"]), res["refusals"] != [])
        elif res.get("blocked"):
            # a negative control only (A-27): a run that opens a FIFO completion decides nothing
            t.check("vector %s is decided (not blocked)" % v["name"], False)
        elif res.get("operationalStop") in (CFG_STOP, RUN_PATH_STOP):
            # s11 'Operational stops' (A16 RC-150..RC-153): before the gate pass, so no binding
            # state, no X-ID, nothing published
            t.check("vector %s stops before the gate pass (%s): no state, no listing, no outputs"
                    % (v["name"], res["operationalStop"]), res["refusals"] == []
                    and "outputs" not in res and res["state"] is None)
        elif res.get("operationalStop"):
            # s11 'Operational stops' (A15c/A15d): no X-ID, nothing published, S4 only
            t.check("vector %s stops operationally (%s): no listing, no outputs, S4" % (
                v["name"], res["operationalStop"]), res["refusals"] == [] and "outputs" not in res
                and res["state"] == "S4" and res["operationalStop"] in COPY_STOPS + [ENCODER_STOP])
        else:
            t.check("vector %s invariants hold" % v["name"],
                    check_invariants(c["run"], res["outputs"]) == [])
    # 6b byte forms and member sets of every emitted record (s4.4, s7.3, s7.5, s7.6, Appendix A)
    def all_strings(v):
        if isinstance(v, dict):
            return all(all_strings(x) for x in v.values())
        if isinstance(v, list):
            return all(all_strings(x) for x in v)
        return isinstance(v, str)

    n_rec = 0
    for v in specs():
        c = ctx(v["name"])
        o = c["res"].get("outputs")
        if not o:
            continue
        ok = True
        for it in o["reviewItems"]:
            n_rec += 1
            ok &= list(it) == REVIEW_ITEM_MEMBERS and is_hashed("rqi1", it["reviewItemId"])
            ok &= it["provenance"]["sourcesPointer"] == it["reviewItemId"]
            if it["kind"] == "ORCID_SPLIT_ACROSS_RESEARCHERS":
                ok &= it["researcherIds"] == usort(it["researcherIds"]) and \
                    it["orcidObservationIds"] == usort(it["orcidObservationIds"]) and \
                    len(it["researcherIds"]) >= 2 and len(it["orcidObservationIds"]) >= 2
                ok &= all(it[k] is None for k in ("componentDigest", "memberMentionIds",
                                                  "acceptedDecisionIds", "firedChecks", "facts"))
                continue
            ok &= it["researcherIds"] is None and it["orcidObservationIds"] is None
            ok &= it["memberMentionIds"] == usort(it["memberMentionIds"])
            ok &= it["acceptedDecisionIds"] == usort(it["acceptedDecisionIds"])
            ok &= it["firedChecks"] == sorted(set(it["firedChecks"]), key=u8)
            ok &= [x["check"] for x in it["facts"]] == it["firedChecks"]
            for x in it["facts"]:
                for k in ("distinctValues", "memberCount", "maxClusterMembers"):
                    if k in x:
                        ok &= is_count(x[k])
                for w in x.get("works", []):
                    ok &= all(is_count(p_) for p_ in w["positions"])
                for e in x.get("entries", []):
                    ok &= e["componentDigests"] == usort(e["componentDigests"]) and \
                        it["componentDigest"] not in e["componentDigests"]
        for r in o["membership"]:
            n_rec += 1
            ok &= r["reasons"] == usort(r["reasons"])
            ok &= r["acceptedDecisionIds"] == usort(r["acceptedDecisionIds"])
            ok &= (r["componentDigest"] is None) == (r["acceptedDecisionIds"] == [])
            ok &= r["provenance"]["producer"] == PRD and len(r["provenance"]["sources"]) == 1
        for a in o["authorship"]:
            n_rec += 1
            ok &= a["confidence"] is None and a["provenance"]["sourcesPointer"] is None
        for d in o["mappingDecisions"]:
            n_rec += 1
            # every emitted derived decision is encodable: it decodes under the s3.1 decoder as a
            # canonical MENTION_RESEARCHER record (s7.6 'An emitted record that cannot be encoded')
            ok &= list(d) == MD2_MEMBERS
            ok &= decision_record(encode_record(d)) == d
        for x in o["researchers"]:
            n_rec += 1
            ok &= researcher_row_problem(x) is None and x["provenance"]["sourcesPointer"] == \
                x["researcherId"]
        ok &= all_strings(dict((k, v_) for k, v_ in o["table"].items()
                               if k in ("header", "rows")))
        ok &= set(o["table"]["rows"]["DBLP"]) == set(o["table"]["rows"]["ALL"]) == set(
            o["table"]["rows"]["OPENALEX"])
        comp = o["completion"]
        ok &= [u["role"] for u in comp["upstreams"]] == UPSTREAM_ROLES
        ok &= [x["artifact"] for x in comp["artifacts"]] == [t_ for t_, _, _ in ARTIFACTS]
        ok &= all((x["records"] == 0) == (x["files"] == []) for x in comp["artifacts"])
        ok &= all(run_dir_ok(u["runDir"]) and hash_form_ok(u["completionSha256"])
                  for u in comp["upstreams"])
        t.check("byte forms and member sets of every emitted record in %s" % v["name"], ok)
    t.check("byte-form checks covered %d emitted records" % n_rec, n_rec > 1000)
    # 7 rule mutations bite
    committed = generate()
    bases = {}
    for v in specs():
        c = ctx(v["name"])
        if not (c["res"]["refused"] and c["res"]["refusals"] != ["X-10"]):
            bases[v["name"]] = canon(compact(derive(c["run"], None, check=False),
                                             len(c["run"]["mentions"])))
    for rule, value, target in RULE_MUTATIONS:
        changed = []
        for v in specs():
            if v["name"] not in bases:
                continue
            c = ctx(v["name"])
            mres = compact(derive(c["run"], {rule: value}, check=False),
                           len(c["run"]["mentions"]))
            if canon(mres) != bases[v["name"]]:
                changed.append(v["name"])
        t.check("rule mutation %s=%r bites (target %s; %d vectors change)"
                % (rule, value, target, len(changed)), target in changed,
                "changed: %s" % changed)
    # 7b refusal-rule mutations (s11 A2): each changes its target's refusals as stated
    for rule, value, target, want in REFUSAL_MUTATIONS:
        c = ctx(target)
        base = canon(derive(c["run"]))
        mres = derive(c["run"], rule if isinstance(rule, dict) else {rule: value})
        t.check("refusal mutation %s=%r bites on %s (refusals %r)" % (rule, value, target, want),
                canon(mres) != base and mres["refusals"] == want,
                "refusals %r" % (mres["refusals"],))
    # 7c same-source search over every vector: X-13 is listed exactly where a same-source
    # MENTION-MENTION decision record exists and the state is S4 (s11 evaluation scope)
    hits = []
    for v in specs():
        c = ctx(v["name"])
        has = same_source_decision(c["run"])
        if has:
            hits.append(v["name"])
        st = c["res"]["state"]
        t.check("same-source scan %s: same-source decision %s, state %s, X-13 %s" % (
            v["name"], has, st, "X-13" in c["res"]["refusals"]),
            (has and st == "S4") == ("X-13" in c["res"]["refusals"]))
    t.check("same-source scan found exactly the X-13 vectors: %s" % ", ".join(hits),
            sorted(hits) == sorted(["adv-p1-violation-minted", "adv-p1-violation-unanchored",
                                    "x13-dblp-dblp-accepted-minted",
                                    "x13-dblp-dblp-accepted-blocked", "x13-dblp-dblp-rejected",
                                    "x13-dblp-dblp-unresolved", "x13-dblp-dblp-conflict",
                                    "x13-openalex-openalex-accepted",
                                    "x13-openalex-openalex-rejected", "x13-duplicate-records",
                                    "x13-with-other-refusals",
                                    "x1-scope-only-x1", "x1-scope-with-x6-x9",
                                    "x1-scope-two-policy-versions",
                                    "rc3-provenance-decoy-same-source",
                                    "rc5-one-record-three-rules",
                                    "assumption-a13-x2-mismatch-with-x13",
                                    "rc11-s3-rejected-with-x13",
                                    "x14-per-record-with-x11-x13"]), "%r" % hits)
    # 7d with X-13 disabled, T-8 alone does not catch a same-source ACC pair whose component also
    # holds an OpenAlex member (record 100 O-3 closed only by X-13)
    c = ctx("x13-dblp-dblp-accepted-minted")
    off = derive(c["run"], {"x13": False})
    t.check("without X-13, x13-dblp-dblp-accepted-minted mints 1 researcher of 3 with no "
            "invariant failing", not off["refused"] and len(off["outputs"]["researchers"]) == 1
            and sum(1 for r in off["outputs"]["membership"] if r["researcherId"]) == 3,
            "%r" % (off.get("refusals"),))
    # 7e transcribed s7.3 orders are themselves sorted as the text says
    t.check("s7.3 transcribed reason order is sorted under UnsignedUtf8",
            STATED_REASON_ORDER == usort(STATED_REASON_ORDER))
    t.check("reference token orders equal the s7.3 transcription",
            CONFLICT_TOKENS == STATED_REASON_ORDER and CHECK_IDS == STATED_CHECK_ORDER
            and UNRESOLVED_TOKENS == ["DECISION_UNRESOLVED", "UNANCHORED_COMPONENT"])
    # 7f A3 pass (record 112), as re-pinned under A4 (RC-16)
    n_rows, ok = 0, True
    for v in specs():
        c = ctx(v["name"])
        o = c["res"].get("outputs")
        if not o:
            continue
        origin = {m["mentionId"]: m["runOfOrigin"] for m in c["run"]["mentions"]}
        for r in o["membership"]:
            n_rows += 1
            ok &= {"J01": "DBLP", "J02": "OPENALEX"}[origin[r["mentionId"]]] == r["source"]
        ok &= all("source" not in m for m in c["run"]["mentions"])
    t.check("RC-3: every membership row's source is its line's run of origin, and no input mention "
            "line has a `source` field (%d rows)" % n_rows, ok and n_rows > 0)
    sub = derive(ctx("rc3-provenance-decoy-x1")["run"], {"x7_source_type": False})
    def no_prov(v):
        # the outputs without the copied provenance entries and the file hashes that bind them
        if isinstance(v, dict):
            return dict((k, no_prov(x)) for k, x in v.items() if k not in ("provenance", "files"))
        if isinstance(v, list):
            return [no_prov(x) for x in v]
        return v
    t.check("RC-3: with the RC-16 sourceType check off, rc3-provenance-decoy-x1 outputs equal x1 "
            "outputs apart from the copied provenance entry (the entry is not read for the "
            "source)", sub.get("outputs") is not None
            and canon(no_prov(sub["outputs"])) == canon(no_prov(ctx("x1")["res"]["outputs"])))
    off = derive(ctx("rc3-provenance-decoy-same-source")["run"],
                 {"source_from_provenance": True, "x7_source_type": False})
    t.check("RC-3: reading provenance.sources (RC-16 off), rc3-provenance-decoy-same-source escapes "
            "X-13 and fails only T-1 (per-row recount by run of origin) and T-14 (the row's "
            "source, A15), not T-8",
            off["refusals"] == ["X-10"] and off["failedInvariants"] == ["T-1", "T-14"],
            "%r %r" % (off["refusals"], off.get("failedInvariants")))
    off2 = compact(derive(ctx("rc3-provenance-decoy-same-source")["run"],
                          {"source_from_provenance": True, "x7_source_type": False},
                          check=False), 3)
    t.check("RC-3: without the invariant check, reading provenance.sources mints 1 researcher of 3",
            len(off2["outputs"]["researchers"]) == 1
            and sum(1 for r in off2["outputs"]["membership"] if r["researcherId"]) == 3)
    # RC-1/RC-11: in every S1 vector the listing holds X-1 and nothing outside {X-1, X-6, X-9};
    # X-6 and X-9 are listed exactly when their own conditions hold
    n_x1, ok = 0, True
    for v in specs():
        c = ctx(v["name"])
        if c["res"]["state"] != "S1":
            continue
        n_x1 += 1
        cfg = c["run"]["config"]
        want = ["X-1"] + (["X-6"] if cfg["outsideInputs"] else []) + (
            ["X-9"] if c["run"]["acc"] != [sha_form(presented_policy_sha(c["run"]))]
            or cfg["maxClusterMembers"] != "1024"
            or sorted(cfg["options"]) != sorted(OPTIONS_IN_FORCE) else [])
        ok &= c["res"]["refusals"] == want
    t.check("RC-1/RC-11: every S1 vector lists exactly X-1 plus X-6 and X-9 where they hold (%d "
            "vectors)" % n_x1, ok and n_x1 == 24)
    c = ctx("x1-scope-only-x1")
    t.check("RC-1: x1-scope-only-x1 holds the conditions of X-2, X-3, X-4, X-5, X-7, X-8, X-11, "
            "X-12 and X-13", derive(c["run"], {"x1_scope_all": True})["refusals"] == [
                "X-1", "X-2", "X-3", "X-4", "X-5", "X-7", "X-8", "X-11", "X-12", "X-13"])
    # 7g A4-A12 generic checks over every vector
    # s0 'Refusal citations', s11 item 3: while DRAFT, X-9 holds in every binding state and X-10 is
    # never evaluated; the state does not depend on the Status row
    # (A16: a stop before the gate pass lists nothing in either state, s11 'Operational stops')
    ok, bad = True, []
    for v in specs():
        c = ctx(v["name"])
        want = sorted((set(c["res"]["refusals"]) - {"X-10", "X-15"}) | {"X-9"},
                      key=lambda x: int(x[2:]))
        if c["res"]["state"] is None:
            want = []
        good = c["draft"]["refusals"] == want and c["draft"]["state"] == c["res"]["state"]
        ok &= good
        if not good:
            bad.append(v["name"])
    t.check("s0/s11: every vector's DRAFT listing is its accepted listing without X-10 and with "
            "X-9, in the same binding state (%d vectors)" % len(specs()), ok, "%r" % bad)
    # order 574 (human order 556 s2): the DRAFT state presents the pinned DRAFT bytes, and the
    # unaccepted-hash regression presents them against ACC holding only the accepted SHA-256:
    # X-9 holds, so every vector gives its DRAFT listing in its own binding state
    ok, bad, n_draft = True, [], 0
    for v in specs():
        c = ctx(v["name"])
        dr = draft_of(c["run"])
        ok &= presented_policy_sha(dr) == DRAFT_SHA256 and dr["acc"] == []
        if v["spec"].get("config", {}).get("policyStatus") == "DRAFT":
            n_draft += 1
            ok &= presented_policy_sha(c["run"]) == DRAFT_SHA256 and not accepts(c["run"])
        r = copy.deepcopy(dr)
        r["acc"] = [sha_form(POLICY_SHA256)]
        got = derive(r)
        good = (got["refusals"] == c["draft"]["refusals"] and got["state"] == c["draft"]["state"]
                and (got["state"] is None or "X-9" in got["refusals"]))
        ok &= good
        if not good:
            bad.append(v["name"])
    t.check("order 574: the DRAFT state presents the pinned DRAFT bytes (%d DRAFT-status vectors), "
            "and the DRAFT bytes against ACC = [accepted SHA-256] give every vector's DRAFT "
            "listing (unaccepted hash: X-9; %d vectors)" % (n_draft, len(specs())),
            ok and n_draft == 6, "%r" % bad)
    # and the live (accepted) bytes against ACC = [DRAFT SHA-256]: X-9 too (x1)
    c = ctx("x1")
    r = copy.deepcopy(c["run"])
    r["acc"] = [sha_form(DRAFT_SHA256)]
    got = derive(r)
    t.check("order 574: x1 with ACC holding only the DRAFT SHA-256: X-9 (its DRAFT listing)",
            got["refusals"] == c["draft"]["refusals"] == ["X-9"] and not accepts(r),
            "%r" % got["refusals"])
    # s11 evaluation scope: S1 lists X-1; S2/S3 list X-2 and only X-2, X-6, X-9; S4 lists neither
    ok, bad = True, []
    for v in specs():
        c = ctx(v["name"])
        st, ls = c["res"]["state"], set(c["res"]["refusals"])
        good = (st == "S1" and "X-1" in ls and ls <= {"X-1", "X-6", "X-9"}) or (
            st in ("S2", "S3") and "X-2" in ls and ls <= {"X-2", "X-6", "X-9"}) or (
            st == "S4" and not ls & {"X-1", "X-2"}) or (st is None and not ls)
        ok &= good
        if not good:
            bad.append(v["name"])
    t.check("s11 evaluation scope: every vector's listing fits its binding state", ok, "%r" % bad)
    counts = {}
    for v in specs():
        st = ctx(v["name"])["res"]["state"]
        counts[st] = counts.get(st, 0) + 1
    t.check("binding states covered: %r" % sorted(counts.items(), key=lambda kv: str(kv[0])),
            all(counts.get(x, 0) > 0 for x in ("S1", "S2", "S3", "S4")))
    # s7.4 T-9 failure inputs (A)-(E): exactly [X-9] while DRAFT and [X-10] once accepted
    t.check("transcription present (policy s7.4 T-9 failure inputs :365)",
            "so the listing is exactly [`X-9`] while DRAFT (X-10 is not evaluated, §11) and "
            "[`X-10`] once accepted." in ptext)
    fi = committed["outputFailureInputs"]
    fi9 = [x for x in fi if x["description"].startswith("T-9 failure input")]
    t.check("s7.4 T-9 failure inputs (A)-(E): %d, each fails T-9, [X-10] accepted, [X-9] DRAFT"
            % len(fi9), len(fi9) == 5 and all("T-9" in x["failedInvariants"]
                                              and x["refusalsAccepted"] == ["X-10"]
                                              and x["refusalsDraft"] == ["X-9"] for x in fi9),
            "%r" % fi9)
    # s11 failure input (n) of record 170 (A13): outputs that differ only in a T-11 diagnostic or
    # one authorship year fail exactly that invariant: [X-9] while DRAFT, [X-10] once accepted
    t.check("transcription present (policy s11 failure input (n) record 170)",
            "(n) The computed outputs differ from their recomputation only in a written "
            "`componentsWithSingleAssertedOrcid` or `orcidsSplitAcrossResearchers` (T-11), or only "
            "in the `year` of one `authorship-v1` line (T-12): no rule other than X-9 and X-10 "
            "holds: S4, exactly [`X-9`] while DRAFT (X-10 is not evaluated) and [`X-10`] once "
            "accepted." in ptext)
    fin = [x for x in fi if x["description"].startswith("(n)")]
    for tid in ("T-11", "T-12"):
        sel = [x for x in fin if x["description"].startswith("(n) " + tid)]
        t.check("s11 (n) %s output-failure inputs: %d, each fails %s (and at most T-14, which "
                "since A15 recomputes every table value), [X-10] accepted, [X-9] DRAFT"
                % (tid, len(sel), tid),
                len(sel) >= 3 and all(tid in x["failedInvariants"]
                                      and set(x["failedInvariants"]) <= set([tid, "T-14"])
                                      and x["refusalsAccepted"] == ["X-10"]
                                      and x["refusalsDraft"] == ["X-9"] for x in sel), "%r" % sel)
    # T-11 and T-12 off (mutations): each (n) input of that invariant is no longer refused
    for tid, rule in (("T-11", "t11"), ("T-12", "t12")):
        ok = True
        for name, desc, fn, want in output_mutations():
            if not desc.startswith("(n) " + tid):
                continue
            c = ctx(name)
            o = copy.deepcopy(c["res"]["outputs"])
            fn(o, c)
            R = dict(DEFAULT_RULES)
            R[rule] = False
            ok &= tid not in [x for x, _ in check_invariants(c["run"], o, None, R)]
        t.check("rule mutation %s=False: every (n) %s output-failure input then escapes %s"
                % (rule, tid, tid), ok)
    # s11 failure inputs (o) and (p) of record 204 (A14 RC-57, RC-58): outputs that differ from
    # their recomputation only in the authorship-v1 lines (T-12) or the review items (T-13)
    for tag, quote in (("(o)", "(o) The computed outputs differ from their recomputation only in "
                               "the `authorship-v1` lines (T-12)"),
                       ("(p)", "(p) The computed outputs differ from their recomputation only in "
                               "the review items (T-13)")):
        t.check("transcription present (policy s11 failure input %s record 204)" % tag,
                quote in ptext and "S4, exactly [`X-9`] while DRAFT (X-10 is not evaluated) and "
                "[`X-10`] once accepted." in ptext)
    for tag, tid, n_min in (("(o)", "T-12", 20), ("(p)", "T-13", 20)):
        sel = [x for x in fi if x["description"].startswith(tag)]
        t.check("s11 %s output-failure inputs: %d, each fails %s, [X-10] accepted, [X-9] DRAFT"
                % (tag, len(sel), tid),
                len(sel) >= n_min and all(tid in x["failedInvariants"]
                                          and x["refusalsAccepted"] == ["X-10"]
                                          and x["refusalsDraft"] == ["X-9"] for x in sel),
                "%r" % [x["description"] for x in sel if tid not in x["failedInvariants"]
                        or x["refusalsAccepted"] != ["X-10"]])
    # each (o) kind (a) missing per class, (b) duplicate, (c) extra, (d) per member is present
    descs = [x["description"] for x in fi if x["description"].startswith("(o)")]
    t.check("s11 (o): missing for each of the five classes, byte-equal and other-byte duplicates, "
            "extra, and a differing value of each member workId, position, year, resolution, "
            "researcherId",
            all(any(d.startswith("(o) T-12 (a) missing: no line for a %s mention" % c)
                    for d in descs) for c in CLASSES)
            and any("byte-equal" in d for d in descs) and any("other bytes" in d for d in descs)
            and any(d.startswith("(o) T-12 (c)") for d in descs)
            and all(any(d.startswith("(o) T-12 (d) %s:" % m) for d in descs)
                    for m in AUTHORSHIP_FIELDS[1:6]))
    # negative-control readings: T-12 year-only (the A13 reading) misses every (a), (b) and the
    # (d) workId, position and resolution inputs; T-13 off misses every (p) input
    for rule, value, tid, pick in (
            ("t12_year_only", True, "T-12",
             lambda d: d.startswith("(o) T-12 (a)")
             or d.startswith("(o) T-12 (b) duplicate: a second, byte-equal")
             or d.startswith("(o) T-12 (d) workId") or d.startswith("(o) T-12 (d) position")
             or d.startswith("(o) T-12 (d) resolution")),
            ("t13", False, "T-13", lambda d: d.startswith("(p)"))):
        n_sel, ok = 0, True
        for name, desc, fn, want in output_mutations():
            if not pick(desc):
                continue
            n_sel += 1
            c = ctx(name)
            o = copy.deepcopy(c["res"]["outputs"])
            fn(o, c)
            R = dict(DEFAULT_RULES)
            R[rule] = value
            ok &= tid not in [x for x, _ in check_invariants(c["run"], o, None, R)]
        t.check("rule mutation %s=%r: %d output-failure inputs then escape %s" % (
            rule, value, n_sel, tid), ok and n_sel >= 15)
    # A15 output-failure inputs (z), (ag), (ah) and the members no invariant recomputes: each (z),
    # (ag), (ah) input fails its invariant, [X-10] once accepted and [X-9] while DRAFT; each
    # (closed) input fails none
    sel = [x for x in fi if x["description"][:3] == "(z)" or x["description"][:4] in ("(ag)",
                                                                                     "(ah)")]
    t.check("s11 (z), (ag), (ah) output-failure inputs: %d, each [X-10] accepted, [X-9] DRAFT, "
            "never X-15" % len(sel), len(sel) >= 50 and all(
                x["refusalsAccepted"] == ["X-10"] and x["refusalsDraft"] == ["X-9"] and
                x["failedInvariants"] for x in sel),
            "%r" % [x["description"] for x in sel if x["refusalsAccepted"] != ["X-10"]])
    sel = [x for x in fi if x["description"].startswith("(closed)")]
    t.check("s2.2 Closed: %d inputs that change only runDir, files, jobs or a schemaVersion fail "
            "no invariant and are not refused once accepted" % len(sel),
            len(sel) == 4 and all(x["failedInvariants"] == [] and x["refusalsAccepted"] == []
                                  and x["refusalsDraft"] == ["X-9"] for x in sel))
    for rule, value, tid, pick in (
            ("t10_full", False, "T-10",
             lambda d: d.startswith("(z) T-10") and "extra" not in d),
            ("t14", False, "T-14",
             lambda d: d.startswith("(z) T-14") or d.startswith("(ag) T-14")
             or d.startswith("(ah)")),
            ("t14_completion", False, "T-14", lambda d: d.startswith("(ag) T-14")),
            ("t14_lenient_cells", True, "T-14",
             lambda d: d.startswith("(z) T-14") and "JSON number" in d),
            ("t12_provenance", False, "T-12", lambda d: d.startswith("(z) T-12")),
            ("t13_provenance", False, "T-13", lambda d: d.startswith("(z) T-13 provenance"))):
        n_sel, ok = 0, True
        for name, desc, fn, want in output_mutations():
            if not pick(desc):
                continue
            n_sel += 1
            c = ctx(name)
            o = copy.deepcopy(c["res"]["outputs"])
            fn(o, c)
            R = dict(DEFAULT_RULES)
            R[rule] = value
            ok &= tid not in [x for x, _ in check_invariants(c["run"], o, None, R)]
        t.check("rule mutation %s=%r: %d output-failure inputs then escape %s" % (
            rule, value, n_sel, tid), ok and n_sel >= 1)
    # s7.6, s11 (ah) (A15b RC-108): X-15 is decided on the rows as T-14 recomputes them; decided on
    # the implementation's computed row (the wrong reading), (ah) would list X-15 instead of X-10
    for name, desc, fn, want in output_mutations():
        if not desc.startswith("(ah) T-14 the computed researcher row's displayName"):
            continue
        c = ctx(name)
        o = copy.deepcopy(c["res"]["outputs"])
        fn(o, c)
        recs = evaluate(c["run"])["records"]
        t.check("X-15 on recomputed rows: (ah) lists [X-10]; with x15_on_computed it would list "
                "X-15", listing_with_outputs(c["run"], o) == ["X-10"]
                and x15_holds(c["run"], recs, o, dict(DEFAULT_RULES, x15_on_computed=True))
                and not x15_holds(c["run"], recs, o, DEFAULT_RULES))
    # T-12 and T-13 are independent recomputations: on every computed vector they equal what emit
    # writes (two implementations written apart agree), and every review item ID is the A-25
    # function of its key
    n_rc, ok, bad = 0, True, []
    for v in specs():
        c = ctx(v["name"])
        o = c["res"].get("outputs")
        if not o:
            continue
        n_rc += 1
        rc = recompute_all(c["run"], evaluate(c["run"])["records"])

        def same_set(written, expected):
            return sorted(canon(strip_schema(x)) for x in written) == sorted(
                canon(x) for x in expected)

        good = same_set(o["authorship"], rc["lines"].values())
        good &= same_set(o["reviewItems"], rc["items"].values())
        good &= same_set(o["mappingDecisions"], rc["derived"].values())
        good &= same_set(o["membership"], rc["membership"].values())
        good &= same_set(o["researchers"], rc["researchers"].values())
        good &= canon(strip_schema(o["table"])) == canon(rc["table"])
        good &= all(it["reviewItemId"] == review_item_id(it["kind"], it.get("componentDigest")
                                                         or it.get("researcherIds"))
                    for it in o["reviewItems"])
        good &= len(o["authorship"]) == len(o["membership"])
        ok &= good
        if not good:
            bad.append(v["name"])
    t.check("T-10/T-12/T-13/T-14 recomputation (recompute_all, written apart from emit) equals "
            "the derived decisions, authorship lines, review items, membership rows, researcher "
            "rows and the table, one line per membership row, on every computed vector (%d)" % n_rc,
            ok and n_rc > 0, "%r" % bad)
    # s7.1 'Header byte forms' (A14 RC-60): every completion SHA-256 in the header, of all five
    # runs, the decision run's own included, is sha256: + 64 lowercase hex
    n_h, ok = 0, True
    for v in specs():
        o = ctx(v["name"])["res"].get("outputs")
        if not o:
            continue
        for r in o["table"]["header"]["upstreams"]:
            n_h += 1
            ok &= hash_form_ok(r["completionSha256"])
        n_h += 1
        ok &= hash_form_ok(o["table"]["header"]["resolution"]["policySha256"])
    t.check("RC-60: every header completionSha256 is sha256: + 64 lowercase hex (%d values)" % n_h,
            ok and n_h > 0)
    # s2.1 completion read (A14 RC-59): label-only mutations (no listing changes) bite on dcReads
    for rule, target, want in COMPLETION_LABEL_MUTATIONS:
        c = ctx(target)
        base = evaluate(c["run"])
        mut = evaluate(c["run"], dict(DEFAULT_RULES, **{rule: True}))
        t.check("completion label mutation %s on %s: entry 0 %s -> %s, listing unchanged %r" % (
            rule, target, base["dcReads"][0]["completion"], want, base["refusals"]),
            mut["dcReads"][0]["completion"] == want != base["dcReads"][0]["completion"]
            and mut["refusals"] == base["refusals"])
    # s11 (q) note: a FIFO at the completion's name never blocks this reference (PE-15): no vector
    # derives a blocked result; with the completion opened (negative control), (q) FIFO blocks
    t.check("no vector blocks (PE-15: the first read rejects a FIFO before any open)",
            not any(ctx(v["name"])["res"].get("blocked") for v in specs()))
    # T-11 is an independent recomputation: it agrees with the reference table on every vector
    n_t11, ok, bad = 0, True, []
    for v in specs():
        c = ctx(v["name"])
        o = c["res"].get("outputs")
        if not o:
            continue
        n_t11 += 1
        single, split_n = t11_recompute(c["run"], evaluate(c["run"])["records"])
        good = (o["table"]["rows"]["ALL"]["componentsWithSingleAssertedOrcid"] == dec(single)
                and o["table"]["rows"]["ALL"]["orcidsSplitAcrossResearchers"] == dec(split_n)
                and dec(split_n) == dec(sum(1 for it in o["reviewItems"]
                                            if it["kind"] == "ORCID_SPLIT_ACROSS_RESEARCHERS")))
        ok &= good
        if not good:
            bad.append(v["name"])
    t.check("T-11 recomputation equals the written diagnostics, and the split item count equals "
            "orcidsSplitAcrossResearchers, on every computed vector (%d)" % n_t11,
            ok and n_t11 > 0, "%r" % bad)
    # s4.4 review-item keys unique within a run; split items share no researcher and copy no
    # ORCID value
    ok, n_items = True, 0
    for v in specs():
        c = ctx(v["name"])
        o = c["res"].get("outputs")
        if not o:
            continue
        keys = [(it["kind"], it.get("componentDigest") or tuple(it["researcherIds"]))
                for it in o["reviewItems"]]
        ok &= len(keys) == len(set(keys))
        rids = [r for it in o["reviewItems"] if it["kind"] == "ORCID_SPLIT_ACROSS_RESEARCHERS"
                for r in it["researcherIds"]]
        ok &= len(rids) == len(set(rids))
        vals = set(ob["value"] for ob in c["run"]["observations"] if "value" in ob)
        for it in o["reviewItems"]:
            n_items += 1
            ok &= not any(v2 in json.dumps(it) for v2 in vals)
    t.check("s4.4 review-item keys unique, split items share no researcher, no item copies an "
            "identifier value (%d items)" % n_items, ok and n_items > 0)
    # s6.3 (A7, RC-39): every authorship year is the year of the one decoding works line of the
    # mention's run of origin with the mention's workId (recomputed here independently)
    n_auth, ok = 0, True
    for v in specs():
        c = ctx(v["name"])
        o = c["res"].get("outputs")
        if not o:
            continue
        mline = {m["mentionId"]: m for m in c["run"]["mentions"]}
        for a in o["authorship"]:
            m = mline[a["mentionId"]]
            ys = [w["year"] for w in c["run"]["works"] if w.get("decodes", True)
                  and w["runOfOrigin"] == m["runOfOrigin"] and w["workId"] == m["workId"]]
            n_auth += 1
            ok &= len(ys) == 1 and a["year"] == ys[0]
    t.check("RC-39: every authorship year is its work's year in the mention's run of origin (%d "
            "lines)" % n_auth, ok and n_auth > 0)
    # s2.2 Closed, s3 framing: unread members and a missing final LF change no output (the header's
    # decision completion SHA-256 aside, because the completion lists other file bytes)
    def strip_dc(o):
        o = copy.deepcopy(o)
        for u in o["table"]["header"]["upstreams"] + o["completion"]["upstreams"]:
            if u["role"] == "DECISION":
                u["completionSha256"] = None
        for a_ in o["completion"]["artifacts"]:
            a_["files"] = None
        return canon(o)
    for nm in ("rc26-no-final-lf", "rc31-unread-members", "r121-f2", "rc44-rundir-through-link"):
        o = ctx(nm)["res"].get("outputs")
        base = copy.deepcopy(ctx("x1")["res"]["outputs"])
        if nm == "r121-f2":
            for u in base["table"]["header"]["upstreams"] + base["completion"]["upstreams"]:
                if u["role"] == "DBLP_EXTRACT":
                    u["policyVersion"] = "dblp-slice-v2"
        t.check("%s outputs equal x1 outputs (apart from what the input changes in the header)"
                % nm, o is not None and strip_dc(o) == strip_dc(base))
    t.check("s3 line framing: b'a\\nb' and b'a\\nb\\n' give 2 lines, b'' none, b'\\n' one "
            "empty line", split_lines(b"a\nb") == [b"a", b"b"] and split_lines(b"a\nb\n") ==
            [b"a", b"b"] and split_lines(b"") == [] and split_lines(b"\n") == [b""])
    t.check("s2.1 listed-path rule: absolute, '.', '..', empty, '//' and trailing '/' refused; "
            "'decisions/part-0' accepted",
            not any(path_ok(p) for p in ("/a", "./a", "a/../b", "", "a//b", "a/", ".", ".."))
            and path_ok("decisions/part-0") and path_ok("a.b/..c/d.."))
    # 8 output mutations: each invariant catches its broken output
    for name, desc, fn, want in output_mutations():
        c = ctx(name)
        out = copy.deepcopy(c["res"]["outputs"])
        fn(out, c)
        got = sorted(set(x for x, _ in check_invariants(c["run"], out)), key=lambda x: int(x[2:]))
        t.check("output mutation %s on %s -> %s" % (desc, name, want or "no invariant"),
                (want in got) if want else got == [], "failed %s" % got)
    # 9 OC-5 inputDigest framing
    def rview(o):
        d = o["mappingDecisions"][0]
        row = [x for x in o["membership"] if x["mentionId"] == d["leftId"]][0]
        return {"componentDigest": row["componentDigest"],
                "citedDecisionIds": d["citedDecisionIds"],
                "anchorObservationIds": d["anchorObservationIds"],
                "anchorGroupId": d["anchorGroupId"], "researcherId": d["rightId"]}

    c = ctx("x8")
    r = rview(c["res"]["outputs"])
    md = [d for d in c["res"]["outputs"]["mappingDecisions"]]
    manual = b"".join(field(x) for x in [MAPPING_TAG, "v1", r["componentDigest"],
                                         str(len(r["citedDecisionIds"]))] + r["citedDecisionIds"]
                      + RUNG2 + [str(len(r["anchorObservationIds"]))] + r["anchorObservationIds"]
                      + [r["anchorGroupId"], r["researcherId"]])
    t.check("OC-5 inputDigest is SHA-256 of the hand-framed preimage (x8)",
            all(d["inputDigest"] == sha256hex(manual) for d in md) and len(md) == 2)
    t.check("OC-5 inputDigest is 64 lowercase hex with no prefix",
            all(len(d["inputDigest"]) == 64 and d["inputDigest"] == d["inputDigest"].lower()
                and all(ch in "0123456789abcdef" for ch in d["inputDigest"]) for d in md))
    c1 = ctx("x1")
    r1 = rview(c1["res"]["outputs"])
    manual_null = preimage(MAPPING_TAG, "v1", [r1["componentDigest"], "1"] + r1["citedDecisionIds"]
                           + RUNG2 + ["1"] + r1["anchorObservationIds"] + ["", r1["researcherId"]])
    t.check("OC-5 null anchorGroupId is the zero-length field 0:, (x1)",
            c1["res"]["outputs"]["mappingDecisions"][0]["inputDigest"] == sha256hex(manual_null)
            and b"0:," in manual_null)
    base = (r["componentDigest"], r["citedDecisionIds"], RUNG2, r["anchorObservationIds"],
            r["anchorGroupId"], r["researcherId"])
    d0 = mapping_input_digest(*base)
    variants = [
        ("componentDigest", ("0" * 64,) + base[1:]),
        ("cited IDs", (base[0], base[1] + ["md2:" + "0" * 32]) + base[2:]),
        ("rulesFired", base[:2] + (RUNG1_INACTIVE,) + base[3:]),
        ("anchorObservationIds", base[:3] + ([],) + base[4:]),
        ("anchorGroupId", base[:4] + (None,) + base[5:]),
        ("researcherId", base[:5] + ("scr1:" + "0" * 32,)),
    ]
    for nm, args in variants:
        t.check("OC-5 inputDigest changes with " + nm, mapping_input_digest(*args) != d0)
    t.check("OC-5 inputDigest independent of list order (sorted under UnsignedUtf8)",
            mapping_input_digest(base[0], list(reversed(base[1])), base[2], base[3], base[4],
                                 base[5]) == d0)
    t.check("OC-5 members of one researcher get distinct left endpoints (x8)",
            len(set(d["leftId"] for d in md)) == 2)
    # 9b s9 #3 md2 (A15 RC-70, A15b RC-112): the hand-framed preimage of an emitted ID, and of an
    # input pair record's ID
    d0 = c1["res"]["outputs"]["mappingDecisions"][0]
    hand = (field(MD2_TAG) + field("v1") + field(MR) + field(d0["leftId"])
            + field(d0["rightId"]) + field(SNAP_DBLP) + field(SNAP_OA) + field(LABEL)
            + field(d0["inputDigest"]))
    t.check("md2 of the x1 derived decision is md2: + the first 32 hex of SHA-256 of the "
            "hand-framed s9 #3 preimage (tag, v1, MENTION_RESEARCHER, mention, researcher, J01 and "
            "J02 snapshots, researcher-resolution-v1, inputDigest)",
            d0["decisionId"] == "md2:" + sha256hex(hand)[:32])
    rec0 = decode_decision(line_bytes(c1["run"]["slots"]["decision"][0]["tree"][DECISION_FILE][
        "lines"][0]))
    hand2 = b"".join(field(x) for x in [MD2_TAG, "v1", MM, rec0["leftId"], rec0["rightId"],
                                        rec0["dblpSnapshot"], rec0["openalexSnapshot"],
                                        rec0["decisionPolicyVersion"], rec0["inputDigest"]])
    t.check("md2 of the x1 input record is the s9 #3 function of its own members",
            rec0["decisionId"] == "md2:" + sha256hex(hand2)[:32] and rec0["matchPath"] ==
            DEFAULT_MATCH_PATH and list(rec0) == MD2_MEMBERS)
    # 9c s4.4 rqi1 preimages (A15 RC-73), against the bytes computed in record 238 T-2 (this
    # owner's step-2 check, made before this refresh)
    x2o = ctx("x2")["res"]["outputs"]
    it2 = [i for i in x2o["reviewItems"] if i["kind"] == "COMPONENT_BLOCKED"][0]
    pre2 = review_item_preimage("COMPONENT_BLOCKED", it2["componentDigest"])
    t.check("rqi1 COMPONENT_BLOCKED (x2): preimage of 128 bytes "
            "30:scholarchain.review-queue-item,2:v1,17:COMPONENT_BLOCKED,64:fdc58043...84bc2, -> "
            "rqi1:7ff75bc4c4bfc682543470166cc9aa65 (record 238 T-2)",
            len(pre2) == 128 and pre2 == (b"30:scholarchain.review-queue-item,2:v1,"
                                          b"17:COMPONENT_BLOCKED,64:fdc580436af5d38dc2da48c762c5c7c1"
                                          b"270e69d9a7b3091920084a653e584bc2,")
            and it2["reviewItemId"] == "rqi1:7ff75bc4c4bfc682543470166cc9aa65")
    x10o = ctx("x10")["res"]["outputs"]
    it10 = [i for i in x10o["reviewItems"] if i["kind"] == "ORCID_SPLIT_ACROSS_RESEARCHERS"][0]
    pre10 = review_item_preimage("ORCID_SPLIT_ACROSS_RESEARCHERS", it10["researcherIds"])
    t.check("rqi1 ORCID_SPLIT_ACROSS_RESEARCHERS (x10): preimage of 159 bytes -> "
            "rqi1:0c7882910e997a102a5e71ddec46cf6c (record 238 T-2)",
            len(pre10) == 159 and pre10 == (
                b"30:scholarchain.review-queue-item,2:v1,30:ORCID_SPLIT_ACROSS_RESEARCHERS,1:2,"
                b"37:scr1:87f959c75d805b7a2c909da120c09446,"
                b"37:scr1:ac996d4e59f951b082321387d650e3c2,")
            and it10["reviewItemId"] == "rqi1:0c7882910e997a102a5e71ddec46cf6c")
    # 9d A15c / A15d (records 249, 259; order 263)
    a15d_text = [
        # D-3 (RC-132), worded in A15e as one result for every input (RC-144, record 269)
        "and every input has exactly one result: a computed completion value that its encoder "
        "refuses while every invariant T-1 to T-14 holds, no other emitted record's encoder "
        "refuses and X-15 does not hold is an operational stop (§11, \"Operational stops\"), which "
        "lists no X-ID, publishes nothing and stages no completion, and it still fails closed; "
        "when X-15 holds, X-15 does, whatever any encoder does; and when X-15 does not hold and an "
        "invariant fails, or another emitted record's encoder refuses (which the design rule above "
        "makes a failure of T-9 to T-14), X-10 holds whatever the completion's encoder does (§11: "
        "X-10 is evaluated only when no other rule, X-15 included, holds).",
        "and an operational stop for a completion value refused while every invariant T-1 to T-14 "
        "holds, no other emitted record's encoder refuses and X-15 does not hold",
        "a computed completion value that its encoder refuses while T-1 to T-14 all hold, no other "
        "emitted record's encoder refuses and X-15 does not hold (§7.6, \"An emitted record that "
        "cannot be encoded\")",
        # copy-pass stops and binding (A15e RC-146, RC-147, record 269)
        "In the copy pass these rows decide no binding; \"Staged copy\" below states their results "
        "there.",
        "or when one of its reads, a copy or a copy's verification fails (\"Staged copy\" items (2) "
        "and (3) state every copy-pass stop)",
        # gate pass and copy pass (RC-124, RC-133, RC-138)
        "Only the gate pass's classification decides binding; the copy pass's classification "
        "decides only whether the run continues or stops operationally (record 255 C-1).",
        "The copy pass copies exactly the files that the gate pass's Dc lists, and verifies each "
        "copy against the SHA-256 that the gate pass's Dc lists for that file; it never takes a "
        "file list or a hash from its own read of Dc.",
        "any classification of the copy pass other than the run directory opening with a "
        "`SecureDirectoryStream`, the completion and each listed file present and the outcome "
        "accepted, and a completion whose copy-pass bytes differ from its gate-pass bytes, is an "
        "operational stop.",
        "the copy pass never changes what a rule decided on the gate pass.",
        "A rule decided before computation (X-1 to X-9 and X-11 to X-14) refuses the run before it "
        "writes any output or creates its run directory, on the decision lines of the "
        "decision-run gate's gate pass",
        # N5 (RC-129)
        "and a Dc that lists `run-outcome.json` makes the gate pass read that file twice, once by "
        "the outcome read (o) and once as a listed file, whose lines are then not decision records "
        "and raise X-7 (in S4), so that input still fails closed.",
        # s3.1 lists (RC-141)
        "No structural rule constrains the order or the distinctness of the lists `rulesFired`, "
        "`reasonCodes` and `features`: where the table above lets them be non-empty, entries in "
        "any order and repeated entries decode, and the encoder writes them in their stored "
        "order, so a reordered list is another record with other canonical bytes, not a "
        "non-canonical line",
        "`CandidateFeature.value` is a count from 0 to 2^53",
        # A14 annotations (RC-122, RC-123, RC-139)
        "**Reading an A14 annotation (record 246 F2).** An A14 annotation gives the listing that "
        "A14's rules give the A14 form of the input's line",
        "Each A14 listing below adds X-9 while DRAFT.",
    ]
    for q_ in a15d_text:
        t.check("A15c/A15d policy text present: " + q_[:90], q_ in ptext)
    # A14-annotation audit: the A14 form of each annotated input (structure_problem a14_form,
    # derived from s11 'Reading an A14 annotation' and s3.1 cases (1)-(5)) gives the stated A14
    # listing once accepted, and with X-9 while DRAFT; this reference's own A14-era vectors had
    # the same listing under A14 (record 248, changed expected outputs (1)-(4))
    a14_audit = [
        ("(v)", "(A14: [`X-7`], because its null `matchPath` did not decode under A14; §3.1 "
         "case (5))", ["r226-v", "r226-v-rejected", "r226-v-unresolved", "r226-v-conflict",
                       "r226-v-orcid-target"], ["X-7"]),
        ("(v-prime)", "A14: [`X-7`], as for (v), because a line that does not decode is not a "
         "record for X-1", ["r226-v-prime"], ["X-7"]),
        ("(w)", "(A14: [`X-7`], because of (v)'s null `matchPath`;", ["r226-w"], ["X-7"]),
        ("(w) with a matchPath value, case (1)", "the same line with a `matchPath` value was "
         "[`X-3`, `X-5`] under A14, or [`X-3`, `X-5`, `X-14`] when ACCEPTED with "
         "`LLM_ADJUDICATED`, §3.1 case (1)", ["rc6-researcher-endpoint-reversed"],
         ["X-3", "X-5"]),
        ("(w) with matchPath LLM_ADJUDICATED, case (1)", "the same line with a `matchPath` value "
         "was [`X-3`, `X-5`] under A14, or [`X-3`, `X-5`, `X-14`] when ACCEPTED with "
         "`LLM_ADJUDICATED`", ["r246-case1-reversed-llm"], ["X-3", "X-5", "X-14"]),
        ("(w-prime)", "the listing of (w) (A14: [`X-3`, `X-5`])",
         ["r226-w-prime", "r226-w-prime-work-mention"], ["X-3", "X-5"]),
        ("case (2), the only line deciding its candidate", "(with X-4 already under A14 where the "
         "line was the only one deciding its candidate", ["r256-case2-only-line"],
         ["X-3", "X-4", "X-5"]),
        ("(w-double-prime)", "once accepted (A14: [`X-3`]).", ["r226-w-dprime"], ["X-3"]),
        ("(w-triple-prime)", "(A14: not refused once accepted, [`X-9`] while DRAFT, because A14 "
         "did not require the ID to be that function;", ["r226-w-tprime", "r226-w-tprime-old-tag",
                                                         "r204-u-control-other-valid-id"], []),
        ("(x) MENTION_RESEARCHER matchPath", "a MENTION_RESEARCHER line with a non-null "
         "`matchPath` was [`X-3`, `X-5`], or [`X-3`, `X-5`, `X-14`] when ACCEPTED with "
         "`LLM_ADJUDICATED`, §3.1 case (5)", ["r226-x-mr-matchpath-probabilistic"],
         ["X-3", "X-5"]),
        ("(x) MENTION_RESEARCHER matchPath LLM_ADJUDICATED", "or [`X-3`, `X-5`, `X-14`] when "
         "ACCEPTED with `LLM_ADJUDICATED`, §3.1 case (5)",
         ["r226-x-mr-matchpath-llm-adjudicated", "x14-author-mention-researcher-llm"],
         ["X-3", "X-5", "X-14"]),
        ("(x) MENTION_RESEARCHER matchPath, E5-C configuration (X-9)", "a MENTION_RESEARCHER line "
         "with a non-null `matchPath` was [`X-3`, `X-5`]", ["adv-e5c-config-and-decision"],
         ["X-3", "X-5", "X-9"]),
        ("(x) MENTION_RESEARCHER candidateId", "a MENTION_RESEARCHER line with a non-null "
         "`candidateId` and (v)'s null `matchPath` was [`X-7`], as (v)", ["r226-x-mr-candidate"],
         ["X-7"]),
    ]
    a14_recorded = {   # this reference's A14-era listings (record 248, changes (1)-(4))
        "adv-e5c-config-and-decision": ["X-3", "X-5", "X-9"],
        "rc6-researcher-endpoint-reversed": ["X-3", "X-5"],
        "x14-author-mention-researcher-llm": ["X-3", "X-5", "X-14"],
        "r204-u-control-other-valid-id": []}
    a14 = dict(DEFAULT_RULES, a14_form=True)
    for case, quote, names, want in a14_audit:
        t.check("A14 annotation %s quoted in the policy" % case, quote in ptext, quote[:60])
        for nm in names:
            c = ctx(nm)
            got = derive(c["run"], a14)
            gotd = derive(draft_of(c["run"]), a14)
            wantd = sorted(set(want) | {"X-9"}, key=lambda x: int(x[2:]))
            t.check("A14 annotation %s: %s A14 form %r once accepted, %r while DRAFT" % (
                case, nm, want, wantd), got["refusals"] == want and gotd["refusals"] == wantd,
                "%r %r" % (got["refusals"], gotd["refusals"]))
            if nm in a14_recorded:
                t.check("A14 annotation %s agrees with this reference's A14-era vector %s %r "
                        "(record 248)" % (case, nm, a14_recorded[nm]),
                        a14_recorded[nm] == want == got["refusals"])
    for quote in ("a pair-kind line with a non-null `citedDecisionIds` has no A14 form, because "
                  "A14 had no such member",
                  "A14 fixed no nullness of these members by kind, so whether the line decoded "
                  "was the codec's decision and A14 stated no listing"):
        t.check("A14 annotation without a pinnable A14 listing quoted (not audited): " + quote[:50],
                quote in ptext)
    t.check("A14-era vectors audited: every record 248 A14 listing is an annotated case",
            all(any(nm in names for _, _, names, _ in a14_audit) for nm in a14_recorded))
    moved = sorted(v["name"] for v in specs()
                   if derive(ctx(v["name"])["run"], a14)["refusals"] != ctx(v["name"])["res"][
                       "refusals"])
    # an annotated input whose A14 listing equals its A15 listing ((w) and the (x) candidateId
    # sub-case, both [X-7]) does not move
    want_moved = sorted(set(nm for _, _, names, w_ in a14_audit for nm in names
                            if w_ != ctx(nm)["res"]["refusals"]) | {
        "r259-copy-after-refusal", "r259-d3-encoder-after-refusal",
        "r257-list-mr-rules-fired-reversed"})
    t.check("s3.1 'no earlier input changes listing' under cases (1)-(5): the A14 form moves "
            "exactly the annotated inputs whose listing changed and the three A15d vectors built "
            "on (v) (%d)"
            % len(moved), moved == want_moved, "%r" % sorted(set(moved) ^ set(want_moved)))
    # D-3 (RC-126, RC-132) on vectors
    for nm, want in (("r259-d3-encoder-refuses", ("stop", ENCODER_STOP)),
                     ("r259-d3-x15-and-encoder", ("refused", ["X-15"])),
                     ("r259-d3-encoder-after-refusal", ("refused", ["X-3", "X-5"])),
                     ("r259-copy-stop-and-encoder", ("stop", "COPY_PASS_RUN_DIRECTORY"))):
        r_ = ctx(nm)["res"]
        got = ("stop", r_.get("operationalStop")) if r_.get("operationalStop") else (
            "refused", r_["refusals"])
        t.check("D-3 %s -> %r, [X-9] while DRAFT" % (nm, want), got == want
                and ctx(nm)["draft"]["refusals"] == sorted(
                    (set(r_["refusals"]) - {"X-15"}) | {"X-9"}, key=lambda x: int(x[2:])),
                "%r" % (got,))
    base_o = ctx("x1")["res"]["outputs"]
    for nm in ("r259-d3-encoder-accepts-control", "r259-copy-control-same",
               "r259-copy-outcome-bytes-changed-accepted"):
        o = ctx(nm)["res"].get("outputs")
        t.check("%s completes with x1's outputs" % nm, o is not None and canon(o) == canon(base_o))
    for nm in ("r257-list-rules-fired-unsorted", "r257-list-rules-fired-repeated",
               "r257-list-reason-codes-unsorted-repeated", "r257-list-features-unsorted-repeated",
               "r257-list-feature-value-max"):
        o = ctx(nm)["res"].get("outputs")
        t.check("%s completes with x1's outputs apart from the decision completion SHA-256 (the "
                "input line's bytes differ)" % nm, o is not None and strip_dc(o) == strip_dc(
                    base_o))
    # D-3 on the output-failure inputs: decided by the invariants, X-15 first, encoder last
    sel = [x for x in fi if x["description"].startswith("(d3)")]
    ok, bad = True, []
    for x in sel:
        refuses = x["completionEncoder"] == "refuses"
        if x["failedInvariants"]:
            good = x["resultAccepted"] == "REFUSED" and x["refusalsAccepted"] == ["X-10"]
        else:
            good = refuses and x["resultAccepted"] == "OPERATIONAL_STOP" and \
                x["refusalsAccepted"] == []
        good &= x["refusalsDraft"] == ["X-9"]
        ok &= good
        if not good:
            bad.append(x["description"])
    t.check("D-3: %d (d3) inputs: X-10 whenever an invariant fails, whatever the encoder does; an "
            "operational stop only when the encoder refuses and every invariant holds; [X-9] "
            "while DRAFT" % len(sel), ok and len(sel) == 9 and sum(
                1 for x in sel if x["resultAccepted"] == "OPERATIONAL_STOP") == 3, "%r" % bad)
    two = [x for x in sel if "counter-example" in x["description"]]
    t.check("D-3 two-cause case (record 257 (3)): records off by one and a refused runDir -> "
            "[X-10] (T-14), never two outcomes", len(two) == 1 and two[0]["refusalsAccepted"] ==
            ["X-10"] and "T-14" in two[0]["failedInvariants"])
    sel_c = [x for x in fi if x["description"].startswith("(closed)")]
    t.check("(closed) inputs: the encoder accepts, so the run completes (PRODUCED)",
            len(sel_c) == 4 and all(x["completionEncoder"] == "accepts" and x["resultAccepted"] ==
                                    "PRODUCED" for x in sel_c))
    sel_l = [x for x in fi if x["description"].startswith("(list)")]
    t.check("(list) an emitted derived decision with its rulesFired reordered fails T-10: [X-10]",
            len(sel_l) == 1 and "T-10" in sel_l[0]["failedInvariants"]
            and sel_l[0]["refusalsAccepted"] == ["X-10"] and sel_l[0]["refusalsDraft"] == ["X-9"])
    for rule, pick, want_res in (
            ("encoder_suppresses_x10", lambda x: x["completionEncoder"] == "refuses"
             and x["failedInvariants"], "OPERATIONAL_STOP"),
            ("encoder_refusal_x10", lambda x: x["completionEncoder"] == "refuses"
             and not x["failedInvariants"], "REFUSED")):
        n_sel, ok = 0, True
        for name, desc, fn, want in output_mutations():
            if not desc.startswith("(d3)"):
                continue
            rec = [x for x in sel if x["description"] == desc][0]
            if not pick(rec):
                continue
            n_sel += 1
            c = ctx(name)
            o = copy.deepcopy(c["res"]["outputs"])
            fn(o, c)
            got = result_with_outputs(c["run"], o, encoder_refuses_in(desc),
                                      dict(DEFAULT_RULES, **{rule: True}))
            ok &= got[0] == want_res
        t.check("D-3 wrong reading %s: %d (d3) inputs then give %s" % (rule, n_sel, want_res),
                ok and n_sel >= 3)
    # the copy pass (RC-124, RC-133): every stop is S4, lists nothing, publishes nothing, and while
    # DRAFT the listing is [X-9] (the copy pass never runs)
    cp_names = [v["name"] for v in specs() if v["name"].startswith("r259-copy-")]
    stops = [nm for nm in cp_names if ctx(nm)["res"].get("operationalStop")]
    t.check("copy pass: %d of %d copy-pass vectors stop operationally, each S4 with no X-ID and "
            "no outputs, [X-9] while DRAFT" % (len(stops), len(cp_names)),
            len(stops) == len(cp_names) - 4 and all(
                ctx(nm)["res"]["refusals"] == [] and "outputs" not in ctx(nm)["res"]
                and ctx(nm)["draft"]["refusals"] == ["X-9"] for nm in stops))
    t.check("copy pass: every stop cause is reached",
            sorted(set(ctx(nm)["res"]["operationalStop"] for nm in stops)) == sorted(
                COPY_STOPS))
    t.check("copy pass: only the gate pass decides binding (r259-copy-gate-decides-binding S2 "
            "[X-2]); a refusal decided on the gate pass precedes it (r259-copy-after-refusal "
            "[X-3, X-5])", ctx("r259-copy-gate-decides-binding")["res"]["refusals"] == ["X-2"]
            and ctx("r259-copy-gate-decides-binding")["res"]["state"] == "S2"
            and ctx("r259-copy-after-refusal")["res"]["refusals"] == ["X-3", "X-5"])
    for nm in ("r259-copy-dc-subset", "r259-copy-dc-rewritten"):
        wrong = derive(ctx(nm)["run"], {"copy_trusts_own_dc": True})
        t.check("copy pass: %s stops (%s); trusting its own Dc it would continue and publish"
                % (nm, ctx(nm)["res"].get("operationalStop")),
                ctx(nm)["res"].get("operationalStop") == "COPY_PASS_COMPLETION_CHANGED"
                and not wrong["refused"] and "outputs" in wrong)
    t.check("N5: a Dc listing run-outcome.json -> S4 [X-7]",
            ctx("r249-n5-dc-lists-outcome")["res"]["refusals"] == ["X-7"]
            and ctx("r249-n5-dc-lists-outcome")["res"]["state"] == "S4")
    # s3.1 lists and CandidateFeature (RC-141)
    for nm in [v["name"] for v in specs() if v["name"].startswith("r257-")]:
        r_ = ctx(nm)["res"]
        want = ["X-3", "X-5"] if nm == "r257-list-mr-rules-fired-reversed" else (
            [] if nm.startswith("r257-list-") else ["X-4", "X-7"])
        t.check("s3.1 lists/CandidateFeature %s -> %r" % (nm, want), r_["refusals"] == want,
                "%r" % r_["refusals"])
    t.check("s7.5 RUNG2 (the emitted rulesFired) is not sorted under UnsignedUtf8, so a sorted-list "
            "rule would refuse the reference's own derived decisions", RUNG2 != usort(RUNG2))
    # 9e A16 / A16b (records 364, 369; order 408)
    for s in ["stop with `UNSAFE_RUN_PATH` and are not refused with exactly [`X-1`, `X-9`]",
              "a configuration whose `otherInputs` is non-empty and whose `identityOptions` member "
              "is missing cannot be read and is not refused with X-6 and X-9",
              "otherwise the run stops operationally with `UNSAFE_RUN_PATH`",
              "is nested more than 64 levels, where a scalar is 1 level, an empty array or object "
              "is 1 level, and a non-empty array or object is one level more than its deepest "
              "element",
              "(5) an element of a slot member is not a JSON object with exactly the members "
              "`runDir`, `runId` and `snapshot`, each a JSON string",
              "so X-6's condition holds exactly when `otherInputs` is non-empty",
              "`Files.readAttributes(runDir, BasicFileAttributes.class)` with no `LinkOption`",
              "When that read reports a file that is not a directory (a regular file, a FIFO, a "
              "socket, a device or other), the run directory is never opened, and row (i) of the "
              "classification table sorts the entry not strict.",
              "(1) an outcome whose `resolutionRunCompletion` is `NOT_STAGED` and whose "
              "`resolutionPublished` is true",
              "(2) an outcome whose `jobs` holds two elements with one `job` value",
              "the codec permits `STAGED_NOT_COMMITTED` with `resolutionPublished` true and adds no "
              "rule beyond (1) and (2) (option (a))",
              "`NOT_STAGED`, false (no staged bytes; (1) above and D6)",
              "`COMMITTED`, true; `REVOKED`, false (the withdrawal is confirmed); "
              "`REVOCATION_FAILED`, true",
              "Such an outcome no longer decodes, so (g) fails for it as an outcome that cannot be "
              "read",
              "where every absolute path starts with `/`"]:
        t.check("A16 policy text present: " + s[:70], s in ptext)
    a16 = [v["name"] for v in specs() if v["name"].startswith("r364-")]
    stop_names = [nm for nm in a16 if ctx(nm)["res"].get("operationalStop")]
    t.check("A16: %d of %d r364 vectors stop before the gate pass, each with no state, no X-ID and "
            "no outputs, and the same stop while DRAFT" % (len(stop_names), len(a16)),
            len(a16) == 15 and len(stop_names) == 13 and all(
                ctx(nm)["res"]["state"] is None and ctx(nm)["res"]["refusals"] == []
                and "outputs" not in ctx(nm)["res"] and ctx(nm)["draft"]["refusals"] == []
                and ctx(nm)["draft"]["state"] is None for nm in stop_names))
    t.check("A16 s11 example 1: two decision entries, one relative -> UNSAFE_RUN_PATH (not [X-1, "
            "X-9])", ctx("r364-d1-two-decision-entries-one-relative")["res"].get(
                "operationalStop") == RUN_PATH_STOP)
    t.check("A16 s11 example 2: otherInputs non-empty, identityOptions missing -> cannot be read "
            "(not [X-6, X-9])", ctx("r364-d2-identity-options-missing-other-inputs")["res"].get(
                "operationalStop") == CFG_STOP)
    t.check("A16b nesting boundary: 64 levels read ([X-6]), 65 levels cannot be read",
            ctx("r364-d2-other-input-nested-64")["res"]["refusals"] == ["X-6"]
            and ctx("r364-d2-other-input-nested-65")["res"].get("operationalStop") == CFG_STOP
            and nesting(nest(64)) == 64 and nesting([]) == 1 and nesting({}) == 1
            and nesting("x") == 1 and nesting([[], 1]) == 2)
    t.check("A16 D3: a run directory that is a link to a FIFO -> S2 [X-2] (pre-read); without the "
            "pre-read the open blocks",
            ctx("r364-d3-rundir-link-to-fifo")["res"]["refusals"] == ["X-2"]
            and ctx("r364-d3-rundir-link-to-fifo")["res"]["state"] == "S2"
            and derive(ctx("r364-d3-rundir-link-to-fifo")["run"],
                       {"rundir_preread_off": True}).get("blocked") is True)
    t.check("A16 D1: every r364-d1 vector, read with the run-path rule off, is gated and listed or "
            "completes (the stop is the rule's)", all(
                not derive(ctx(nm)["run"], {"run_path_unchecked": True}).get("operationalStop")
                for nm in a16 if nm.startswith("r364-d1-")))
    t.check("A16: no vector before A16 stops before the gate pass (r115-e-prime-two-j01 repaired: "
            "its second J01 entry presents a run directory) and r115-e-prime-two-j01 is [X-2]",
            not any(pre_gate_stop(ctx(v["name"])["run"], DEFAULT_RULES) for v in specs()
                    if not v["name"].startswith("r364-"))
            and ctx("r115-e-prime-two-j01")["res"]["refusals"] == ["X-2"])
    oc = outcome_cases()
    by = dict((c["name"], c["expected"]) for c in oc)
    t.check("A16 D7: R9 and R10 each refuse their cases, Q-1 option (a) decodes, Q-2's per-state "
            "values hold (%d cases)" % len(oc),
            len(oc) == 15 and by["oc-r9-not-staged-published"]["refusedBy"] == ["R9"]
            and by["oc-r10-jobs-repeated-succeeded"]["refusedBy"] == ["R10"]
            and by["oc-r10-jobs-repeated-succeeded"]["readerG"] == "NOT_READABLE"
            and by["oc-r10-jobs-distinct-control"]["readerG"] == "ACCEPTED"
            and by["oc-q1-staged-not-committed-published"]["decodes"] is True
            and by["oc-q2-revoked-published"]["refusedBy"] == ["R7"]
            and by["oc-q2-revocation-failed-published"]["decodes"] is True)
    for c in oc:
        rec = c["record"]
        st = rec["resolutionRunCompletion"]
        r7_break = c["name"] in ("oc-q2-revoked-published", "oc-q2-revocation-failed-unpublished")
        r7_ok = not ((st == "REVOKED" and rec["resolutionPublished"])
                     or (st == "REVOCATION_FAILED" and not rec["resolutionPublished"]))
        t.check("A16 outcome case %s: R7 %s (5A-TE-19, record 418 L-5: JOBS.md R7 is "
                "hadoop-engineer's rule outside this label; only the two R7 cases break it, and "
                "only those are refused by R7)" % (c["name"], "broken" if r7_break else "met"),
                r7_ok != r7_break
                and (("R7" in c["expected"]["refusedBy"]) == r7_break)
                and (not r7_break or c["expected"]["refusedBy"] == ["R7"]))
        t.check("A16 outcome case %s meets JOBS.md R2, R3, R5 and R8 (R8: sha null exactly when "
                "NOT_STAGED; R3: COMMITTED only with SUCCEEDED; R2; R5)" % c["name"],
                (rec["resolutionRunCompletionSha256"] is None) == (st == "NOT_STAGED")
                and (st != "COMMITTED" or rec["outcome"] == "SUCCEEDED")
                and ((rec["outcome"] == "SUCCEEDED") == (rec["failureReason"] is None))
                and (rec["outcome"] != "SUCCEEDED" or (st == "COMMITTED"
                                                        and rec["resolutionPublished"] is True))
                and (bool(rec["policyRefusals"]) == (rec["failureReason"] == "POLICY_REFUSED"))
                and (bool(rec["failedInvariants"]) == (rec["policyRefusals"] == ["X-10"])))
    # 9c order 479 (5A-TE-22): the A17, A17b and A17c passes (human order 453 s1)
    for s_ in [
            "A record cites a candidate only when that candidate is the unique published "
            "candidate with the record's subject kind and canonical pair",
            "so that two or more byte-identical candidates, which carry one candidate ID, count as "
            "two or more and neither is cited",
            "it counts rows, with multiplicity: two rows that carry one `mentionId` count twice",
            "Where T-1 compares a researcher's written members with a minted component, it "
            "compares their distinct `mentionId` values",
            "T-1 does not compare researcher IDs, which are T-9's",
            "so a missing, a duplicate and an extra row each fail T-7",
            "T-9 reads only the membership rows that carry a `researcherI" + "d` and the emitted "
            "decisions whose `leftId` is a written member of a researcher (§2.2), and its read "
            "set is not widened",
            "(a row's `researcherId`, a decision's `rightId`; record 433 W-e6)",
            "this label selects no group and picks no winner: no value of `anchorGroupId`, null "
            "included, is then its recomputation",
            "In a decision-run outcome (J10's `decision-run-outcome-v1`) and in a resolution-run "
            "outcome (`resolution-run-outcome-v1`), and in no other outcome, two `jobs` elements "
            "with one `job` value (equal strings) make the outcome invalid",
            "exactly [`T-10`] failing", "exactly [`T-1`, `T-6`, `T-7`, `T-14`] failing",
            "exactly [`T-6`, `T-7`, `T-14`] failing",
            "exactly [`T-1`, `T-6`, `T-8`, `T-10`, `T-14`] failing"]:
        t.check("A17 policy text present: " + s_[:70], s_ in ptext)
    by_desc = dict((x["description"], x) for x in fi)

    def a17_fi(prefix):
        hits = [x for d_, x in by_desc.items() if d_.startswith(prefix)]
        return hits[0] if len(hits) == 1 else None

    for prefix, base_, want_ in (
            ("(z) T-14 extra: a membership row for a mentionId outside B-3", "x1",
             ["T-1", "T-6", "T-7", "T-14"]),
            ("(ak) ", "x1", ["T-6", "T-7", "T-14"]),
            ("(al) ", "x1", ["T-1", "T-6", "T-8", "T-10", "T-14"]),
            ("(W-e6) ", "x1", ["T-9", "T-10"]),
            ("(r461-4) ", "x1", ["T-1", "T-6", "T-8", "T-9", "T-10", "T-14"]),
            ("(z) T-10 (c) extra: a derived decision for a mention that is not MAPPED",
             "combined-x1-x2-x6-x7", ["T-10"])):
        x = a17_fi(prefix)
        t.check("A17 failure input %s on %s: exactly %r failing, [X-10] accepted, [X-9] DRAFT"
                % (prefix, base_, want_), x is not None and x["baseVector"] == base_
                and x["failedInvariants"] == want_ and x["refusalsAccepted"] == ["X-10"]
                and x["refusalsDraft"] == ["X-9"], "%r" % (x,))
    # (aj) is #77: a copy of d11's row (x1's membership[0]) under mnt1: + 32 f; (ai) is #73
    c1 = ctx("x1")
    t.check("A17 (aj) is #77 (x1's first membership row is d11's), and (ai) is #73",
            c1["res"]["outputs"]["membership"][0]["mentionId"] == c1["keymap"]["d11"]
            and [x["description"] for x in fi].index(
                "(z) T-14 extra: a membership row for a mentionId outside B-3") == 77
            and [x["description"] for x in fi].index(
                "(z) T-10 (c) extra: a derived decision for a mention that is not MAPPED") == 73)
    # (ao): T-9 fails for the written researcher whatever anchorGroupId its rows and decisions
    # carry (either group ID or null); with no written row carrying the ID, T-9 has no input and
    # X-10 holds through T-1, T-10 and T-14 (A17b)
    cao = ctx("a17-ao-two-groups")
    gids = [g["groupId"] for g in cao["run"]["groups"]]
    recs_ao = evaluate(cao["run"])["records"]
    out_ao = emit(cao["run"], compute_core(cao["run"], recs_ao, DEFAULT_RULES))
    ok_ao = len(gids) == 2 and len(set(gids)) == 2
    for gv in gids + [None]:
        o = copy.deepcopy(out_ao)
        for coll in ("membership", "mappingDecisions"):
            for r in o[coll]:
                if r.get("rulesFired"):
                    r["anchorGroupId"] = gv
        got = set(x for x, _ in check_invariants(cao["run"], o, recs_ao))
        ok_ao &= "T-9" in got and listing_with_outputs(cao["run"], o) == ["X-10"]
    o = copy.deepcopy(out_ao)
    for r in o["membership"]:
        r["researcherId"] = None
    got = set(x for x, _ in check_invariants(cao["run"], o, recs_ao))
    t.check("A17 (ao): T-9 fails with either group ID or null written; with no written row "
            "carrying the ID, T-9 has no input and T-1, T-10 and T-14 fail: [X-10]",
            ok_ao and "T-9" not in got and set(["T-1", "T-10", "T-14"]) <= got
            and listing_with_outputs(cao["run"], o) == ["X-10"], "%r" % sorted(got))
    # record 486 F-3 (order 489): the producer picks no winner, and the stored (ao) result holds
    # only the stated listing (no failedInvariants, no failureMessages, no outputs)
    written_gids = set(r.get("anchorGroupId") for coll in ("membership", "mappingDecisions")
                       for r in out_ao[coll] if r.get("rulesFired"))
    t.check("A17d/F-3 (ao): the reference producer selects no group (no written anchorGroupId is "
            "one of the two group IDs), and the stored result is the listing only",
            bool(written_gids) and not (written_gids & set(gids))
            and sorted(cao["res"]) == ["refusals", "refused", "state"]
            and cao["res"]["refusals"] == ["X-10"] and cao["res"]["state"] == "S4",
            "%r %r" % (sorted(written_gids, key=repr), cao["res"]))
    # (ao') (A17d; s2.2 GRP): the family-G line repeated byte for byte is one group, X8's outputs
    cap = ctx("a17-ao-prime-repeated-group-line")
    lines_ap = [canon(g) for g in cap["run"]["groups"]]
    t.check("A17d (ao'): two byte-identical family-G lines, one group ID, counted as one group; "
            "not refused once accepted, [X-9] while DRAFT, X8's outputs",
            len(lines_ap) == 2 and lines_ap[0] == lines_ap[1]
            and group_counts(cap["run"]) == {(NS_OA, cap["run"]["groups"][0]["value"]): 1}
            and cap["res"]["refused"] is False and cap["res"]["refusals"] == []
            and cap["draft"]["refusals"] == ["X-9"]
            and canon(cap["res"].get("outputs")) == canon(ctx("x8")["res"]["outputs"]),
            "%r" % (cap["res"].get("refusals"),))
    for s_ in ["counts distinct group IDs, never lines",
               "family-`G` GRP lines that carry one group ID are one group, byte-identical lines "
               "included",
               "means two or more distinct group IDs (record 486 F-1; §11 (ao′))",
               "(ao′) (record 486 F-1; added by A17d) As X8 (§10), but the bound J04 run holds "
               "the family-`G` group line of (`openalex-author`, `A<q>`) twice, byte for byte",
               "(counted as §2.2 GRP states)"]:
        t.check("A17d policy text present: " + s_[:70], s_ in ptext)
    t.check("A17 (ao) and its control: [X-10] and [X-9] while DRAFT; another value's group "
            "changes nothing (X8's outputs)",
            cao["res"]["refusals"] == ["X-10"] and cao["draft"]["refusals"] == ["X-9"]
            and canon(ctx("a17-ao-control-other-value")["res"].get("outputs"))
            == canon(ctx("x8")["res"]["outputs"]))
    # each new reading is decisive: its wrong reading changes the A17 vectors
    for rule, name_, check_ in (
            ("t9_group_winner", "a17-ao-two-groups", lambda r: not r["refused"]),
            ("x3_duplicates_collapse", "a17-an-two-candidates", lambda r: r["refusals"] == ["X-3"]),
            # the pre-A17 reading: one effective decision against two candidate lines, T-5, X-10
            ("x3_duplicates_collapse", "a17-an-byte-identical",
             lambda r: r["refusals"] == ["X-10"] and r["failedInvariants"] == ["T-5"]),
            ("dc_outcome_jobs_repeat_ok", "a17-am-dc-outcome-jobs-repeated",
             lambda r: not r["refused"]),
            # A17d (record 486 F-1): groups counted as lines make (ao') two groups, X-10
            ("grp_counts_lines", "a17-ao-prime-repeated-group-line",
             lambda r: r["refused"] and r["refusals"] == ["X-10"])):
        # recompute_all reads DEFAULT_RULES (as under --control), so the rule is flipped there too
        DEFAULT_RULES[rule] = not DEFAULT_RULES[rule]
        try:
            got_ = derive(ctx(name_)["run"], {rule: DEFAULT_RULES[rule]})
        finally:
            DEFAULT_RULES[rule] = not DEFAULT_RULES[rule]
        t.check("A17 wrong reading %s changes %s" % (rule, name_), check_(got_), "%r" % (got_,))
    for rule, prefix, lost in (("t9_no_rightid", "(W-e6) ", "T-9"),
                               ("t6_distinct_members", "(ak) ", "T-6"),
                               ("t7_ignores_duplicates", "(ak) ", "T-7")):
        hit = [m for m in output_mutations() if m[1].startswith(prefix)]
        ok_r = len(hit) == 1
        for name_, desc_, fn_, want_ in hit:
            c_ = ctx(name_)
            o = copy.deepcopy(c_["res"]["outputs"])
            fn_(o, c_)
            ok_r &= lost not in [x for x, _ in check_invariants(
                c_["run"], o, None, dict(DEFAULT_RULES, **{rule: True}))]
        t.check("A17 wrong reading %s: %s escapes %s" % (rule, prefix.strip(), lost), ok_r)
    # 10 committed vectors file
    path = os.path.join(root, VECTORS_PATH)
    if os.path.exists(path):
        with open(path, "rb") as fh:
            on_disk = fh.read()
        t.check("committed vectors file equals regeneration", on_disk == render(committed))
        data = json.loads(on_disk.decode("utf-8"))
        t.check("vectors file labelled SYNTHETIC", data.get("synthetic") is True and all(
            v.get("synthetic") is True for v in data["vectors"]))
        t.check("vectors file policy sha256", data["policy"]["sha256"] == POLICY_SHA256)
        t.check("vectors file policy status ACCEPTED, citing the acceptance record (order 574)",
                data["policy"].get("status") == "ACCEPTED"
                and data["policy"].get("acceptanceRecord") == ACCEPTANCE_RECORD_PATH)
        t.check("vectors file pins no DRAFT SHA-256 (the DRAFT state reads the fixture)",
                DRAFT_SHA256 not in on_disk.decode("ascii"))
        ordered = json.loads(on_disk.decode("utf-8"), object_pairs_hook=lambda kv: kv)
        ok = True
        n_rows = 0
        for v in dict(ordered)["vectors"]:
            exp = dict(dict(v)["expected"])
            if "outputs" not in exp:
                continue
            rows = dict(dict(dict(exp["outputs"])["table"])["rows"])
            for rn in ROWS:
                row = dict(rows[rn])
                n_rows += 1
                ok &= all(isinstance(e, list) for e in row["mentionsConflictByReason"])
                ok &= [dict(e)["token"] for e in row["mentionsConflictByReason"]] == \
                    STATED_REASON_ORDER
                ok &= [dict(e)["token"] for e in row["mentionsConflictByCheck"]] == \
                    STATED_CHECK_ORDER
                ok &= [dict(e)["token"] for e in row["mentionsUnresolvedByReason"]] == [
                    "DECISION_UNRESOLVED", "UNANCHORED_COMPONENT"]
        t.check("vectors file: every row of every computed vector lists every breakdown entry in "
                "the s7.3 order (%d rows)" % n_rows, ok and n_rows > 0)
    else:
        t.check("committed vectors file exists", False, path)
    print("")
    for fnd in t.findings:
        print("FINDING " + fnd)
    print("TOTAL %d checks: %d passed, %d failed; %d findings" % (
        t.passed + t.failed, t.passed, t.failed, len(t.findings)))
    return 0 if t.failed == 0 else 1


def render(data):
    # ASCII with JSON escapes (A15): an input may hold a lone surrogate (s11 (af)), which has no
    # UTF-8 form, so every non-ASCII character is written as its JSON escape
    return (json.dumps(data, indent=1, sort_keys=True, ensure_ascii=True) + "\n").encode("ascii")


def main(argv):
    if "--control" in argv:
        # negative control (order 245): one pinned rule replaced by its wrong reading; writes
        # nothing, and is accepted only with --check or selftest
        i = argv.index("--control")
        if i + 1 >= len(argv) or argv[i + 1] not in CONTROLS:
            sys.stderr.write("--control needs one of: %s\n" % ", ".join(CONTROLS))
            return 2
        name = argv[i + 1]
        DEFAULT_RULES[name] = not DEFAULT_RULES[name]
        argv = argv[:i] + argv[i + 2:]
        print("NEGATIVE CONTROL %s=%r" % (name, DEFAULT_RULES[name]))
        if argv[1:] not in (["--check"], ["selftest"]):
            sys.stderr.write("--control is accepted only with --check or selftest\n")
            return 2
    if len(argv) == 1:
        data = render(generate())
        with open(VECTORS_PATH, "wb") as fh:
            fh.write(data)
        print("wrote %s (%d bytes, sha256 %s)" % (VECTORS_PATH, len(data), sha256hex(data)))
        return 0
    if argv[1:] == ["--check"]:
        with open(VECTORS_PATH, "rb") as fh:
            same = fh.read() == render(generate())
        print("vectors file %s" % ("matches" if same else "DIFFERS"))
        return 0 if same else 1
    if argv[1:] == ["selftest"]:
        return selftest()
    sys.stderr.write("usage: researcher_resolution_expected.py [--check | selftest]\n")
    return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv))
