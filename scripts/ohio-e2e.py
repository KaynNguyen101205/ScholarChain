#!/usr/bin/env python3
"""One-command, unattended Ohio demo pipeline for run id ohio-demo-20261127-07.

Owner-launched. Chains: preflight -> EMR (Hadoop local-runner chain, Spark graph, R4) -> fetch+prepare ->
DynamoDB/S3 Vectors store -> Voyage embeddings -> Neptune Analytics (create, load, query, ALWAYS destroy)
-> REST gateway demo -> report. Every Terraform change of the EMR, store and graph roots is a SAVED PLAN whose
sha256 the owner pinned on the command line. The embed root is planned here and applied only when the plan is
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
  [--skip-graph] [--skip-voyage] [--resume] [--teardown-store] [--simulate] [--workdir DIR]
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
MIN_CRED_MIN = 120
EMR_USD_H, ENDPOINT_USD_H, NEPTUNE_USD_H = 0.72, 0.05, 0.48
QUESTION = "researchers with many coauthors"
MASK = re.compile(r"(?<!\d)(?<!\d\.)\d{12}(?!\d)(?!\.\d)")

HOME = os.path.expanduser("~")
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
    def __init__(self, rc, out):
        self.rc, self.out = rc, out


class RealRunner:
    def run(self, argv, env=None, timeout=None, cwd=None):
        e = dict(os.environ)
        e.update(env or {})
        try:
            p = subprocess.run(argv, env=e, cwd=cwd, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                               text=True, timeout=timeout)
            return Result(p.returncode, p.stdout)
        except subprocess.TimeoutExpired:
            return Result(124, "timeout")
        except OSError as ex:
            return Result(127, str(ex))


class SimRunner:
    """Offline stand-in for every external command. No AWS, no network, no terraform."""

    def __init__(self, items=73, fail=None, hang=False, cred_min=300, nat=False, eip=False,
                 preexisting_cluster=False, preexisting_graph=False, destroy_n=10, evidence_ok=True,
                 step_states=("COMPLETED",) * 3, embed_changes=None, counts_ok=True, rejected=None,
                 runs=("run=abc123",), rest_ok=True, account=ACCOUNT, raise_on=None, embed_results=3,
                 graph_destroy_n=1):
        self.__dict__.update(locals())
        del self.__dict__["self"]
        self.calls = []
        self.cluster_polls = 10 ** 9 if preexisting_cluster else 0
        self.graph_alive = preexisting_graph
        self.lock = threading.Lock()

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
                    ch = [{"type": "aws_x%d" % i, "change": {"actions": act}} for i in range(n)]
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
        if "describe-addresses" in s:
            return self._ok({"Addresses": [{"PublicIp": "x"}] if self.eip else []})
        if "emr list-clusters" in s:
            if self.cluster_polls > 0:
                if self.cluster_polls < 10 ** 8:
                    self.cluster_polls -= 1
                return self._ok({"Clusters": [{"Id": "j-SIMCLUSTER1", "Name": CLUSTER_NAME}]})
            return self._ok({"Clusters": []})
        if "terminate-clusters" in s:
            self.cluster_polls = 0
            return Result(0, "")
        if "describe-cluster" in s:
            return self._ok({"Cluster": {"Status": {"State": "TERMINATED"}}})
        if "list-steps" in s:
            return self._ok({"Steps": [{"Name": "s%d" % i, "Status": {"State": st}}
                                       for i, st in enumerate(self.step_states)]})
        if "list-graphs" in s:
            return self._ok({"graphs": [{"name": GRAPH_NAME}] if self.graph_alive else []})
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
                return Result(0, "scr1:aaaa1111\n")
            if "--neighbors" in argv:
                return Result(0, "ce1:bbbb2222\n")
            return Result(0, "ok")
        return Result(0, "ok")


class Pipeline:
    def __init__(self, a, runner, sleep=time.sleep, clock=time.time, poll=30):
        self.a, self.r, self.sleep, self.clock, self.poll = a, runner, sleep, clock, poll
        self.wd = a.workdir
        os.makedirs(self.wd, exist_ok=True)
        self.logf = open(os.path.join(self.wd, "e2e.log"), "a", encoding="utf-8")
        self.state_path = os.path.join(self.wd, "state.json")
        self.state = {"run": RUN, "stages": {}, "timings": {}, "facts": {}}
        if os.path.exists(self.state_path):
            with open(self.state_path, encoding="utf-8") as fh:
                self.state = json.load(fh)
        self.env = {"AWS_PROFILE": PROFILE, "AWS_REGION": REGION, "AWS_DEFAULT_REGION": REGION}
        self.alive = {"emr_root": False, "graph": False}
        self._cleaned = False
        self.resumed = bool(self.state["stages"])

    def close(self):
        self.logf.close()

    # ---- plumbing
    def log(self, msg):
        line = "%s %s" % (now().strftime("%H:%M:%SZ"), mask(msg))
        print(line, flush=True)
        self.logf.write(line + "\n")
        self.logf.flush()

    def save(self):
        tmp = self.state_path + ".tmp"
        with open(tmp, "w", encoding="utf-8") as fh:
            json.dump(self.state, fh, indent=2, sort_keys=True)
        os.replace(tmp, self.state_path)

    def sh(self, argv, timeout=None, extra_env=None, check=True, quiet=False):
        env = dict(self.env)
        env.update(extra_env or {})
        res = self.r.run(argv, env=env, timeout=timeout, cwd=self.a.repo)
        if not quiet:
            self.log("$ %s -> rc=%d" % (" ".join(argv[:6]), res.rc))
            tail = "\n".join(res.out.strip().splitlines()[-12:])
            if tail and (res.rc != 0 or self.a.verbose):
                self.log(tail)
        if check and res.rc != 0:
            raise Abort("command failed (rc=%d): %s" % (res.rc, " ".join(argv[:5])))
        return res

    def aws_json(self, args):
        res = self.sh(["aws"] + args + ["--region", REGION, "--output", "json"], quiet=True)
        try:
            return json.loads(res.out or "null")
        except ValueError:
            raise Abort("aws output was not JSON: " + " ".join(args[:3]))

    def stage(self, name, fn):
        if self.state["stages"].get(name) == "OK" and self.a.resume:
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
        res = self.sh(["aws", "configure", "export-credentials", "--profile", PROFILE, "--format", "process"],
                      quiet=True)
        try:
            exp = json.loads(res.out)["Expiration"]
            left = (datetime.datetime.fromisoformat(exp.replace("Z", "+00:00")) - now()).total_seconds() / 60
        except (ValueError, KeyError):
            raise Abort("cannot read credential expiry")
        if left < MIN_CRED_MIN:
            raise Abort("credentials expire in %d min; need at least %d (run aws login)" % (left, MIN_CRED_MIN))
        for label, path, want in (("emr", a.emr_plan, a.approve_emr_sha), ("store", a.store_plan, a.approve_store_sha),
                                  ("graph", a.graph_plan, a.approve_graph_sha)):
            if label == "graph" and a.skip_graph:
                continue
            if not os.path.isfile(path):
                raise Abort("missing plan file " + path)
            if sha256(path) != want:
                raise Abort("%s plan sha256 differs from the approved value" % label)
        self.log("account ok, credentials ok, plan shas equal the approved values")
        if not a.skip_voyage and not a.simulate and not os.environ.get("VOYAGE_API_KEY"):
            raise Abort("VOYAGE_API_KEY is not set (read -s + export in your own terminal, or --skip-voyage)")
        if not self.resumed:
            self.check_clean()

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
    def emr(self):
        a, d = self.a, self.a.emr_dir
        box = {"rc": None}
        stop = threading.Event()
        t0 = self.clock()

        def apply_thread():
            try:
                box["rc"] = self.sh(["terraform", "-chdir=" + d, "apply", "-input=false", "-auto-approve",
                                     a.emr_plan], check=False).rc
            finally:
                stop.set()

        self.alive["emr_root"] = True
        th = threading.Thread(target=apply_thread, daemon=True)
        th.start()
        killed = False
        while True:
            stop.wait(self.poll)
            cl = self.active_clusters()
            if self.clock() - t0 > HARD_STOP_S and cl and not killed:
                self.log("60 minute hard stop: terminating the cluster")
                self.terminate_cluster()
                killed = True
            if stop.is_set() and not cl:
                break
            if self.clock() - t0 > HARD_STOP_S + 600:
                break
            if not self.poll:
                self.sleep(0.001)
        th.join(timeout=5)
        if killed:
            raise Abort("EMR hit the 60 minute hard stop and was terminated")
        if box["rc"] != 0:
            raise Abort("terraform apply of the EMR plan returned %s" % box["rc"])
        cid = self.tf(d, "output", "-raw", "cluster_id", quiet=True).out.strip()
        if not re.fullmatch(r"j-[A-Z0-9]+", cid):
            raise Abort("cluster_id output is not a cluster id")
        f = self.state["facts"]
        f["clusterId"] = cid
        f["emrSeconds"] = round(self.clock() - t0, 1)
        cmdfile = os.path.join(self.wd, "hadoop-step-command.txt")
        with open(cmdfile, "w", encoding="utf-8") as fh:
            fh.write(self.tf(d, "output", "-raw", "hadoop_step_command", quiet=True).out)
        st = self.aws_json(["emr", "describe-cluster", "--cluster-id", cid])["Cluster"]["Status"]["State"]
        if st != "TERMINATED":
            raise Abort("cluster final state is %s, not TERMINATED" % st)
        steps = self.aws_json(["emr", "list-steps", "--cluster-id", cid]).get("Steps", [])
        bad = [s["Name"] for s in steps if s["Status"]["State"] != "COMPLETED"]
        if len(steps) != 3 or bad:
            raise Abort("EMR steps are not 3 COMPLETED (bad: %s, count: %d)" % (bad, len(steps)))
        ev = self.sh(["bash", "scripts/emr-demo-evidence.sh", "--root", "demo-nonat", "--cluster-id", cid,
                      "--demo-run-id", RUN, "--expect-hadoop", "--hadoop-command-file", cmdfile], check=False)
        proven = ev.rc == 0 and "DEMO PROVEN" in ev.out
        f["evidenceStatus"] = "PROVEN" if proven else "NOT_PROVEN"
        m = re.findall(r"evidence: (\S+)/EVIDENCE\.json", ev.out)
        if m:
            f["evidenceDir"] = m[-1]
        if not proven:
            raise Abort("emr-demo-evidence.sh did not print DEMO PROVEN")
        self.destroy_emr_root()

    def terminate_cluster(self):
        for c in self.active_clusters():
            self.sh(["aws", "emr", "terminate-clusters", "--cluster-ids", c["Id"], "--region", REGION], check=False)

    def destroy_emr_root(self):
        d = self.a.emr_dir
        plan = os.path.join(self.wd, "emr-destroy07.tfplan")
        self.tf(d, "plan", "-destroy", "-input=false", "-out=" + plan)
        ch = self.plan_changes(d, plan)
        if len(ch) != 10 or any(act != ("delete",) for _, act in ch):
            raise Abort("EMR destroy plan is not exactly 10 deletions (found %d)" % len(ch))
        self.tf(d, "apply", "-input=false", "-auto-approve", plan)
        self.alive["emr_root"] = False
        self.state["facts"]["emrRootDestroyed"] = True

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
        self.tf(a.store_dir, "apply", "-input=false", "-auto-approve", a.store_plan)
        self.sh([a.py, "scripts/ohio-store-load.py", "--data-dir", f["prepareOut"], "--table", STORE,
                 "--vector-bucket", STORE, "--expect-run", RUN, "--expect-graph-run", f["graphRunId"], "--apply"])
        cnt = self.aws_json(["dynamodb", "scan", "--table-name", STORE, "--select", "COUNT"])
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
        with open(os.path.join(ed, "demo.auto.tfvars"), "w", encoding="utf-8") as fh:
            fh.write('demo_run_id = "%s"\nembedding_dimensions = { voyage4lite = 512 }\n' % RUN)
        self.tf(ed, "init", "-input=false")
        plan = os.path.join(ed, "embed07.tfplan")
        self.tf(ed, "plan", "-input=false", "-out=" + plan)
        ch = self.plan_changes(ed, plan)
        if sorted(ch) != [("aws_s3vectors_index", ("create",))] * 2:
            raise Abort("embed plan is not exactly two aws_s3vectors_index creations: %s" % ch)
        self.tf(ed, "apply", "-input=false", "-auto-approve", plan)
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
            self.tf(a.graph_dir, "apply", "-input=false", "-auto-approve", a.graph_plan)
            ld = self.sh([a.py, "scripts/ohio-graph-load.py", "--data-dir", f["prepareOut"], "--graph-name",
                          GRAPH_NAME, "--expect-run", RUN, "--expect-graph-run", f["graphRunId"], "--apply"])
            if "COUNTS OK" not in ld.out:
                raise Abort("graph load did not print COUNTS OK")
            f["graphCounts"] = "COUNTS OK"
            base = [a.py, "scripts/ohio-graph-query.py", "--run-id", RUN, "--graph-run", f["graphRunId"]]
            ids = re.findall(r"scr1:[0-9a-f]+", self.sh(base + ["--sample", "--run"]).out)
            if not ids:
                raise Abort("graph sample returned no researcher id")
            self.sh(base + ["--coauthors", ids[0], "--run"])
            nb = self.sh(base + ["--neighbors", ids[0], "--run"])
            edges = re.findall(r"ce1:[0-9a-f]+", nb.out)
            if edges:
                self.sh(base + ["--evidence", edges[0], "--run"])
            f["graphQueries"] = "sample, coauthors, neighbors" + (", evidence" if edges else "")
        finally:
            f["graphSeconds"] = round(self.clock() - t0, 1)
            self.destroy_graph()

    def destroy_graph(self):
        d = self.a.graph_dir
        plan = os.path.join(self.wd, "graph-destroy07.tfplan")
        self.tf(d, "plan", "-destroy", "-input=false", "-out=" + plan)
        ch = self.plan_changes(d, plan)
        if len(ch) == 1 and ch[0][1] == ("delete",):
            self.tf(d, "apply", "-input=false", "-auto-approve", plan)
        elif len(ch) != 0:
            raise Abort("graph destroy plan is not exactly 1 deletion (found %d)" % len(ch))
        if self.graphs_for_run():
            raise Abort("graph still listed after destroy")
        self.alive["graph"] = False
        self.state["facts"]["graphDestroyed"] = True

    # ---- stage 6
    def rest(self):
        f = self.state["facts"]
        res = self.sh(["bash", "scripts/ohio-api-demo.sh"], check=False,
                      extra_env={"PY": self.a.py, "TABLE": STORE, "BUCKET": STORE, "RUN_ID": f["graphRunId"],
                                 "PORT": "18091"})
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
                  "- Hadoop ran as local runners on the EMR primary node (LocalJobRunner, not YARN). Its output "
                  "is NOT the input of the Spark step; Spark read the pinned J11 export.",
                  "- Voyage embeddings are external and billed separately; no bill was read.",
                  "- The REST gateway, graph and store scripts are Python demo tools, not the Scala services.",
                  "- 10K and 50K were not run on EMR. Cost figures are estimates from stated rates."]
        with open(os.path.join(self.wd, "E2E-REPORT.md"), "w", encoding="utf-8") as fh:
            fh.write(mask("\n".join(lines)) + "\n")
        self.log("report written to %s" % self.wd)

    # ---- cleanup and driver
    def cleanup(self, why):
        if self._cleaned:
            return
        self._cleaned = True
        self.log("CLEANUP (%s)" % why)
        try:
            self.terminate_cluster()
        except Abort as e:
            self.log("cluster stop failed: %s" % e)
        try:
            if self.alive["graph"] or self.graphs_for_run():
                self.destroy_graph()
        except Abort as e:
            self.log("graph cleanup failed: %s" % e)
        try:
            if self.alive["emr_root"] and not self.active_clusters():
                self.destroy_emr_root()
        except Abort as e:
            self.log("EMR root cleanup failed: %s" % e)
        self.log("remaining: %s" % (self.remaining() or "none (the store and embed indexes are kept)"))

    def go(self):
        rc = 0
        try:
            self.stage("preflight", self.preflight)
            for name, fn in (("emr", self.emr), ("fetch_prepare", self.fetch_prepare), ("store", self.store),
                             ("embed", self.embed), ("graph", self.graph), ("rest", self.rest)):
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
            self.log("PIPELINE OK. The store and embed indexes stay until you tear them down%s."
                     % (" (--teardown-store is owner-typed: terraform -chdir=%s destroy)" % self.a.store_dir
                        if self.a.teardown_store else ""))
        return rc


def parse(argv):
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--confirm", required=True, help="type RUN-07")
    ap.add_argument("--approve-emr-sha", required=True)
    ap.add_argument("--approve-store-sha", required=True)
    ap.add_argument("--approve-graph-sha", required=True)
    for flag in ("skip-graph", "skip-voyage", "resume", "teardown-store", "simulate", "verbose"):
        ap.add_argument("--" + flag, action="store_true")
    for k, v in DEFAULTS.items():
        ap.add_argument("--" + k.replace("_", "-"), default=v)
    ap.add_argument("--repo", default=os.getcwd())
    a = ap.parse_args(argv)
    if a.confirm != "RUN-07":
        ap.error("--confirm must be exactly RUN-07")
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
            raise SystemExit("signal %d" % signum)

        signal.signal(signal.SIGINT, on_sig)
        signal.signal(signal.SIGTERM, on_sig)
    try:
        return p.go()
    finally:
        p.close()


if __name__ == "__main__":
    sys.exit(main())
