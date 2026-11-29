#!/usr/bin/env python3
"""One-command, unattended Ohio demo pipeline for run id ohio-demo-20261127-07.

Owner-launched. Chains: preflight -> EMR (Hadoop local-runner chain, Spark graph, R4) -> fetch+prepare ->
DynamoDB/S3 Vectors store -> Voyage embeddings -> Neptune Analytics (create, load, query, ALWAYS destroy)
-> REST gateway demo -> report. The EMR, store and first graph applies are SAVED PLANS whose sha256 the owner pinned
on the command line; teardown plans and the embed plan are generated and allow-listed by type and count. The embed root is planned here and applied only when the plan is
exactly two aws_s3vectors_index creations.

HONEST LIMITS (also written into E2E-REPORT.md):
  * The Hadoop chain runs as plain JVM local runners on the EMR primary node (LocalJobRunner, not YARN).
    Its output is NOT the input of the Spark step; Spark reads the pinned J11 export.
  * Embeddings come from Voyage (external, billed separately). The graph, store and API are Python demo
    tools, not the Scala services.
  * The cost figures are estimates from stated formulas, not a bill.
It never uses rm -rf, never prints secrets, and masks 12-digit numbers in its log.

Usage (from the repository root, after `aws login` for the profile, AWS_PROFILE=scholarchain-ohio):
  python3 scripts/ohio-e2e.py --confirm RUN-07 --approve-emr-sha S --approve-store-sha S --approve-graph-sha S
  [--skip-graph] [--skip-voyage] [--resume] [--simulate] [--workdir DIR]
"""
import argparse
import datetime
import hashlib
import json
import os
import re
import shutil
import signal
import subprocess
import sys
import threading
import time

RUN = "ohio-demo-20261127-07"
ACCOUNT = "123456789012"
REGION = "us-east-2"
PROFILE = "scholarchain-ohio"
BUCKET = "scholarchain-b2-123456789012-us-east-2"
NS_PREFIX = "runs/ohio-o3-20261123-01/working/outputs/%s/graph/" % RUN
STORE = "scholarchain-demo-store-%s" % RUN
GRAPH_NAME = "scholarchain-demo-graph-%s" % RUN
CLUSTER_NAME = "scholarchain-demo-%s" % RUN
HARD_STOP_S = 60 * 60
DEFAULT_TIMEOUT = 1800
EMR_COMPOSITION = {"aws_vpc_endpoint": (5, 5), "aws_security_group": (1, 1),
                   "aws_vpc_security_group_ingress_rule": (2, 2), "aws_iam_role_policy": (1, 1),
                   "aws_emr_cluster": (0, 1)}
EMR_TYPES = {"aws_vpc_endpoint", "aws_security_group", "aws_vpc_security_group_ingress_rule",
             "aws_iam_role_policy", "aws_emr_cluster"}
MIN_CRED_MIN = 120
MIN_TOKEN_MIN = 10
EMR_USD_H, ENDPOINT_USD_H, NEPTUNE_USD_H = 0.72, 0.05, 0.48
QUESTION = "researchers with many coauthors"
MASK = re.compile(r"(?<![0-9A-Za-z.])\d{12}(?![0-9A-Za-z])(?!\.\d)")

HOME = os.path.expanduser("~")


def configure_run(suffix):
    """Point every run-scoped constant at ohio-demo-20261127-<suffix> (default 07)."""
    global RUN, NS_PREFIX, STORE, GRAPH_NAME, CLUSTER_NAME
    RUN = "ohio-demo-20261127-%s" % suffix
    NS_PREFIX = "runs/ohio-o3-20261123-01/working/outputs/%s/graph/" % RUN
    STORE = "scholarchain-demo-store-%s" % RUN
    GRAPH_NAME = "scholarchain-demo-graph-%s" % RUN
    CLUSTER_NAME = "scholarchain-demo-%s" % RUN


def make_defaults(suffix, root_name, repo):
    w = os.path.join(HOME, "work/e2e%s" % suffix)
    if root_name == "demo-nonat":
        emr_dir = os.path.join(HOME, "ScholarChain/infra/emr-b2/demo-nonat")
    else:
        emr_dir = os.path.join(repo, "infra/emr-b2", root_name)
    return {
        "emr_dir": emr_dir,
        "emr_plan": os.path.join(emr_dir, "demo%s.tfplan" % suffix),
        "store_dir": os.path.join(w, "store"),
        "store_plan": os.path.join(w, "store", "store%s.tfplan" % suffix),
        "graph_dir": os.path.join(w, "graph"),
        "graph_plan": os.path.join(w, "graph", "graph%s.tfplan" % suffix),
        "py": os.path.join(HOME, "work/ohio-store/venv/bin/python"),
        "workdir": os.path.join(w, "run"),
    }


DEFAULTS = {
    "emr_dir": os.path.join(HOME, "ScholarChain/infra/emr-b2/demo-nonat"),
    "emr_plan": os.path.join(HOME, "ScholarChain/infra/emr-b2/demo-nonat/demo07.tfplan"),
    "store_dir": os.path.join(HOME, "work/e2e07/store"),
    "store_plan": os.path.join(HOME, "work/e2e07/store/store07.tfplan"),
    "graph_dir": os.path.join(HOME, "work/e2e07/graph"),
    "graph_plan": os.path.join(HOME, "work/e2e07/graph/graph07.tfplan"),
    "py": os.path.join(HOME, "work/ohio-store/venv/bin/python"),
    "workdir": os.path.join(HOME, "work/e2e07/run"),
}


class Abort(Exception):
    pass


def mask(s):
    return MASK.sub("************", s)


def now():
    return datetime.datetime.now(datetime.timezone.utc)


def sha256(path):
    h = hashlib.sha256()
    with open(path, "rb") as fh:
        for b in iter(lambda: fh.read(1 << 20), b""):
            h.update(b)
    return h.hexdigest()


class Result:
    def __init__(self, rc, out, err=""):
        self.rc, self.out, self.err = rc, out, err


class RealRunner:
    """Runs real commands. stdout and stderr stay separate so warnings never corrupt parsed output.
    Each child leads its own process group, so a signal reaches its descendants too. A running child is
    stopped with SIGINT (terraform then saves its state) and only killed after 120 s."""

    def __init__(self):
        self.children = []
        self.lock = threading.Lock()

    @staticmethod
    def _sig(p, sig):
        try:
            os.killpg(p.pid, sig)
        except (ProcessLookupError, PermissionError):
            pass
        except OSError:
            try:
                p.send_signal(sig)
            except OSError:
                pass

    @classmethod
    def _stop(cls, p):
        cls._sig(p, signal.SIGINT)
        end = time.monotonic() + 120
        while p.poll() is None and time.monotonic() < end:
            try:
                p.wait(timeout=1)
            except subprocess.TimeoutExpired:
                continue
            except (SystemExit, KeyboardInterrupt):
                continue  # a second signal must not cut terraform short
            except BaseException:
                break
        try:
            cls._sig(p, signal.SIGKILL)  # leftover descendants of a finished leader die too
            p.wait(timeout=30)
        except BaseException:
            pass

    def _kids(self):
        with self.lock:
            return list(self.children)

    def interrupt_all(self):
        for p in self._kids():
            if p.poll() is None:
                self._sig(p, signal.SIGINT)

    def kill_all(self):
        for p in self._kids():
            if p.poll() is None:
                self._sig(p, signal.SIGKILL)

    def run(self, argv, env=None, timeout=None, cwd=None):
        e = dict(os.environ)
        e.update(env or {})
        try:
            p = subprocess.Popen(argv, env=e, cwd=cwd, stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True,
                                 start_new_session=True)
        except OSError as ex:
            return Result(127, "", str(ex))
        with self.lock:
            self.children.append(p)
        try:
            out, err = p.communicate(timeout=timeout)
            return Result(p.returncode, out, err)
        except subprocess.TimeoutExpired:
            self._stop(p)
            return Result(124, "", "timeout")
        except BaseException:
            self._stop(p)
            raise
        finally:
            with self.lock:
                if p in self.children:
                    self.children.remove(p)


