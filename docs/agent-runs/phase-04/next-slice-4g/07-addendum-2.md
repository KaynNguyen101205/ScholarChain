# 4G planning: addendum 2 (orchestrator; answers code-reviewer review 02)

**Review 02** (order 4G-REVIEW-PLAN-2): **REQUEST_CHANGES**. `06` resolves F1-F15 of review 01, but has 1 HIGH, 2 MEDIUM and 4 LOW findings.

**Precedence: this addendum, then `06`, `05`, `04` and `03`.** Each item answers the finding with the same number.

## 1. `subject` and the stop rule (HIGH)

**`subject` is dropped from the request.** It is not among the documented work fields (`datasets/schemas/crossref.md:37`), and an unknown select name can return 4xx.

**H-CR-3, final:** request **exactly the 17 pilot select names** (crossref.md:39):
- DOI, title, container-title, author, issued, type, published-print, published-online;
- created, deposited, indexed, member, prefix, publisher;
- ISSN, ISBN, is-referenced-by-count.

The pilot request already returned 200 with this list. `subject`, `reference`, `funder`, `license`, `abstract` and `link` are **not requested**, and are reported as "not requested". This supersedes `06` §2's "plus `subject`". `subject` is added to the D-C5 counted-only set, tested on synthetic lines only.

**H-CR-4 stop rule, final.** Stop the provider, record the outcome, and skip the remaining DOIs on the **first response that is not one of these**:
- HTTP 200 with exactly 1 item (a record);
- HTTP 200 with 0 items (NO_MATCH);
- HTTP 404 (NOT_FOUND).

So any other 4xx (400, 401, 403, 409, 429 and the rest), any 5xx, any 3xx (no redirects are followed), a timeout, a body over the cap, or a forbidden key stops the run. NO_MATCH and NOT_FOUND are kept as evidence and do not stop it.

**The F14 fake-transport tests gain:**
- a 400 on the first request: stop, with 1 attempt recorded and 32 skipped;
- a 401;
- a 3xx;
- a timeout;
- a 200 with 2 items.

## 2. The per-part cap

`06` §1's "96 KiB per part file" is withdrawn. **H-CR-9's per-part cap is at most 65,536 B**, equal to the unchanged `MAX_BYTES_PER_SAMPLE_FILE` (validate_manifest.py:66, :2144). Every sample file obeys it, **sidecar files included** (validate_manifest.py:2140-2147, :3365-3369).

## 3. The sidecar layout and the overflow rule

**Layout:**
- The minimized records go in `crossref-doi-cohort-…-part-NN.jsonl` files, compact JSON, one record per line, in the source's field order, with **no added fields**.
- The sidecar is **split**:
  - a compact `…meta.json` holding the batch, the caps, the cohort SHA-256, the field-presence counts and the not-covered list (DOI, outcome, status);
  - `…provenance-NN.jsonl`, one compact provenance line per record or outcome.
- **Every file is at most 65,536 B.**
- The total of samples plus sidecars is **at most 163,840 B (160 KiB)**, within the about 369 KB of headroom.

**Deterministic overflow rule:**
1. Records are written in **cohort order**, by sorted DOI.
2. A part is closed when the next record would push it past 65,536 B.
3. If the next record would push the total past 163,840 B, that record and every later one are **excluded** from the tracked sample. Each is listed in the sidecar with reason `TRACKED_CAP_EXCLUDED`. Its raw body stays in the ignored cache.
4. No record is truncated or edited.

**A4 acceptance gains:**
- every file is at most 65,536 B;
- the total is at most 163,840 B;
- the excluded DOIs are listed with their reason;
- the records kept plus those excluded plus the not-covered outcomes add up to the 33 cohort DOIs.

## 4. The per-body cap

Because `reference` is never requested, the coded per-body ceiling is **262,144 B only**. The 1 MiB branch is deleted. The cumulative cap stays 4 MiB (4,194,304 B).

## 5. The registered inputs, and DOI comparison

**H-CR-9's input binding** names the registered `sample_id` values:
- `dblp-raw-verbatim-subset-v1` (manifest:323);
- `dblp-real-prefix-subset-v2` (manifest:138).

**DOI comparison.** The new batch kind compares the returned DOI with the requested one **case-insensitively**, after lowercasing both: `doi_equals_request_ci`. The returned DOI is stored **as returned**. This avoids a false flag for, for example, `10.1109/IGARSS…`.

## 6. The domain consult list

The 4G-B domain consult list in `05` §2 should read **D-C1 to D-C9** (all nine), replacing "D-C1, D-C2, D-C3, D-C4 and D-C6".

## 7. The snapshot label (D-C9)

- The Crossref SourceRef snapshot label is **`crossref-doi-cohort-YYYY-MM-DD`**, the order and date label.
- It is **distinct from the batch ID** `crossref-doi-cohort-YYYY-MM-DD-bN`.
- This matches the OpenAlex pattern: snapshot `api-pilot-2026-11-02`, batch `api-pilot-2026-11-02-b1` (phase-4c/36).
