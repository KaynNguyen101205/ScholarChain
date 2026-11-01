STATUS: COMPLETE
OWNER: dependency-updater
WORK ORDER: 2B-DEPS-01, read-only review of the initial direct pins. HEAD 28e1c19.
Variant statement: this was inspection only of `core` (Scala 3.3.9), `core212` and `sparkAnalytics` (Scala 2.12.18). Nothing was changed, and any later step must keep the Scala 2.12 Spark artifacts and the 2.12.18 pin.

FILES CREATED:
- /home/namkhanh/ScholarChain/reports/dependencies/phase-2b-initial-pin-review.md (created with Write, then six corrections applied by a Bash python replace)
- Ignored raw evidence under /home/namkhanh/ScholarChain/target/phase-2b-logs/deps/

FILES MODIFIED: None. `project/versions.properties` is unchanged: mtime 20:15:17, 702 bytes, sha256 8cfa593811841f4f39bbd2bf69ceaff9fdaa44d39b206750ee8b7558ad140f09. No build file was touched.

OLD AND NEW VERSIONS: Same for every pin, because no upgrade was made.

| Pin | Version | Scope | OSV at pin | Newest in line |
|---|---|---|---|---|
| sbt | 1.13.1 | Build-only | None | Current (2.0.12 is major, human approval) |
| Scala 3 | 3.3.9 | Compile | None | Current in 3.3 |
| Scala 2.12 | 2.12.18 | Compile, not in the Spark jar | None | 2.12.21, HOLD |
| scalafmt | 3.11.5 | Build-only | None | Current |
| hadoop-client-api, hadoop-client-runtime | 3.4.2 | Provided | None | 3.4.3 (3.5.0 is a new minor line) |
| ScalaTest | 3.2.20 | Test | None | Current (3.3.0-SNAP4 is a prerelease) |
| spark-sql_2.12 | 3.5.8 | Provided | None | 3.5.9 |
| uPickle | 4.4.1 | Compile, bundled | None | 4.4.3, HOLD |
| sbt-assembly | 2.5.0 | Build-only | None | Current |
| sbt-native-packager | 1.13.0 | Build-only | None | Current |
| sbt-scalafmt | 2.6.2 | Build-only | None | Current |
| eclipse-temurin:17.0.20.1_1-jre | as pinned | Services image | Not applicable | Newest 17.0.x -jre tag observed |

ADVISORIES REVIEWED:
- Direct pins: no OSV hit at any pinned version. Advisories filed at package level are all outside the pins by range:
  - sbt: GHSA-x4ff-q6h8-v7gw (Moderate, fixed 1.12.8), GHSA-h9mw-grgx-2fhf (Low, fixed 1.9.7).
  - Spark, under spark-core: GHSA-9437-39hj-3c93 (Moderate, fixed 3.5.8, exactly the pin), GHSA-jwp6-cvj8-fw65 (High, fixed 3.5.7), GHSA-329j-jfvr-rhr6 (Critical, fixed 3.3.3), GHSA-43xg-8wmj-cw8h (Moderate, fixed 3.3.1).
  - Hadoop: 12 under hadoop-common, highest fix 3.4.0. The vendor page also lists CVE-2025-27821, fixed in 3.4.2, exactly the pin.
  - Scala: GHSA-qvxv-pmq9-4q7g and GHSA-8qv5-68g4-248j do not apply.
- Transitive: 199 resolved module versions were queried, 21 have hits, 81 unique advisories (2 Critical, 32 High, 43 Moderate, 4 Low). Every hit is in Provided scope, 20 module versions in `sparkAnalytics` and 1 in `hadoop`.
  - The Compile/Runtime rows, the Test-only rows and the 26 plugin modules have no hits.
  - Critical: GHSA-c4c3-7fpv-j4q5 (netty-handler 4.1.96.Final, fixed 4.1.137.Final) and GHSA-7286-pgfv-vxvh (zookeeper 3.6.3, fixed 3.7.2, 3.8.3, 3.9.1).
- Shaded: 79 coordinates from hadoop-client-runtime 3.4.2 and spark-core 3.5.8, 13 with hits, 29 unique advisories, no Critical.
- Applicability: the existing assemblies (built 22:25) contain no Spark, Hadoop, Netty or Jackson classes, so the Provided findings do not ship in the job jars. They reach local compile and test classpaths, and EMR through whatever EMR provides. No advisory was analyzed individually for reachability.