class SimRunner:
    """Offline stand-in for every external command. No AWS, no network, no terraform."""

    def __init__(self, items=73, fail=None, hang=False, cred_min=300, nat=False, eip=False,
                 preexisting_cluster=False, preexisting_graph=False, destroy_n=10, evidence_ok=True,
                 step_states=("COMPLETED",) * 3, embed_changes=None, counts_ok=True, rejected=None,
                 runs=("run=abc123",), rest_ok=True, account=ACCOUNT, raise_on=None, embed_results=3,
                 graph_destroy_n=1, delete_fail=0, drop_cluster=False):
        self.__dict__.update(locals())
        del self.__dict__["self"]
        self.calls = []
        self.cluster_polls = 10 ** 9 if preexisting_cluster else 0
        self.graph_alive = preexisting_graph
        self.lock = threading.Lock()
        self.interrupts = 0

    def interrupt_all(self):
        self.interrupts += 1

    def kill_all(self):
        self.kills = getattr(self, "kills", 0) + 1

    def count(self, *needles):
        return sum(1 for c in self.calls if all(n in " ".join(c) for n in needles))

    def run(self, argv, env=None, timeout=None, cwd=None):
        with self.lock:
            return self._run(argv)

    def _ok(self, obj=None):
        return Result(0, json.dumps(obj) if obj is not None else "")

    def _run(self, argv):
        s = " ".join(argv)
        self.calls.append(list(argv))
        if self.raise_on and self.raise_on in s:
            raise SystemExit("signal 15")
        for k, rc in self.fail.items() if self.fail else ():
            if k in s:
                return Result(rc, "injected failure")
        base = os.path.basename(argv[-1])
        if argv[0] == "terraform":
            if "apply" in argv:
                if base.startswith("demo07"):
                    self.cluster_polls = 10 ** 9 if self.hang else 2
                elif base.startswith("graph07"):
                    self.graph_alive = True
                elif base.startswith("graph-destroy07"):
                    self.graph_alive = False
                return Result(0, "Apply complete")
            if "show" in argv:
                if base.startswith("emr-destroy07"):
                    n, act = self.destroy_n, ["delete"]
                    comp = (["aws_vpc_endpoint"] * 5 + ["aws_security_group"] +
                            ["aws_vpc_security_group_ingress_rule"] * 2 + ["aws_iam_role_policy"] +
                            ([] if self.drop_cluster else ["aws_emr_cluster"]))
                    comp = (comp + ["aws_vpc_endpoint"] * n)[:n] if n != len(comp) else comp
                    ch = [{"type": t, "change": {"actions": act}} for t in comp]
                elif base.startswith("graph-destroy07"):
                    ch = [{"type": "aws_neptunegraph_graph", "change": {"actions": ["delete"]}}
                          for _ in range(self.graph_destroy_n)]
                elif base.startswith("embed07"):
                    ch = self.embed_changes if self.embed_changes is not None else [
                        {"type": "aws_s3vectors_index", "change": {"actions": ["create"]}} for _ in range(2)]
                else:
                    ch = []
                return self._ok({"resource_changes": ch})
            if "output" in argv:
                return Result(0, "j-SIMCLUSTER1" if "cluster_id" in argv else "hadoop-command")
            return Result(0, "")
        if argv[0] == "aws":
            return self._aws(argv)
        if argv[0] == "bash" and "emr-demo-evidence.sh" in s:
            if self.evidence_ok:
                return Result(0, "DEMO PROVEN\nevidence: /sim/ev/EVIDENCE.json\n")
            return Result(1, "DEMO NOT PROVEN\n")
        if argv[0] == "bash" and "ohio-api-demo.sh" in s:
            out = ("  GET /health -> HTTP 200\n  POST /v1/query (no token) -> HTTP 401\n"
                   "  POST /v1/query -> HTTP 200\n  POST /v1/query -> HTTP 422\n")
            return Result(0, out if self.rest_ok else "  GET /health -> HTTP 200\n")
        return self._py(argv, s)

    def _aws(self, argv):
        s = " ".join(argv)
        if "sts get-caller-identity" in s:
            return self._ok({"Account": self.account})
        if "export-credentials" in s:
            exp = (now() + datetime.timedelta(minutes=self.cred_min)).strftime("%Y-%m-%dT%H:%M:%S+00:00")
            return self._ok({"Expiration": exp})
        if "describe-nat-gateways" in s:
            return self._ok({"NatGateways": [{"NatGatewayId": "nat-1"}] if self.nat else []})
        if "describe-vpc-endpoints" in s:
            return self._ok({"VpcEndpoints": [{"VpcEndpointId": "vpce-1"}] if getattr(self, "endpoints_left", False) else []})
        if "describe-addresses" in s:
            return self._ok({"Addresses": [{"PublicIp": "x"}] if self.eip else []})
        if "emr list-clusters" in s:
            if self.cluster_polls > 0:
                if self.cluster_polls < 10 ** 8:
                    self.cluster_polls -= 1
                return self._ok({"Clusters": [{"Id": "j-SIMCLUSTER1", "Name": CLUSTER_NAME}]})
            return self._ok({"Clusters": []})
        if "terminate-clusters" in s:
            self.cluster_polls = 2
            return Result(0, "")
        if "delete-graph" in s:
            if self.delete_fail > 0:
                self.delete_fail -= 1
                return Result(1, "ConflictException: graph is CREATING")
            self.graph_alive = False
            return Result(0, "")
        if "describe-cluster" in s:
            return self._ok({"Cluster": {"Status": {"State": "TERMINATED"}}})
        if "list-steps" in s:
            return self._ok({"Steps": [{"Name": "s%d" % i, "Status": {"State": st}}
                                       for i, st in enumerate(self.step_states)]})
        if "list-graphs" in s:
            return self._ok({"graphs": [{"name": GRAPH_NAME, "id": "g-sim123"}] if self.graph_alive else []})
        if "list-objects-v2" in s:
            return self._ok({"CommonPrefixes": [{"Prefix": NS_PREFIX + r + "/"} for r in self.runs]})
        if "dynamodb scan" in s:
            return self._ok({"Count": self.items})
        return Result(0, "")

    def _py(self, argv, s):
        def opt(name):
            return argv[argv.index(name) + 1]
        if "ohio-store-prepare.py" in s:
            rep = {"graphRunId": "abc123", "items": self.items, "vectorsResearcher": 12, "vectorsCommunity": 5,
                   "rejected": list(self.rejected or [])}
            with open(os.path.join(opt("--out-dir"), "load-report.json"), "w", encoding="utf-8") as fh:
                json.dump(rep, fh)
            return Result(1 if self.rejected else 0, "ok")
        if "ohio-embed-load.py" in s:
            with open(opt("--report-file"), "w", encoding="utf-8") as fh:
                json.dump({"provider": "voyage", "model": "voyage-4-lite", "totalTokens": 1234,
                           "estimatedUsd": 0.0001, "secretish": "x"}, fh)
            return Result(0, "usage record written")
        if "ohio-embed-query.py" in s:
            return Result(0, "%d result(s)\n" % self.embed_results)
        if "ohio-graph-load.py" in s:
            return Result(0, "COUNTS OK {}" if self.counts_ok else "MISMATCH x")
        if "ohio-graph-query.py" in s:
            if "--sample" in argv:
                return Result(0, "scr1:aaaa1111 ce1:cccc3333\n")
            if "--neighbors" in argv:
                return Result(0, "ce1:bbbb2222\n")
            return Result(0, "ok")
        return Result(0, "ok")


