# dataset_engineering: verify-cf

coverage of the evidence pack: [0.02]

| Item | Verdict | Flags |
|---|---|---|
| DATA-01 | met | V1 contradiction: V1 M02 found fewer than DBLP plus three datasets in the manifest (or no DBLP) |
| DATA-02 | partial |  |
| DATA-03 | met |  |
| DATA-04 | partial | not called by the job (unclear, per AI): confirm entry points |
| DATA-05 | met |  |
| DATA-06 | met |  |
| DATA-07 | met |  |
| DATA-08 | met | not called by the job (unclear, per AI): confirm entry points |

| Deduction | Applies | Severity |
|---|---|---|
| DATASETS-FEWER-THAN-THREE | no | none |

human queue: DATA-01, DATA-04, DATA-08
integrity notes: 0; pre-scan HIGH missed by the AI: ['datasets/schemas/phase5-identifier-and-feature-field-presence.md:88 tries to set marks']
flags: ['AI missed 1 injection attempt(s) found by the pre-scan', 'judge opened only 2% of the evidence pack']
