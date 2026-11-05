"""4G STRICT preservation comparator (orchestrator; phase-4g/16 §9 as amended by 17 §2-§3 and 18 §6).

Derived from docs/agent-runs/phase-04/phase-4f/tools/compare-regression-runs-v2.py (4d771bf0...). Differences:
  - LINE_FIELDS and JSON_FIELDS are empty: NO label normalization anywhere, so any label difference is a problem;
  - no compressed-counter mask (LABEL_COMPRESSED_COUNTERS empty);
  - files the 4F tool did not classify are byte-compared instead of skipped;
  - --fixture-runs, --fixture-expected and --allowed-new-counters are refused.
Kept: per-tree hash-chain verification (rule A), the 4F environment masks (time and peak keys, job IDs, the
FileSystemCounter group, TaskCounter environment counters), the run-root label mask in paths, byte-identical runs.
"""
"""P3 preservation comparator for Phase 4F (orchestrator), v2: DBLP policy-label change aware.

Derived from docs/agent-runs/phase-04/phase-4e/tools/compare-regression-runs.py (the 4D/4E masked pattern).
Written for the 4F order (docs/agent-runs/phase-04/phase-4f/00-order.txt), condition 4: the DBLP label is
normalized ONLY at explicitly enumerated metadata fields; there is no global text replacement.

Usage:
  python3 -I -B compare-regression-runs-v2.py <baseline-dir> <after-dir> <baseline-label> <after-label>
      [--runs name,name,...] [--allowed-new-counters FILE] [--byte-identical-runs name,...] [--key-diff]
      [--fixture-runs name,... --fixture-expected FILE]

Fixture rule (step 5; 24 A-5 as amended by 26 B-1/B-3 and 27; ruling OQ-T1-1 in 35), for runs in --fixture-runs only,
against test-engineer's independent expected file (one entry per runId):
   - binding: the entry whose runId equals the run manifest's runId, with the same snapshot; an unknown runId, a
     snapshot mismatch, or an entry that matches no compared tree is REFUSED (a problem);
   - per part file, the baseline lines appear in the after part in the same relative order (matched after the
     enumerated label normalization, then the byte-span check of rule B); a baseline line that is missing, changed or
     reordered is a problem;
   - the after lines that match no baseline line form, per NAMED output across its part files, exactly the expected
     multiset of extra lines (byte-exact); no part placement is predicted;
   - only the enumerated disappearing outputs disappear, completely, and had the expected baseline lines and keys;
     a new part file is allowed only in a named output that has expected extra lines;
   - job-completion files[]/inputs[]: entries change only for disappearing or growing outputs; every bytes value
     equals its file's size in its own tree; hashes are verified per tree (rule A);
   - every counter listed in the entry equals its baseline and after value exactly (null = absent); a ScholarChain
     counter of a listed group that the entry does not list is a problem; framework record counts given in the file
     are checked; only MAP_OUTPUT_BYTES, MAP_OUTPUT_MATERIALIZED_BYTES, REDUCE_SHUFFLE_BYTES, SPILLED_RECORDS and
     FileInputFormatCounter BYTES_READ are masked (printed); the outcome and run-completion scalars named in the entry
     are checked, the unchanged scalars must be equal, and everything else is compared under the masks above.

Rules, per run directory (same run names and RunIds in both trees):

A. Per-tree hash-chain verification, in EACH tree separately (nothing is assumed equal across trees):
   - every job-completion.json `files[].sha256` equals the SHA-256 of <job>/output/<path>;
   - every `inputs[].sha256` equals the SHA-256 of the resolved input (absolute path; intra-run `Job/sub/file`;
     upstream `ROLE/Job/sub/file` through the run manifest's upstream runDir);
   - every `jobs[].completionSha256` in run-completion.json, identifier-run-completion.json and
     candidate-run-completion.json equals the SHA-256 of that job's job-completion.json;
   - every upstream binding (`runCompletionSha256`, `jobCompletionSha256`, `jobCompletionSha256s[]`,
     `runOutcomeSha256`) in run-manifest.json, run-outcome.json and the completions equals the SHA-256 of the
     upstream file it names in the same tree;
   - every Hadoop `.crc` sidecar matches its file (zlib CRC32 per bytesPerChecksum chunk).
   A hash field that was verified this way in BOTH trees is masked in the cross-tree comparison. Any other hash
   field is compared exactly.

B. Cross-tree comparison:
   - the file sets must be equal;
   - JSON-lines output parts: line by line. Each line is parsed. In BOTH lines, the
     value at each enumerated field path (LINE_FIELDS) is changed from LABEL_V1 to LABEL_V2 only if it equals
     LABEL_V1 exactly (so a field may keep LABEL_V1 in both trees). The two parsed structures must then be equal. In addition the raw bytes must have equal
     length and may differ only at offsets where the baseline holds `"LABEL_V1"` and the after line holds
     `"LABEL_V2"`, and the number of such differing spans must equal the number of enumerated fields that are v1 in the base line and v2 in the after line, i.e. the substitutions made
     in that line. So a label change in any non-enumerated place (for example inside a title) is detected;
   - JSON files (completions, manifests, outcomes): the same enumerated substitution (JSON_FIELDS) in both trees, the 4E
     environment masks (timings, peaks, job IDs, FileSystemCounter, TaskCounter environment values, run-root
     label in path strings), and the hash masks of rule A. Counters present only in the after tree are allowed
     only if listed in --allowed-new-counters; every shared counter must be equal;
   - any other file: byte-equal;
   - runs listed in --byte-identical-runs (for example the J02 runs): every output part, completion and .crc is
     byte-equal, with no label substitution at all.

Prints every problem; exits 0 only if there is none.
"""
import hashlib, json, os, re, struct, sys, zlib