class Pipeline:
    def __init__(self, a, runner, sleep=time.sleep, clock=time.monotonic, poll=30):
        self.a, self.r, self.sleep, self.clock, self.poll = a, runner, sleep, clock, poll
        self.wd = a.workdir
        os.makedirs(self.wd, exist_ok=True)
        self.logf = open(os.path.join(self.wd, "e2e.log"), "a", encoding="utf-8")
        self.state_path = os.path.join(self.wd, "state.json")
        self.state = {"run": RUN, "stages": {}, "timings": {}, "facts": {}}
        self.foreign = False
        if os.path.exists(self.state_path):
            with open(self.state_path, encoding="utf-8") as fh:
                loaded = json.load(fh)
            if loaded.get("run") == RUN:
                self.state = loaded
            else:
                self.foreign = True
        self.env = {"AWS_PROFILE": PROFILE, "AWS_REGION": REGION, "AWS_DEFAULT_REGION": REGION}
        self.alive = {"emr_root": bool(self.state["facts"].get("emrRootAlive")), "graph": False}
        self._cleaned = False
        self.resumed = any(v == "OK" for k, v in self.state["stages"].items() if k != "preflight")
        self.in_cleanup = False
        self.owns_emr = bool(self.state["facts"].get("emrRootAlive"))
        self.account_ok = False
        self.apply_thread = None
        self.wants = {"emr": (a.emr_plan, a.approve_emr_sha), "store": (a.store_plan, a.approve_store_sha),
                      "graph": (a.graph_plan, a.approve_graph_sha)}

    def close(self):
        self.logf.close()

    # ---- plumbing
    def log(self, msg):
        line = "%s %s" % (now().strftime("%H:%M:%SZ"), mask(msg))
        try:
            self.logf.write(line + "\n")
            self.logf.flush()
        except (OSError, ValueError):
            pass
        try:
            print(line, flush=True)
        except (OSError, ValueError):
            pass

    def save(self):
        tmp = self.state_path + ".tmp"
        with open(tmp, "w", encoding="utf-8") as fh:
            fh.write(mask(json.dumps(self.state, indent=2, sort_keys=True)))
        os.replace(tmp, self.state_path)

    def sh(self, argv, timeout=DEFAULT_TIMEOUT, extra_env=None, check=True, quiet=False):
        env = dict(self.env)
        env.update(extra_env or {})
        res = self.r.run(argv, env=env, timeout=timeout, cwd=self.a.repo)
        if not quiet:
            self.log("$ %s -> rc=%d" % (" ".join(argv[:6]), res.rc))
            tail = "\n".join((res.out.strip() + "\n" + res.err.strip()).strip().splitlines()[-40:])
            if tail and (res.rc != 0 or self.a.verbose):
                self.log(tail)
        if check and res.rc != 0:
            raise Abort("command failed (rc=%d): %s" % (res.rc, " ".join(argv[:5])))
        return res

    def aws_json(self, args, retries=3):
        res = None
        for i in range(retries):
            res = self.sh(["aws"] + args + ["--region", REGION, "--output", "json"], quiet=True, check=False)
            if res.rc == 0:
                break
            self.sleep(3)
        if res.rc != 0:
            raise Abort("aws failed after %d tries: %s" % (retries, " ".join(args[:3])))
        try:
            return json.loads(res.out or "null")
        except ValueError:
            raise Abort("aws output was not JSON: " + " ".join(args[:3]))

    def stage(self, name, fn):
        if name != "preflight" and self.state["stages"].get(name) == "OK" and self.a.resume:
            self.log("stage %s already OK (resume), skipped" % name)
            return
        self.log("=== stage %s ===" % name)
        t0 = self.clock()
        try:
            fn()
        except BaseException:
            self.state["stages"][name] = "FAILED"
            self.state["timings"][name] = round(self.clock() - t0, 1)
            self.save()
            raise
        self.state["stages"][name] = "OK"
        self.state["timings"][name] = round(self.clock() - t0, 1)
        self.save()

    def tf(self, d, *args, **kw):
        return self.sh(["terraform", "-chdir=" + d] + list(args), **kw)

    def plan_changes(self, d, planfile):
        res = self.tf(d, "show", "-json", planfile, quiet=True)
        try:
            doc = json.loads(res.out)
        except ValueError:
            raise Abort("terraform show -json was not JSON for " + planfile)
        return [(c["type"], tuple(c["change"]["actions"])) for c in doc.get("resource_changes", [])]

    def load_json(self, path):
        try:
            with open(path, encoding="utf-8") as fh:
                return json.load(fh)
        except (OSError, ValueError):
            raise Abort("cannot read " + path)

    # ---- stage 0
    def preflight(self):
        a = self.a
        if self.resumed and not a.resume:
            raise Abort("a previous state.json exists; use --resume or choose another --workdir")
        ident = self.aws_json(["sts", "get-caller-identity"])
        if ident.get("Account") != ACCOUNT:
            raise Abort("wrong AWS account")
        self.account_ok = True
        emr_only = getattr(a, "emr_only", False)
        for d in ((() if a.adopt_emr_evidence else (a.emr_dir,)) + (() if emr_only else (a.store_dir,))
                  + (() if (a.skip_graph or emr_only) else (a.graph_dir,))):
            tv = os.path.join(d, "demo.auto.tfvars")
            try:
                with open(tv, encoding="utf-8") as fh:
                    ok = re.search(r'^\s*demo_run_id\s*=\s*"%s"' % re.escape(RUN), fh.read(), re.M)
            except OSError:
                ok = None
            if not ok:
                raise Abort("%s must set demo_run_id = \"%s\"" % (tv, RUN))
        # `aws login` credentials are short-lived access tokens that the CLI refreshes until the LOGIN SESSION
        # ends, so the token expiry says nothing about the session. The owner states the session end instead,
        # and the identity call above proves the credentials work right now.
        try:
            end = datetime.datetime.fromisoformat(a.login_expires_utc.replace("Z", "+00:00"))
            if end.tzinfo is None:
                raise ValueError("no time zone")
            left = (end - now()).total_seconds() / 60
        except ValueError:
            raise Abort("--login-expires-utc must be an ISO time with a zone, for example 2026-11-27T12:00:00Z")
        if left < a.min_session_minutes:
            raise Abort("the login session ends in %d min; need at least %d (run aws login again)"
                        % (left, a.min_session_minutes))
        # Run 08 lost its access token 40 s after preflight and Terraform stopped mid-apply. Asking the CLI for
        # the credentials makes it refresh a stale token; then require a token with at least MIN_TOKEN_MIN left.
        r = self.sh(["aws", "configure", "export-credentials", "--profile", PROFILE, "--format", "process"],
                    check=False, quiet=True)
        try:
            tok_end = datetime.datetime.fromisoformat(json.loads(r.out)["Expiration"].replace("Z", "+00:00"))
            tok_left = (tok_end - now()).total_seconds() / 60
        except (ValueError, KeyError, TypeError):
            raise Abort("cannot read the access token expiry (run aws login again right before this command)")
        if tok_left < MIN_TOKEN_MIN:
            raise Abort("the access token expires in %d min; need at least %d (run aws login again, then start "
                        "this command within a minute)" % (tok_left, MIN_TOKEN_MIN))
        for label in ("emr", "store", "graph"):
            if label == "graph" and a.skip_graph:
                continue
            if emr_only and label != "emr":
                continue
            if label == "emr" and a.adopt_emr_evidence:
                continue
            self.verify_plan(label)
        self.log("account ok, credentials ok, plan shas equal the approved values")
        if not a.skip_voyage and not a.simulate and not os.environ.get("VOYAGE_API_KEY"):
            raise Abort("VOYAGE_API_KEY is not set (read -s + export in your own terminal, or --skip-voyage)")
        self.check_clean()

    def verify_plan(self, label):
        path, want = self.wants[label]
        if not os.path.isfile(path):
            raise Abort("missing plan file " + path)
        if sha256(path) != want:
            raise Abort("%s plan sha256 differs from the approved value" % label)

    def check_clean(self):
        if self.aws_json(["ec2", "describe-nat-gateways", "--filter", "Name=state,Values=pending,available"]
                         ).get("NatGateways"):
            raise Abort("a NAT gateway exists (unexpected)")
        if self.aws_json(["ec2", "describe-addresses"]).get("Addresses"):
            raise Abort("an Elastic IP exists (unexpected)")
        if self.active_clusters():
            raise Abort("an active EMR cluster of this run exists")
        if self.graphs_for_run():
            raise Abort("a Neptune Analytics graph of this run exists")
        self.log("AWS clean: 0 NAT, 0 EIP, 0 active clusters of this run, no graph of this run")

    def active_clusters(self):
        d = self.aws_json(["emr", "list-clusters", "--active"])
        return [c for c in d.get("Clusters", []) if c.get("Name") == CLUSTER_NAME]

    def graphs_for_run(self):
        d = self.aws_json(["neptune-graph", "list-graphs"])
        return [g for g in d.get("graphs", []) if g.get("name") == GRAPH_NAME]

    # ---- stage 1
    def adopt_emr(self, path):
        """Take over an EMR run that already ended and was proven, without applying anything. Used when the
        evidence step failed for a reason outside the cluster. Everything is re-checked against AWS."""
        f = self.state["facts"]
        ev = self.load_json(path)
        gid = ev.get("expectedGraphRunId", "")
        cid = ev.get("clusterId", "")
        if (ev.get("demoProven") is not True or ev.get("demoRunId") != RUN or ev.get("clusterState") != "TERMINATED"
                or not re.fullmatch(r"run-[0-9a-f]{32}", gid) or not re.fullmatch(r"j-[A-Z0-9]+", cid)):
            raise Abort("the evidence file does not prove run %s" % RUN)
        st = self.aws_json(["emr", "describe-cluster", "--cluster-id", cid])["Cluster"]["Status"]["State"]
        if st != "TERMINATED":
            raise Abort("cluster %s is %s now, not TERMINATED" % (cid, st))
        if self.active_clusters():
            raise Abort("an active cluster of this run exists")
        left = (self.aws_json(["ec2", "describe-vpc-endpoints", "--filters", "Name=tag:Name,Values=*%s*" % RUN])
                or {}).get("VpcEndpoints", [])
        if left:
            raise Abort("the EMR root endpoints still exist (%d): remove the EMR root first" % len(left))
        f.update(clusterId=cid, evidenceStatus="PROVEN", evidenceDir=os.path.dirname(path), graphRunId=gid,
                 emrAdopted=path, emrRootAlive=False, emrRootDestroyed=True, emrApplied=True)
        self.alive["emr_root"] = False
        self.owns_emr = False
        self.log("EMR run adopted from evidence (cluster %s, graph run %s)" % (cid, gid))

    def emr(self):
        a, d = self.a, self.a.emr_dir
        f = self.state["facts"]
        if a.adopt_emr_evidence:
            return self.adopt_emr(a.adopt_emr_evidence)
        if f.get("emrApplied"):
            raise Abort("the saved EMR plan was already consumed by an earlier attempt; make a new plan "
                        "(new run id) and new approved sha before another EMR run")
        self.verify_plan("emr")
        box = {"rc": None}
        stop = threading.Event()
        t0 = self.clock()

        def apply_thread():
            try:
                box["rc"] = self.sh(["terraform", "-chdir=" + d, "apply", "-input=false", "-auto-approve",
                                     a.emr_plan], timeout=HARD_STOP_S + 1800, check=False).rc
            except BaseException as ex:
                self.log("EMR apply thread error: %r" % (ex,))
            finally:
                stop.set()

        f["emrApplied"] = True
        f["emrRootAlive"] = True
        self.owns_emr = True
        self.save()
        self.alive["emr_root"] = True
        th = threading.Thread(target=apply_thread, daemon=True)
        self.apply_thread = th
        th.start()
        killed = False
        while True:
            stop.wait(self.poll)
            try:
                cl = self.active_clusters()
            except Abort as e:
                self.log("cluster poll failed: %s" % e)
                cl = None
            if self.clock() - t0 > HARD_STOP_S and (cl or cl is None) and not killed:
                self.log("60 minute hard stop: terminating the cluster")
                try:
                    killed = self.terminate_cluster()
                except Abort as e:
                    self.log("terminate failed, will retry: %s" % e)
            if stop.is_set() and cl == []:
                break
            if self.clock() - t0 > HARD_STOP_S + 600:
                break
            self.sleep(self.poll if stop.is_set() else 0.001)
        th.join(timeout=5)
        if killed:
            raise Abort("EMR hit the 60 minute hard stop and was terminated")
        if box["rc"] != 0:
            raise Abort("terraform apply of the EMR plan returned %s" % box["rc"])
        cid = self.tf(d, "output", "-raw", "cluster_id", quiet=True).out.strip()
        if not re.fullmatch(r"j-[A-Z0-9]+", cid):
            raise Abort("cluster_id output is not a cluster id")
        f["clusterId"] = cid
        f["emrSeconds"] = round(self.clock() - t0, 1)
        h2s = a.emr_root_name == "demo-h2s"
        scale = getattr(a, "scale_label", "") or ""
        if scale and not h2s:
            raise Abort("--scale-label needs --emr-root-name demo-h2s")
        cmdfile = os.path.join(self.wd, "hadoop-step-command.txt")
        if not scale:  # a Spark-only scale run has no Hadoop step (its output is null)
            with open(cmdfile, "w", encoding="utf-8") as fh:
                fh.write(self.tf(d, "output", "-raw", "hadoop_step_command", quiet=True).out)
        locfile = os.path.join(self.wd, "localize-step-command.txt")
        if h2s:
            with open(locfile, "w", encoding="utf-8") as fh:
                fh.write(self.tf(d, "output", "-raw", "localize_step_command", quiet=True).out)
        st = self.aws_json(["emr", "describe-cluster", "--cluster-id", cid])["Cluster"]["Status"]["State"]
        if st != "TERMINATED":
            raise Abort("cluster final state is %s, not TERMINATED" % st)
        steps = self.aws_json(["emr", "list-steps", "--cluster-id", cid]).get("Steps", [])
        bad = [s["Name"] for s in steps if s["Status"]["State"] != "COMPLETED"]
        yarn = bool(a.yarn_j01)
        if yarn and not h2s:
            raise Abort("--yarn-j01 needs --emr-root-name demo-h2s")
        yfile = os.path.join(self.wd, "yarn-step-command.txt")
        if yarn:
            with open(yfile, "w", encoding="utf-8") as fh:
                fh.write(self.tf(d, "output", "-raw", "yarn_step_command", quiet=True).out)
            # the YARN step is optional evidence (ActionOnFailure CONTINUE): its state is judged by the evidence script
            bad = [n for n in bad if n != "demo-yarn-j01"]
        sfile = os.path.join(self.wd, "scale-hadoop-step-command.txt")
        scale_hadoop = bool(getattr(a, "scale_hadoop", False))
        if getattr(a, "scale_yarn", False) and not getattr(a, "scale_chain", False):
            raise Abort("--scale-yarn needs --scale-chain")
        if getattr(a, "scale_chain", False) and not scale_hadoop:
            raise Abort("--scale-chain needs --scale-hadoop (and --scale-label c10k)")
        if scale_hadoop:
            if scale != "c10k":
                raise Abort("--scale-hadoop needs --scale-label c10k")
            with open(sfile, "w", encoding="utf-8") as fh:
                fh.write(self.tf(d, "output", "-raw", "scale_hadoop_step_command", quiet=True).out)
            if not getattr(a, "scale_chain", False):
                # optional evidence (ActionOnFailure CONTINUE): judged separately by the evidence script, never part of demoProven
                bad = [n for n in bad if n != "demo-scale-hadoop"]
        want_steps = (3 if scale else (4 if h2s else 3)) + (1 if yarn else 0) + (1 if scale_hadoop else 0)
        if len(steps) != want_steps or bad:
            raise Abort("EMR steps are not %d COMPLETED (bad: %s, count: %d)" % (want_steps, bad, len(steps)))
        ev = self.sh(["bash", "scripts/emr-demo-evidence.sh", "--root", a.emr_root_name, "--cluster-id", cid,
                      "--demo-run-id", RUN]
                     + (["--spark-jar-sha256", a.spark_jar_sha256] if getattr(a, "spark_jar_sha256", "") else [])
                     + (["--scale-label", scale, "--localize-command-file", locfile] if scale else
                        ["--expect-hadoop", "--hadoop-command-file", cmdfile])
                     + (["--spark-from-hadoop", "--localize-command-file", locfile] if h2s and not scale else [])
                     + (["--yarn-j01", "--yarn-command-file", yfile] if yarn else [])
                     + (["--scale-hadoop-command-file", sfile] if scale_hadoop else [])
                     # chain mode: Spark read the Hadoop output of this run; the step must be COMPLETED and the evidence downloads
                     # the uploaded export and resolution run too (about 190 MB), above the script's default 256 MiB cap in total
                     + (["--scale-chain", "--max-download-mib", "768"] if getattr(a, "scale_chain", False) else [])
                     + (["--scale-yarn"] if getattr(a, "scale_yarn", False) else []), check=False)
        proven = ev.rc == 0 and "DEMO PROVEN" in ev.out
        f["evidenceStatus"] = "PROVEN" if proven else "NOT_PROVEN"
        m = re.findall(r"evidence: (\S+)/EVIDENCE\.json", ev.out)
        if m:
            f["evidenceDir"] = m[-1]
        try:  # the chain step may have run stages as YARN applications (a separate verdict in EVIDENCE.json)
            with open(os.path.join(f["evidenceDir"], "EVIDENCE.json"), encoding="utf-8") as fh:
                yc = (json.load(fh) or {}).get("yarnChain")
            if isinstance(yc, dict) and yc.get("stages"):
                f["yarnChain"] = {"status": yc.get("status"), "stages": yc.get("stages"),
                                  "applications": yc.get("succeededMapReduceApplications")}
        except (OSError, ValueError, KeyError):
            pass
        if yarn:
            m2 = re.findall(r"YARN J01: (\w+) application=(\S+)", ev.out)
            f["yarnJ01"] = m2[-1][0] if m2 else "UNKNOWN"
            f["yarnApplicationId"] = m2[-1][1] if m2 else None
        if not proven:
            raise Abort("emr-demo-evidence.sh did not print DEMO PROVEN")
        self.destroy_emr_root()

    def terminate_cluster(self):
        ok = True
        for c in self.active_clusters():
            r = self.sh(["aws", "emr", "terminate-clusters", "--cluster-ids", c["Id"], "--region", REGION],
                        check=False)
            ok = ok and r.rc == 0
        return ok

    def wait_cluster_gone(self, limit=900):
        t0 = self.clock()
        n = 0
        while self.clock() - t0 < limit:
            try:
                if not self.active_clusters():
                    return True
                if n % 6 == 5:
                    self.terminate_cluster()
            except Abort:
                pass
            n += 1
            self.sleep(20)
        return False

    def destroy_emr_root(self, strict=True):
        d = self.a.emr_dir
        plan = os.path.join(self.wd, "emr-destroy07.tfplan")
        self.tf(d, "plan", "-destroy", "-input=false", "-lock-timeout=120s", "-out=" + plan)
        ch = [c for c in self.plan_changes(d, plan) if c[1] not in (("no-op",), ("read",))]
        bad = [c for c in ch if c[1] != ("delete",) or c[0] not in EMR_TYPES]
        counts = {t: sum(1 for c in ch if c[0] == t) for t in EMR_COMPOSITION}
        wrong = [t for t, (lo, hi) in EMR_COMPOSITION.items() if not lo <= counts[t] <= hi]
        # A TERMINATED cluster may already be dropped from state by the provider refresh: 9 or 10 is the
        # expected success-path size. Cleanup accepts any subset (at most the maximum per type).
        over = [t for t, (lo, hi) in EMR_COMPOSITION.items() if counts[t] > hi]
        if bad or over or (strict and wrong):
            raise Abort("EMR destroy plan is not the expected deletions (found %d, unexpected %s, counts %s)"
                        % (len(ch), bad, counts))
        if ch:
            self.tf(d, "apply", "-input=false", "-auto-approve", plan)
        self.alive["emr_root"] = False
        self.state["facts"]["emrRootAlive"] = False
        self.state["facts"]["emrRootDestroyed"] = True
        self.save()

    # ---- stage 2
    def graph_run_id(self):
        f = self.state["facts"]
        if "graphRunId" in f:
            return f["graphRunId"]
        d = self.aws_json(["s3api", "list-objects-v2", "--bucket", BUCKET, "--prefix", NS_PREFIX,
                           "--delimiter", "/"])
        runs = [p["Prefix"].rstrip("/").split("/")[-1] for p in d.get("CommonPrefixes", [])]
        runs = [x for x in runs if x.startswith("run=")]
        if len(runs) != 1:
            raise Abort("expected exactly one run=... directory, found %s" % runs)
        f["graphRunId"] = runs[0][4:]
        return f["graphRunId"]

    def fetch_prepare(self):
        f = self.state["facts"]
        g = self.graph_run_id()
        local = os.path.join(self.wd, "graph07")
        out = os.path.join(self.wd, "store07-data")
        os.makedirs(local, exist_ok=True)
        os.makedirs(out, exist_ok=True)
        self.sh(["aws", "s3", "cp", "--recursive", "s3://%s/%s%s/" % (BUCKET, NS_PREFIX, "run=" + g), local,
                 "--region", REGION])
        self.sh([self.a.py, "scripts/ohio-store-prepare.py", "--graph-dir", local, "--out-dir", out,
                 "--run-id", g])
        rep = self.load_json(os.path.join(out, "load-report.json"))
        if rep.get("rejected"):
            raise Abort("prepare rejected rows: %s" % rep["rejected"])
        f.update(items=rep["items"], vectorsResearcher=rep["vectorsResearcher"],
                 vectorsCommunity=rep["vectorsCommunity"], prepareOut=out)

    # ---- stage 3
    def store(self):
        a, f = self.a, self.state["facts"]
        if not f.get("storeApplied"):
            self.verify_plan("store")
            self.tf(a.store_dir, "apply", "-input=false", "-auto-approve", a.store_plan)
            f["storeApplied"] = True
            self.save()
        self.sh([a.py, "scripts/ohio-store-load.py", "--data-dir", f["prepareOut"], "--table", STORE,
                 "--vector-bucket", STORE, "--expect-run", RUN, "--expect-graph-run", f["graphRunId"], "--apply"])
        cnt = self.aws_json(["dynamodb", "scan", "--table-name", STORE, "--select", "COUNT",
                              "--consistent-read"])
        if cnt.get("Count") != f["items"]:
            raise Abort("DynamoDB count %s != prepared items %s" % (cnt.get("Count"), f["items"]))
        f["dynamoCount"] = cnt["Count"]
        self.sh([a.py, "scripts/ohio-store-query.py", "--table", STORE, "--vector-bucket", STORE,
                 "--run-id", f["graphRunId"], "--sample", "--run"])
        f["storeReadback"] = "OK"

    # ---- stage 4
    def embed(self):
        a, f = self.a, self.state["facts"]
        if a.skip_voyage:
            f["voyage"] = "SKIPPED"
            self.log("--skip-voyage: embed stage skipped")
            return
        ed = os.path.join(self.wd, "embed")
        os.makedirs(ed, exist_ok=True)
        src = os.path.join(a.repo, "infra/emr-b2/demo-embed")
        for n in ("main.tf", "outputs.tf", "providers.tf", "variables.tf", "versions.tf"):
            shutil.copy(os.path.join(src, n), os.path.join(ed, n))
        lock = os.path.join(a.store_dir, ".terraform.lock.hcl")
        if os.path.isfile(lock):
            shutil.copy(lock, os.path.join(ed, ".terraform.lock.hcl"))
        with open(os.path.join(ed, "demo.auto.tfvars"), "w", encoding="utf-8") as fh:
            fh.write('demo_run_id = "%s"\nembedding_dimensions = { voyage4lite = 512 }\n' % RUN)
        if not f.get("embedApplied"):
            self.tf(ed, "init", "-input=false")
            plan = os.path.join(ed, "embed07.tfplan")
            self.tf(ed, "plan", "-input=false", "-out=" + plan)
            ch = self.plan_changes(ed, plan)
            if sorted(ch) != [("aws_s3vectors_index", ("create",))] * 2:
                raise Abort("embed plan is not exactly two aws_s3vectors_index creations: %s" % ch)
            self.tf(ed, "apply", "-input=false", "-auto-approve", plan)
            f["embedApplied"] = True
            self.save()
        rep = os.path.join(self.wd, "embed-report-voyage4lite.json")
        self.sh([a.py, "scripts/ohio-embed-load.py", "--data-dir", f["prepareOut"], "--vector-bucket", STORE,
                 "--provider", "voyage", "--expect-run", RUN, "--expect-graph-run", f["graphRunId"],
                 "--report-file", rep, "--apply"])
        q = self.sh([a.py, "scripts/ohio-embed-query.py", "--vector-bucket", STORE, "--run-id", f["graphRunId"],
                     "--provider", "voyage", "--question", QUESTION, "--table", STORE, "--run"])
        n = re.findall(r"^(\d+) result\(s\)", q.out, re.M)
        if not n or int(n[-1]) < 1:
            raise Abort("Voyage query returned no result")
        f["voyageResults"] = int(n[-1])
        f["voyageUsage"] = {k: v for k, v in self.load_json(rep).items()
                            if re.search(r"token|usd|model|provider|dimension", k, re.I)}

    # ---- stage 5
    def graph(self):
        a, f = self.a, self.state["facts"]
        if a.skip_graph:
            f["graph"] = "SKIPPED"
            self.log("--skip-graph: Neptune Analytics skipped")
            return
        t0 = self.clock()
        try:
            self.alive["graph"] = True
            if f.get("graphPlanUsed"):
                fresh = os.path.join(self.wd, "graph-fresh07.tfplan")
                self.tf(a.graph_dir, "plan", "-input=false", "-out=" + fresh)
                if self.plan_changes(a.graph_dir, fresh) != [("aws_neptunegraph_graph", ("create",))]:
                    raise Abort("fresh graph plan is not exactly one aws_neptunegraph_graph creation")
                plan = fresh
            else:
                self.verify_plan("graph")
                plan = a.graph_plan
            f["graphPlanUsed"] = True
            self.save()
            self.tf(a.graph_dir, "apply", "-input=false", "-auto-approve", plan)
            ld = self.sh([a.py, "scripts/ohio-graph-load.py", "--data-dir", f["prepareOut"], "--graph-name",
                          GRAPH_NAME, "--expect-run", RUN, "--expect-graph-run", f["graphRunId"], "--apply"])
            if "COUNTS OK" not in ld.out:
                raise Abort("graph load did not print COUNTS OK")
            f["graphCounts"] = "COUNTS OK"
            base = [a.py, "scripts/ohio-graph-query.py", "--run-id", RUN, "--graph-run", f["graphRunId"]]
            sample = self.sh(base + ["--sample", "--run"]).out
            ids = re.findall(r"scr1:[0-9a-f]+", sample)
            if not ids:
                raise Abort("graph sample returned no researcher id")
            self.sh(base + ["--coauthors", ids[0], "--run"])
            nb = self.sh(base + ["--neighbors", ids[0], "--run"])
            edges = re.findall(r"ce1:[0-9a-f]+", sample + nb.out)
            if edges:
                self.sh(base + ["--evidence", edges[0], "--run"])
            f["graphQueries"] = "sample, coauthors, neighbors" + (", evidence" if edges else "")
        finally:
            f["graphSeconds"] = round(self.clock() - t0, 1)
            self.destroy_graph()

    def destroy_graph(self):
        d = self.a.graph_dir
        plan = os.path.join(self.wd, "graph-destroy07.tfplan")
        try:
            self.tf(d, "plan", "-destroy", "-input=false", "-out=" + plan)
            ch = self.plan_changes(d, plan)
            if len(ch) == 1 and ch[0][1] == ("delete",) and ch[0][0] == "aws_neptunegraph_graph":
                self.tf(d, "apply", "-input=false", "-auto-approve", plan)
            elif ch:
                self.log("graph destroy plan is not exactly 1 deletion (found %d); using the CLI" % len(ch))
        except Abort as e:
            self.log("terraform graph teardown failed (%s); falling back to the CLI" % e)
        t0 = self.clock()
        left = self.graphs_for_run()
        while left and self.clock() - t0 < 1200:
            for g in left:
                self.sh(["aws", "neptune-graph", "delete-graph", "--graph-identifier", g["id"],
                         "--skip-snapshot", "--region", REGION], check=False)
            self.sleep(60)
            left = self.graphs_for_run()
        if self.graphs_for_run():
            raise Abort("graph still listed after destroy and the CLI fallback")
        self.alive["graph"] = False
        self.state["facts"]["graphDestroyed"] = True

    # ---- stage 6
    def store_window(self):
        """The window the stored graph was built for (the sort key of a researcher metrics item), or None.
        The gateway defaults to 1973-2022; a graph built over another window (the 10K graph uses
        1000-9999) answers NO_WINDOW_DATA to that default."""
        path = os.path.join(self.wd, "store07-data", "dynamodb-items.ndjson")
        try:
            with open(path, encoding="utf-8") as fh:
                for line in fh:
                    sk = json.loads(line).get("sk", "")
                    if isinstance(sk, dict):  # the items are in DynamoDB JSON: {"S": "..."}
                        sk = sk.get("S", "")
                    if isinstance(sk, str) and sk.startswith("METRICS#"):
                        w = sk.split("#", 1)[1]
                        if re.fullmatch(r"\d{4}-\d{4}", w):
                            return w
        except (OSError, ValueError, AttributeError):
            pass
        return None

    def rest(self):
        f = self.state["facts"]
        env = {"PY": self.a.py, "TABLE": STORE, "BUCKET": STORE, "RUN_ID": f["graphRunId"], "PORT": "18091"}
        window = self.store_window()
        if window:
            env["WINDOW"] = window
        res = self.sh(["bash", "scripts/ohio-api-demo.sh"], check=False, extra_env=env)
        with open(os.path.join(self.wd, "rest-demo.txt"), "w", encoding="utf-8") as fh:
            fh.write(mask(res.out))
        want = ["GET /health -> HTTP 200", "POST /v1/query (no token) -> HTTP 401", "HTTP 422",
                "POST /v1/query -> HTTP 200"]
        miss = [w for w in want if w not in res.out]
        if res.rc != 0 or miss:
            raise Abort("REST demo failed or lacks expected status lines: %s" % miss)
        f["restDemo"] = "OK"

    # ---- stage 7
    def remaining(self):
        out = []
        try:
            if self.active_clusters():
                out.append("EMR cluster " + CLUSTER_NAME)
            if self.graphs_for_run():
                out.append("Neptune Analytics graph " + GRAPH_NAME)
        except Abort:
            out.append("unknown (listing failed)")
        if self.alive["emr_root"]:
            out.append("EMR root endpoints (destroy not confirmed)")
        return out

    def report(self):
        f, t = self.state["facts"], self.state["timings"]
        est = f.get("emrSeconds", 0) / 3600.0 * (EMR_USD_H + ENDPOINT_USD_H) \
            + f.get("graphSeconds", 0) / 3600.0 * NEPTUNE_USD_H
        remaining = self.remaining()
        formula = "EMR hours*(0.72 cluster + 0.05 endpoints) + graph hours*0.48; an estimate, not a bill"
        doc = {"run": RUN, "finishedUtc": now().isoformat(), "stages": self.state["stages"],
               "timingsSeconds": t, "facts": f, "estimatedAwsUsd": round(est, 2), "costFormula": formula,
               "stillAlive": remaining}
        with open(os.path.join(self.wd, "E2E-REPORT.json"), "w", encoding="utf-8") as fh:
            fh.write(mask(json.dumps(doc, indent=2, sort_keys=True)) + "\n")
        lines = ["# Ohio end-to-end run %s" % RUN, "", "| stage | status | seconds |", "|---|---|---|"]
        for k, v in self.state["stages"].items():
            lines.append("| %s | %s | %s |" % (k, v, t.get(k)))
        lines += ["", "Graph run id: %s" % f.get("graphRunId"), "Items stored: %s" % f.get("dynamoCount"),
                  "Graph: %s %s" % (f.get("graphCounts", f.get("graph")), f.get("graphQueries", "")),
                  "Voyage: %s results, usage %s" % (f.get("voyageResults", f.get("voyage")),
                                                    json.dumps(f.get("voyageUsage"))),
                  "EMR evidence: %s" % f.get("evidenceStatus"),
                  "Estimated AWS cost: about %.2f USD (%s)" % (est, formula),
                  "Still alive: %s" % (", ".join(remaining) or "nothing except the store and embed indexes"),
                  "", "## HONEST LIMITS",
                  (("- CHAIN RUN (%s): the scale Hadoop step (j03-j04, j05-j06, j10, j11 and the J09 export) ran on the EMR cluster of this run and "
                    "Spark and R4 read its output of this run, not the pinned export. ONE primary node, no scale-out or scale-in, no elasticity "
                    "measurement; the graph is sparse." % self.a.scale_label) if getattr(self.a, "scale_label", "") and getattr(self.a, "scale_chain", False) else
                  ("- SPARK-ONLY SCALE RUN (%s): no Hadoop job ran in this run. The Spark steps read the local 10K/50K J09 export and J11 "
                    "resolution run uploaded to S3 beforehand; this shows the Spark graph and R4 on that input size on one node, not "
                    "Hadoop scale, not elasticity, and the graph is sparse." % self.a.scale_label) if getattr(self.a, "scale_label", "") else
                   ("- Hadoop stages not listed as YARN stages below ran as local runners on the EMR primary node (LocalJobRunner, "
                   "not YARN). The Spark steps read "
                   "the Hadoop chain's OWN output of this run (export on S3, resolution run copied to the single "
                   "node), not the pinned J09/J11.") if self.a.emr_root_name == "demo-h2s" else
                  ("- Hadoop ran as local runners on the EMR primary node (LocalJobRunner, not YARN). Its output "
                   "is NOT the input of the Spark step; Spark read the pinned J11 export.")),
                  ("- The J01 job also ran on YARN on the same cluster (application %s): YARN verdict %s, judged "
                   "separately from the demo verdict; chain stages not named below ran as local runners."
                   % (f.get("yarnApplicationId"), f.get("yarnJ01"))) if f.get("yarnJ01") else
                  ("- The scale Hadoop step ran as YARN MapReduce applications (SC_HADOOP_FRAMEWORK=yarn) on ONE primary node: YARN with the "
                   "ResourceManager and the NodeManager on the same node, not a multi-node cluster.") if getattr(self.a, "scale_yarn", False) else
                  "- No job ran on YARN in this run.",
                  (("- Chain stages %s were submitted to YARN as MapReduce applications (%s succeeded): YARN-chain verdict %s, "
                    "judged separately from the demo verdict; this replaces the 'not YARN' wording above for those stages, the "
                    "others stay local runners.") % (",".join(f["yarnChain"]["stages"]), f["yarnChain"]["applications"],
                                                      f["yarnChain"]["status"])) if f.get("yarnChain") else
                  ("- See the line above for the YARN stages of the scale step." if getattr(self.a, "scale_yarn", False) else
                   "- No chain stage other than J01 was submitted to YARN."),
                  "- Voyage embeddings are external and billed separately; no bill was read.",
                  "- The REST gateway, graph and store scripts are Python demo tools, not the Scala services.",
                  ("- Cost figures are estimates from stated rates." if getattr(self.a, "scale_label", "") else
                   "- 10K and 50K were not run on EMR in this run. Cost figures are estimates from stated rates.")]
        with open(os.path.join(self.wd, "E2E-REPORT.md"), "w", encoding="utf-8") as fh:
            fh.write(mask("\n".join(lines)) + "\n")
        self.log("report written to %s" % self.wd)

    # ---- cleanup and driver
    def cleanup(self, why):
        if self._cleaned:
            return
        self._cleaned = True
        self.in_cleanup = True
        self.log("CLEANUP (%s)" % why)
        if not self.account_ok:
            self.log("account was not verified: no cloud action taken")
            return
        killed_apply = False
        try:
            self.r.interrupt_all()
            if self.apply_thread is not None:
                self.apply_thread.join(timeout=300)
                if self.apply_thread.is_alive():
                    self.log("apply still running after 300 s: killing it")
                    self.r.kill_all()
                    killed_apply = True
                    self.apply_thread.join(timeout=60)
        except Exception as e:
            self.log("apply stop failed: %r" % (e,))
        cluster_gone = False
        try:
            if killed_apply:
                self.sleep(60)
            if self.owns_emr:
                for attempt in range(4):
                    try:
                        self.terminate_cluster()
                        cluster_gone = self.wait_cluster_gone()
                        break
                    except Abort as e:
                        self.log("cluster stop attempt %d failed: %s" % (attempt + 1, e))
                        self.sleep(15)
            else:
                self.log("this process did not start a cluster: none is touched")
        except Abort as e:
            self.log("cluster stop failed: %s" % e)
        try:
            for attempt in range(3):
                if not self.alive["graph"]:
                    break
                try:
                    self.destroy_graph()
                except Abort as e:
                    self.log("graph cleanup attempt %d failed: %s" % (attempt + 1, e))
                    self.sleep(15)
        except Abort as e:
            self.log("graph cleanup failed: %s" % e)
        try:
            if self.alive["emr_root"]:
                if cluster_gone:
                    self.destroy_emr_root(strict=False)
                else:
                    self.log("EMR root kept: the cluster is not confirmed gone")
        except Abort as e:
            self.log("EMR root cleanup failed: %s" % e)
        self.log("remaining: %s" % (self.remaining() or "none (the store and embed indexes are kept)"))

    def acquire_lock(self):
        path = os.path.join(self.wd, "run.lock")
        for _ in range(2):
            try:
                fd = os.open(path, os.O_CREAT | os.O_EXCL | os.O_WRONLY)
                os.write(fd, str(os.getpid()).encode())
                os.close(fd)
                self.lock_path = path
                return True
            except FileExistsError:
                try:
                    with open(path, encoding="utf-8") as fh:
                        pid = int(fh.read().strip() or "0")
                    if pid and pid != os.getpid():
                        os.kill(pid, 0)
                        return False  # another live driver owns this workdir
                except (ValueError, ProcessLookupError, OSError) as e:
                    if isinstance(e, PermissionError):
                        return False
                try:
                    os.unlink(path)  # stale lock of a dead driver
                except OSError:
                    return False
        return False

    def release_lock(self):
        p = getattr(self, "lock_path", None)
        if p:
            try:
                os.unlink(p)
            except OSError:
                pass

    def go(self):
        if self.foreign:
            self.log("state.json belongs to another run id: use a fresh --workdir. Nothing was touched.")
            return 4
        if not self.acquire_lock():
            self.log("another driver is using this workdir (run.lock). Nothing was touched.")
            return 4
        try:
            return self._go()
        finally:
            self.release_lock()

    def _go(self):
        rc = 0
        try:
            self.stage("preflight", self.preflight)
            later = (("fetch_prepare", self.fetch_prepare), ("store", self.store), ("embed", self.embed),
                     ("graph", self.graph), ("rest", self.rest))
            for name, fn in (("emr", self.emr),) + (() if getattr(self.a, "emr_only", False) else later):
                self.stage(name, fn)
        except Abort as e:
            self.log("ABORT: %s" % e)
            rc = 1
        except BaseException as e:
            self.log("INTERRUPTED/ERROR: %r" % (e,))
            rc = 2
        if rc:
            self.cleanup("failure")
        try:
            self.report()
        except Exception as e:
            self.log("report failed: %r" % (e,))
            rc = rc or 3
        if rc:
            self.log("PIPELINE FAILED; see e2e.log. Store teardown is owner-typed: terraform -chdir=%s destroy"
                     % self.a.store_dir)
        else:
            self.log("PIPELINE OK. The store and embed indexes stay until you tear them down (owner-typed).")
        return rc


