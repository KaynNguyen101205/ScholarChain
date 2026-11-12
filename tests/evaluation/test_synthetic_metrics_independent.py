#!/usr/bin/env python3
"""Independent metric recomputation for the er-evaluation-v1 runner, work order 5A-TE-EVAL item 2.

Owner: test-engineer. Python 3 standard library only. Run with:

    python3 -I -B -m unittest discover -s tests/evaluation -t tests/evaluation -v

Input: the runner's synthetic output, modules/entity-resolution/target/er-eval-synthetic-output.txt
(git-ignored, produced by `EvaluationCli synthetic`; read only, never modified). Override with the
environment variable ER_EVAL_SYNTHETIC_OUTPUT (an absolute path). If the file is absent the
tree tests are skipped; a file that is present but does not parse fails.

Only printed counts are used. Every metric is recomputed from them with the formulas of EV
section 4.1 and the UNCERTAIN treatment of EV section 3, written here from the policy text, not from
the runner's code:

  P   = n[SAME,acc] / (n[SAME,acc] + n[DIFF,acc])
  R   = n[SAME,acc] / n[SAME,*]
  F1  = 2PR/(P+R); N/A when P or R is N/A; 0 when both are 0
  coverage = (n[*,acc] + n[*,rej]) / n[*,*]; unresolved = n[*,unres]/n; conflict = n[*,conf]/n
  N/A on a zero denominator. UNCERTAIN rows are excluded from P and R and included in the rate
  denominators; the bounds re-read every UNCERTAIN row as SAME, then as DIFFERENT.
  Wilson 95% score interval with z = 1.96:
     centre = (p + z^2/2n) / (1 + z^2/n), half = z/(1 + z^2/n) * sqrt(p(1-p)/n + z^2/4n^2).

Rounding. The output does not state its rounding mode. Values are compared at two decimals of a
percentage, rounding half up on the exact value (rationals exactly, Wilson bounds with 50-digit
Decimal arithmetic). A value within 1e-9 of a rounding tie is reported as a tie.
"""

import hashlib
import os
import re
import sys
import unittest
from decimal import ROUND_HALF_UP, Decimal, getcontext
from fractions import Fraction

getcontext().prec = 50

