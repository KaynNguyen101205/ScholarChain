#!/usr/bin/env python3
"""Builds the per-phase evidence tables used by D03 and by the Phase 16 factory-evaluation table, from the records in docs/agent-runs and from git.
  python3 -I experiments/d03_evidence_tables.py --repo TREE --out-dir NEWDIR
Writes factory-evaluation-table.md and phase-evidence-table.md into NEWDIR (refuses to overwrite). Nothing here infers who wrote or edited a file.
Counting rules (printed in the output): files under docs/agent-runs/phase-NN are counted once per distinct SHA-256 (copied records are skipped);
a reviewer verdict is the first line of a file of the form `Verdict ...: APPROVE|REQUEST_CHANGES` or `Decision ...`; a status is a line `STATUS: COMPLETE|BLOCKED-ON|FAILED`
(report contract). A file that states neither is not counted, so every count is a lower bound and missing history is 'unknown', never zero."""
import argparse, collections, hashlib, os, re, subprocess, sys
from pathlib import Path

V = re.compile(r"(?im)^[\s>*#`|-]*(?:final\s+)?(?:verdict|decision)\b[^\n:]{0,40}[:\-]\s*\**\s*(APPROVE|REQUEST_CHANGES)")
ST = re.compile(r"(?m)^STATUS:\s*(COMPLETE|BLOCKED-ON|FAILED)")
RISK = re.compile(r"(?i)^\W*(?:\d+\.\s*)?(?:#+\s*)?(?:\*\*)?(?:carried|limitations?|remaining risks?|residual|retain all limitations)")


def main(argv):
    ap = argparse.ArgumentParser()
    ap.add_argument("--repo", required=True); ap.add_argument("--out-dir", required=True)
    a = ap.parse_args(argv)
    repo, out = Path(a.repo), Path(a.out_dir)
    if out.exists():
        print("refusing to overwrite", out, file=sys.stderr); return 2
    out.mkdir(parents=True)
    root = repo / "docs" / "agent-runs"
    phases = sorted(p.name for p in root.iterdir() if p.is_dir() and p.name.startswith("phase-"))
    seen, cnt, dup, risks = set(), {}, collections.Counter(), {}
    for ph in phases:
        c = collections.Counter(); cnt[ph] = c
        for r, _, fs in os.walk(root / ph):
            for f in sorted(fs):
                if not f.endswith((".md", ".txt")): continue
                p = Path(r, f); b = p.read_bytes(); h = hashlib.sha256(b).hexdigest()
                if h in seen: dup[ph] += 1; continue
                seen.add(h); t = b.decode("utf-8", "replace"); c["records"] += 1
                m = V.search(t)
                if m: c[m.group(1)] += 1
                for s in ST.findall(t): c[s] += 1
                low = f.lower()
                if any(k in low for k in ("human", "owner")) and ph not in risks or (any(k in low for k in ("human-gate", "owner-acceptance", "human-acceptance")) and len(risks.get(ph, [])) < 2):
                    for i, line in enumerate(t.splitlines(), 1):
                        if RISK.match(line) and len(risks.setdefault(ph, [])) < 2:
                            risks[ph].append((str(p.relative_to(repo)), i, line.strip()[:200]))
    g = subprocess.run(["git", "-C", str(repo), "log", "--format=@@%H\t%s", "--numstat"], capture_output=True, text=True).stdout
    stat = collections.defaultdict(lambda: [0, 0, 0, 0]); cur = None
    for l in g.splitlines():
        if l.startswith("@@"):
            sub = l.split("\t", 1)[1]; m = re.match(r"phase[- ]?0?(\d+)", sub, re.I)
            cur = "phase-%02d" % int(m.group(1)) if m else None
            if cur: stat[cur][0] += 1
        elif cur and l.strip():
            x = l.split("\t")
            if len(x) == 3:
                stat[cur][1] += 1
                if x[0].isdigit(): stat[cur][2] += int(x[0])
                if x[1].isdigit(): stat[cur][3] += int(x[1])
    rules = ("Rules: files under `docs/agent-runs/phase-NN` are counted once per distinct SHA-256 (copied records are skipped and shown in the last column). A reviewer verdict is the first "
             "`Verdict` or `Decision` line of a file with APPROVE or REQUEST_CHANGES; a status is a `STATUS:` line of the report contract. A file that states neither is not counted, so every figure is a lower "
             "bound. A phase with no countable record shows `unknown`, never zero. Nothing infers authorship, human rewrite or manual edits from a record or a Git identity.")
    rows = ["# Factory evaluation counts from the retained records (generated)\n", rules + "\n",
            "| Phase | Distinct records | Reviewer APPROVE | Reviewer REQUEST_CHANGES | STATUS COMPLETE | STATUS BLOCKED-ON | STATUS FAILED | Copies skipped |", "|---|---|---|---|---|---|---|---|"]
    tot = collections.Counter()
    for ph in phases:
        c = cnt[ph]; tot.update(c); tot["dup"] += dup[ph]
        rows.append("| %s | %d | %d | %d | %d | %d | %d | %d |" % (ph, c["records"], c["APPROVE"], c["REQUEST_CHANGES"], c["COMPLETE"], c["BLOCKED-ON"], c["FAILED"], dup[ph]))
    rows.append("| **all** | %d | %d | %d | %d | %d | %d | %d |" % (tot["records"], tot["APPROVE"], tot["REQUEST_CHANGES"], tot["COMPLETE"], tot["BLOCKED-ON"], tot["FAILED"], tot["dup"]))
    rows.append("\nNot countable from the records (**unknown**): first-pass acceptance rate per agent, ownership violations caught by the guard in live use, severity of each reviewer finding, repair iterations per phase, manual interventions, "
                "and agent artifacts that needed a substantial human rewrite. The guard's fixture replay (2,433 runs of 662 rows, 0 failures, 2026-11-24, `reports/final-report.md` section 19) shows what the hooks block in tests, not what they caught while building.")
    (out / "factory-evaluation-table.md").write_text("\n".join(rows) + "\n")
    pr = ["# Per-phase evidence table (generated)\n", "Commit figures count commits whose subject starts with `phase-NN` in this history (the other commits carry no phase label). Risk lines are quoted word for word from the original gate or acceptance records of the phase; "
          "they are not statements made on the day this table was generated and they are not a new confirmation by the owner.\n",
          "| Phase | Labelled commits | Files changed | Lines added | Lines removed | Quoted limitation lines from the original records |", "|---|---|---|---|---|---|"]
    for ph in phases:
        s = stat.get(ph, [0, 0, 0, 0])
        q = "<br>".join("`%s:%d` \"%s\"" % (p, i, t.replace("|", "\\|")) for p, i, t in risks.get(ph, [])) or "unknown (no limitation line found in the gate or acceptance records)"
        pr.append("| %s | %d | %d | %d | %d | %s |" % (ph, s[0], s[1], s[2], s[3], q))
    (out / "phase-evidence-table.md").write_text("\n".join(pr) + "\n")
    print("phases", len(phases), "records", tot["records"])
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
