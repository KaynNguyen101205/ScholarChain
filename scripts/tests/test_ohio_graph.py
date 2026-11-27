"""Offline tests for the Ohio Neptune Analytics scripts. Run: python3 -m unittest scripts/tests/test_ohio_graph.py
No AWS call is made: boto3 is replaced by a recording fake (or made unimportable) in every test.
"""
import copy
import hashlib
import importlib.util
import io
import json
import os
import sys
import tempfile
import types
import unittest
from contextlib import redirect_stdout
from unittest import mock

HERE = os.path.dirname(os.path.abspath(__file__))
SCRIPTS = os.path.dirname(HERE)
sys.path.insert(0, SCRIPTS)
import ohio_graph_common as G  # noqa: E402


def load_script(name):
    spec = importlib.util.spec_from_file_location(name.replace("-", "_"),
                                                  os.path.join(SCRIPTS, name + ".py"))
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


L = load_script("ohio-graph-load")
Q = load_script("ohio-graph-query")

RUN = "run-test"
DEMO = "testrun01"
NAME = "scholarchain-demo-graph-" + DEMO
ENV = {"AWS_PROFILE": "scholarchain-ohio", "AWS_REGION": "us-east-2"}


def S(x):
    return {"S": x}


def N(x):
    return {"N": str(x)}


def base():
    return {"graphRunId": S(RUN), "mappingPolicyVersion": S("researcher-resolution-v1"),
            "mappingRunId": S("m1"), "evidenceClass": S("SYNTHETIC"),
            "contentHash": S("sha256:aa"), "loaderVersion": S("graph-loader-py-v1"),
            "window": S("1973-2022")}


def rid(i):
    return "scr1:r%d" % i


def make_items(n=3):
    items = []
    for i in range(n):
        d = base()
        d.update({"recordType": S(G.RT_RES), "researcherId": S(rid(i)), "communityId": S("scr1:c1"),
                  "works": N(2), "avgCoauthorsPerWork": N("1.5"),
                  "maxCoauthorWorkIds": {"L": [{"S": "w1"}]},
                  "pk": S("RESEARCHER#" + RUN + "#" + rid(i)), "sk": S("METRICS#1973-2022")})
        items.append(d)
    d = base()
    d.update({"recordType": S(G.RT_COMM), "communityId": S("scr1:c1"), "communitySize": N(n),
              "internalEdges": N(n - 1)})
    items.append(d)
    for i in range(n - 1):
        d = base()
        d.update({"recordType": S(G.RT_EDGE), "edgeId": S("ce1:e%d" % i), "researcherA": S(rid(i)),
                  "researcherB": S(rid(i + 1)), "weight": N(1), "firstYear": N(2000),
                  "lastYear": N(2000), "supportingWorkIds": {"L": [{"S": "w%d" % i}]}})
        items.append(d)
        d = base()
        d.update({"recordType": S(G.RT_EVID), "edgeId": S("ce1:e%d" % i), "researcherA": S(rid(i)),
                  "researcherB": S(rid(i + 1)), "workId": S("w%d" % i),
                  "mentionIdA": S("mnt1:a%d" % i), "mentionIdB": S("mnt1:b%d" % i),
                  "workYear": N(2000), "j08PairPresent": {"BOOL": True}})
        items.append(d)
        d = base()
        d.update({"recordType": S(G.RT_ADJ), "researcherId": S(rid(i)),
                  "coauthorId": S(rid(i + 1)), "edgeId": S("ce1:e%d" % i)})
        items.append(d)
    return items


def write_data(tmp, items, extra=None):
    path = os.path.join(tmp, "dynamodb-items.ndjson")
    with open(path, "w", encoding="utf-8") as fh:
        for it in items:
            fh.write(json.dumps(it) + "\n")
    with open(path, "rb") as fh:
        sha = hashlib.sha256(fh.read()).hexdigest()
    rep = {"graphRunId": RUN, "rejected": [], "items": len(items),
           "files": {"dynamodb-items.ndjson": {"sha256": sha}}}
    rep.update(extra or {})
    with open(os.path.join(tmp, "load-report.json"), "w", encoding="utf-8") as fh:
        json.dump(rep, fh)
    return tmp


