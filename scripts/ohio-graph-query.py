#!/usr/bin/env python3
"""Read-only queries on the per-run Amazon Neptune Analytics graph (openCypher, SigV4).

Plan only by default: prints the statement and its parameters and makes NO AWS call. With --run it
executes the statement against scholarchain-demo-graph-<run id>. User input (researcher ids, edge
id) travels only in the parameters map, never inside the statement text, and every statement is
checked to contain no write or procedure keyword. Every result row prints graphRunId,
mappingPolicyVersion and evidenceClass; a row without them is flagged.

  --sample                 five coauthor edges
  --coauthors ID           coauthors of a researcher
  --path FROM TO           shortest coauthor path (at most 6 hops) between two researchers
  --neighbors ID           researchers within two coauthor hops
  --evidence EDGE_ID       evidence rows of a coauthor edge

Needs for --run: AWS_PROFILE=<profile name>, AWS_REGION=us-east-2.
"""
import argparse
import json
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import ohio_graph_common as G  # noqa: E402

ID_RE = re.compile(r"[A-Za-z0-9:._#|/-]{1,200}")
RUN_RE = re.compile(r"[A-Za-z0-9._-]{1,100}")

_PROV = ("e.graphRunId AS graphRunId, e.mappingPolicyVersion AS mappingPolicyVersion, "
         "e.evidenceClass AS evidenceClass")
_PROV_A = ("a.graphRunId AS graphRunId, a.mappingPolicyVersion AS mappingPolicyVersion, "
           "a.evidenceClass AS evidenceClass")
_PROV_V = ("v.graphRunId AS graphRunId, v.mappingPolicyVersion AS mappingPolicyVersion, "
           "v.evidenceClass AS evidenceClass")


def checked(value, what, pattern=ID_RE):
    if not isinstance(value, str) or not pattern.fullmatch(value):
        raise SystemExit("refusing %s %r: it must match %s" % (what, value, pattern.pattern))
    return value


def build(a, run):
    """(statement, parameters) of the chosen query."""
    if a.sample:
        return ("MATCH (a:Researcher {graphRunId: $run})-[e:COAUTHOR]->(b:Researcher) "
                "RETURN a.id AS a, b.id AS b, e.edgeId AS edgeId, e.weight AS weight, " + _PROV +
                " ORDER BY e.edgeId LIMIT 5", {"run": run})
    if a.coauthors:
        rid = checked(a.coauthors, "researcher id")
        return ("MATCH (a:Researcher {id: $id, graphRunId: $run})-[e:COAUTHOR]-(b:Researcher) "
                "WHERE b.graphRunId = $run "
                "RETURN b.id AS coauthor, e.edgeId AS edgeId, e.weight AS weight, "
                "e.firstYear AS firstYear, e.lastYear AS lastYear, " + _PROV +
                " ORDER BY b.id", {"id": rid, "run": run})
    if a.path:
        x = checked(a.path[0], "researcher id")
        y = checked(a.path[1], "researcher id")
        # Neptune Analytics (observed) rejects "p = shortestPath(...)" (NamedPatternPart), so the
        # shortest path is the fewest-hops match of an unnamed variable-length pattern.
        return ("MATCH (a:Researcher {id: $a, graphRunId: $run})"
                "-[r:COAUTHOR*1..6]-(b:Researcher {id: $b, graphRunId: $run}) "
                "RETURN size(r) AS hops, [x IN r | x.edgeId] AS edgeIds, " + _PROV_A +
                " ORDER BY hops LIMIT 1", {"a": x, "b": y, "run": run})
    if a.neighbors:
        rid = checked(a.neighbors, "researcher id")
        return ("MATCH (a:Researcher {id: $id, graphRunId: $run})-[:COAUTHOR*1..2]-"
                "(b:Researcher {graphRunId: $run}) WHERE b.id <> $id "
                "RETURN DISTINCT b.id AS researcher, " + _PROV_A + " ORDER BY researcher",
                {"id": rid, "run": run})
    edge = checked(a.evidence, "edge id")
    return ("MATCH (v:Evidence {edgeId: $edge, graphRunId: $run}) "
            "RETURN v.id AS id, v.edgeId AS edgeId, v.workId AS workId, v.workYear AS workYear, "
            "v.mentionIdA AS mentionIdA, v.mentionIdB AS mentionIdB, "
            "v.resolutionRunId AS resolutionRunId, " + _PROV_V + " ORDER BY v.id",
            {"edge": edge, "run": run})


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawTextHelpFormatter)
    ap.add_argument("--run-id", required=True, help="demo run id, e.g. ohio-demo-20261127-06")
    ap.add_argument("--graph-run", required=True, help="graphRunId of the Spark graph run")
    ap.add_argument("--graph-name", default=None,
                    help="optional; must equal scholarchain-demo-graph-<run id>")
    g = ap.add_mutually_exclusive_group(required=True)
    g.add_argument("--sample", action="store_true")
    g.add_argument("--coauthors", metavar="ID")
    g.add_argument("--path", nargs=2, metavar=("FROM", "TO"))
    g.add_argument("--neighbors", metavar="ID")
    g.add_argument("--evidence", metavar="EDGE_ID")
    ap.add_argument("--run", action="store_true", help="execute against AWS (default: plan only)")
    a = ap.parse_args(argv)

    name = G.graph_name(a.run_id)
    G.check_graph_name(name)
    if a.graph_name is not None and a.graph_name != name:
        raise SystemExit("--graph-name must be exactly %s, got %r" % (name, a.graph_name))
    run = checked(a.graph_run, "graph run id", RUN_RE)
    query, params = build(a, run)
    G.assert_read_only(query)
    print("graph: " + name)
    print("query: " + query)
    print("parameters: " + json.dumps(params, sort_keys=True))
    if not a.run:
        print("PLAN ONLY: no AWS call was made. Add --run to execute.")
        return 0

    session = G.aws_session_checked()
    client, graph_id = G.find_graph(session, name)
    results = G.run_query(client, graph_id, query, params)
    for row in results:
        print(json.dumps(row, sort_keys=True))
        missing = [k for k in G.PROVENANCE_KEYS if not row.get(k)]
        if missing:
            print("  (no provenance in this row: missing %s)" % ", ".join(missing))
    print("%d row(s)" % len(results))
    return 0


if __name__ == "__main__":
    sys.exit(main())
