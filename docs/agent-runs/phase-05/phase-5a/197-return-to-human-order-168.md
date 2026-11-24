# Record 197: return to the human for order 168

Assembled by the orchestrator. Nothing pushed; nothing committed in this order; no AWS; no API acquisition. One authorized GET (openalex.org/privacy) made. Packets 01 and 02 held out.

## 1. Gold tracker (record 169)

Unique eligible 24 (5 WORK, 19 MENTION) · issued 24 · reviewed 24 · definitive 24 · uncertain 0 · shortfall 176. All-24 membership digest `3f1e11fa…49a4` (in excluded `pool/`); packet-01's 10 IDs contained; packet-02 split not recorded in the engineering lane. The return file was not read, hashed or copied. No real pair remains for tuning.

## 2. Obligation 4 — final policy for acceptance

- **Policy:** `modules/entity-resolution/policy/researcher-resolution-v1.md`, sha256 `bc2e9504d294e74014c6e3020a138aba831c6a29e541b4a7127b00e36d3826ee`, 628 lines, DRAFT.
- **Final delta:** A13 (record 176; diff `176-researcher-resolution-a13.diff`, 20 hunks): your decisions Q1-Q9/H1-H6 written in (T-11 ORCID diagnostics, ORCID-split review item, X-14 for ACCEPTED LLM_ADJUDICATED, C-8 dormant limit, DRAFT history and successor-label rule), T-12 authorship-year invariant, read-before-open and supported-input rule (FIFO; JDK probe 3), empty-completion and failed-open/read table, exact hash (`sha256:` + 64 lowercase hex) and number (`1024` token) forms, VERIFIED/ASSUMPTION labels.
- **Review:** code-reviewer APPROVE of the delta (record 182) and of the two reference files (record 190).
- **Tests:** reference refreshed (record 189): orchestrator-observed selftest `TOTAL 2192 checks: 2192 passed, 0 failed; 0 findings`, `--check` matches; 302 SYNTHETIC vectors; six negative controls fail. Note: ~600 of the 2,192 are self-consistency checks (record 190).
- **Remaining limitations / open items (for your acceptance decision):**
  - Record 182 O1: a FIFO at the completion file's own path hangs (outside supported input, not named); O2 / record 189 F-1: header form of the decision run's own completion SHA-256 not pinned; O4: no invariant recomputes review items (a wrong or missing review item does not refuse the run); O5: T-12 checks year only, not an authorship line's workId/position.
  - Record 189 F-2: header-only counter in another form has two readings; F-3: CO counter in another form → X-10 (gate does not check); F-4: out-of-enum `matchPath` decoding unstated; **F-5: a missing or duplicated authorship line for a non-MAPPED mention passes T-1..T-12** (the most substantive gap — a run could drop such lines without refusal).
  - Platform evidence covers OpenJDK 17 on Linux/WSL2 only; supported-input rule untestable; A-B-A and run-directory re-pointing residuals bounded by SHA-256, not eliminated.
  - Contract plan (record 175): needs your decisions **Q-A** (reserve `md2` in ReservedPrefixes — narrows frozen v1 ID parsers) and **Q-B** (decode accepts out-of-order pairs; producer factory refuses them — an exception to domain-engineer's pair-ordering law); codec-level points (self-pairs, §9 #13 source check, researcher-v1 anchor/name collision, two hash forms) go to ER consult after acceptance.
- **Your options:** accept at `bc2e9504…` (then any change needs a successor label), or order one more narrow pass for F-5/O4 (and optionally O1, O2/F-1, F-2, F-4) before accepting.

## 3. Factory (records 171, 174)

95a and 95b applied exactly; validators `18 agents, 0 finding(s)`; `653 fixture rows, runs pass=2406 fail=0` (orchestrator rerun). Open: proposed frozen-contract sentence (UNRATIFIED, record 174 item 1); factory-engineer's scratch-file disclosure; session restart per procedure. Work orders since 168 name only owned paths; agents report through the orchestrator. Guard events this order: the orchestrator's snapshot copy of controlled files was blocked (not rerouted; `git diff` used instead); a dataset-engineer `rm -rf` of a proof copy was blocked (not rerouted); test-engineer wrote and deleted one scratch file against its order (record 189).

## 4. A2 — documentation findings and executable Stage R order

- **Grouping (record 180):** code matches the retained OpenAlex grouping page; nested shape documented; not documented: outer = sum of inner counts, how nested groups count toward 200/page, groups_count; a cut year level is caught only if the outer count is the source's full count; a wholly omitted source group is not detected.
- **Privacy (record 180):** one GET, HTTP 200, 6,418 bytes, `bacb766f…`; a script-rendered shell with no policy text naming a PDF as canonical. OA-D7 is OPEN; the text offers ruling (a) (not read; proceed on stated basis) or (b) (you read the PDF) — choose the true one. Nothing records that you read or accepted the policy.
- **Executable Stage-R-only order:** record 193 item (1) plus items (2)-(10) of record 185 (with "besides the item (7) report" in (3)(a) and (9)); issuance is the exact fill of the reviewed templates in `a2-issuance/` (APPROVE, record 195; templates reproduced by the orchestrator from the pinned DRAFT tree). Executor orchestrator; retention until 2026-11-26; Stage F needs your pin confirmation and a separate order.
- **Revised risks:** grouping as above (Stage R consumed at ~21-22 credits if the shape check fails); privacy text unread; sample price (Stage F only); keyless budget attribution undocumented (other keyless use from the same address may lower headroom — a possibility); billed-but-uncounted stopping request within the worst case; Stage-R-only limit procedural; documentation drift.

## 5. Commit proposal (record 196)

C1 (A2 package: 21 `datasets/` paths + A2 evidence records + `a2-issuance/`) and C2 (ratified factory files + records 95/95a/95b/171/174). Obligation-4 package excluded (proposed C3 after acceptance). After C1 and C2 the tracked tree is clean; replay options for 62fb992 in record 196 §"Before committing".

## 6. Manual actions for you

- Remove the git-ignored proof copies (`datasets/target/5a-dse8/proof`, `datasets/target/5a-dse9/proof-draft`, `…/proof-issued`, ~900 MB; they include copies of `docs/agent-runs/**` with the held-out `pool/` membership). Suite outputs are already stored in `a2-issuance/`.
- Obligation 3 awaits its committed-tree replay; obligation 4 awaits acceptance, contracts, decision and resolution runs, and a traceable count table.

## 7. Repository gate (observed)

`sbt -batch -java-home /usr/lib/jvm/java-17-openjdk-amd64 check` on the current working tree (HEAD 62fb992 plus the factory change, the A2 package, the untracked policy and reference): exit 0, `[success] Total time: 1156 s`, 0 `[error]` lines; contractTests 932, core 1783, core212 1783, hadoop 2030, sparkAnalytics 97 (others 0) — all Passed; marker `2026-11-09T05:11:16.354255098Z`. Output `gates/check-197/check.out.txt` (sha256 `f9ad211dd67f15ee3b074ed0eb85c81ce9f8e16960b9cb2e190c1f1d4362f148`). This gate does not run the Python datasets suite (record 193: 1598 OK) or the researcher-resolution reference selftest (record 189: 2192/2192).