def label_of(q):
    if "MEMBER_OF" in q:
        return "MEMBER_OF"
    if "HAS_EVIDENCE" in q:
        return "HAS_EVIDENCE"
    if "COAUTHOR" in q:
        return "COAUTHOR"
    if ":Evidence" in q:
        return "Evidence"
    if ":Community" in q:
        return "Community"
    return "Researcher"


class FakeGraph:
    def __init__(self, expected=None, graphs=None, override=None, rows=None):
        self.calls = []
        self.expected = expected or {}
        self.override = override or {}
        self.rows = rows if rows is not None else []
        self.graphs = graphs if graphs is not None else [
            {"id": "g-abc", "name": NAME, "status": "AVAILABLE"}]

    def list_graphs(self, **kw):
        self.calls.append(("list_graphs", kw))
        return {"graphs": self.graphs}

    def execute_query(self, **kw):
        self.calls.append(("execute_query", kw))
        q = kw["queryString"]
        if "count(" in q:
            lab = label_of(q)
            n = self.override.get(lab, self.expected.get(lab, 0))
            doc = {"results": [{"c": n}]}
        else:
            doc = {"results": self.rows}
        return {"payload": io.BytesIO(json.dumps(doc).encode("utf-8"))}

    def merges(self):
        return [kw for name, kw in self.calls if name == "execute_query" and "MERGE" in kw["queryString"]]


def fake_boto3(graph, account="123456789012"):
    mod = types.ModuleType("boto3")

    class Session:
        def __init__(self, **kw):
            mod.session_kwargs = kw

        def client(self, name, **kw):
            if name == "sts":
                return types.SimpleNamespace(get_caller_identity=lambda: {"Account": account})
            if name == "neptune-graph":
                return graph
            raise AssertionError("unexpected client " + name)

    mod.Session = Session
    return mod


def run_main(mod, argv, boto3_mod=None):
    buf = io.StringIO()
    with mock.patch.dict(os.environ, ENV), mock.patch.dict(sys.modules, {"boto3": boto3_mod}), \
            redirect_stdout(buf):
        rc = mod.main(argv)
    return rc, buf.getvalue()


def load_argv(d, apply=False, name=NAME):
    argv = ["--data-dir", d, "--graph-name", name, "--expect-run", DEMO, "--expect-graph-run", RUN]
    return argv + (["--apply"] if apply else [])


class Names(unittest.TestCase):
    def test_exact_name_derivation(self):
        self.assertEqual(G.graph_name(DEMO), NAME)
        self.assertEqual(G.check_graph_name(NAME), NAME)

    def test_near_miss_names_refused(self):
        bad = ["scholarchain-demo-graph-", "scholarchain-demo-graph-TESTRUN01", " " + NAME,
               NAME + " ", "arn:aws:neptune-graph:us-east-2:123456789012:graph/" + NAME,
               "scholarchain-demo-store-" + DEMO, "scholarchain-o1-count-run-ledger",
               "scholarchain-demo-graph-" + "a" * 40, NAME + "\n", ""]
        for b in bad:
            with self.assertRaises(SystemExit, msg=repr(b)):
                G.check_graph_name(b)
        for b in ("Bad_Id", "short", "UPPERCASE01", "-leading01", "trailing01-"):
            with self.assertRaises(SystemExit, msg=repr(b)):
                G.graph_name(b)


