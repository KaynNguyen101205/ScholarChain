# Record 183: code-reviewer 5A-CR-23 — A2 documentation delta and Stage-R-only text (record 180): REQUEST_CHANGES

Stored by the orchestrator. Order `181`. Read-only (Read, Grep); nothing under `datasets/cache/**`, the gold directory or any return file read; G-rows and privacy facts checked against the documentation-read record's quotations.

**Orchestrator check for finding 8 (observed):** finalizer `f2393731fb84fea054942259e5afc31a154af3490407583b1d53d6ea1c2ad180`, validator `003af3b6d377746f12610784ee890c977c3e9c056036b078a067b1c81f8ac7b9`, tests `2e7da0662c769af050ff8f604f9a193c67caee20928e139a958b8e1497453f67`, api-capture.md `9812c1937e1989c0feb4070ab92d88d5c517e57f1d04a4b765b19b6811cbe767` — all equal to the pins in the issuance text.

## Confirmed

1. No code changed (three files: yaml, manifest, documentation-read record).
2. G1-G16 hold against the cited lines (policy :78-79; validator :915, :4882; capture :298-312, :105, :178, :283-289, :622; transport :60-61, :69); no MISMATCH; G9, G12, G14, G15 correctly NOT DOCUMENTED; G12 arithmetic (k ≤ 6) correct.
3. Corrected nested-shape prose accurate (yaml :48, record :63-67).
4. Privacy-read record matches the log (row 16, :116); no human read or acceptance recorded (:139-140; nothing in yaml or manifest claims one).
5. Yaml and manifest consistent (record pinned `f5051a74…` at yaml :83, manifest :962; order `85937e4c…` at manifest :929; item states match; OPEN is validator-permitted :927 and yields OPEN_DOCUMENTATION_ITEMS :6324-6329).
6. Stage-R-only text matches code item by item ((4) :619-623, :653-656, :389-392, :778; (5) refusal :592-593 before `begin()` when 22 + 90 > 112, CREDIT_CAP includes the 90 reserve :413, :502, CREDITS_OVER_PLAN :499; (7) finalizer :175-186; (8) `confirmed_plan` :818-829; (1) validator :4835-4839, :953, :4946); grants nothing beyond Stage R.
7. Risk statement accurate except finding 5; Process bullet correct (gate :784; validator :6330-6335).

## Findings

1. **BLOCKING (order/code mismatch, unsafe):** item (4) runs `python3 -B …`; the capture's own command is `python3 -I -B …` (capture :851; comment :83). With `PYTHONPATH` or a user-site `.pth`, a module on that path could shadow `ssl`, `json` or `http` in the one live run, undetectable by the item (1) pins. Fix: `python3 -I -B`.
2. NIT: not self-contained — item (6) is a placeholder "[record 153 item (6), verbatim, unchanged]"; item (1) pins give hashes without file paths. Paste the text and name each path.
3. NIT: "Every other field is unchanged" would leave stale comments after issuance (yaml :3 "STATUS: DRAFT. NOT ISSUED.", yaml :15, manifest :918-921). Allow the issuance change to update them.
4. NIT: the claim that a cut year level is caught (yaml :48, record :95, :105, item (4)) depends on the outer count being the source's full count (G9, undocumented). Add that condition.
5. LOW: "anonymous browsing of openalex.org draws on the same keyless budget" is unsupported by any record or file; cite a source or state it as a possibility.
6. NIT: item (7) reports "the candidates", but candidate entries include `display_name` (capture :613) while item (9) and yaml :105 limit Git to IDs, hashes, counts, stratum keys and digests — say the tracked report gives candidates by ID and matched pattern only; say whether the finalizer runs under this order.
7. NIT (out of scope): `LICENSES.md:62` and `dataset-manifest.yaml:1577` still say `/privacy` returned 403; it now returns 200 with an empty page.
8. Provenance: re-hash the four other pinned files — done by the orchestrator (above), all equal.

NEXT: dataset-engineer revision (order `184`), then a narrow re-check of the text.
