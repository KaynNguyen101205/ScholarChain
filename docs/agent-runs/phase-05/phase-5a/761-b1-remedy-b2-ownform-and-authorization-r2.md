# Record 761: remedy (a) for review 760 B-1. b2 package entries in the own form; authorization r2 (human order 755)

Written by the orchestrator. Label-free throughout: no return file, label or gold-root file was opened. `evaluate` has not run, and no attempt exists.

## B-1, confirmed label-free

The issued `b2-manifest.json` (`712016ba…`) has 17 top-level members. Three of them are outside the frozen reader's `IssuedPackageManifest.TopKeys`: `keyMembershipSha256`, `membershipSha256` and `toolSha256`. None of the reader's members is missing. With authorization r1 (`68dfbc59…`), `evaluate` would therefore refuse at E3 with `PACKAGE_ENTRIES_INVALID` before opening any return file. r1 was not used.

## Remedy (a)

The evaluator, jar, freeze, thresholds, policies and decisions are unchanged (record 755). The package entries are an orchestrator-supplied input to the authorization (EV §11 E1). The b2 set now uses the reader's own form, transcribed from the issued manifest. Card numbering is unchanged.

**Tool.** `pool/build_e1_b2_ownform.py`, SHA-256 `1aba7d2b19345c284b330170fe9ec45018933e5b84d75f168cc021fec6db9fbe`. Run once with exit 0; output in `pool/build-e1-b2-ownform-run1.out.json`. It wrote one new read-only file: `/home/namkhanh/scholarchain-er-inputs-e1-2ccedbb5/b2-entries.json`, SHA-256 **`2787c76dd2c8734a1200c6c83ba0fca4508e90d7152d7507201211dc317d562e`**.

**Transcription, per card.**
- Copied as-is: candidateId, the card number (`cardNo`), kind, the SourceRefs, and K.
- P is projected from K.
- MENTION positions are taken from K.
- The base run and completion come from the freeze manifest's b2 binding.

**Checks before writing.** All passed:
- the input hashes;
- cards 1..176; 44 WORK and 132 MENTION;
- membership `6f5902db…` and key lines `0a29a47b…`, equal to EV §1.1 and to the freeze manifest;
- K recomputed from the transcribed SourceRefs and positions, by the rule of `PackageEntries.keys`, equals the card K for all 176;
- **the check that only the issued form makes**: every card's (leftId, rightId) equals its decision's, in order, with exactly one decision per card and a matching subject kind. 176 of 176 pass, against the frozen b2 J10 part files, whose hashes were checked against the freeze manifest first. The 2,171 decisions outside the 176 were ignored.
- the reader's member sets: own-form top keys and entry keys exactly `TopKeys` and `EntryKeys`, with integer cards and integer-or-null positions. Checked for the new b2 file and for the existing 4e file (`53294f19…`).

## Authorization r2

`/home/namkhanh/scholarchain-er-inputs-e1-2ccedbb5/authorization-e1-2ccedbb5-r2.json`, read-only, SHA-256 **`16d698d232cee3820109d98d882fdd7edb6606fdede4e5df23ab998e0d6b1102`**.

It differs from r1 only in two places:
- set b2's `packageEntries` and `packageEntriesSha256`, now `b2-entries.json` and `2787c76d…`;
- `recordRef`.

Every other value is unchanged: the freeze, the gold root, the return paths and SHA-256s, the private directory, the report location, the run directories, and `heldOutResultFreezeSha256: null` / `labelsSeenDuringTuning: false`. Those still equal record 755.

## Review before running

- entity-resolution-engineer consult: order 762, ruling as record 764.
- code-reviewer recheck: order 763, report as record 765.

`evaluate` runs with r2 only after both accept.
