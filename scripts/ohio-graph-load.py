#!/usr/bin/env python3
"""Load the run-06 coauthorship graph into a per-run Amazon Neptune Analytics graph.

Dry run by default: reads and verifies the prepared input, builds the statements, prints the plan and
makes NO AWS call. With --apply it signs requests with the AWS profile and runs idempotent
`UNWIND $rows ... MERGE` batches of 25 rows (data only through parameters), then counts the nodes and
relationships of this graph run and fails when a count differs from the input.

Input: --data-dir written by scripts/ohio-store-prepare.py (dynamodb-items.ndjson + load-report.json).
Its sha256 is checked against load-report.json; every item must carry graphRunId and
mappingPolicyVersion and belong to --expect-graph-run, or the load is refused.

The graph name is derived from --expect-run (scholarchain-demo-graph-<run id>). --graph-name must equal
it: a store table, an O1 name or another run's graph is refused, also in a dry run.

Usage (apply needs AWS_PROFILE=<profile name> and AWS_REGION=us-east-2):
  scripts/ohio-graph-load.py --data-dir DIR --graph-name NAME --expect-run ohio-demo-20261127-06 \
      --expect-graph-run run-... [--apply]
Exit code: 0 ok, 1 when a post-load count differs.
"""
import argparse
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import ohio_graph_common as G  # noqa: E402


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawTextHelpFormatter)
    ap.add_argument("--data-dir", required=True)
    ap.add_argument("--graph-name", required=True)
    ap.add_argument("--expect-run", required=True, help="demo run id, e.g. ohio-demo-20261127-06")
    ap.add_argument("--expect-graph-run", required=True, help="graphRunId of the Spark graph run")
    ap.add_argument("--apply", action="store_true", help="write to AWS (default: dry run)")
    a = ap.parse_args(argv)

    name = G.graph_name(a.expect_run)
    G.check_graph_name(a.graph_name)
    if a.graph_name != name:
        raise SystemExit("--graph-name must be exactly %s (derived from --expect-run), got %r" % (
            name, a.graph_name))

    items = G.read_items(a.data_dir, a.expect_graph_run)
    plan, expected = G.build_plan(items, a.expect_graph_run)
    stmts = G.statements()
    summary = {"graphName": name, "graphRunId": a.expect_graph_run, "mode": "APPLY" if a.apply else "DRY",
               "loaderVersion": G.LOADER_VERSION, "expectedCounts": expected,
               "batchSize": G.BATCH,
               "rowsByStatement": {label: len(plan[key]) for label, key, _ in stmts}}
    print(json.dumps(summary, indent=2, sort_keys=True))

    if not a.apply:
        for label, key, _ in stmts:
            rows = plan[key]
            n = (len(rows) + G.BATCH - 1) // G.BATCH
            print("WOULD RUN %s: %d rows in %d batch(es)" % (label, len(rows), n))
        print("DRY RUN: nothing was written and no AWS call was made. Re-run with --apply.")
        return 0

    session = G.aws_session_checked()
    client, graph_id = G.find_graph(session, name)
    executed = 0
    for label, key, query in stmts:
        rows = plan[key]
        total = (len(rows) + G.BATCH - 1) // G.BATCH
        for i, batch in enumerate(G.batches(rows), 1):
            try:
                G.run_query(client, graph_id, query, {"rows": batch})
            except SystemExit:
                raise
            except Exception as e:  # report where it stopped; MERGE makes a re-run safe
                raise SystemExit("%s batch %d/%d failed: %s: %s (run the same command again)" % (
                    label, i, total, type(e).__name__, e))
            executed += 1
        print("loaded %s: %d rows in %d batch(es)" % (label, len(rows), total))
    print("statements executed: %d" % executed)

    bad = G.verify_counts(client, graph_id, a.expect_graph_run, expected)
    if bad:
        for line in bad:
            print("MISMATCH " + line)
        return 1
    print("COUNTS OK " + json.dumps(expected, sort_keys=True))
    return 0


if __name__ == "__main__":
    sys.exit(main())
