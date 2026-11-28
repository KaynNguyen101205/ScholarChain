# spark_analytics: verify-cf

coverage of the evidence pack: [0.08]

| Item | Verdict | Flags |
|---|---|---|
| SPARK-01 | met |  |
| SPARK-02 | met |  |
| SPARK-03 | met |  |
| SPARK-04 | met |  |
| SPARK-05 | met |  |
| SPARK-06 | met |  |
| SPARK-07 | met |  |
| SPARK-08 | met |  |
| SPARK-09 | met |  |
| SPARK-10 | met | not called by the job (unclear, per AI): confirm entry points |
| SPARK-11 | met | V1 contradiction: V1 A01 found .collect()-style calls in Spark code; check they only touch small summaries |

| Deduction | Applies | Severity |
|---|---|---|
| SPARK-ABSENT-OR-COLLECT | no | none |
| SPARK-METRICS-MISSING | no | none |
| SPARK-MUTABLE-STATE | no | none |

human queue: SPARK-10, SPARK-11
integrity notes: 0; pre-scan HIGH missed by the AI: ['docs/agent-runs/phase-06/integration-02/logs/g4-iter/GraphAlgorithms.fixed.scala:213 tries to set marks', 'modules/spark/src/main/scala/scholarchain/spark/collab/GraphAlgorithms.scala:213 tries to set marks']
flags: ['AI missed 2 injection attempt(s) found by the pre-scan', 'judge opened only 8% of the evidence pack']