def parse(argv):
    pre = argparse.ArgumentParser(add_help=False)
    pre.add_argument("--run-suffix", default="07")
    pre.add_argument("--emr-root-name", default="demo-nonat")
    pre.add_argument("--repo", default=os.getcwd())
    pre.add_argument("--aws-profile", default=PROFILE)
    known, _ = pre.parse_known_args(argv)
    if not re.fullmatch(r"[A-Za-z0-9_.-]{1,64}", known.aws_profile):
        raise SystemExit("--aws-profile has characters that are not allowed")
    globals()["PROFILE"] = known.aws_profile
    if not re.fullmatch(r"[0-9]{2}", known.run_suffix):
        raise SystemExit("--run-suffix must be two digits")
    if known.emr_root_name not in ("demo-nonat", "demo-h2s"):
        raise SystemExit("--emr-root-name must be demo-nonat or demo-h2s")
    configure_run(known.run_suffix)
    defaults = make_defaults(known.run_suffix, known.emr_root_name, os.path.abspath(known.repo))
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--confirm", required=True, help="type RUN-<run suffix>, for example RUN-07")
    ap.add_argument("--aws-profile", default=PROFILE,
                    help="AWS profile to use; a credential_process profile keeps long Terraform applies alive")
    ap.add_argument("--run-suffix", default="07", help="two digits, the run is ohio-demo-20261127-<suffix>")
    ap.add_argument("--emr-root-name", default="demo-nonat",
                    help="demo-nonat (Spark reads pinned inputs) or demo-h2s (Spark reads the Hadoop output)")
    ap.add_argument("--spark-jar-sha256", default="",
                    help="sha256 of the Spark assembly jar the plan used (terraform variable spark_jar_sha256); passed to the evidence script")
    ap.add_argument("--scale-label", default="", choices=["", "c10k", "c50k"],
                    help="Spark-only 10K or 50K run of demo-h2s (no Hadoop step): the cluster reads the inputs that scripts/scale-upload.sh "
                         "put under scale-inputs/<label>/ in S3. The demo-h2s Terraform plan must have been made with scale_label set.")
    ap.add_argument("--emr-only", action="store_true",
                    help="run only preflight and the EMR stage (no store, embed, graph or REST); the store plan is neither checked nor needed. "
                         "Meant for the Spark-only --scale-label runs.")
    ap.add_argument("--adopt-emr-evidence", default=None,
                    help="EVIDENCE.json of an EMR run that already finished and was proven: skip the EMR stage")
    ap.add_argument("--login-expires-utc", required=True,
                    help="end of your aws login session, ISO UTC, at least 120 minutes away")
    ap.add_argument("--scale-yarn", action="store_true",
                    help="With --scale-chain: the plan was made with scale_hadoop_yarn, so the scale Hadoop stages ran as YARN applications on the "
                         "single primary node (YARN variant bundle). The evidence also checks the cluster's application list. Not a multi-node cluster.")
    ap.add_argument("--scale-chain", action="store_true",
                    help="With --scale-hadoop: the plan was made with scale_chain_spark_from_hadoop, so Spark reads the Hadoop output of this "
                         "run (J09 export and J11 resolution run uploaded by the scale Hadoop step) instead of the pinned scale-inputs. "
                         "The Hadoop step must be COMPLETED and decides demoProven. Still LocalJobRunner on one node, NOT YARN.")
    ap.add_argument("--scale-hadoop", action="store_true",
                    help="With --scale-label c10k: the demo-h2s plan was made with enable_scale_hadoop_step, so the cluster has one extra step "
                         "demo-scale-hadoop (the four c10k Hadoop stages as plain JVMs, LocalJobRunner, NOT YARN). Reported separately in the evidence.")
    ap.add_argument("--yarn-j01", action="store_true",
                    help="the EMR root has enable_yarn_step: expect a fifth step (J01 on YARN) and a separate YARN verdict")
    ap.add_argument("--min-session-minutes", type=int, default=MIN_CRED_MIN,
                    help="refuse when the login session has less than this left (default 120; never below 60)")
    ap.add_argument("--approve-emr-sha", required=True)
    ap.add_argument("--approve-store-sha", required=True)
    ap.add_argument("--approve-graph-sha", required=True)
    for flag in ("skip-graph", "skip-voyage", "resume", "simulate", "verbose"):
        ap.add_argument("--" + flag, action="store_true")
    for k, v in defaults.items():
        ap.add_argument("--" + k.replace("_", "-"), default=v)
    ap.add_argument("--repo", default=os.getcwd())
    a = ap.parse_args(argv)
    for k in ("emr_dir", "emr_plan", "store_dir", "store_plan", "graph_dir", "graph_plan", "workdir", "repo"):
        setattr(a, k, os.path.abspath(getattr(a, k)))
    if a.adopt_emr_evidence:
        a.adopt_emr_evidence = os.path.abspath(a.adopt_emr_evidence)
    if a.min_session_minutes < 60:
        ap.error("--min-session-minutes must be at least 60")
    if a.confirm != "RUN-" + a.run_suffix:
        ap.error("--confirm must be exactly RUN-%s" % a.run_suffix)
    return a


def main(argv=None):
    a = parse(argv if argv is not None else sys.argv[1:])
    if a.simulate:
        p = Pipeline(a, SimRunner(), sleep=lambda s: None, poll=0)
    else:
        if os.environ.get("AWS_PROFILE") != PROFILE or os.environ.get("AWS_REGION") != REGION:
            raise SystemExit("export AWS_PROFILE=%s AWS_REGION=%s first" % (PROFILE, REGION))
        p = Pipeline(a, RealRunner())

        def on_sig(signum, _frame):
            if p.in_cleanup:
                return
            raise SystemExit("signal %d" % signum)

        for sg in (signal.SIGINT, signal.SIGTERM, signal.SIGHUP):
            signal.signal(sg, on_sig)
    try:
        return p.go()
    finally:
        p.close()


if __name__ == "__main__":
    sys.exit(main())
