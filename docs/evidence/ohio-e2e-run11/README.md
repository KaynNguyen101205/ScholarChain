# Ohio run 11 (2026-11-27): the J01 job as a real MapReduce application on YARN

Run id `ohio-demo-20261127-11`, EMR root `infra/emr-b2/demo-h2s`, account number masked. The owner typed the command
(`scripts/ohio-e2e.py ... --yarn-j01 --skip-graph --skip-voyage`). It repeats [run 10](../ohio-e2e-run10/README.md), whose YARN step failed
on a missing AWS SDK class, after the client class path was fixed (commit "YARN step puts the AWS SDK and EMRFS directories on the client class path").
Voyage and Neptune Analytics were skipped on purpose (they were proven in run 10).

## Observed
| Item | Result |
|---|---|
| Demo verdict | **PROVEN, 23 of 23 checks** ([emr-evidence.json](emr-evidence.json)). Spark read the Hadoop chain's own output of this run; the R4 summary is PASS. |
| YARN verdict | **PROVEN**: one application of type MAPREDUCE, `application_1795773032049_0001`, name `scholarchain-j01-ohio-demo-20261127-11`, State FINISHED, Final-State SUCCEEDED ([yarn-application-list.txt](yarn-application-list.txt)). |
| YARN output vs local runner | Same number of lines in every output of the J01 job: mentions 25, stats 12, venues 2, works 10 (line counts, because the snapshot label differs between the two outputs; content was not compared byte for byte). |
| Class path diagnostics | [classpath-diag-excerpt.txt](classpath-diag-excerpt.txt). |
| Store, REST | Store applied, loaded and queried; REST demo `rc=0`; pipeline status OK ([e2e-report.md](e2e-report.md), [e2e.log](e2e.log)). |
| Cleanup | EMR root destroyed by the driver. A check afterwards showed 0 active clusters, 0 NAT gateways, 0 Elastic IPs; the only endpoint left is the pre-existing S3 gateway endpoint of the B2 platform. |
| Cost | About 0.16 USD by the driver's formula (an estimate, not a bill). |

## Limits
- Only the J01 extraction ran on YARN. The six other Hadoop stages still ran as local runners on the primary node, and the Spark steps are separate EMR steps.
- The YARN job read the sample from S3 through the `s3://` scheme of EMRFS; the S3A committer settings do not apply to it (not verified).
- Single primary node, one small sample (`dblp-real-sample.xml`): this shows a working YARN submission, not scale.
- Loads, queries and the REST demo are driven from the owner's machine; the REST gateway is the Python demo gateway, not the Scala services.
- The store of run 11 still exists (teardown is owner-typed). No bill and no video.