class Loader(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.mkdtemp()

    def test_dry_run_makes_no_aws_call(self):
        write_data(self.tmp, make_items())
        rc, out = run_main(L, load_argv(self.tmp), boto3_mod=None)  # import boto3 would fail
        self.assertEqual(rc, 0)
        self.assertIn("DRY RUN", out)
        self.assertIn("WOULD RUN Researcher: 3 rows in 1 batch(es)", out)

    def test_foreign_graph_name_refused_even_in_dry_run(self):
        write_data(self.tmp, make_items())
        for foreign in ("scholarchain-demo-store-" + DEMO, "scholarchain-demo-graph-otherrun01",
                        "scholarchain-o1-count-run-ledger"):
            with self.assertRaises(SystemExit):
                run_main(L, load_argv(self.tmp, name=foreign), boto3_mod=None)

    def test_sha_mismatch_refused(self):
        write_data(self.tmp, make_items())
        with open(os.path.join(self.tmp, "dynamodb-items.ndjson"), "a", encoding="utf-8") as fh:
            fh.write("\n")
            fh.write(json.dumps(make_items(1)[0]) + "\n")
        with self.assertRaises(SystemExit) as cm:
            run_main(L, load_argv(self.tmp))
        self.assertIn("sha256", str(cm.exception))

    def test_rejected_rows_in_report_refused(self):
        write_data(self.tmp, make_items(), extra={"rejected": [{"row": 1}]})
        with self.assertRaises(SystemExit) as cm:
            run_main(L, load_argv(self.tmp))
        self.assertIn("rejected", str(cm.exception))

    def test_missing_or_foreign_provenance_refused(self):
        items = make_items()
        broken = copy.deepcopy(items)
        del broken[0]["mappingPolicyVersion"]
        write_data(self.tmp, broken)
        with self.assertRaises(SystemExit) as cm:
            run_main(L, load_argv(self.tmp))
        self.assertIn("provenance", str(cm.exception))
        foreign = copy.deepcopy(items)
        foreign[0]["graphRunId"] = S("run-other")
        write_data(self.tmp, foreign)
        with self.assertRaises(SystemExit) as cm:
            run_main(L, load_argv(self.tmp))
        self.assertIn("run-other", str(cm.exception))

    def test_dangling_reference_and_duplicates_refused(self):
        items = make_items()
        dangling = copy.deepcopy(items)
        for it in dangling:
            if it["recordType"] == S(G.RT_EDGE):
                it["researcherB"] = S("scr1:nobody")
                break
        write_data(self.tmp, dangling)
        with self.assertRaises(SystemExit) as cm:
            run_main(L, load_argv(self.tmp))
        self.assertIn("unknown researcher", str(cm.exception))
        write_data(self.tmp, items + [copy.deepcopy(items[0])])
        with self.assertRaises(SystemExit) as cm:
            run_main(L, load_argv(self.tmp))
        self.assertIn("duplicate researcher", str(cm.exception))

    def test_empty_input_refused_not_counted_ok(self):
        write_data(self.tmp, [])
        with self.assertRaises(SystemExit) as cm:
            run_main(L, load_argv(self.tmp))
        self.assertIn("no researchers", str(cm.exception))

    def test_statements_merge_the_property_map(self):
        for _, _, q in G.statements():
            self.assertIn("+= row.p", q)

    def test_unknown_record_type_refused(self):
        items = make_items()
        items.append(dict(base(), recordType=S("something-else-v9")))
        write_data(self.tmp, items)
        with self.assertRaises(SystemExit):
            run_main(L, load_argv(self.tmp))

    def test_expected_counts_from_real_shapes(self):
        plan, exp = G.build_plan(make_items(3), RUN)
        self.assertEqual(exp, {"Researcher": 3, "Community": 1, "COAUTHOR": 2, "Evidence": 2,
                               "MEMBER_OF": 3, "HAS_EVIDENCE": 4})
        p0 = plan["researchers"][0]["p"]
        self.assertEqual(p0["maxCoauthorWorkIds"], '["w1"]')       # list stored as JSON string
        self.assertEqual(p0["avgCoauthorsPerWork"], 1.5)
        self.assertEqual(p0["sourceContentHash"], "sha256:aa")
        self.assertEqual(p0["loaderVersion"], G.LOADER_VERSION)
        self.assertEqual(plan["coauthors"][0]["p"]["supportingWorkIds"], '["w0"]')

    def test_apply_batches_and_data_only_in_parameters(self):
        write_data(self.tmp, make_items(60))
        _, exp = G.build_plan(make_items(60), RUN)
        graph = FakeGraph(expected=exp)
        rc, out = run_main(L, load_argv(self.tmp, apply=True), boto3_mod=fake_boto3(graph))
        self.assertEqual(rc, 0, out)
        self.assertIn("COUNTS OK", out)
        res = [kw for kw in graph.merges() if "MERGE (n:Researcher" in kw["queryString"]]
        self.assertEqual(len(res), 3)                       # 60 rows -> 25 + 25 + 10
        self.assertEqual([len(kw["parameters"]["rows"]) for kw in res], [25, 25, 10])
        for kw in graph.merges():
            self.assertTrue(kw["queryString"].startswith("UNWIND $rows AS row"))
            self.assertNotIn("scr1:", kw["queryString"])      # ids are parameters, never text
            self.assertNotIn("ce1:", kw["queryString"])
            self.assertEqual(kw["language"], "OPEN_CYPHER")

    def test_apply_is_idempotent_same_statements_twice(self):
        write_data(self.tmp, make_items(5))
        _, exp = G.build_plan(make_items(5), RUN)
        graph = FakeGraph(expected=exp)
        mod = fake_boto3(graph)
        rc1, _ = run_main(L, load_argv(self.tmp, apply=True), boto3_mod=mod)
        first = [(kw["queryString"], json.dumps(kw["parameters"], sort_keys=True))
                 for kw in graph.merges()]
        graph.calls.clear()
        rc2, out2 = run_main(L, load_argv(self.tmp, apply=True), boto3_mod=mod)
        second = [(kw["queryString"], json.dumps(kw["parameters"], sort_keys=True))
                  for kw in graph.merges()]
        self.assertEqual((rc1, rc2), (0, 0))
        self.assertEqual(first, second)
        self.assertIn("COUNTS OK", out2)
        for q, _ in first:
            self.assertNotIn("CREATE", q)                    # MERGE only: never a blind CREATE

    def test_count_verification_failure_exits_1(self):
        write_data(self.tmp, make_items(4))
        _, exp = G.build_plan(make_items(4), RUN)
        graph = FakeGraph(expected=exp, override={"COAUTHOR": exp["COAUTHOR"] - 1})
        rc, out = run_main(L, load_argv(self.tmp, apply=True), boto3_mod=fake_boto3(graph))
        self.assertEqual(rc, 1)
        self.assertIn("MISMATCH COAUTHOR: graph has %d, input expects %d" % (
            exp["COAUTHOR"] - 1, exp["COAUTHOR"]), out)
        self.assertNotIn("COUNTS OK", out)

    def test_account_mismatch_stops_before_any_graph_call(self):
        write_data(self.tmp, make_items())
        graph = FakeGraph()
        with self.assertRaises(SystemExit) as cm:
            run_main(L, load_argv(self.tmp, apply=True),
                     boto3_mod=fake_boto3(graph, account="111111111111"))
        self.assertIn("111111111111", str(cm.exception))
        self.assertEqual(graph.calls, [])

    def test_missing_ambiguous_or_unavailable_graph_refused(self):
        write_data(self.tmp, make_items())
        for graphs in ([], [{"id": "g-1", "name": NAME, "status": "AVAILABLE"},
                            {"id": "g-2", "name": NAME, "status": "AVAILABLE"}],
                       [{"id": "g-1", "name": NAME, "status": "CREATING"}]):
            graph = FakeGraph(graphs=graphs)
            with self.assertRaises(SystemExit):
                run_main(L, load_argv(self.tmp, apply=True), boto3_mod=fake_boto3(graph))
            self.assertEqual([c for c in graph.calls if c[0] == "execute_query"], [])


class Query(unittest.TestCase):
    ARGS = ["--run-id", DEMO, "--graph-run", RUN]

    def test_plan_only_without_run_makes_no_aws_call(self):
        rc, out = run_main(Q, self.ARGS + ["--coauthors", "scr1:r1"], boto3_mod=None)
        self.assertEqual(rc, 0)
        self.assertIn("PLAN ONLY", out)
        self.assertIn('"id": "scr1:r1"', out)

    def test_user_input_only_in_parameters(self):
        graph = FakeGraph(rows=[{"coauthor": "scr1:r2", "graphRunId": RUN,
                                 "mappingPolicyVersion": "v1", "evidenceClass": "SYNTHETIC"}])
        rc, out = run_main(Q, self.ARGS + ["--coauthors", "scr1:r1", "--run"],
                           boto3_mod=fake_boto3(graph))
        self.assertEqual(rc, 0)
        calls = [kw for n, kw in graph.calls if n == "execute_query"]
        self.assertEqual(len(calls), 1)
        self.assertNotIn("scr1:r1", calls[0]["queryString"])
        self.assertEqual(calls[0]["parameters"], {"id": "scr1:r1", "run": RUN})
        self.assertIn("$id", calls[0]["queryString"])

    def test_injection_text_refused(self):
        evil = ["x' ) DETACH DELETE n //", "a b", "x\"; MATCH (n) DETACH DELETE n", "", "a" * 201]
        for e in evil:
            with self.assertRaises(SystemExit, msg=repr(e)):
                run_main(Q, self.ARGS + ["--coauthors", e], boto3_mod=None)
        with self.assertRaises(SystemExit):
            run_main(Q, self.ARGS + ["--evidence", "e'1 OR 1=1"], boto3_mod=None)
        with self.assertRaises(SystemExit):
            run_main(Q, ["--run-id", DEMO, "--graph-run", "run-x'); DROP", "--sample"], boto3_mod=None)

    def test_every_query_is_read_only_and_parameterised(self):
        variants = (["--sample"], ["--coauthors", "scr1:r1"], ["--path", "scr1:r1", "scr1:r2"],
                    ["--neighbors", "scr1:r1"], ["--evidence", "ce1:e1"])
        for v in variants:
            rc, out = run_main(Q, self.ARGS + v, boto3_mod=None)
            self.assertEqual(rc, 0)
            query = [ln for ln in out.splitlines() if ln.startswith("query: ")][0]
            self.assertIsNone(G._WRITE_WORDS.search(query), query)
            self.assertNotIn("scr1:r1", query)
            self.assertNotIn("ce1:e1", query)
        with self.assertRaises(SystemExit):
            G.assert_read_only("MATCH (n) DETACH DELETE n")
        with self.assertRaises(SystemExit):
            G.assert_read_only("MATCH (n) SET n.x = 1 RETURN n")

    def test_provenance_printed_and_missing_flagged(self):
        graph = FakeGraph(rows=[
            {"a": "scr1:r1", "graphRunId": RUN, "mappingPolicyVersion": "v1", "evidenceClass": "SYN"},
            {"a": "scr1:r2"}])
        rc, out = run_main(Q, self.ARGS + ["--sample", "--run"], boto3_mod=fake_boto3(graph))
        self.assertEqual(rc, 0)
        self.assertIn('"mappingPolicyVersion": "v1"', out)
        self.assertIn("no provenance in this row", out)
        self.assertIn("2 row(s)", out)

    def test_foreign_graph_name_refused(self):
        with self.assertRaises(SystemExit):
            run_main(Q, self.ARGS + ["--sample", "--graph-name", "scholarchain-demo-store-" + DEMO],
                     boto3_mod=None)

    def test_query_account_check_before_graph_call(self):
        graph = FakeGraph()
        with self.assertRaises(SystemExit):
            run_main(Q, self.ARGS + ["--sample", "--run"],
                     boto3_mod=fake_boto3(graph, account="222222222222"))
        self.assertEqual(graph.calls, [])


if __name__ == "__main__":
    unittest.main()
