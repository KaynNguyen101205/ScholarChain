# Record 570: development-pair supply under DRAFT er-evaluation-v1 §10 (orchestrator, read-only, counts only)

Tool: `570-measure_dev_supply.py` (sha256 below). It imports the reviewed builder (`pool/build_blind_package_b2.py` 1a478062…) for its verified loaders and key functions, and does not call its writing `main`. Inputs: base run `…3d0a` (completion verified), the 24 held-out and 176 issued memberships. It wrote nothing; it reads no label, prediction, feature or decision.

| Quantity | Value |
|---|---|
| Base published rows (all resolved) | 2,347 |
| Protected K / P | 200 / 175 |
| Protected DBLP records / OpenAlex works | 64 / 173 |
| DBLP records / OpenAlex works appearing in base pairs | 78 / 1,336 |
| (a) issued members in base | WORK 44, MENTION 132 |
| (b) K or parent P equal to one of the 200 (includes the 10 HELD_OUT_DUPLICATE) | WORK 11, MENTION 126 |
| (c) shares a DBLP record or OpenAlex work with the 200 (includes HELD_OUT_RECORD_OVERLAP) | WORK 72, MENTION 1,859 |
| **Development supply after (a)–(d)** | **WORK 13, MENTION 90** |

The draft's target is 150 + 150, so supply is short by WORK 137 and MENTION 60.

**Consequences:**
- The development pairs are unlabeled. They support only score and routing distributions and run validity; no accuracy, calibration or threshold measurement is possible.
- A larger or fully disjoint development set needs a new candidate run on new data, which requires separate human authorization for acquisition. It is not requested here.
- The formal selection (a reviewed tool, run once, writing the membership into `pool/`) waits for the reviewed er-evaluation-v1 text.