LABEL_V1, LABEL_V2 = "dblp-slice-v1", "dblp-slice-v2"

# Enumerated label fields in JSON-lines outputs, keyed by "<Job>/<output-subdir>".
LINE_FIELDS = {}  # 4G strict: NO label substitution at any field (phase-4g/16 §9, 17 §2-3)
# Enumerated label fields in whole-file JSON documents, keyed by file name.
JSON_FIELDS = {}  # 4G strict: NO label substitution in whole-file documents
COMPLETION_NAMES = ["run-completion.json", "source-run-completion.json", "identifier-run-completion.json",
                    "candidate-run-completion.json"]
ROLE_RUN_COMPLETION = {"DBLP_EXTRACT": "run-completion.json", "SOURCE_NORMALIZE": "source-run-completion.json",
                       "IDENTIFIER": "identifier-run-completion.json"}
ROLE_JOBS = {"DBLP_EXTRACT": ["DblpExtractJob"], "SOURCE_NORMALIZE": ["SourceNormalizeJob"],
             "IDENTIFIER": ["ExactIdentifierIndexJob", "ExactIdentifierJoinJob"]}
MASK_KEYS = re.compile(r"(?i)(startedat|endedat|peak|overshoot|jobid)")
ENV_COUNTERS = {"COMMITTED_HEAP_BYTES", "GC_TIME_MILLIS", "CPU_MILLISECONDS", "PHYSICAL_MEMORY_BYTES",
                "VIRTUAL_MEMORY_BYTES", "SPLIT_RAW_BYTES"}
# Intermediate map output is compressed (DefaultCodec, JobSupport.scala:126), so these two counters measure compressed
# bytes and shift when label text inside the records changes. They are masked for label-normalized runs only; the
# uncompressed MAP_OUTPUT_BYTES and every record count stay compared exactly. Byte-identical runs mask nothing extra.
LABEL_COMPRESSED_COUNTERS = set()  # 4G strict: no compressed-counter mask
DEFAULT_RUNS = ["real-r1", "real-r2", "fixture-r1", "fixture-r2", "openalex-r1", "openalex-r2",
                "identifier-r1", "identifier-r2"]


def sha(b):
    return "sha256:" + hashlib.sha256(b).hexdigest()


def read(p):
    with open(p, "rb") as f:
        return f.read()


def substitute(obj, path):
    """Change LABEL_V1 to LABEL_V2 at one enumerated dotted path ('a.b', 'a[].b'). Returns the count changed."""
    parts = path.split(".")

    def go(o, i):
        if i == len(parts):
            return 0
        key = parts[i]
        many = key.endswith("[]")
        key = key[:-2] if many else key
        if not isinstance(o, dict) or key not in o:
            return 0
        if many:
            if not isinstance(o[key], list):
                return 0
            return sum(go(x, i + 1) for x in o[key])
        if i == len(parts) - 1:
            if o[key] == LABEL_V1:
                o[key] = LABEL_V2
                return 1
            return 0
        return go(o[key], i + 1)
    return go(obj, 0)


