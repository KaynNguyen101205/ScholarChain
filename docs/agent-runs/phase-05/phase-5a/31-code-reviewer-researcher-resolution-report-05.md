# Record 31: code-reviewer confirmation re-review 5A-CR-1e on `researcher-resolution-v1`

Stored by the orchestrator. Reviewed file sha256 `19c1d30f8f1d84b700f74c1664b07849158a8e386df145fe47f42bd8f5a4407a` (orchestrator-verified, record 30), 410 lines.

**Verdict: REQUEST_CHANGES.** Record-28 Finding 1 **closed**; the owner's same-kind sweep (T-1, T-7, T-9 cross-output, T-10) is **in scope and correct** except one clause. Two LOW findings (both pre-date this repair; text-only fixes) and two NITs. Repair order `32`.

## Confirmation summary

- Inputs (C), (D), (E) all fail T-9 as required; (E) fails under every rung.
- Correct cases pass: X1 :337/:339 (E6.1-A rung 2; E6.1-B + E7-A rung 3; E6.1-B + E7-B rung 4 UNRESOLVED); X8 :366 (rung 2, Q = o81, group via o81/o82); X8 contrast :368 (E6.1-A all CONFLICT, T-9 vacuous; E6.1-B + E7-A two rung-3 researchers, `openAlexAuthorIdsMerged` null; E7-B rung 4); §2 :52 (E5-B rung 1, Q = d1 only).
- Sweep consistent with §4.4 :96, §4.5 :104-108, §6.1 :181-189, §6.3 :202, §7.5 :270-271 and each other; T-1's `blockingChecks` matches §0 :26 and §4.3 :80 (C-5 under E6.2-B excluded); T-10 reverse matches §6.3.
- Options still options (:131-153, :161); OC-1..OC-3 open (:401-406); DRAFT (:7); X-9 refuses (:394).

## Findings

**1. LOW (blocking: non-reproducible). Per-mention UNCOVERED reason not derivable from permitted inputs.** :256 (T-1 "reasons equal the full recomputed reason set"), with §6.1 :189, §6.3 :206, §7.3 :237, §2 :45. §2 reads only published candidates and aggregate J06 counters, which count each subject once by kind, not by mention or source (JOBS.md:1248, :1291); withheld and staged rows are forbidden; the only per-mention source for OVER_CAP is J06b `overflow` (exposed by `openCandidate`, JOBS.md:1320) but §2 does not list it; nothing separates ALL_PARTNERS_WITHHELD from NO_CROSS_SOURCE_PARTNER. Input: DBLP u1 has no partner; u2's only staged candidate is withheld because OpenAlex p overflows; counters NO_CROSS_SOURCE_PARTNER 1, ALL_PARTNERS_WITHHELD 1, OVER_CAP 1 — u1 and u2 indistinguishable, swapping passes T-3. Impact: different membership bytes between correct implementations; DBLP/OPENALEX by-reason rows of `mentionsUncovered` (:237) uncomputable; reading withheld rows breaks §2 (X-6). Fix: (a) add J06b `overflow` to §2 and name a permitted per-subject source for the other two reasons (needs a new upstream output), or (b) make the UNCOVERED membership reason a single run-level-only marker, restrict T-1's reason recomputation to classes 1–4, and state the by-reason UNCOVERED split for the ALL row only through T-3 (text-only).

**2. LOW (non-reproducible under a2).** :159-161, used by T-9 :264. §5.3 fixes the scc1 field order for a1, but a2 "also includes the decision-policy version" without its position; two implementations hashing (label, version, count, ids) vs (label, count, ids, version) produce different scc1 IDs, each passing its own T-9. Fix: state the position (e.g. "label; decision-policy version (a2 only); member count; sorted mention IDs") and that it is the bound version string verbatim; edit inside :161.

**NIT 1.** :186, :256: reason token `COMPONENT_CONTRADICTION(C-n…)` has no exact byte form when two or more checks fire (one token with a separator, or one per check); value of `blockingChecks` outside a blocked component (null or empty) not stated.

**NIT 2.** :106: §4.5 says "distinct OpenAlex author IDs" where T-7 :262 says "distinct normalized".

Commands: none (Read, Grep, Glob only). Files written: none. Without a diff, "nothing outside §7.4 changed" rests on line-cite anchoring.
