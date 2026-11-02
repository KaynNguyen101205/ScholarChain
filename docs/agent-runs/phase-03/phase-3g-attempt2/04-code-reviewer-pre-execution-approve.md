# code-reviewer 3G-REVIEW-2 (pre-execution): APPROVE

Archived by the orchestrator, condensed from the read-only reviewer's hand-back (Read/Grep/Glob only; ran nothing; did not read datasets/cache/**). Model output, not human acceptance.

VERDICT: APPROVE for one real execution of `python3 -B datasets/scripts/sample_dblp_v2.py --execute-sampling`. No blocking defects.

Verified by reading: v1 untouched and v2 distinct (policy version, output dir, file names); only the stopping rule changed (equality test against v1 for source, dtd, xml, record bounds, selection, export, release, kind, eight bound keys); eligible allowance separate from byte/time budgets (boundary, ineligible-prefix, all-ineligible byte stops tested); collector subclass counts each eligible record once at its depth-2 end tag; F1/F2 handling (output dir probed before open; any exception after open -> failure.json, consumed); metric scopes (N/A for zero denominators); export refuses empty/EMPTY_SELECTION/mismatch; no network or whole-file reads, stdlib imports only; identity recorded (sampler, policy, imported v1 sha256).

Note: a wall-clock abort on an all-ineligible stream is a FAILED outcome (WALL_CLOCK_ABORT, exit 1), not a bounded stop.

Non-blocking (owner dataset-engineer): N1 bundle written but measurement write fails leaves a bundle without measurement (export refuses it); N2 non-object measurement JSON raises AttributeError in export instead of a clean refusal; N3 weak string-match import test; N4 worst-case 64 KiB x 200 records could exceed the 2.5 MiB bundle cap (OUTPUT_LIMIT).

Not verified by the reviewer: sha256 values (taken from orchestrator evidence), 612-test suite and RLIMIT_AS smoke (agent-reported), real dump contents, throughput estimates (extrapolated).