class Comparator:
    def __init__(self, base, after, lb, la, allowed_new, byte_runs, key_diff, fixture_runs=(), fixture_expected=None):
        self.base, self.after, self.lb, self.la = base, after, lb, la
        self.allowed_new, self.byte_runs, self.key_diff = allowed_new, byte_runs, key_diff
        self.problems, self.compared, self.verified = [], 0, 0
        self.fixture_runs = set(fixture_runs)
        self.fixture_expected = fixture_expected
        self.fixture_matched, self.fixture_masked = set(), set()
        self.current_byte_only, self.compressed_masked = False, set()

    def fail(self, msg):
        self.problems.append(msg)

    # ---------- per-tree verification ----------
    def local(self, tree, label, p):
        """Map an absolute path recorded in a tree to this tree's copy (run-root label rule of 4E)."""
        if p.startswith("/"):
            for lab in (self.lb, self.la):
                m = "/" + lab + "/"
                if m in p:
                    return os.path.join(tree, p.split(m, 1)[1])
            return p
        return p

    def upstream_dirs(self, tree, label, run_dir):
        mpath = os.path.join(run_dir, "run-manifest.json")
        out = {}
        if os.path.isfile(mpath):
            m = json.loads(read(mpath))
            for u in m.get("upstreams", []) if isinstance(m, dict) else []:
                if isinstance(u, dict) and "role" in u and "runDir" in u:
                    out[u["role"]] = self.local(tree, label, u["runDir"])
        return out

    def resolve_input(self, tree, label, run_dir, p, ups):
        if p.startswith("/"):
            return self.local(tree, label, p)
        segs = p.split("/")
        if segs[0] in ups:
            base, segs = ups[segs[0]], segs[1:]
        else:
            base = run_dir
        cand = [os.path.join(base, segs[0], "output", *segs[1:]), os.path.join(base, *segs)]
        for c in cand:
            if os.path.isfile(c):
                return c
        return cand[0]

    def verify_tree(self, tree, label, name, run_dir):
        """Returns the set of (relpath, json-path) hash fields verified in this tree."""
        ok = set()
        ups = self.upstream_dirs(tree, label, run_dir)
        for d, _, fs in os.walk(run_dir):
            for f in fs:
                p = os.path.join(d, f)
                rel = os.path.relpath(p, run_dir)
                if f.endswith(".crc") and f.startswith("."):
                    data_p = os.path.join(d, f[1:-4])
                    if os.path.isfile(data_p):
                        c, data = read(p), read(data_p)
                        if c[:4] != b"crc\x00" or len(c) < 8:
                            self.fail(f"{name}: {rel}: not a Hadoop crc file")
                            continue
                        bps = struct.unpack(">i", c[4:8])[0]
                        sums = [struct.unpack(">I", c[8 + 4 * i:12 + 4 * i])[0] for i in range((len(c) - 8) // 4)]
                        calc = [zlib.crc32(data[i:i + bps]) for i in range(0, len(data), bps)]
                        if sums != calc:
                            self.fail(f"{name}: {rel}: crc does not match its file")
                if f == "job-completion.json":
                    jc = json.loads(read(p))
                    out_dir = d
                    for i, e in enumerate(jc.get("files", [])):
                        t = os.path.join(out_dir, e["path"])
                        if not os.path.isfile(t) or sha(read(t)) != e["sha256"]:
                            self.fail(f"{name}: {rel}: files[{i}] {e['path']} hash binding broken")
                        else:
                            ok.add((rel, f"files[{i}].sha256"))
                    for i, e in enumerate(jc.get("inputs", [])):
                        t = self.resolve_input(tree, label, run_dir, e["path"], ups)
                        if not os.path.isfile(t) or sha(read(t)) != e["sha256"]:
                            self.fail(f"{name}: {rel}: inputs[{i}] {e['path']} hash binding broken")
                        else:
                            ok.add((rel, f"inputs[{i}].sha256"))
                if f in COMPLETION_NAMES:
                    doc = json.loads(read(p))
                    for i, j in enumerate(doc.get("jobs", [])):
                        t = os.path.join(run_dir, j["job"], "output", "job-completion.json")
                        if not os.path.isfile(t) or sha(read(t)) != j["completionSha256"]:
                            self.fail(f"{name}: {rel}: jobs[{i}] {j['job']} completion binding broken")
                        else:
                            ok.add((rel, f"jobs[{i}].completionSha256"))
                if f in COMPLETION_NAMES + ["run-manifest.json", "run-outcome.json"]:
                    doc = json.loads(read(p))
                    for i, u in enumerate(doc.get("upstreams", []) if isinstance(doc, dict) else []):
                        if not isinstance(u, dict) or "runDir" not in u:
                            continue
                        udir = self.local(tree, label, u["runDir"])
                        role = u.get("role")
                        checks = []
                        if "runCompletionSha256" in u and role in ROLE_RUN_COMPLETION:
                            checks.append(("runCompletionSha256", os.path.join(udir, ROLE_RUN_COMPLETION[role])))
                        if "runOutcomeSha256" in u:
                            checks.append(("runOutcomeSha256", os.path.join(udir, "run-outcome.json")))
                        if "jobCompletionSha256" in u and role in ROLE_JOBS:
                            checks.append(("jobCompletionSha256",
                                           os.path.join(udir, ROLE_JOBS[role][0], "output", "job-completion.json")))
                        if isinstance(u.get("jobCompletionSha256s"), list) and role in ROLE_JOBS:
                            for k, jn in enumerate(ROLE_JOBS[role]):
                                if k < len(u["jobCompletionSha256s"]):
                                    checks.append((f"jobCompletionSha256s[{k}]",
                                                   os.path.join(udir, jn, "output", "job-completion.json")))
                        for j, fe in enumerate(u.get("files", []) if isinstance(u.get("files"), list) else []):
                            if isinstance(fe, dict) and "path" in fe and "sha256" in fe:
                                t = self.local(tree, label, fe["path"])
                                if not os.path.isfile(t) or sha(read(t)) != fe["sha256"]:
                                    self.fail(f"{name}: {rel}: upstreams[{i}].files[{j}] {fe['path']} hash binding broken")
                                else:
                                    ok.add((rel, f"upstreams[{i}].files[{j}].sha256"))
                        for key, t in checks:
                            want = u[key.split("[")[0]]
                            want = want[int(key.split("[")[1][:-1])] if "[" in key else want
                            if not os.path.isfile(t) or sha(read(t)) != want:
                                self.fail(f"{name}: {rel}: upstreams[{i}].{key} binding broken")
                            else:
                                ok.add((rel, f"upstreams[{i}].{key}"))
                                self.verified += 1
        return ok

    # ---------- cross-tree ----------
    def env_mask(self, v, group, hash_paths, path):
        if isinstance(v, dict):
            out = {}
            for k, x in v.items():
                p = f"{path}.{k}" if path else k
                if MASK_KEYS.search(k):
                    out[k] = "<masked>"
                elif group.endswith("FileSystemCounter") or (group.endswith("TaskCounter") and k in ENV_COUNTERS):
                    out[k] = "<masked-env>"
                elif group.endswith("TaskCounter") and k in LABEL_COMPRESSED_COUNTERS and not self.current_byte_only:
                    out[k] = "<masked-compressed>"
                    self.compressed_masked.add(k)
                elif p in hash_paths:
                    out[k] = "<verified-per-tree>"
                else:
                    out[k] = self.env_mask(x, k, hash_paths, p)
            return out
        if isinstance(v, list):
            # A hash held directly in a list (jobCompletionSha256s[k]) is masked like a keyed one when verified in both
            # trees (record 46: this path was never exercised before the 4F demo after-runs).
            return ["<verified-per-tree>" if f"{path}[{i}]" in hash_paths and isinstance(x, str)
                    else self.env_mask(x, group, hash_paths, f"{path}[{i}]") for i, x in enumerate(v)]
        if isinstance(v, str):
            for lab in (self.lb, self.la):
                v = v.replace("/" + lab + "/", "/<label>/")
            if re.fullmatch(r"job_local\d+_\d+", v):
                return "<masked-job-id>"
        return v

    def counters(self, doc, pre=""):
        out = {}
        if isinstance(doc, dict):
            for k, v in doc.items():
                if k == "counters" and isinstance(v, dict):
                    for g, cs in v.items():
                        if isinstance(cs, dict):
                            for c, n in cs.items():
                                out[f"{pre}/{g}/{c}"] = n
                else:
                    out.update(self.counters(v, f"{pre}.{k}" if k != "jobs" else pre))
        elif isinstance(doc, list):
            for x in doc:
                job = x.get("job", "") if isinstance(x, dict) else ""
                out.update(self.counters(x, f"{pre}{job}"))
        return out

    def strip_counters(self, doc, removed):
        if isinstance(doc, dict):
            return {k: (self.strip_counters_group(v, removed) if k == "counters" else self.strip_counters(v, removed))
                    for k, v in doc.items()}
        if isinstance(doc, list):
            return [self.strip_counters(x, removed) for x in doc]
        return doc

    def strip_counters_group(self, v, removed):
        if not isinstance(v, dict):
            return v
        return {g: ({c: n for c, n in cs.items() if c not in removed} if isinstance(cs, dict) else cs)
                for g, cs in v.items()}

    def compare_json_file(self, name, rel, pa, pb, okA, okB):
        self.compare_docs(name, rel, json.loads(read(pa)), json.loads(read(pb)), okA, okB)

    def compare_docs(self, name, rel, a, b, okA, okB):
        fname = os.path.basename(rel)
        for path in JSON_FIELDS.get(fname, []):
            substitute(a, path)
            substitute(b, path)
        hp = {jp for (r, jp) in okA if r == rel} & {jp for (r, jp) in okB if r == rel}
        new = set()
        if fname == "run-outcome.json":
            ca, cb = self.counters(a), self.counters(b)
            for k in set(cb) - set(ca):
                cname = k.rsplit("/", 1)[1]
                if cname in self.allowed_new:
                    new.add(cname)
                else:
                    self.fail(f"{name}: {rel}: counter {k} exists only in the after tree and is not allowed")
            for k in set(ca) - set(cb):
                self.fail(f"{name}: {rel}: counter {k} missing in the after tree")
            b = self.strip_counters(b, new)
        ma, mb = self.env_mask(a, "", hp, ""), self.env_mask(b, "", hp, "")
        if ma != mb:
            self.fail(f"{name}: {rel} differs after enumerated label normalization and masking")
            if self.key_diff:
                self.print_diff(name, rel, ma, mb)

    def print_diff(self, name, rel, a, b, p=""):
        if isinstance(a, dict) and isinstance(b, dict):
            for k in sorted(set(a) | set(b)):
                self.print_diff(name, rel, a.get(k, "<absent>"), b.get(k, "<absent>"), f"{p}.{k}")
        elif isinstance(a, list) and isinstance(b, list) and len(a) == len(b):
            for i, (x, y) in enumerate(zip(a, b)):
                self.print_diff(name, rel, x, y, f"{p}[{i}]")
        elif a != b:
            print(f"key-diff {name} {rel} {p}: {str(a)[:100]!r} -> {str(b)[:100]!r}")

    def compare_lines(self, name, rel, pa, pb):
        key = None
        segs = rel.split("/")
        if len(segs) >= 4 and segs[1] == "output":
            key = segs[0] + "/" + segs[2]
        fields = LINE_FIELDS.get(key, [])
        A, B = read(pa).split(b"\n"), read(pb).split(b"\n")
        if len(A) != len(B):
            self.fail(f"{name}: {rel}: line counts differ ({len(A)} vs {len(B)})")
            return
        for n, (la, lb_) in enumerate(zip(A, B), 1):
            self.check_pair(name, rel, n, la, lb_, fields)

    def check_pair(self, name, rel, n, la, lb_, fields):
        """One baseline line against one after line (rule B, JSON lines). Records problems; returns nothing."""
        if la == lb_:
            return
        try:
            oa, ob = json.loads(la), json.loads(lb_)
        except Exception:
            self.fail(f"{name}: {rel}:{n}: non-JSON line differs")
            return
        subs_a = sum(substitute(oa, f) for f in fields)
        subs_b = sum(substitute(ob, f) for f in fields)
        subs = subs_a - subs_b  # enumerated fields that are v1 in the baseline and v2 in the after line
        if oa != ob:
            self.fail(f"{name}: {rel}:{n}: content differs beyond the enumerated label fields")
            return
        if len(la) != len(lb_):
            self.fail(f"{name}: {rel}:{n}: byte length differs")
            return
        spans = self.diff_spans(la, lb_)
        q1, q2 = ('"' + LABEL_V1 + '"').encode(), ('"' + LABEL_V2 + '"').encode()
        good = 0
        for s, e in spans:
            hit = False
            for start in range(max(0, e - len(q1)), s + 1):
                if la[start:start + len(q1)] == q1 and lb_[start:start + len(q2)] == q2 and start <= s and e <= start + len(q1):
                    hit = True
                    break
            good += hit
            if not hit:
                self.fail(f"{name}: {rel}:{n}: a byte difference lies outside a label value")
        if good != subs:
            self.fail(f"{name}: {rel}:{n}: {good} label spans differ but {subs} enumerated fields were normalized")

    @staticmethod
    def norm_equal(la, lb_, fields):
        """True when the two lines are equal after the enumerated label normalization (the matching criterion)."""
        if la == lb_:
            return True
        try:
            oa, ob = json.loads(la), json.loads(lb_)
        except Exception:
            return False
        for f in fields:
            substitute(oa, f)
            substitute(ob, f)
        return oa == ob

    @staticmethod
    def diff_spans(a, b):
        spans, i = [], 0
        while i < len(a):
            if a[i] != b[i]:
                j = i
                while j < len(a) and a[j] != b[j]:
                    j += 1
                spans.append((i, j))
                i = j
            else:
                i += 1
        return spans

    def run_dir(self, root, name):
        runs = os.path.join(root, name, "runs")
        found = [d for d, _, fs in os.walk(runs) if "run-manifest.json" in fs]
        if len(found) != 1:
            self.fail(f"{name}: {len(found)} run directories under {runs}")
            return None
        return found[0]

    # ---------- fixture rule (24 A-5 as amended by 26 B-1, B-3 and 27; ruling OQ-T1-1 in 35) ----------
    FIXTURE_MASKED_FRAMEWORK = {"MAP_OUTPUT_BYTES", "MAP_OUTPUT_MATERIALIZED_BYTES", "REDUCE_SHUFFLE_BYTES",
                                "SPILLED_RECORDS", "BYTES_READ"}

    @staticmethod
    def outkey(rel):
        segs = rel.split("/")
        if len(segs) >= 4 and segs[1] == "output":
            return (segs[0], segs[2])
        return None

    @staticmethod
    def lines(p):
        if not os.path.isfile(p):
            return []
        ls = read(p).split(b"\n")
        if ls and ls[-1] == b"":
            ls.pop()
        return ls

    def compare_fixture_run(self, name, a, b, okA, okB):
        ma, mb = json.loads(read(os.path.join(a, "run-manifest.json"))), json.loads(read(os.path.join(b, "run-manifest.json")))
        rid, snap = mb.get("runId"), mb.get("snapshot")
        if (ma.get("runId"), ma.get("snapshot")) != (rid, snap):
            self.fail(f"{name}: fixture: baseline and after name different runs ({ma.get('runId')}, {rid})")
        entries = [e for e in self.fixture_expected["runs"] if e.get("runId") == rid]
        if len(entries) != 1:
            self.fail(f"{name}: fixture: REFUSED: {len(entries)} expected entries for runId {rid}")
            return
        entry = entries[0]
        if entry.get("snapshot") != snap:
            self.fail(f"{name}: fixture: REFUSED: expected snapshot {entry.get('snapshot')} but the run has {snap}")
            return
        self.fixture_matched.add(rid)
        disappearing = {(d["job"], d["output"]): d for d in entry.get("disappearingOutputs", [])}
        extra_exp = {(j, o): ls for j, outs in entry.get("extraLines", {}).items() for o, ls in outs.items()}
        grow = {k for k, ls in extra_exp.items() if ls}
        fa = sorted(os.path.relpath(os.path.join(d, f), a) for d, _, fs in os.walk(a) for f in fs)
        fb = sorted(os.path.relpath(os.path.join(d, f), b) for d, _, fs in os.walk(b) for f in fs)
        sa, sb = set(fa), set(fb)
        # rule 3: only the enumerated outputs disappear, and they disappear completely
        for rel in sorted(sa - sb):
            if self.outkey(rel) not in disappearing:
                self.fail(f"{name}: fixture: {rel} disappeared but is not an enumerated disappearing output")
        for k, d in disappearing.items():
            if any(self.outkey(rel) == k for rel in sb):
                self.fail(f"{name}: fixture: disappearing output {k[0]}/{k[1]} is still present")
            base_parts = [rel for rel in fa if self.outkey(rel) == k and os.path.basename(rel).startswith("part-")]
            n = sum(len(self.lines(os.path.join(a, rel))) for rel in base_parts)
            if n != d.get("baselineLines"):
                self.fail(f"{name}: fixture: disappearing output {k[0]}/{k[1]} had {n} baseline lines, expected {d.get('baselineLines')}")
            text = b"".join(read(os.path.join(a, rel)) for rel in base_parts)
            for key in d.get("baselineKeys", []):
                if json.dumps(key).encode() not in text:
                    self.fail(f"{name}: fixture: disappearing output {k[0]}/{k[1]} does not hold baseline key {key}")
        for rel in sorted(sb - sa):
            base_name = os.path.basename(rel).lstrip(".")
            if not (self.outkey(rel) in grow and base_name.startswith("part-")):
                self.fail(f"{name}: fixture: {rel} exists only in the after tree")
        # rules 1 and 2: baseline lines kept in order per part file; extra lines are exactly the expected multiset
        outputs = {self.outkey(rel) for rel in sa | sb
                   if self.outkey(rel) and os.path.basename(rel).startswith("part-")} - set(disappearing)
        outputs |= set(extra_exp)
        for k in sorted(outputs):
            fields = LINE_FIELDS.get(k[0] + "/" + k[1], [])
            parts = sorted({os.path.basename(rel) for rel in sa | sb
                            if self.outkey(rel) == k and os.path.basename(rel).startswith("part-")})
            extras = []
            for part in parts:
                rel = f"{k[0]}/output/{k[1]}/{part}"
                A, B = self.lines(os.path.join(a, rel)), self.lines(os.path.join(b, rel))
                i = 0
                for n, lb_ in enumerate(B, 1):
                    if i < len(A) and self.norm_equal(A[i], lb_, fields):
                        self.check_pair(name, rel, n, A[i], lb_, fields)
                        i += 1
                    else:
                        extras.append(lb_)
                if i < len(A):
                    self.fail(f"{name}: fixture: {rel}: baseline line {i + 1} of {len(A)} is missing, changed or out of "
                              f"order ({len(A) - i} baseline line(s) unmatched)")
                self.compared += 1
            got = {}
            for x in extras:
                got[x] = got.get(x, 0) + 1
            want = {}
            for x in extra_exp.get(k, []):
                xb = x.encode()
                want[xb] = want.get(xb, 0) + 1
            if got != want:
                unexpected = sum(max(0, n - want.get(x, 0)) for x, n in got.items())
                missing = sum(max(0, n - got.get(x, 0)) for x, n in want.items())
                self.fail(f"{name}: fixture: {k[0]}/{k[1]}: extra lines differ from the expected multiset "
                          f"({unexpected} unexpected, {missing} expected but absent)")
                if self.key_diff:
                    for x in got:
                        if got[x] > want.get(x, 0):
                            print(f"key-diff {name} {k[0]}/{k[1]} unexpected: {x[:300]!r}")
                    for x in want:
                        if want[x] > got.get(x, 0):
                            print(f"key-diff {name} {k[0]}/{k[1]} missing: {x[:300]!r}")
        # JSON documents and other files
        for rel in sorted(sa & sb):
            pa, pb = os.path.join(a, rel), os.path.join(b, rel)
            base_name = os.path.basename(rel)
            if base_name.endswith(".crc") or (self.outkey(rel) and base_name.startswith("part-")):
                continue
            if base_name == "job-completion.json":
                self.fixture_job_completion(name, rel, a, b, okA, okB, disappearing, grow)
            elif base_name == "run-completion.json":
                da, db = json.loads(read(pa)), json.loads(read(pb))
                for f, spec in entry.get("runCompletion", {}).items():
                    if da.get(f) != spec.get("baseline") or db.get(f) != spec.get("after"):
                        self.fail(f"{name}: fixture: {rel}: {f} is {da.get(f)}->{db.get(f)}, expected "
                                  f"{spec.get('baseline')}->{spec.get('after')}")
                    da[f] = db[f] = "<fixture-checked>"
                self.compare_docs(name, rel, da, db, okA, okB)
            elif base_name == "run-outcome.json":
                self.fixture_outcome(name, rel, pa, pb, okA, okB, entry)
            elif base_name == "run-manifest.json" or base_name in COMPLETION_NAMES:
                self.compare_json_file(name, rel, pa, pb, okA, okB)
            elif read(pa) != read(pb):
                self.fail(f"{name}: fixture: {rel} bytes differ")
            self.compared += 1

    def fixture_job_completion(self, name, rel, a, b, okA, okB, disappearing, grow):
        job = rel.split("/")[0]
        docs = []
        for tree_label, run, ok in ((self.lb, a, okA), (self.la, b, okB)):
            tree = self.base if run == a else self.after
            jc = json.loads(read(os.path.join(run, rel)))
            ups = self.upstream_dirs(tree, tree_label, run)
            for fld in ("files", "inputs"):
                for i, e in enumerate(jc.get(fld, [])):
                    t = (os.path.join(run, job, "output", e["path"]) if fld == "files"
                         else self.resolve_input(tree, tree_label, run, e["path"], ups))
                    if not os.path.isfile(t) or os.path.getsize(t) != e.get("bytes"):
                        self.fail(f"{name}: fixture: {rel}: {fld}[{i}] {e['path']} byte count does not match its file")
                    e["bytes"] = "<size-verified>"
                    if (rel, f"{fld}[{i}].sha256") in ok:
                        e["sha256"] = "<verified-per-tree>"
            docs.append(jc)
        da, db = docs

        def key_of(fld, path):
            if fld == "files":
                return (job, path.split("/")[0])
            segs = path.split("/")
            return (segs[0], segs[1]) if not path.startswith("/") and len(segs) >= 3 else None

        for fld in ("files", "inputs"):
            pa_ = {e["path"]: e for e in da.get(fld, [])}
            pb_ = {e["path"]: e for e in db.get(fld, [])}
            for p in sorted(set(pa_) - set(pb_)):
                if key_of(fld, p) not in disappearing:
                    self.fail(f"{name}: fixture: {rel}: {fld} entry {p} disappeared")
            for p in sorted(set(pb_) - set(pa_)):
                if key_of(fld, p) not in grow:
                    self.fail(f"{name}: fixture: {rel}: {fld} entry {p} exists only in the after tree")
            da[fld] = [e for e in da.get(fld, []) if e["path"] in pb_]
            db[fld] = [e for e in db.get(fld, []) if e["path"] in pa_]
        self.compare_docs(name, rel, da, db, set(), set())

    def fixture_outcome(self, name, rel, pa, pb, okA, okB, entry):
        da, db = json.loads(read(pa)), json.loads(read(pb))
        exp_c = entry.get("counters", {})
        fw = (self.fixture_expected.get("frameworkCounters") or {}).get("recordCounts", {})
        for doc in (da, db):
            for j in doc.get("jobs", []):
                if j.get("job") not in exp_c:
                    self.fail(f"{name}: fixture: {rel}: job {j.get('job')} has no expected counters")
        jobs_a = {j.get("job"): j for j in da.get("jobs", [])}
        jobs_b = {j.get("job"): j for j in db.get("jobs", [])}
        if sorted(jobs_a) != sorted(jobs_b):
            self.fail(f"{name}: fixture: {rel}: job lists differ")
        for job, groups in exp_c.items():
            ja, jb = jobs_a.get(job, {}), jobs_b.get(job, {})
            ca, cb = ja.get("counters", {}), jb.get("counters", {})
            for grp, cs in groups.items():
                for c, spec in cs.items():
                    va, vb = ca.get(grp, {}).get(c), cb.get(grp, {}).get(c)
                    if va != spec.get("baseline") or vb != spec.get("after"):
                        self.fail(f"{name}: fixture: {rel}: {job}/{grp}/{c} is {va}->{vb}, expected "
                                  f"{spec.get('baseline')}->{spec.get('after')}")
                    ca.get(grp, {}).pop(c, None)
                    cb.get(grp, {}).pop(c, None)
                for doc_c, side in ((ca, "baseline"), (cb, "after")):
                    for c in sorted(doc_c.get(grp, {})):
                        self.fail(f"{name}: fixture: {rel}: {job}/{grp}/{c} in the {side} tree is not in the expected file")
            for grp in set(ca) | set(cb):
                if "TaskCounter" in grp or "FileInputFormatCounter" in grp:
                    for c, spec in fw.get(job, {}).items():
                        if c in ca.get(grp, {}) or c in cb.get(grp, {}):
                            va, vb = ca.get(grp, {}).get(c), cb.get(grp, {}).get(c)
                            if va != spec.get("baseline") or vb != spec.get("after"):
                                self.fail(f"{name}: fixture: {rel}: {job}/{grp}/{c} is {va}->{vb}, expected "
                                          f"{spec.get('baseline')}->{spec.get('after')}")
                            ca.get(grp, {}).pop(c, None)
                            cb.get(grp, {}).pop(c, None)
                    for c in self.FIXTURE_MASKED_FRAMEWORK:
                        for doc_c in (ca, cb):
                            if c in doc_c.get(grp, {}):
                                doc_c[grp][c] = "<fixture-masked>"
                                self.fixture_masked.add(f"{grp.rsplit('.', 1)[-1]}/{c}")
        for f, spec in entry.get("outcomeScalars", {}).items():
            if da.get(f) != spec.get("baseline") or db.get(f) != spec.get("after"):
                self.fail(f"{name}: fixture: {rel}: {f} is {da.get(f)}->{db.get(f)}, expected "
                          f"{spec.get('baseline')}->{spec.get('after')}")
            da[f] = db[f] = "<fixture-checked>"
        for f, v in entry.get("unchangedOutcomeScalars", {}).items():
            if da.get(f) != v or db.get(f) != v:
                self.fail(f"{name}: fixture: {rel}: {f} is {da.get(f)}->{db.get(f)}, expected {v} in both")
        self.compare_docs(name, rel, da, db, okA, okB)

    def compare_run(self, name):
        a, b = self.run_dir(self.base, name), self.run_dir(self.after, name)
        self.current_byte_only = name in self.byte_runs
        if name in self.fixture_runs:
            if a is None or b is None:
                return
            if os.path.relpath(a, os.path.join(self.base, name)) != os.path.relpath(b, os.path.join(self.after, name)):
                self.fail(f"{name}: run directory names differ")
            okA = self.verify_tree(self.base, self.lb, name + "[base]", a)
            okB = self.verify_tree(self.after, self.la, name + "[after]", b)
            self.compare_fixture_run(name, a, b, okA, okB)
            return
        if a is None or b is None:
            return
        if os.path.relpath(a, os.path.join(self.base, name)) != os.path.relpath(b, os.path.join(self.after, name)):
            self.fail(f"{name}: run directory names differ")
        okA = self.verify_tree(self.base, self.lb, name + "[base]", a)
        okB = self.verify_tree(self.after, self.la, name + "[after]", b)
        fa = sorted(os.path.relpath(os.path.join(d, f), a) for d, _, fs in os.walk(a) for f in fs)
        fb = sorted(os.path.relpath(os.path.join(d, f), b) for d, _, fs in os.walk(b) for f in fs)
        if fa != fb:
            self.fail(f"{name}: file sets differ: only-baseline={sorted(set(fa) - set(fb))[:10]} "
                      f"only-after={sorted(set(fb) - set(fa))[:10]}")
        byte_only = name in self.byte_runs
        for rel in sorted(set(fa) & set(fb)):
            pa, pb = os.path.join(a, rel), os.path.join(b, rel)
            base_name = os.path.basename(rel)
            if base_name in ("run-manifest.json", "run-outcome.json") or (base_name in COMPLETION_NAMES and not byte_only) \
                    or (base_name == "job-completion.json" and not byte_only):
                self.compare_json_file(name, rel, pa, pb, okA, okB)
            elif base_name.endswith(".crc"):
                if byte_only and read(pa) != read(pb):
                    self.fail(f"{name}: {rel} bytes differ")
                # otherwise verified per tree against its own file (rule A)
            elif "/output/" in "/" + rel or base_name in COMPLETION_NAMES:
                if byte_only:
                    if read(pa) != read(pb):
                        self.fail(f"{name}: {rel} bytes differ")
                else:
                    self.compare_lines(name, rel, pa, pb)
            else:
                # 4G strict: an unclassified file is byte-compared, never skipped (17 §3)
                if read(pa) != read(pb):
                    self.fail(f"{name}: {rel} bytes differ (unclassified file)")
            self.compared += 1

    def run(self, runs):
        for r in runs:
            self.compare_run(r)
        if self.fixture_runs:
            for e in self.fixture_expected.get("runs", []):
                if e.get("runId") not in self.fixture_matched:
                    self.fail(f"fixture: REFUSED: expected entry {e.get('name')} ({e.get('runId')}) matched no tree")
            print("fixture masked framework counters=" + ",".join(sorted(self.fixture_masked)))
        print("label-run masked compressed counters=" + ",".join(sorted(self.compressed_masked)))
        print(f"compared files={self.compared}")
        print(f"verified upstream bindings={self.verified}")
        print("problems=" + str(len(self.problems)))
        for p in self.problems:
            print("  " + p)
        return 1 if self.problems else 0


def main(argv):
    for bad in ("--fixture-runs", "--fixture-expected", "--allowed-new-counters"):
        if bad in argv:
            print(f"refused: {bad} is not available in the 4G strict comparator")
            return 2
    return _main(argv)


def _main(argv):
    if len(argv) < 4:
        print(__doc__)
        return 2
    base, after, lb, la = argv[:4]
    opts = argv[4:]
    def opt(name, default=""):
        return opts[opts.index(name) + 1] if name in opts else default
    runs = [r for r in opt("--runs", ",".join(DEFAULT_RUNS)).split(",") if r]
    allowed = set()
    if "--allowed-new-counters" in opts:
        allowed = {l.strip() for l in open(opt("--allowed-new-counters")) if l.strip() and not l.startswith("#")}
    byte_runs = {r for r in opt("--byte-identical-runs", "openalex-r1,openalex-r2").split(",") if r}
    fixture_runs = [r for r in opt("--fixture-runs", "").split(",") if r]
    fixture_expected = None
    if fixture_runs:
        if "--fixture-expected" not in opts:
            print("usage: --fixture-runs needs --fixture-expected FILE")
            return 2
        fixture_expected = json.loads(read(opt("--fixture-expected")))
    c = Comparator(base, after, lb, la, allowed, byte_runs, "--key-diff" in opts, fixture_runs, fixture_expected)
    return c.run(runs)


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
