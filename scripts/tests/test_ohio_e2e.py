"""Offline tests for scripts/ohio-e2e.py. No AWS, no network, no terraform: SimRunner fakes every command.

Run from the repository root:  python3 scripts/tests/test_ohio_e2e.py
"""
import argparse
import importlib.util
import json
import os
import sys
import tempfile
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(os.path.dirname(HERE))
_spec = importlib.util.spec_from_file_location("ohio_e2e", os.path.join(REPO, "scripts", "ohio-e2e.py"))
E = importlib.util.module_from_spec(_spec)
sys.modules["ohio_e2e"] = E
_spec.loader.exec_module(E)


class Clock:
    def __init__(self, step=1.0):
        self.t, self.step = 1000.0, step

    def __call__(self):
        self.t += self.step
        return self.t


class Base(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.shas = {}
        for k, nm in (("emr", "demo07.tfplan"), ("store", "store07.tfplan"), ("graph", "graph07.tfplan")):
            p = os.path.join(self.tmp.name, nm)
            with open(p, "w") as fh:
                fh.write("plan-" + k)
            self.shas[k] = (p, E.sha256(p))
        with open(os.path.join(self.tmp.name, "demo.auto.tfvars"), "w") as fh:
            fh.write('demo_run_id = "%s"\n' % E.RUN)

    @staticmethod
    def login(minutes):
        import datetime as _d
        return (_d.datetime.now(_d.timezone.utc) + _d.timedelta(minutes=minutes)).strftime("%Y-%m-%dT%H:%M:%SZ")

    def args(self, **over):
        d = dict(confirm="RUN-07", approve_emr_sha=self.shas["emr"][1], approve_store_sha=self.shas["store"][1],
                 approve_graph_sha=self.shas["graph"][1], login_expires_utc=self.login(300), skip_graph=False, skip_voyage=False, resume=False,
                 teardown_store=False, simulate=True, verbose=False, yarn_j01=False, aws_profile=E.PROFILE, min_session_minutes=120, adopt_emr_evidence=None, emr_root_name="demo-nonat", run_suffix="07", emr_dir=self.tmp.name,
                 emr_plan=self.shas["emr"][0], store_dir=self.tmp.name, store_plan=self.shas["store"][0],
                 graph_dir=self.tmp.name, graph_plan=self.shas["graph"][0], py="python3",
                 workdir=os.path.join(self.tmp.name, "wd"), repo=REPO)
        d.update(over)
        return argparse.Namespace(**d)

    def go(self, sim=None, clock_step=1.0, **over):
        sim = sim or E.SimRunner()
        a = self.args(**over)
        p = E.Pipeline(a, sim, sleep=lambda s: None, clock=Clock(clock_step), poll=0)
        self.addCleanup(p.close)
        rc = p.go()
        self.p, self.sim = p, sim
        return rc

    def applies(self, needle=""):
        return [c for c in self.sim.calls if c[0] == "terraform" and "apply" in c and needle in " ".join(c)]

    def read(self, name):
        with open(os.path.join(self.tmp.name, "wd", name), encoding="utf-8") as fh:
            return fh.read()


class HappyPath(Base):
    def test_full_run_ok(self):
        self.assertEqual(self.go(), 0)
        self.assertTrue(all(v == "OK" for v in self.p.state["stages"].values()))
        self.assertEqual(list(self.p.state["stages"]), ["preflight", "emr", "fetch_prepare", "store", "embed",
                                                        "graph", "rest"])

    def test_report_has_limits_and_facts(self):
        self.go()
        md = self.read("E2E-REPORT.md")
        self.assertIn("HONEST LIMITS", md)
        self.assertIn("NOT the input of the Spark step", md)
        doc = json.loads(self.read("E2E-REPORT.json"))
        self.assertEqual(doc["facts"]["graphRunId"], "abc123")
        self.assertEqual(doc["facts"]["dynamoCount"], 73)
        self.assertEqual(doc["facts"]["evidenceStatus"], "PROVEN")
        self.assertEqual(doc["facts"]["voyageUsage"]["totalTokens"], 1234)
        self.assertNotIn("secretish", doc["facts"]["voyageUsage"])

    def test_nothing_alive_afterwards(self):
        self.go()
        self.assertEqual(self.p.remaining(), [])
        self.assertTrue(self.p.state["facts"]["graphDestroyed"])
        self.assertTrue(self.p.state["facts"]["emrRootDestroyed"])

    def test_graph_destroyed_even_on_success_and_listed_empty(self):
        self.go()
        self.assertEqual(len(self.applies("graph-destroy07")), 1)
        self.assertFalse(self.sim.graph_alive)

    def test_skip_graph_never_creates_graph(self):
        self.assertEqual(self.go(skip_graph=True), 0)
        self.assertEqual(self.applies("graph07"), [])
        self.assertEqual(self.p.state["facts"]["graph"], "SKIPPED")

    def test_skip_voyage_skips_embed(self):
        self.assertEqual(self.go(skip_voyage=True), 0)
        self.assertEqual(self.sim.count("ohio-embed-load.py"), 0)

    def test_log_masks_account_digits(self):
        self.go()
        self.assertNotIn(E.ACCOUNT, self.read("e2e.log"))
        self.assertNotIn(E.ACCOUNT, self.read("E2E-REPORT.md"))

    def test_estimated_cost_is_a_stated_estimate(self):
        self.go(clock_step=100.0)
        doc = json.loads(self.read("E2E-REPORT.json"))
        self.assertIn("not a bill", doc["costFormula"])
        self.assertGreater(doc["estimatedAwsUsd"], 0)


class Preflight(Base):
    def test_wrong_emr_sha_aborts_before_any_apply(self):
        self.assertEqual(self.go(approve_emr_sha="0" * 64), 1)
        self.assertEqual(self.applies(), [])

    def test_wrong_store_sha(self):
        self.assertEqual(self.go(approve_store_sha="1" * 64), 1)
        self.assertEqual(self.applies(), [])

    def test_wrong_account(self):
        self.assertEqual(self.go(E.SimRunner(account="111111111111")), 1)
        self.assertEqual(self.applies(), [])

    def test_nat_gateway_present(self):
        self.assertEqual(self.go(E.SimRunner(nat=True)), 1)
        self.assertEqual(self.applies(), [])

    def test_eip_present(self):
        self.assertEqual(self.go(E.SimRunner(eip=True)), 1)

    def test_active_cluster_present(self):
        self.assertEqual(self.go(E.SimRunner(preexisting_cluster=True)), 1)
        self.assertEqual(self.applies("demo07"), [])

    def test_graph_of_this_run_present(self):
        self.assertEqual(self.go(E.SimRunner(preexisting_graph=True)), 1)

    def test_credentials_expiring_soon(self):
        self.assertEqual(self.go(login_expires_utc=self.login(30)), 1)
        self.assertEqual(self.applies(), [])

    def test_login_expiry_must_have_a_zone(self):
        self.assertEqual(self.go(login_expires_utc="2030-01-01T00:00:00"), 1)
        self.assertEqual(self.applies(), [])

    def test_missing_voyage_key_when_not_simulating(self):
        old = os.environ.pop("VOYAGE_API_KEY", None)
        try:
            self.assertEqual(self.go(simulate=False), 1)
        finally:
            if old is not None:
                os.environ["VOYAGE_API_KEY"] = old

    def test_previous_state_refused_without_resume(self):
        self.go(skip_graph=True)
        self.assertEqual(self.go(skip_graph=True), 1)

    def test_resume_skips_completed_stages(self):
        self.go(E.SimRunner(fail={"ohio-store-load.py": 1}), skip_graph=True)
        self.assertEqual(self.p.state["stages"]["store"], "FAILED")
        sim = E.SimRunner()
        self.assertEqual(self.go(sim, resume=True, skip_graph=True), 0)
        self.assertEqual(sim.count("demo07"), 0)


class Failures(Base):
    def test_evidence_not_proven_aborts_and_destroys_root(self):
        self.assertEqual(self.go(E.SimRunner(evidence_ok=False)), 1)
        self.assertEqual(self.p.state["facts"]["evidenceStatus"], "NOT_PROVEN")
        self.assertEqual(self.sim.count("ohio-store-load.py"), 0)
        self.assertEqual(len(self.applies("emr-destroy07")), 1)

    def test_hard_stop_terminates_cluster(self):
        self.assertEqual(self.go(E.SimRunner(hang=True), clock_step=700.0), 1)
        self.assertGreaterEqual(self.sim.count("terminate-clusters"), 1)
        self.assertEqual(self.sim.count("ohio-store-load.py"), 0)

    def test_step_not_completed(self):
        self.assertEqual(self.go(E.SimRunner(step_states=("COMPLETED", "COMPLETED", "FAILED"))), 1)
        self.assertEqual(self.sim.count("emr-demo-evidence.sh"), 0)

    def test_emr_destroy_plan_with_wrong_count_is_refused(self):
        self.assertEqual(self.go(E.SimRunner(destroy_n=11)), 1)
        self.assertEqual(self.applies("emr-destroy07"), [])

    def test_apply_error_still_terminates_by_name(self):
        self.assertEqual(self.go(E.SimRunner(fail={"demo07.tfplan": 1})), 1)

    def test_multiple_graph_run_dirs(self):
        self.assertEqual(self.go(E.SimRunner(runs=("run=a", "run=b"))), 1)
        self.assertEqual(self.sim.count("s3 cp"), 0)

    def test_prepare_rejected_rows(self):
        self.assertEqual(self.go(E.SimRunner(rejected=["bad row"])), 1)
        self.assertEqual(self.applies("store07"), [])

    def test_dynamo_count_mismatch(self):
        sim = E.SimRunner()
        orig = sim._aws

        def aws(argv):
            if "dynamodb scan" in " ".join(argv):
                return sim._ok({"Count": 5})
            return orig(argv)
        sim._aws = aws
        self.assertEqual(self.go(sim), 1)
        self.assertEqual(sim.count("ohio-embed-load.py"), 0)

    def test_unexpected_embed_plan_is_not_applied(self):
        bad = [{"type": "aws_s3vectors_index", "change": {"actions": ["create"]}},
               {"type": "aws_s3_bucket", "change": {"actions": ["delete"]}}]
        self.assertEqual(self.go(E.SimRunner(embed_changes=bad)), 1)
        self.assertEqual(self.applies("embed07"), [])

    def test_voyage_query_without_results(self):
        self.assertEqual(self.go(E.SimRunner(embed_results=0)), 1)

    def test_graph_load_without_counts_ok_still_destroys(self):
        self.assertEqual(self.go(E.SimRunner(counts_ok=False)), 1)
        self.assertFalse(self.sim.graph_alive)
        self.assertEqual(len(self.applies("graph-destroy07")), 1)

    def test_graph_query_failure_still_destroys(self):
        self.assertEqual(self.go(E.SimRunner(fail={"--coauthors": 1})), 1)
        self.assertFalse(self.sim.graph_alive)

    def test_graph_destroy_plan_wrong_count_refused(self):
        self.go(E.SimRunner(graph_destroy_n=2))
        self.assertEqual(self.applies("graph-destroy07"), [])
        self.assertGreaterEqual(self.sim.count("delete-graph"), 1)
        self.assertFalse(self.sim.graph_alive)

    def test_rest_missing_status_lines(self):
        self.assertEqual(self.go(E.SimRunner(rest_ok=False)), 1)
        self.assertEqual(self.p.state["stages"]["rest"], "FAILED")

    def test_interrupt_triggers_cleanup(self):
        rc = self.go(E.SimRunner(raise_on="ohio-embed-load.py"))
        self.assertEqual(rc, 2)
        self.assertFalse(self.sim.graph_alive)
        self.assertEqual(self.sim.cluster_polls, 0)

    def test_failure_report_still_written(self):
        self.go(E.SimRunner(counts_ok=False))
        self.assertIn("HONEST LIMITS", self.read("E2E-REPORT.md"))
        self.assertIn("FAILED", self.read("E2E-REPORT.md"))


class ReviewFixes(Base):
    def test_cleanup_waits_for_termination_then_destroys_root(self):
        self.assertEqual(self.go(E.SimRunner(hang=True), clock_step=50.0), 1)
        calls = [" ".join(c) for c in self.sim.calls]
        t = max(i for i, c in enumerate(calls) if "terminate-clusters" in c)
        d = [i for i, c in enumerate(calls) if "apply" in c and "emr-destroy07" in c]
        self.assertEqual(len(d), 1)
        self.assertLess(t, d[0])

    def test_interrupt_all_called_on_failure(self):
        self.go(E.SimRunner(evidence_ok=False))
        self.assertGreaterEqual(self.sim.interrupts, 1)

    def test_partial_root_is_destroyed_in_cleanup(self):
        self.assertEqual(self.go(E.SimRunner(evidence_ok=False, destroy_n=8)), 1)
        self.assertEqual(len(self.applies("emr-destroy07")), 1)

    def test_oversized_root_destroy_plan_refused_even_in_cleanup(self):
        self.go(E.SimRunner(evidence_ok=False, destroy_n=11))
        self.assertEqual(self.applies("emr-destroy07"), [])
        self.assertTrue(any("EMR root" in r for r in self.p.remaining()))

    def test_resume_still_checks_clean_state(self):
        self.go(E.SimRunner(fail={"ohio-store-load.py": 1}), skip_graph=True)
        self.assertEqual(self.go(E.SimRunner(preexisting_graph=True), resume=True, skip_graph=True), 1)

    def test_resume_still_checks_plan_sha(self):
        self.go(E.SimRunner(fail={"ohio-store-load.py": 1}), skip_graph=True)
        self.assertEqual(self.go(E.SimRunner(), resume=True, skip_graph=True, approve_store_sha="2" * 64), 1)

    def test_consumed_emr_plan_is_not_reapplied(self):
        self.go(E.SimRunner(evidence_ok=False))
        sim2 = E.SimRunner()
        self.assertEqual(self.go(sim2, resume=True), 1)
        self.assertEqual(sim2.count("demo07"), 0)

    def test_failed_preflight_leaves_no_resume_block(self):
        self.go(E.SimRunner(nat=True))
        self.assertEqual(self.go(E.SimRunner()), 0)

    def test_evidence_query_uses_edge_from_sample(self):
        self.go()
        self.assertTrue(any("--evidence" in c and "ce1:cccc3333" in c for c in self.sim.calls))

    def test_store_apply_not_repeated_on_resume(self):
        self.go(E.SimRunner(fail={"ohio-embed-load.py": 1}))
        sim2 = E.SimRunner()
        self.go(sim2, resume=True)
        self.assertEqual(len(self.applies("store07")), 0)

    def test_plan_is_reverified_before_apply(self):
        p = E.Pipeline(self.args(), E.SimRunner(), sleep=lambda s: None, poll=0)
        self.addCleanup(p.close)
        with open(self.shas["store"][0], "w") as fh:
            fh.write("tampered")
        with self.assertRaises(E.Abort):
            p.verify_plan("store")

    def test_relative_paths_become_absolute(self):
        a = E.parse(["--confirm", "RUN-07", "--approve-emr-sha", "a", "--approve-store-sha", "b",
                     "--approve-graph-sha", "c", "--emr-plan", "rel.tfplan", "--login-expires-utc", "2030-01-01T00:00:00Z"])
        self.assertTrue(os.path.isabs(a.emr_plan))

    def test_state_file_masks_account_digits(self):
        p = E.Pipeline(self.args(), E.SimRunner(), sleep=lambda s: None, poll=0)
        self.addCleanup(p.close)
        p.state["facts"]["x"] = "arn:aws::" + E.ACCOUNT
        p.save()
        self.assertNotIn(E.ACCOUNT, self.read("state.json"))

    def test_teardown_store_flag_is_gone(self):
        with self.assertRaises(SystemExit):
            E.parse(["--confirm", "RUN-07", "--approve-emr-sha", "a", "--approve-store-sha", "b",
                     "--approve-graph-sha", "c", "--login-expires-utc", "2030-01-01T00:00:00Z", "--teardown-store"])

    def test_real_runner_keeps_stderr_out_of_stdout(self):
        r = E.RealRunner().run([sys.executable, "-c", "import sys;print('ok');print('warn',file=sys.stderr)"])
        self.assertEqual((r.rc, r.out), (0, "ok\n"))
        self.assertIn("warn", r.err)

    def test_real_runner_timeout_stops_child(self):
        r = E.RealRunner().run([sys.executable, "-c", "import time;time.sleep(30)"], timeout=1)
        self.assertEqual(r.rc, 124)

    def test_commands_get_a_default_timeout(self):
        seen = []
        sim = E.SimRunner()
        orig = sim.run

        def run(argv, env=None, timeout=None, cwd=None):
            seen.append(timeout)
            return orig(argv, env=env, timeout=timeout, cwd=cwd)
        sim.run = run
        self.go(sim)
        self.assertNotIn(None, seen)


class RoundThree(Base):
    def test_success_path_accepts_nine_deletions_without_cluster(self):
        self.assertEqual(self.go(E.SimRunner(drop_cluster=True, destroy_n=9)), 0)
        self.assertEqual(len(self.applies("emr-destroy07")), 1)

    def test_success_path_refuses_a_missing_endpoint(self):
        self.go(E.SimRunner(destroy_n=8))
        self.assertEqual(self.p.state["stages"]["emr"], "FAILED")

    def test_delete_graph_is_retried_until_it_works(self):
        self.assertEqual(self.go(E.SimRunner(graph_destroy_n=2, delete_fail=2)), 0)
        self.assertGreaterEqual(self.sim.count("delete-graph"), 3)
        self.assertFalse(self.sim.graph_alive)

    def test_persisted_root_flag_is_cleaned_after_a_resumed_abort(self):
        self.go(E.SimRunner(evidence_ok=False))
        st = json.loads(self.read("state.json"))
        st["facts"]["emrRootAlive"] = True
        with open(os.path.join(self.tmp.name, "wd", "state.json"), "w") as fh:
            json.dump(st, fh)
        sim2 = E.SimRunner()
        self.assertEqual(self.go(sim2, resume=True), 1)
        self.assertEqual(len([c for c in sim2.calls if "apply" in c and "emr-destroy07" in " ".join(c)]), 1)

    def test_tfvars_must_carry_the_run_id(self):
        with open(os.path.join(self.tmp.name, "demo.auto.tfvars"), "w") as fh:
            fh.write('demo_run_id = "other-run"\n')
        self.assertEqual(self.go(), 1)
        self.assertEqual(self.applies(), [])

    def test_no_cloud_action_when_account_is_wrong(self):
        self.go(E.SimRunner(account="111111111111"))
        self.assertEqual(self.sim.count("terminate-clusters"), 0)
        self.assertEqual(self.sim.count("delete-graph"), 0)

    def test_hex_run_id_with_twelve_digits_is_not_masked(self):
        self.assertEqual(E.mask("run=ab123456789012cd"), "run=ab123456789012cd")
        self.assertEqual(E.mask("arn:aws::123456789012:role"), "arn:aws::************:role")

    def test_children_run_in_their_own_session(self):
        r = E.RealRunner().run([sys.executable, "-c", "import os;print(os.getsid(0)==os.getpid())"])
        self.assertEqual(r.out.strip(), "True")

    def test_kill_all_kills_a_running_child(self):
        import threading as T
        rr, box = E.RealRunner(), {}
        t = T.Thread(target=lambda: box.update(r=rr.run([sys.executable, "-c", "import time;time.sleep(30)"])))
        t.start()
        for _ in range(100):
            if rr.children:
                break
            import time as _t
            _t.sleep(0.05)
        rr.kill_all()
        t.join(timeout=10)
        self.assertFalse(t.is_alive())
        self.assertNotEqual(box["r"].rc, 0)


class RoundFour(Base):
    def test_dead_terminal_does_not_skip_cleanup(self):
        def dead(*a, **k):
            raise OSError(5, "Input/output error")
        E.print = dead
        try:
            rc = self.go(E.SimRunner(raise_on="emr-demo-evidence.sh"))
        finally:
            del E.print
        self.assertEqual(rc, 2)
        self.assertEqual(len(self.applies("emr-destroy07")), 1)

    def test_group_kill_reaches_grandchildren(self):
        import threading as T, time as _t
        code = ("import subprocess,sys,time;"
                "g=subprocess.Popen([sys.executable,'-c','import time;time.sleep(60)']);"
                "print(g.pid,flush=True);time.sleep(60)")
        rr, box = E.RealRunner(), {}
        t = T.Thread(target=lambda: box.update(r=rr.run([sys.executable, "-c", code])))
        t.start()
        for _ in range(100):
            if rr.children:
                break
            _t.sleep(0.05)
        _t.sleep(1.0)
        rr.kill_all()
        t.join(timeout=10)
        pid = int(box["r"].out.split()[0]) if box["r"].out.strip() else None
        if pid:
            _t.sleep(0.5)
            with self.assertRaises(ProcessLookupError):
                os.kill(pid, 0)

    def test_preexisting_graph_is_never_deleted(self):
        self.assertEqual(self.go(E.SimRunner(preexisting_graph=True)), 1)
        self.assertEqual(self.sim.count("delete-graph"), 0)

    def test_preexisting_cluster_is_never_terminated(self):
        self.assertEqual(self.go(E.SimRunner(preexisting_cluster=True)), 1)
        self.assertEqual(self.sim.count("terminate-clusters"), 0)

    def test_second_driver_in_same_workdir_is_refused(self):
        os.makedirs(os.path.join(self.tmp.name, "wd"), exist_ok=True)
        with open(os.path.join(self.tmp.name, "wd", "run.lock"), "w") as fh:
            fh.write(str(os.getppid()))
        sim = E.SimRunner()
        self.assertEqual(self.go(sim), 4)
        self.assertEqual(sim.calls, [])

    def test_stale_lock_is_replaced(self):
        os.makedirs(os.path.join(self.tmp.name, "wd"), exist_ok=True)
        with open(os.path.join(self.tmp.name, "wd", "run.lock"), "w") as fh:
            fh.write("999999")
        self.assertEqual(self.go(skip_graph=True), 0)
        self.assertFalse(os.path.exists(os.path.join(self.tmp.name, "wd", "run.lock")))

    def test_state_of_another_run_is_refused(self):
        os.makedirs(os.path.join(self.tmp.name, "wd"), exist_ok=True)
        with open(os.path.join(self.tmp.name, "wd", "state.json"), "w") as fh:
            json.dump({"run": "other", "stages": {"emr": "OK"}, "timings": {}, "facts": {"emrRootAlive": True}}, fh)
        sim = E.SimRunner()
        self.assertEqual(self.go(sim, resume=True), 4)
        self.assertEqual(sim.calls, [])

    def test_failed_terminate_is_retried_during_the_wait(self):
        self.go(E.SimRunner(hang=True, fail={"terminate-clusters": 1}), clock_step=50.0)
        self.assertGreaterEqual(self.sim.count("terminate-clusters"), 3)


class Adopt(Base):
    def evidence(self, **over):
        d = {"demoProven": True, "demoRunId": E.RUN, "clusterState": "TERMINATED",
             "expectedGraphRunId": "run-" + "a" * 32, "clusterId": "j-ABC123"}
        d.update(over)
        p = os.path.join(self.tmp.name, "EVIDENCE.json")
        with open(p, "w") as fh:
            json.dump(d, fh)
        return p

    def test_adopt_skips_emr_and_continues(self):
        sim = E.SimRunner(runs=("run=run-" + "a" * 32,))
        self.assertEqual(self.go(sim, adopt_emr_evidence=self.evidence(), skip_graph=True), 0)
        self.assertEqual(self.applies("demo07"), [])
        self.assertEqual(self.p.state["facts"]["graphRunId"], "run-" + "a" * 32)
        self.assertIn("emrAdopted", self.p.state["facts"])

    def test_adopt_refuses_unproven_evidence(self):
        self.assertEqual(self.go(adopt_emr_evidence=self.evidence(demoProven=False)), 1)
        self.assertEqual(self.sim.count("ohio-store-prepare.py"), 0)

    def test_adopt_refuses_other_run(self):
        self.assertEqual(self.go(adopt_emr_evidence=self.evidence(demoRunId="other")), 1)

    def test_adopt_refuses_while_endpoints_remain(self):
        sim = E.SimRunner()
        sim.endpoints_left = True
        self.assertEqual(self.go(sim, adopt_emr_evidence=self.evidence()), 1)

    def test_adopt_refuses_active_cluster(self):
        self.assertEqual(self.go(E.SimRunner(preexisting_cluster=True), adopt_emr_evidence=self.evidence()), 1)


class H2s(Base):
    def test_h2s_run_checks_four_steps_and_passes_the_flags(self):
        sim = E.SimRunner(step_states=("COMPLETED",) * 4)
        self.assertEqual(self.go(sim, emr_root_name="demo-h2s", skip_graph=True), 0)
        ev = [" ".join(c) for c in sim.calls if "emr-demo-evidence.sh" in " ".join(c)]
        self.assertEqual(len(ev), 1)
        self.assertIn("--root demo-h2s", ev[0])
        self.assertIn("--spark-from-hadoop --localize-command-file", ev[0])
        self.assertIn("OWN output", self.read("E2E-REPORT.md"))

    def test_h2s_run_with_three_steps_fails(self):
        self.assertEqual(self.go(E.SimRunner(), emr_root_name="demo-h2s", skip_graph=True), 1)
        self.assertEqual(self.sim.count("ohio-store-prepare.py"), 0)

    def test_scale_label_run_is_spark_only_with_three_steps(self):
        sim = E.SimRunner(step_states=("COMPLETED",) * 3)
        self.assertEqual(self.go(sim, emr_root_name="demo-h2s", scale_label="c50k", skip_graph=True), 0)
        ev = [" ".join(c) for c in sim.calls if "emr-demo-evidence.sh" in " ".join(c)]
        self.assertEqual(len(ev), 1)
        self.assertIn("--scale-label c50k --localize-command-file", ev[0])
        self.assertNotIn("--expect-hadoop", ev[0])
        self.assertNotIn("--spark-from-hadoop", ev[0])
        self.assertIn("SPARK-ONLY SCALE RUN (c50k)", self.read("E2E-REPORT.md"))

    def test_report_limits_match_chain_and_yarn_flags(self):
        sim = E.SimRunner(step_states=("COMPLETED",) * 4)
        self.assertEqual(self.go(sim, emr_root_name="demo-h2s", scale_label="c10k", scale_hadoop=True, scale_chain=True,
                                 scale_yarn=True, skip_graph=True), 0)
        md = self.read("E2E-REPORT.md")
        self.assertIn("CHAIN RUN (c10k)", md)
        self.assertNotIn("no Hadoop job ran in this run", md)
        self.assertNotIn("No job ran on YARN in this run", md)
        self.assertIn("not a multi-node cluster", md)

    def test_scale_label_run_can_continue_to_store_embed_graph_and_rest(self):
        # a Spark-only scale run followed by every later stage (the "full 10K" shape); simulator only, nothing live
        sim = E.SimRunner(step_states=("COMPLETED",) * 3)
        self.assertEqual(self.go(sim, emr_root_name="demo-h2s", scale_label="c50k"), 0)
        self.assertEqual(list(self.p.state["stages"]), ["preflight", "emr", "fetch_prepare", "store", "embed", "graph", "rest"])
        self.assertEqual(sim.count("ohio-store-prepare.py"), 1)

    def test_emr_only_runs_only_preflight_and_emr(self):
        sim = E.SimRunner(step_states=("COMPLETED",) * 3)
        self.assertEqual(self.go(sim, emr_root_name="demo-h2s", scale_label="c10k", emr_only=True, skip_graph=True), 0)
        self.assertEqual(list(self.p.state["stages"]), ["preflight", "emr"])
        self.assertEqual(sim.count("ohio-store-prepare.py"), 0)

    def test_scale_label_with_four_steps_fails(self):
        self.assertEqual(self.go(E.SimRunner(step_states=("COMPLETED",) * 4), emr_root_name="demo-h2s",
                                 scale_label="c10k", skip_graph=True), 1)

    def test_scale_chain_passes_its_flags_to_the_evidence_script(self):
        sim = E.SimRunner(step_states=("COMPLETED",) * 4)
        self.assertEqual(self.go(sim, emr_root_name="demo-h2s", scale_label="c10k", scale_hadoop=True, scale_chain=True,
                                 skip_graph=True, emr_only=True), 0)
        ev = [" ".join(c) for c in sim.calls if "emr-demo-evidence.sh" in " ".join(c)]
        self.assertEqual(len(ev), 1)
        self.assertIn("--scale-hadoop-command-file", ev[0])
        self.assertIn("--scale-chain --max-download-mib 768", ev[0])

    def test_scale_yarn_passes_its_flag_only_when_asked(self):
        sim = E.SimRunner(step_states=("COMPLETED",) * 4)
        self.assertEqual(self.go(sim, emr_root_name="demo-h2s", scale_label="c10k", scale_hadoop=True, scale_chain=True, scale_yarn=True,
                                 skip_graph=True, emr_only=True), 0)
        ev = [" ".join(c) for c in sim.calls if "emr-demo-evidence.sh" in " ".join(c)]
        self.assertIn("--scale-chain --max-download-mib 768 --scale-yarn", ev[0])

    def test_scale_yarn_without_chain_is_refused(self):
        self.assertEqual(self.go(E.SimRunner(step_states=("COMPLETED",) * 4), emr_root_name="demo-h2s", scale_label="c10k",
                                 scale_hadoop=True, scale_yarn=True, skip_graph=True, emr_only=True), 1)

    def test_scale_hadoop_without_chain_keeps_the_old_command_line(self):
        sim = E.SimRunner(step_states=("COMPLETED",) * 4)
        self.assertEqual(self.go(sim, emr_root_name="demo-h2s", scale_label="c10k", scale_hadoop=True,
                                 skip_graph=True, emr_only=True), 0)
        ev = [" ".join(c) for c in sim.calls if "emr-demo-evidence.sh" in " ".join(c)]
        self.assertNotIn("--scale-chain", ev[0])
        self.assertNotIn("--max-download-mib", ev[0])

    def test_scale_chain_without_scale_hadoop_is_refused(self):
        self.assertEqual(self.go(E.SimRunner(step_states=("COMPLETED",) * 3), emr_root_name="demo-h2s", scale_label="c10k",
                                 scale_chain=True, skip_graph=True, emr_only=True), 1)

    def test_scale_label_without_h2s_is_refused(self):
        self.assertEqual(self.go(emr_root_name="demo-nonat", scale_label="c10k", skip_graph=True), 1)

    def test_nonat_run_still_uses_three_steps_and_no_extra_flags(self):
        self.assertEqual(self.go(skip_graph=True), 0)
        ev = [" ".join(c) for c in self.sim.calls if "emr-demo-evidence.sh" in " ".join(c)][0]
        self.assertNotIn("--spark-from-hadoop", ev)

    def test_run_suffix_rewrites_the_run_constants_and_confirm(self):
        try:
            a = E.parse(["--confirm", "RUN-08", "--run-suffix", "08", "--approve-emr-sha", "a",
                         "--approve-store-sha", "b", "--approve-graph-sha", "c",
                         "--login-expires-utc", "2030-01-01T00:00:00Z", "--emr-root-name", "demo-h2s"])
            self.assertEqual(E.RUN, "ohio-demo-20261127-08")
            self.assertTrue(a.store_plan.endswith("e2e08/store/store08.tfplan"))
            self.assertTrue(a.emr_dir.endswith("infra/emr-b2/demo-h2s"))
            with self.assertRaises(SystemExit):
                E.parse(["--confirm", "RUN-07", "--run-suffix", "08", "--approve-emr-sha", "a",
                         "--approve-store-sha", "b", "--approve-graph-sha", "c",
                         "--login-expires-utc", "2030-01-01T00:00:00Z"])
        finally:
            E.configure_run("07")

    def test_bad_suffix_or_root_is_refused(self):
        for extra in (["--run-suffix", "8"], ["--emr-root-name", "other"]):
            with self.assertRaises(SystemExit):
                E.parse(["--confirm", "RUN-07", "--approve-emr-sha", "a", "--approve-store-sha", "b",
                         "--approve-graph-sha", "c", "--login-expires-utc", "2030-01-01T00:00:00Z"] + extra)
        E.configure_run("07")


class ProfileOption(unittest.TestCase):
    def test_aws_profile_option_sets_the_profile_for_children(self):
        old = E.PROFILE
        try:
            a = E.parse(["--confirm", "RUN-07", "--aws-profile", "scholarchain-ohio-cp", "--approve-emr-sha", "a",
                         "--approve-store-sha", "b", "--approve-graph-sha", "c",
                         "--login-expires-utc", "2030-01-01T00:00:00Z"])
            self.assertEqual(a.aws_profile, "scholarchain-ohio-cp")
            self.assertEqual(E.PROFILE, "scholarchain-ohio-cp")
            with self.assertRaises(SystemExit):
                E.parse(["--confirm", "RUN-07", "--aws-profile", "bad profile;x", "--approve-emr-sha", "a",
                         "--approve-store-sha", "b", "--approve-graph-sha", "c",
                         "--login-expires-utc", "2030-01-01T00:00:00Z"])
        finally:
            E.PROFILE = old


class YarnJ01(Base):
    def test_yarn_run_expects_five_steps_and_passes_the_flags(self):
        sim = E.SimRunner(step_states=("COMPLETED",) * 5)
        self.assertEqual(self.go(sim, emr_root_name="demo-h2s", yarn_j01=True, skip_graph=True), 0)
        ev = [" ".join(c) for c in sim.calls if "emr-demo-evidence.sh" in " ".join(c)][0]
        self.assertIn("--yarn-j01 --yarn-command-file", ev)
        self.assertIn("also ran on YARN", self.read("E2E-REPORT.md"))

    def test_yarn_flag_without_h2s_is_refused(self):
        self.assertEqual(self.go(yarn_j01=True, skip_graph=True), 1)
        self.assertEqual(self.sim.count("ohio-store-prepare.py"), 0)


class TokenCheck(Base):
    def test_short_lived_access_token_is_refused_before_any_apply(self):
        self.assertEqual(self.go(E.SimRunner(cred_min=3)), 1)
        self.assertEqual(self.applies("demo07"), [])

    def test_token_with_enough_time_passes(self):
        self.assertEqual(self.go(E.SimRunner(cred_min=30), skip_graph=True), 0)


class Units(unittest.TestCase):
    def _window_of(self, rows):
        import tempfile, types
        with tempfile.TemporaryDirectory() as d:
            os.makedirs(os.path.join(d, "store07-data"))
            with open(os.path.join(d, "store07-data", "dynamodb-items.ndjson"), "w", encoding="utf-8") as fh:
                for r in rows:
                    fh.write(json.dumps(r) + "\n")
            return E.Pipeline.store_window(types.SimpleNamespace(wd=d))

    def test_store_window_is_read_from_the_metrics_sort_key(self):
        rows = [{"pk": "EDGE#x", "sk": "SUMMARY#1000-9999"}, {"pk": "RESEARCHER#r", "sk": "COAUTHOR#1000-9999#a"},
                {"pk": "RESEARCHER#r", "sk": "METRICS#1000-9999"}]
        self.assertEqual(self._window_of(rows), "1000-9999")
        self.assertEqual(self._window_of([{"pk": "RESEARCHER#r", "sk": "METRICS#1973-2022"}]), "1973-2022")
        # the stored file is DynamoDB JSON, which is what run 29 really had (the first fix missed this)
        self.assertEqual(self._window_of([{"pk": {"S": "R"}, "sk": {"S": "METRICS#1000-9999"}}]), "1000-9999")

    def test_store_window_is_none_when_there_is_no_usable_metrics_item(self):
        self.assertIsNone(self._window_of([{"pk": "EDGE#x", "sk": "SUMMARY#1000-9999"}]))
        self.assertIsNone(self._window_of([{"pk": "R", "sk": "METRICS#bad"}]))

    def test_mask_12_digits(self):
        self.assertEqual(E.mask("acct 123456789012 x"), "acct ************ x")

    def test_mask_keeps_decimals_and_long_numbers(self):
        self.assertEqual(E.mask("0.123456789012"), "0.123456789012")
        self.assertEqual(E.mask("1234567890123"), "1234567890123")

    def test_confirm_must_be_exact(self):
        with self.assertRaises(SystemExit):
            E.parse(["--confirm", "run-07", "--approve-emr-sha", "a", "--approve-store-sha", "b",
                     "--approve-graph-sha", "c", "--login-expires-utc", "2030-01-01T00:00:00Z"])

    def test_source_never_uses_rm_rf_or_prints_secrets(self):
        with open(os.path.join(REPO, "scripts", "ohio-e2e.py"), encoding="utf-8") as fh:
            src = fh.read()
        self.assertNotIn("rm -rf", src.replace("never uses rm -rf", ""))
        self.assertNotIn("shutil.rmtree", src)
        self.assertNotIn("print(os.environ", src)

    def test_sha256(self):
        with tempfile.NamedTemporaryFile(delete=False) as fh:
            fh.write(b"abc")
        self.addCleanup(os.unlink, fh.name)
        self.assertEqual(E.sha256(fh.name), "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")


if __name__ == "__main__":
    unittest.main(verbosity=2)