COMPATIBILITY RISK:
- Hold uPickle at 4.4.1. `upickle_2.12` 4.4.2 and 4.4.3 declare scala-library 2.12.20, above the 2.12.18 Spark pin. Version 4.4.1 declares exactly 2.12.18.
- Hold Scala 2.12 at 2.12.18. Both spark-parent_2.12 3.5.8 and 3.5.9 declare 2.12.18.
- Spark 3.5.9 is a patch candidate that keeps 2.12.18. Its spark-parent diff changes only ivy 2.5.1 to 2.5.3 and a build OS property, so most Provided findings stay.
- Hadoop 3.4.3 is a patch candidate with newer declared third-party versions. Its effect on the shaded findings was not measured.
- No Spark above 3.5.9 is published for `_2.12`. Spark 4 would break the 2.12 constraint and needs human approval.
- These checks come from POMs only. Nothing was compiled.

COMMANDS RUN:
- curl with `-m 20`, one request per coordinate, to `POST https://api.osv.dev/v1/query` (direct, package-wide, positive control, transitive, resolved, meta-build and shaded passes).
- curl to Maven Central metadata and POMs.
- curl GETs to Docker Hub tag metadata, spark.apache.org and hadoop.apache.org.
- python3 -I parsing of responses, of existing sbt update reports, and of cached jars read through zipfile.
- `unzip -l` on existing assemblies and cached jars, plus diff, stat, sha256sum and git status.
- Scripts were kept in /tmp/claude-1000/-home-namkhanh-ScholarChain/958677bc-f6fe-4821-8395-1f917faf1d32/scratchpad/.

Beyond the listed method (all public GETs or local read-only reads, no secrets sent):
- Docker Hub tag metadata.
- The Apache vendor security pages and two release pages, under role procedure step 2.
- OSV queries for transitive and shaded coordinates.
- Reading existing update reports, the coursier cache and built jars.
sbt, Docker and MCP servers were not used.

TEST RESULTS: None. `sbt check` was not run, by work order. The positive controls returned advisories, so the OSV query shape works. Resolved pass: 199 queries, 0 failures. Meta-build pass: 26 queries, 0 failures. Shaded pass: 79 queries, 0 failures.

VALIDATION RESULTS: Vulnerability review completed within the limitations below. The report write was not denied.

ASSUMPTIONS:
- Scope labels come from `build.sbt`, `project/plugins.sbt` and the update reports.
- The update reports reflect the current build. They are a snapshot, and `core`'s was rewritten at 22:52:44 during this review.

RISKS AND UNRESOLVED FINDINGS:
1. The Provided findings were not analyzed for reachability and map uncertainly onto EMR.
2. No EMR release label was found in `docs/` (logs excluded) or `CLAUDE.md`, so the Spark and Hadoop pins and Spark's own Hadoop client 3.3.4 are unverified against the runtime.
3. The container image has no vulnerability assessment. The Docker Hub payload has no vulnerability fields and no image was scanned, so it is unassessed, not clean.
4. The container reference is a re-pushable tag, not a digest. Digest observed at lookup: sha256:4faa9eaf440514dd4f7ef71fecb92526e13679aea039bed5d2fc98e885c60dee.
5. uPickle is held by the 2.12.18 pin. How sbt or `checkScalaBoundary` would treat a higher scala-library request was not tested.
6. Seven lz4-java advisories list no fixed version under that coordinate.
7. The Spark 3.5.9 security fixes are not itemized on its release page, and the JIRA notes were not read.
8. Spark 3.5.8 and Hadoop 3.4.2 are each exactly a fixed version, and newer patches exist.

LIMITATIONS:
- An empty OSV result is not proof of no vulnerability. The Hadoop client, spark-sql and spark-catalyst coordinates have no OSV records at all.
- OSV omitted CVE-2025-27821 and CVE-2025-55039 for the queried coordinates, and the vendor pages omit some OSV-listed CVEs.
- Transitive dependencies of Spark and Hadoop are not fully covered. Shaded classes without `pom.properties`, hadoop-client-runtime 3.3.4's shaded content, the sbt launcher and sbt's own classpath, the scalafmt runtime, and native libraries were not scanned.
- EMR supplies its own patched Spark and Hadoop, so upstream advisories may not map onto that runtime. EMR advisories were not reviewed.

MANUAL ACTION REQUIRED: Human decisions on the target EMR release, on the digest question for the container reference, and on any major upgrade.
BLOCKED-ON OWNER: None. No ledger value changed, so no mirror action is needed for `build-engineer`.
BLOCKED-ON EVIDENCE: None.
NEXT GATE: `code-reviewer` review of the report. Any later upgrade needs its own work order, with `sbt check` and a vulnerability review.

The SubagentStop hook did not block this stop as of this handback. If it fires, I have not acted on it, per the work order. .claude/.last-test-run was not read.