ROOT = os.path.abspath(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", ".."))
DEFAULT_OUTPUT = os.path.join(ROOT, "modules", "entity-resolution", "target", "er-eval-synthetic-output.txt")
Z = Decimal("1.96")
OUTCOMES = ("accepted", "rejected", "unresolved", "conflict")
LABELS = ("SAME", "DIFFERENT", "UNCERTAIN")
PATHS = ("EXACT_ID", "DETERMINISTIC_BIBLIOGRAPHIC", "PROBABILISTIC", "LLM_ADJUDICATED", "(unassigned)")
ERROR_LIST_CAP = 10


class ParseError(Exception):
    pass


# ----------------------------------------------------------------------------------------------
# Parsing


def _cells(line):
    s = line.strip()
    if not (s.startswith("|") and s.endswith("|")):
        raise ParseError("not a table row: %r" % line)
    return [c.strip() for c in s[1:-1].split("|")]


def parse_sections(text):
    """Split into '#### ' sections; each holds its tables (header + rows) and its prose lines."""
    sections, cur = [], None
    lines = [ln for ln in text.splitlines() if not ln.startswith(("[info]", "[success]", "[warn]", "[error]"))]
    i = 0
    while i < len(lines):
        ln = lines[i]
        if ln.startswith("### Set ") or ln.startswith("### Pooled") or ln.startswith("## "):
            cur = None
            if ln.startswith("### Set "):
                sections.append({"title": ln[4:].strip(), "tables": [], "prose": []})
                cur = sections[-1]
        elif ln.startswith("#### "):
            sections.append({"title": ln[5:].strip(), "tables": [], "prose": []})
            cur = sections[-1]
        elif cur is not None and ln.startswith("|"):
            block = []
            while i < len(lines) and lines[i].startswith("|"):
                block.append(lines[i])
                i += 1
            header = _cells(block[0])
            if len(block) < 2 or not set(block[1].replace("|", "").strip()) <= set("-: "):
                raise ParseError("table without separator in %r" % cur["title"])
            rows = [_cells(r) for r in block[2:]]
            for r in rows:
                if len(r) != len(header):
                    raise ParseError("ragged row in %r: %r" % (cur["title"], r))
            cur["tables"].append({"header": header, "rows": rows})
            continue
        elif cur is not None and ln.strip():
            cur["prose"].append(ln.strip())
        i += 1
    return sections


def _int(s):
    if not re.fullmatch(r"\d+", s):
        raise ParseError("not a count: %r" % s)
    return int(s)


def _quad(s):
    parts = s.split("/")
    if len(parts) != 4:
        raise ParseError("not an a/r/u/c quad: %r" % s)
    return tuple(_int(p) for p in parts)


def find_table(section, first_header):
    found = [t for t in section["tables"] if t["header"][0] == first_header]
    if len(found) != 1:
        raise ParseError("%r: expected one table headed %r, found %d" % (section["title"], first_header, len(found)))
    return found[0]


def parse_confusion(section):
    t = find_table(section, "label \\ decision")
    if t["header"][1:] != list(OUTCOMES) + ["total"]:
        raise ParseError("confusion header %r" % t["header"])
    rows = {r[0]: [_int(c) for c in r[1:]] for r in t["rows"]}
    if list(rows) != list(LABELS) + ["total"]:
        raise ParseError("confusion rows %r" % list(rows))
    return rows


def parse_metric_table(section):
    t = find_table(section, "metric")
    out = {}
    for r in t["rows"]:
        name, value, numden, wilson = r
        out[name] = {"value": value, "numden": numden, "wilson": wilson}
    return out


def parse_path_table(section):
    found = [t for t in section["tables"] if t["header"][:2] == ["path", "n"]]
    if len(found) != 1:
        raise ParseError("%r: expected one per-path metric table, found %d" % (section["title"], len(found)))
    t = found[0]
    if len(t["header"]) != 11:
        raise ParseError("per-path header %r" % t["header"])
    rows = []
    for r in t["rows"]:
        rows.append(
            {
                "path": r[0],
                "n": _int(r[1]),
                "SAME": _quad(r[2]),
                "DIFFERENT": _quad(r[3]),
                "UNCERTAIN": _quad(r[4]),
                "metrics": dict(zip(("precision", "recall", "F1", "coverage", "unresolved", "conflict"), r[5:])),
            }
        )
    return rows


def parse_path_rules(section):
    found = [t for t in section["tables"] if t["header"][:2] == ["path", "outcomes a/r/u/c"]]
    if len(found) != 1:
        raise ParseError("%r: path rules table missing" % section["title"])
    return {r[0]: _quad(r[1]) for r in found[0]["rows"]}


def parse_idconflict(section):
    t = find_table(section, "id_conflict")
    return {r[0]: [_int(c) for c in r[1:]] for r in t["rows"]}, t["header"]


BOUNDS_RX = re.compile(
    r"UNCERTAIN as SAME gives P (\S+), R (\S+), F1 (\S+); UNCERTAIN as DIFFERENT gives P (\S+), R (\S+), F1 (\S+?)\.$"
)
RG1_RX = re.compile(r"R-G1 check: accepted pairs with id_conflict = Y: (\d+)\.")
RETURN_RX = re.compile(r"Return file: (\d+) rows;.*UNSTATED (\d+);")
ERRSUM_RX = re.compile(
    r"^(WORK|MENTION): FP (\d+), FN (\d+) \(rejected (\d+), conflict (\d+), unresolved (\d+)\), R-G1 (\d+)\."
)


def one_match(section, rx):
    ms = [m for m in (rx.search(p) for p in section["prose"]) if m]
    if len(ms) != 1:
        raise ParseError("%r: expected one line matching %s, found %d" % (section["title"], rx.pattern[:40], len(ms)))
    return ms[0]


def classify(sections):
    """Map the sections into a model keyed by role."""
    model = {"sets": {}, "pooled": {}, "grids": {}, "sweeps": {}, "errors": {}, "unknown": []}
    current_set = None
    for s in sections:
        t = s["title"]
        if t.startswith("Set `"):
            current_set = t[len("Set `"):].rstrip("`")
            model["sets"].setdefault(current_set, {})["returnline"] = one_match(s, RETURN_RX)
            continue
        m = re.fullmatch(r"(\S+) / (WORK|MENTION)( .*)?", t)
        g = re.fullmatch(r"(\S+) / (WORK|MENTION): grid \(T_L = (-?\d+)\)", t)
        w = re.fullmatch(r"(\S+) / (WORK|MENTION): T_L sweep \(A = (-?\d+), R = (-?\d+)\)", t)
        e = re.fullmatch(r"(\S+) / representative errors .*", t)
        if g:
            model["grids"][(g.group(1), g.group(2))] = find_table(s, "A")
        elif w:
            model["sweeps"][(w.group(1), w.group(2))] = find_table(s, "A")
        elif e:
            model["errors"][e.group(1)] = s
        elif m and m.group(1) == "pooled" and m.group(3) is None:
            model["pooled"][m.group(2)] = s
        elif m and m.group(3) and "cluster level" in m.group(3):
            model["sets"].setdefault(m.group(1), {})["CLUSTER"] = s
        elif m and m.group(3) and m.group(3).startswith(" ("):
            model["sets"].setdefault(m.group(1), {})[m.group(2)] = s
        else:
            model["unknown"].append(t)
    return model


# ----------------------------------------------------------------------------------------------
# Independent arithmetic


def frac(num, den):
    return None if den == 0 else Fraction(num, den)


def pct_str(value):
    """value: Fraction or Decimal in [0, 1], or None. Half-up at two decimals of a percentage."""
    if value is None:
        return "N/A", False
    d = Decimal(value.numerator) / Decimal(value.denominator) if isinstance(value, Fraction) else value
    scaled = d * 10000
    tie = abs((scaled - scaled.to_integral_value(rounding="ROUND_FLOOR")) - Decimal("0.5")) < Decimal("1e-9")
    q = (d * 100).quantize(Decimal("0.01"), rounding=ROUND_HALF_UP)
    return "%s%%" % q, tie


def wilson(num, den):
    if den == 0:
        return None
    n = Decimal(den)
    p = Decimal(num) / n
    z2 = Z * Z
    denom = 1 + z2 / n
    centre = (p + z2 / (2 * n)) / denom
    half = (Z / denom) * (p * (1 - p) / n + z2 / (4 * n * n)).sqrt()
    return max(Decimal(0), centre - half), min(Decimal(1), centre + half)


def metrics_from(conf, uncertain_as=None):
    """conf: {label: [acc, rej, unres, conf, total]}. Returns dict of (num, den) or None and value."""
    same = list(conf["SAME"])
    diff = list(conf["DIFFERENT"])
    unc = conf["UNCERTAIN"]
    if uncertain_as == "SAME":
        same = [a + b for a, b in zip(same, unc)]
    elif uncertain_as == "DIFFERENT":
        diff = [a + b for a, b in zip(diff, unc)]
    tp, fp = same[0], diff[0]
    s_total = same[4]
    total = sum(conf[lab][4] for lab in LABELS)
    acc = sum(conf[lab][0] for lab in LABELS)
    rej = sum(conf[lab][1] for lab in LABELS)
    unres = sum(conf[lab][2] for lab in LABELS)
    cnf = sum(conf[lab][3] for lab in LABELS)
    p = frac(tp, tp + fp)
    r = frac(tp, s_total)
    if p is None or r is None:
        f1, f1nd = None, None
    elif p + r == 0:
        f1, f1nd = Fraction(0), (0, tp + fp + s_total)
    else:
        f1 = 2 * p * r / (p + r)
        f1nd = (2 * tp, tp + fp + s_total)
    return {
        "precision": (p, (tp, tp + fp)),
        "recall": (r, (tp, s_total)),
        "F1": (f1, f1nd),
        "coverage": (frac(acc + rej, total), (acc + rej, total)),
        "unresolved rate": (frac(unres, total), (unres, total)),
        "conflict rate": (frac(cnf, total), (cnf, total)),
    }


# ----------------------------------------------------------------------------------------------
# Checks. Each appends (where, what, printed, recomputed) to a findings list.


class Checker:
    def __init__(self):
        self.findings = []
        self.ties = []
        self.compared = 0

    def eq(self, where, what, printed, recomputed):
        self.compared += 1
        if printed != recomputed:
            self.findings.append((where, what, printed, recomputed))

    def pct(self, where, what, printed, value):
        s, tie = pct_str(value)
        if tie:
            self.ties.append((where, what))
        self.eq(where, what, printed, s)

    def confusion_totals(self, where, conf):
        for lab in LABELS + ("total",):
            self.eq(where, "row %s total" % lab, conf[lab][4], sum(conf[lab][:4]))
        for j, col in enumerate(OUTCOMES + ("total",)):
            self.eq(where, "column %s total" % col, conf["total"][j], sum(conf[lab][j] for lab in LABELS))

    def metric_table(self, where, conf, printed, wilson_rows):
        rec = metrics_from(conf)
        for name in ("precision", "recall", "F1", "coverage", "unresolved rate", "conflict rate"):
            if name not in printed:
                self.findings.append((where, name, "missing", "row expected (EV 4.1)"))
                continue
            value, nd = rec[name]
            self.pct(where, name + " value", printed[name]["value"], value)
            nd_str = "N/A" if nd is None else "%d/%d" % nd
            self.eq(where, name + " num/den", printed[name]["numden"], nd_str)
            w = printed[name]["wilson"]
            if name in wilson_rows:
                bounds = wilson(*nd) if nd is not None else None
                if bounds is None:
                    self.eq(where, name + " Wilson", w, "N/A")
                else:
                    lo, tie_lo = pct_str(bounds[0])
                    hi, tie_hi = pct_str(bounds[1])
                    if tie_lo or tie_hi:
                        self.ties.append((where, name + " Wilson"))
                    self.eq(where, name + " Wilson", w, "[%s, %s]" % (lo, hi))
            elif name == "F1":
                self.eq(where, "F1 Wilson (none expected)", w, "")
        return rec

    def bounds(self, where, conf, m):
        got = list(m.groups())
        exp = []
        for as_ in ("SAME", "DIFFERENT"):
            rec = metrics_from(conf, as_)
            exp += [pct_str(rec[k][0])[0] for k in ("precision", "recall", "F1")]
        for name, g, e in zip(("asSAME P", "asSAME R", "asSAME F1", "asDIFF P", "asDIFF R", "asDIFF F1"), got, exp):
            self.eq(where, "bound " + name, g, e)

    def path_tables(self, where, conf, rows, rules, kind):
        if [r["path"].split(" (")[0] for r in rows[:-1]] != list(PATHS):
            self.findings.append((where, "path rows", [r["path"] for r in rows[:-1]], list(PATHS)))
        if rows[-1]["path"] != "**sum = %s**" % kind:
            self.findings.append((where, "sum row", rows[-1]["path"], "**sum = %s**" % kind))
        summed = {lab: [0, 0, 0, 0] for lab in LABELS}
        for r in rows[:-1]:
            name = r["path"].split(" (")[0]
            pconf = {lab: list(r[lab]) + [sum(r[lab])] for lab in LABELS}
            self.eq(where, name + " n", r["n"], sum(pconf[lab][4] for lab in LABELS))
            rec = metrics_from(pconf)
            for key, mkey in (("precision", "precision"), ("recall", "recall"), ("F1", "F1"),
                              ("coverage", "coverage"), ("unresolved", "unresolved rate"),
                              ("conflict", "conflict rate")):
                self.pct(where, name + " " + key, r["metrics"][key], rec[mkey][0])
            if name in rules:
                outcomes = tuple(sum(r[lab][j] for lab in LABELS) for j in range(4))
                self.eq(where, name + " rules-table outcomes", rules[name], outcomes)
            else:
                self.findings.append((where, name + " rules-table row", "missing", "present"))
            for lab in LABELS:
                summed[lab] = [a + b for a, b in zip(summed[lab], r[lab])]
        for lab in LABELS:
            self.eq(where, "paths sum %s vs kind table" % lab, tuple(summed[lab]), tuple(conf[lab][:4]))
            self.eq(where, "sum row %s vs kind table" % lab, rows[-1][lab], tuple(conf[lab][:4]))
        self.eq(where, "sum row n", rows[-1]["n"], conf["total"][4])
        rec = metrics_from(conf)
        for key, mkey in (("precision", "precision"), ("recall", "recall"), ("F1", "F1"),
                          ("coverage", "coverage"), ("unresolved", "unresolved rate"), ("conflict", "conflict rate")):
            self.pct(where, "sum row " + key, rows[-1]["metrics"][key], rec[mkey][0])

    def idconflict(self, where, conf, table, header, rg1):
        if header[:6] != ["id_conflict", "n"] + list(OUTCOMES):
            self.findings.append((where, "id_conflict header", header[:6], ["id_conflict", "n"] + list(OUTCOMES)))
            return
        self.eq(where, "id_conflict rows", sorted(table), sorted(["Y", "N", "UNSTATED"]))
        for k, v in table.items():
            self.eq(where, "id_conflict %s n = a+r+u+c" % k, v[0], sum(v[1:5]))
        self.eq(where, "id_conflict n sum vs kind total", sum(v[0] for v in table.values()), conf["total"][4])
        for j, col in enumerate(OUTCOMES):
            self.eq(where, "id_conflict %s column vs kind" % col, sum(v[1 + j] for v in table.values()), conf["total"][j])
        self.eq(where, "R-G1 count vs Y accepted", int(rg1.group(1)), table.get("Y", [0, 0])[1])

    def errors(self, where, kind, conf, paths, rg1_count, summary, table_rows):
        fp, fn, fn_r, fn_c, fn_u, rg1 = (int(x) for x in summary.groups()[1:])
        self.eq(where, kind + " FP vs n[DIFFERENT,accepted]", fp, conf["DIFFERENT"][0])
        self.eq(where, kind + " FN vs SAME not accepted", fn, conf["SAME"][4] - conf["SAME"][0])
        self.eq(where, kind + " FN parts vs SAME row", (fn_r, fn_c, fn_u),
                (conf["SAME"][1], conf["SAME"][3], conf["SAME"][2]))
        self.eq(where, kind + " R-G1 vs id_conflict", rg1, rg1_count)
        letter = kind[0]
        groups = {"FP": [], "FN": [], "RG1": []}
        for r in table_rows:
            m = re.fullmatch(r"\S+ (FP|FN|RG1)-([WM])-(\d+)", r[0])
            if not m:
                self.findings.append((where, "error ordinal", r[0], "<set> FP|FN|RG1-W|M-nn"))
                continue
            if m.group(2) != letter:
                continue
            self.eq(where, r[0] + " kind", r[1], kind)
            groups[m.group(1)].append(r)
        self.eq(where, kind + " FP rows listed", len(groups["FP"]), min(fp, ERROR_LIST_CAP))
        self.eq(where, kind + " FN rows listed", len(groups["FN"]), min(fn, ERROR_LIST_CAP))
        self.eq(where, kind + " R-G1 rows listed (all)", len(groups["RG1"]), rg1)
        for r in groups["FP"] + groups["RG1"]:
            self.eq(where, r[0] + " outcome", r[3], "accepted")
        # Each listed error must be backed by a cell of its path's table; when the list is complete
        # it must account for the cells exactly.
        cells = {}
        for cls, lab in (("FP", "DIFFERENT"), ("FN", "SAME")):
            for r in groups[cls]:
                key = (cls, r[2], r[3])
                cells[key] = cells.get(key, 0) + 1
        prow = {p["path"].split(" (")[0]: p for p in paths[:-1]}
        for (cls, path, outcome), count in sorted(cells.items()):
            lab = "DIFFERENT" if cls == "FP" else "SAME"
            if path not in prow or outcome not in OUTCOMES:
                self.findings.append((where, "%s row path/outcome" % cls, (path, outcome), "known path and outcome"))
                continue
            avail = prow[path][lab][OUTCOMES.index(outcome)]
            if count > avail:
                self.findings.append((where, "%s %s %s rows" % (cls, path, outcome), count, "<= %d (path cell)" % avail))
        if fp <= ERROR_LIST_CAP:
            exp = sum(prow[p]["DIFFERENT"][0] for p in prow)
            self.eq(where, kind + " FP rows vs path cells", len(groups["FP"]), exp)
        if fn <= ERROR_LIST_CAP:
            for p in prow:
                for j, outcome in enumerate(OUTCOMES[1:], 1):
                    self.eq(where, "%s FN %s %s rows vs path cell" % (kind, p, outcome),
                            cells.get(("FN", p, outcome), 0), prow[p]["SAME"][j])

    def grid_row(self, where, conf, row, header):
        """Recover counts from a percentage-only grid row and check internal consistency."""
        idx = {h: i for i, h in enumerate(header)}
        n = conf["total"][4]
        s_total = conf["SAME"][4]

        def count_of(col, den):
            txt = row[idx[col]]
            if txt == "N/A" or den == 0:
                return None if txt == "N/A" else -1
            cands = [k for k in range(den + 1) if pct_str(Fraction(k, den))[0] == txt]
            if len(cands) != 1:
                self.findings.append((where, "%s %r not k/%d for a unique k" % (col, txt, den), txt, cands))
                return -1
            return cands[0]

        cov, unr, cnf = (count_of(c, n) for c in ("coverage", "unresolved", "conflict"))
        if -1 in (cov, unr, cnf) or None in (cov, unr, cnf):
            return
        self.eq(where, "coverage+unresolved+conflict = n", cov + unr + cnf, n)
        tp = count_of("recall", s_total)
        if tp in (-1, None):
            return
        ptxt = row[idx["precision"]]
        if ptxt == "N/A":
            fps = [0] if tp == 0 else []
        else:
            fps = [f for f in range(0, cov + 1) if tp + f > 0 and pct_str(Fraction(tp, tp + f))[0] == ptxt]
        if not fps:
            self.findings.append((where, "precision %r: no FP count fits" % ptxt, ptxt, "k/(k+FP)"))
            return
        f1_ok = any(self._f1_text(tp, f, s_total) == row[idx["F1"]] for f in fps)
        self.eq(where, "F1 consistent with recovered P and R", f1_ok, True)

    @staticmethod
    def _f1_text(tp, fp, s_total):
        p = frac(tp, tp + fp)
        r = frac(tp, s_total)
        if p is None or r is None:
            return "N/A"
        if p + r == 0:
            return pct_str(Fraction(0))[0]
        return pct_str(2 * p * r / (p + r))[0]


def check_all(text):
    """Return (checker, model). Raises ParseError when the text does not have the expected shape."""
    model = classify(parse_sections(text))
    if not model["sets"]:
        raise ParseError("no evaluation set sections")
    c = Checker()
    pooled_sum = {}
    for set_name, parts in sorted(model["sets"].items()):
        for need in ("returnline", "WORK", "MENTION", "CLUSTER"):
            if need not in parts:
                raise ParseError("set %s: %s section missing" % (set_name, need))
        confs, unstated = {}, 0
        for kind in ("WORK", "MENTION"):
            sec = parts[kind]
            where = "%s/%s" % (set_name, kind)
            conf = parse_confusion(sec)
            confs[kind] = conf
            c.confusion_totals(where, conf)
            wil = ("precision", "recall", "coverage", "unresolved rate", "conflict rate")
            c.metric_table(where, conf, parse_metric_table(sec), wil)
            c.bounds(where, conf, one_match(sec, BOUNDS_RX))
            paths = parse_path_table(sec)
            c.path_tables(where, conf, paths, parse_path_rules(sec), kind)
            idc, header = parse_idconflict(sec)
            rg1 = one_match(sec, RG1_RX)
            c.idconflict(where, conf, idc, header, rg1)
            unstated += idc.get("UNSTATED", [0])[0]
            err = model["errors"].get(set_name)
            if err is None:
                raise ParseError("set %s: representative errors section missing" % set_name)
            summaries = [m for m in (ERRSUM_RX.match(p) for p in err["prose"]) if m and m.group(1) == kind]
            if len(summaries) != 1:
                raise ParseError("set %s: %s error summary line missing" % (set_name, kind))
            rows = [r for t in err["tables"] if t["header"][0] == "ordinal" for r in t["rows"]]
            c.errors(where + " errors", kind, conf, paths, idc.get("Y", [0, 0])[1], summaries[0], rows)
            for lab in LABELS + ("total",):
                pooled_sum.setdefault(kind, {}).setdefault(lab, [0] * 5)
                pooled_sum[kind][lab] = [a + b for a, b in zip(pooled_sum[kind][lab], conf[lab])]
            for key in ((set_name, kind),):
                c.eq(where, "grid present", key in model["grids"], True)
                c.eq(where, "T_L sweep present", key in model["sweeps"], True)
                headline = metrics_from(conf)
                exp = [pct_str(headline[k][0])[0] for k in ("precision", "recall", "F1", "coverage",
                                                            "unresolved rate", "conflict rate")]
                for label, table in (("grid", model["grids"].get(key)), ("sweep", model["sweeps"].get(key))):
                    if table is None:
                        continue
                    frozen = [r for r in table["rows"] if "(frozen)" in r[0]]
                    c.eq(where, label + " frozen rows", len(frozen), 1)
                    if frozen:
                        c.eq(where, label + " frozen cell vs headline", frozen[0][3:9], exp)
                    for r in table["rows"]:
                        c.grid_row("%s %s A=%s R=%s T_L=%s" % (where, label, r[0], r[1], r[2]), conf, r, table["header"])
        m = parts["returnline"]
        c.eq(set_name, "return-file rows vs WORK+MENTION totals", int(m.group(1)),
             confs["WORK"]["total"][4] + confs["MENTION"]["total"][4])
        c.eq(set_name, "return-file UNSTATED vs id_conflict tables", int(m.group(2)), unstated)
        cl = parts["CLUSTER"]
        where = "%s/MENTION cluster" % set_name
        cconf = parse_confusion(cl)
        c.confusion_totals(where, cconf)
        c.metric_table(where, cconf, parse_metric_table(cl),
                       ("precision", "recall", "coverage", "unresolved rate", "conflict rate"))
        for lab in LABELS:
            c.eq(where, "cluster %s row total vs pair level" % lab, cconf[lab][4], confs["MENTION"][lab][4])
    for kind in ("WORK", "MENTION"):
        if kind not in model["pooled"]:
            raise ParseError("pooled %s missing" % kind)
        sec = model["pooled"][kind]
        conf = parse_confusion(sec)
        where = "pooled/%s" % kind
        c.confusion_totals(where, conf)
        for lab in LABELS + ("total",):
            c.eq(where, "pooled %s row vs sum of sets" % lab, conf[lab], pooled_sum[kind][lab])
        c.metric_table(where, conf, parse_metric_table(sec),
                       ("precision", "recall", "coverage", "unresolved rate", "conflict rate"))
    return c, model


def load_output():
    path = os.environ.get("ER_EVAL_SYNTHETIC_OUTPUT", DEFAULT_OUTPUT)
    if not os.path.isfile(path):
        return path, None
    with open(path, "r", encoding="utf-8") as fh:
        return path, fh.read()


# ----------------------------------------------------------------------------------------------


class SyntheticOutput(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.path, cls.text = load_output()

    def setUp(self):
        if self.text is None:
            self.skipTest("synthetic output not present at %s" % self.path)

    def test_recomputation_matches(self):
        c, model = check_all(self.text)
        sys.stderr.write("\n[EV] input %s sha256 %s\n" % (self.path, hashlib.sha256(self.text.encode("utf-8")).hexdigest()))
        sys.stderr.write("[EV] sets %s; comparisons %d; mismatches %d; rounding ties %d\n"
                         % (sorted(model["sets"]), c.compared, len(c.findings), len(c.ties)))
        if model["unknown"]:
            sys.stderr.write("[EV] unrecognised sections (not checked): %r\n" % model["unknown"])
        for f in c.findings:
            sys.stderr.write("[EV] MISMATCH %s | %s | printed %r | recomputed %r\n" % f)
        for t in c.ties:
            sys.stderr.write("[EV] tie %s | %s\n" % t)
        self.assertEqual(c.findings, [], "independent recomputation disagrees with the printed report")

    def test_print_recomputed_headlines(self):
        model = classify(parse_sections(self.text))
        for set_name, parts in sorted(model["sets"].items()):
            for key in ("WORK", "MENTION", "CLUSTER"):
                conf = parse_confusion(parts[key])
                rec = metrics_from(conf)
                cells = []
                for name in ("precision", "recall", "F1", "coverage", "unresolved rate", "conflict rate"):
                    v, nd = rec[name]
                    w = wilson(*nd) if nd and name != "F1" else None
                    cells.append("%s %s %s%s" % (name, pct_str(v)[0], "N/A" if nd is None else "%d/%d" % nd,
                                                 "" if w is None else " [%s, %s]" % (pct_str(w[0])[0], pct_str(w[1])[0])))
                sys.stderr.write("[EV] %s/%s: %s\n" % (set_name, key, "; ".join(cells)))


class RecomputationBites(unittest.TestCase):
    """Mutate the printed text in memory and require the checker to object. Uses the real output
    when present; each mutation must change exactly one printed value."""

    @classmethod
    def setUpClass(cls):
        cls.path, cls.text = load_output()

    def setUp(self):
        if self.text is None:
            self.skipTest("synthetic output not present at %s" % self.path)

    def _mutated(self, old, new, nth=0):
        idx = -1
        for _ in range(nth + 1):
            idx = self.text.index(old, idx + 1)
        return self.text[:idx] + new + self.text[idx + len(old):]

    def _assert_detected(self, text, needle):
        c, _ = check_all(text)
        self.assertTrue(c.findings, "mutation not detected")
        self.assertTrue(any(needle in f[1] or needle in f[0] for f in c.findings),
                        "mutation detected but not where expected: %r" % c.findings[:5])

    def test_baseline_is_clean(self):
        c, _ = check_all(self.text)
        self.assertEqual(c.findings, [])

    def test_confusion_cell(self):
        # WORK SAME accepted 3 -> 4 (row total kept, so the row sum breaks).
        self._assert_detected(self._mutated("| SAME | 3 | 1 | 1 | 1 | 6 |", "| SAME | 4 | 1 | 1 | 1 | 6 |"), "row SAME total")

    def test_precision_value(self):
        self._assert_detected(self._mutated("| precision | 75.00% | 3/4 |", "| precision | 75.01% | 3/4 |"), "precision value")

    def test_wilson_bound(self):
        self._assert_detected(self._mutated("[18.76%, 81.24%]", "[18.76%, 81.25%]"), "recall Wilson")

    def test_conflict_rate_numden(self):
        self._assert_detected(self._mutated("| conflict rate | 7.14% | 1/14 |", "| conflict rate | 7.14% | 1/13 |"), "conflict rate num/den")

    def test_path_cell(self):
        self._assert_detected(self._mutated("| DETERMINISTIC_BIBLIOGRAPHIC | 1 | 1/0/0/0 | 0/0/0/0 | 0/0/0/0 |",
                                            "| DETERMINISTIC_BIBLIOGRAPHIC | 1 | 0/1/0/0 | 0/0/0/0 | 0/0/0/0 |"),
                              "paths sum SAME")

    def test_bound_line(self):
        self._assert_detected(self._mutated("UNCERTAIN as SAME gives P 80.00%", "UNCERTAIN as SAME gives P 75.00%"), "bound asSAME P")

    def test_error_summary(self):
        self._assert_detected(self._mutated("WORK: FP 1, FN 3", "WORK: FP 2, FN 3"), "FP vs n[DIFFERENT,accepted]")

    def test_grid_frozen_cell(self):
        old = "| 38 (frozen) | -9 | 9 | 75.00% | 50.00% | 60.00% | 64.29% |"
        self._assert_detected(self._mutated(old, "| 38 (frozen) | -9 | 9 | 75.00% | 50.00% | 60.00% | 57.14% |"), "frozen cell")

    def test_grid_row_internal(self):
        old = "| 51 | -21 | 9 | 66.67% | 33.33% | 44.44% | 35.71% | 57.14% | 7.14% |"
        self._assert_detected(self._mutated(old, "| 51 | -21 | 9 | 66.67% | 33.33% | 44.44% | 35.71% | 50.00% | 7.14% |"),
                              "coverage+unresolved+conflict")

    def test_cluster_row_total(self):
        old = "| DIFFERENT | 1 | 3 | 0 | 1 | 5 |"
        self._assert_detected(self._mutated(old, "| DIFFERENT | 1 | 4 | 0 | 1 | 6 |"), "cluster")

    def test_rg1_line(self):
        self._assert_detected(self._mutated("accepted pairs with id_conflict = Y: 1.", "accepted pairs with id_conflict = Y: 0."), "R-G1")

    def test_missing_metric_row_is_a_finding(self):
        text = self._mutated("| conflict rate | 7.14% | 1/14 | [1.27%, 31.47%] |\n", "")
        c, _ = check_all(text)
        self.assertTrue(any(f[1] == "conflict rate" and f[2] == "missing" for f in c.findings))

    def test_unparseable_is_an_error(self):
        with self.assertRaises(ParseError):
            check_all(self._mutated("| SAME | 3 | 1 | 1 | 1 | 6 |", "| SAME | 3 | 1 | 1 | 6 |"))


class FormulaSanity(unittest.TestCase):
    """The independent formulas against hand-worked values (no runner input)."""

    def test_wilson_hand_value(self):
        lo, hi = wilson(3, 4)
        # p = .75, n = 4: centre 1.2302/1.9604, half (1.96/1.9604)*sqrt(0.1069)
        self.assertAlmostEqual(float(lo), 0.300636, places=5)
        self.assertAlmostEqual(float(hi), 0.954416, places=5)

    def test_wilson_edges(self):
        lo, hi = wilson(0, 5)
        self.assertEqual(lo, 0)
        self.assertLess(hi, 1)
        lo, hi = wilson(5, 5)
        self.assertGreater(lo, 0)
        self.assertEqual(pct_str(hi)[0], "100.00%")
        self.assertIsNone(wilson(0, 0))

    def test_f1_rules(self):
        z = {"SAME": [0, 2, 0, 0, 2], "DIFFERENT": [1, 0, 0, 0, 1], "UNCERTAIN": [0, 0, 0, 0, 0]}
        self.assertEqual(metrics_from(z)["F1"][0], Fraction(0))
        na = {"SAME": [0, 2, 0, 0, 2], "DIFFERENT": [0, 1, 0, 0, 1], "UNCERTAIN": [0, 0, 0, 0, 0]}
        self.assertIsNone(metrics_from(na)["precision"][0])
        self.assertIsNone(metrics_from(na)["F1"][0])

    def test_half_up(self):
        self.assertEqual(pct_str(Fraction(1, 20000))[0], "0.01%")  # 0.005% is a tie; half up
        self.assertTrue(pct_str(Fraction(1, 20000))[1])
        self.assertEqual(pct_str(Fraction(1, 8000))[0], "0.01%")  # 0.0125% rounds down
        self.assertFalse(pct_str(Fraction(1, 8000))[1])
        self.assertEqual(pct_str(Fraction(2, 3))[0], "66.67%")


if __name__ == "__main__":
    unittest.main()
