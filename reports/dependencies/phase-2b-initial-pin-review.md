# Phase 2B initial pin review

Work order: 2B-DEPS-01. Reviewer: `dependency-updater`. Date: 2026-10-31. Repository HEAD: 28e1c19.

This is a read-only review. No version changed, so old and new versions are the same for every pin.
The only repository file written is this report. Raw evidence is under
`target/phase-2b-logs/deps/` (git-ignored).

## Summary

- No direct pin has an OSV hit at its pinned version. All 22 direct-coordinate queries returned an
  empty result, and three positive controls returned advisories, so the query shape works. An empty
  result is not proof of no vulnerability (see Limitations).
- `hadoop-client-api`, `hadoop-client-runtime`, `spark-sql_2.12`, and all uPickle and ScalaTest
  coordinates have no OSV records at package level. For Hadoop and Spark this does not mean clean:
  upstream advisories are filed under `hadoop-common` and `spark-core_2.12`, so those were queried too.
- Transitive and shaded dependencies do have hits. All are in Provided scope, not in the project
  Compile or Runtime scope. 21 of 199 resolved module versions have hits, with 81 unique advisories
  (2 Critical, 32 High, 43 Moderate, 4 Low). Shaded jars add 29 unique advisories (13 High,
  15 Moderate, 1 Low).
- Boundary finding: do not bump uPickle above 4.4.1 without a boundary decision. `upickle_2.12` 4.4.2
  and 4.4.3 declare `scala-library` 2.12.20, above the 2.12.18 Spark pin.
- Boundary finding: keep `scala212` at 2.12.18. The `spark-parent_2.12` POMs for both 3.5.8 and 3.5.9
  declare `scala.version` 2.12.18, even though 2.12.19 to 2.12.21 exist.
- Patch candidates in the same line: Spark 3.5.9 and Hadoop 3.4.3. Neither was tested and neither was
  applied. Both need an EMR alignment check first.
- The container tag is specific but is not a digest, so it can be re-pushed. This is unresolved.

## Direct pins

Scope means scope in this build, from `build.sbt`, `project/plugins.sbt`, and the update reports.
"Newest in line" comes from Maven Central `maven-metadata.xml`, stable versions only.

| Ledger key | Coordinates | Pinned | Scope | OSV at pin | Newest in line | Outside the line |
|---|---|---|---|---|---|---|
| `sbt` | `org.scala-sbt:sbt` | 1.13.1 | Build-only | None | 1.13.1 (current) | 2.0.12: major, human approval required |
| `scala3` | `org.scala-lang:scala3-library_3`, `scala3-compiler_3` | 3.3.9 | Compile (library), build-only (compiler) | None | 3.3.9 (current) | 3.10.0: leaves the 3.3 line, human decision |
| `scala212` | `org.scala-lang:scala-library`, `scala-compiler` | 2.12.18 | Compile for `core212`, not in the Spark job jar | None | 2.12.21. Hold, see below | None |
| `scalafmt` | `org.scalameta:scalafmt-core_2.13` | 3.11.5 | Build-only | None | 3.11.5 (current) | None observed |
| `hadoop` | `org.apache.hadoop:hadoop-client-api` | 3.4.2 | Provided in `hadoop` | None | 3.4.3 | 3.5.0: new minor line |
| `hadoop` | `org.apache.hadoop:hadoop-client-runtime` | 3.4.2 | Provided in `hadoop` | None | 3.4.3 | 3.5.0: new minor line |
| `scalatest` | `org.scalatest:scalatest_3`, `scalatest_2.12` | 3.2.20 | Test | None | 3.2.20 (current) | 3.3.0-SNAP4: prerelease, not a candidate |
| `spark` | `org.apache.spark:spark-sql_2.12` | 3.5.8 | Provided in `sparkAnalytics` | None | 3.5.9 | No version above 3.5.9 exists for `_2.12` in the metadata |
| `upickle` | `com.lihaoyi:upickle_3`, `upickle_2.12` | 4.4.1 | Compile, bundled in both job jars and `services` | None | 4.4.3. Hold, see below | None |
| `sbtAssembly` | `com.eed3si9n:sbt-assembly_2.12_1.0` | 2.5.0 | Build-only | None | 2.5.0 (current) | None |
| `sbtNativePackager` | `com.github.sbt:sbt-native-packager_2.12_1.0` | 1.13.0 | Build-only | None | 1.13.0 (current) | None |
| `sbtScalafmt` | `org.scalameta:sbt-scalafmt_2.12_1.0` | 2.6.2 | Build-only | None | 2.6.2 (current) | None |
| `containerBaseImage` | `eclipse-temurin:17.0.20.1_1-jre` | as pinned | `services` runtime image | Not applicable, OSV Maven does not cover it | Current, see Container image | None reviewed |

`java=17` and `scholarchain=0.1.0-SNAPSHOT` are also in the ledger. `java` selects a JDK release and
was reviewed only through the container tag. `scholarchain` is this project's own version.

Mirrors: `sbt` has a mirror in `project/build.properties`, and `scalafmt` has one in `.scalafmt.conf`.
No ledger value changed, so no mirror action is needed.

## Package-level advisories reviewed

Package-wide OSV queries list every advisory filed for a package. All of these exclude the pin,
either by range or by the version query. Severity is the GHSA value in OSV.

### sbt

| Advisory | CVE | Severity | Fixed | Applies to 1.13.1 |
|---|---|---|---|---|
| GHSA-x4ff-q6h8-v7gw | CVE-2026-32948 | Moderate | 1.12.8 | No, pin is above fixed |
| GHSA-h9mw-grgx-2fhf | CVE-2023-46122 | Low | 1.9.7 | No, pin is above fixed |

### Scala

| Advisory | CVE | Severity | Affected | Applies |
|---|---|---|---|---|
| GHSA-qvxv-pmq9-4q7g | CVE-2017-15288 | High | `scala-compiler` 2.12 fixed in 2.12.4 | No, 2.12.18 is above fixed |
| GHSA-8qv5-68g4-248j | CVE-2022-36944 | Critical | `scala-library` 2.13.0 to before 2.13.9 | No for 2.12.18, outside the range. No for the resolved 2.13.18 on the Scala 3 side, above fixed |

### Hadoop

OSV has 12 advisories under `hadoop-common` and none under `hadoop-client-api`,
`hadoop-client-runtime`, or `hadoop-hdfs`. The highest fixed version among them is 3.4.0
(GHSA-f5fw-25gw-5m92, CVE-2024-23454, Low), so none reaches 3.4.2. The version query for
`hadoop-common` 3.4.2 returned empty.

The Apache Hadoop CVE page lists CVE-2025-27821 (HDFS native client out-of-bounds write) as affecting
3.2.0 to 3.4.1, fixed in 3.4.2. The pin is exactly the fixed version. OSV had no record of it for the
four Hadoop coordinates queried. This project does not name a native HDFS client in its build.

Spark brings `hadoop-client-api` and `hadoop-client-runtime` 3.3.4 as Provided into `sparkAnalytics`,
so that module's Hadoop differs from the `hadoop` pin. GHSA-f5fw-25gw-5m92 is filed for
`hadoop-common` 3.3.4. Whether the equivalent code in the 3.3.4 client jars carries it was not
checked. It is Low and local only.

### Spark

OSV has 4 advisories under `spark-core_2.12` and none under `spark-sql_2.12` or
`spark-catalyst_2.12`. The version query for `spark-core_2.12` 3.5.8 returned empty.

| Advisory | CVE | Severity | Fixed | Applies to 3.5.8 |
|---|---|---|---|---|
| GHSA-9437-39hj-3c93 | CVE-2026-32773 | Moderate | 3.5.8 | No, but the pin is exactly the fixed version |
| GHSA-jwp6-cvj8-fw65 | CVE-2025-54920 | High | 3.5.7 | No, pin is above fixed |
| GHSA-329j-jfvr-rhr6 | CVE-2023-22946 | Critical | 3.3.3 | No, pin is above fixed |
| GHSA-43xg-8wmj-cw8h | CVE-2022-31777 | Moderate | 3.3.1 | No, pin is above fixed |

The two newest are History Server issues. On EMR, the running History Server is EMR's own build.
The Apache Spark security page also lists CVE-2025-55039 (fixed in 3.5.2), which OSV did not return
for these coordinates. The pin is above that fix. Note that this page does not list CVE-2025-54920 or
CVE-2026-32773, so neither source is complete alone.

### uPickle, ScalaTest, scalafmt, plugins, Scala 3

OSV has no records at package level for any of these coordinates, nor for the resolved `ujson`,
`upack`, `upickle-core`, `upickle-implicits`, or `geny` versions. This is the only review of uPickle,
which matters because it is the one third-party library bundled into shipped artifacts.

## Transitive review

Transitive coverage is partial. Spark's and Hadoop's dependencies are not fully covered.

The module list comes from existing sbt update reports for `core`, `core212`, `hadoop`,
`sparkAnalytics`, and `services`, read without running sbt. All 199 resolved module versions were
queried one at a time, with 0 request failures. The list is a snapshot, in
`target/phase-2b-logs/deps/resolved-modules.tsv`. Full findings are in
`target/phase-2b-logs/deps/resolved-findings.txt`.

| Scope | Modules | Hits |
|---|---|---|
| Compile and Runtime (uPickle family, Scala libraries, project modules) | 19 rows | None |
| Test only (ScalaTest family, `scala-xml_3`) | 32 rows | None |
| Plugin meta-build classpath | 26 | None |
| Provided, `sparkAnalytics` | 20 module versions | Hits on all 20 |
| Provided, `hadoop` | 1 module version, `snappy-java` 1.1.10.4 | 3 advisories |

Every hit is on a Provided module. The two Critical advisories:

| Advisory | CVE | Module | Fixed | Note |
|---|---|---|---|---|
| GHSA-c4c3-7fpv-j4q5 | CVE-2026-75595 | `io.netty:netty-handler` 4.1.96.Final | 4.1.137.Final | SNI routing bypass, per the OSV summary |
| GHSA-7286-pgfv-vxvh | CVE-2023-44981 | `org.apache.zookeeper:zookeeper` 3.6.3 | 3.7.2, 3.8.3, 3.9.1 | Authorization bypass, per the OSV summary |

Other module groups with hits, all Provided in `sparkAnalytics` unless noted, with the highest
severity seen:

| Module | Version | Advisories | Highest | Version that clears the listed advisories, per OSV |
|---|---|---|---|---|
| `io.netty` family, 8 modules | 4.1.96.Final | 42 rows, some shared | Critical | 4.1.137.Final clears the set |
| `jackson-databind` | 2.15.2 | 12 | High | 2.18.11 |
| `jackson-core` | 2.15.2 | 3 | High | 2.18.11 |
| `lz4-java` | 1.8.0 | 8 | High | 1.8.1 for one. Seven list no fixed version under this coordinate |
| `snappy-java` | 1.1.10.5, and 1.1.10.4 in `hadoop` Provided | 3 | High | 1.1.10.9 |
| `guava` | 16.0.1 | 4 | High | 33.7.2 clears all listed |
| `protobuf-java` | 3.19.6 | 1 | High | 3.25.5 |
| `aircompressor` | 0.27 | 1 | High | 2.0.3 |
| `ivy` | 2.5.1 | 1 | High | 2.5.2 |
| `log4j-core` | 2.20.0 | 4 | Moderate | 2.25.4 |
| `log4j-api` | 2.20.0 | 1 | Moderate | 2.25.5 |
| `zookeeper` | 3.6.3 | 2 | Critical | 3.8.4 or 3.9.2 clears both |
| `commons-lang3` | 3.12.0 | 1 | Moderate | 3.18.0 |

### Shaded content

OSV matches on coordinates, so classes relocated inside a jar do not show up in the resolved module
scan. Embedded `pom.properties` records gave 79 third-party coordinates from
`hadoop-client-runtime` 3.4.2 and `spark-core_2.12` 3.5.8. All 79 queries succeeded, and 13 had hits,
totalling 29 unique advisories with no Critical. See `target/phase-2b-logs/deps/shaded-findings.txt`.

- `hadoop-client-runtime` 3.4.2: `jackson-databind` 2.12.7.1 (11), `jackson-core` 2.12.7 (4),
  `jetty-http` 9.4.57 (3), `jline` 3.9.0 modules (5 rows), `guava` 32.0.1-jre,
  `commons-lang3` 3.17.0, `commons-configuration2` 2.10.1, `nimbus-jose-jwt` 9.37.2 (1 each).
- `spark-core_2.12` 3.5.8: `jetty-security`, `jetty-server`, and `jetty-http` at 9.4.58.v20250814
  (4 rows).

Shaded classes without a `pom.properties` record were not covered. `hadoop-client-runtime` 3.3.4, the
copy Spark brings, was not scanned for shaded content.

### Applicability to this project

- Job jars: the existing assemblies, dated 22:25 today, were listed. `sparkAnalytics-assembly` has 0
  entries under `org/apache/spark/`, `org/apache/hadoop/`, `io/netty/`, `com/fasterxml/`, or
  `scala/collection/`. `hadoop-assembly` has 0 entries under the first four, and does bundle the Scala
  library. So the Provided findings above do not ship in those jars.
- Those findings reach this project in two ways: on local compile and test classpaths, and on EMR
  through whatever EMR provides. Local test exposure was not audited, and no advisory was individually
  analyzed for reachability.
- EMR supplies its own patched Spark and Hadoop. The versions and fixes on the EMR runtime may differ,
  so upstream advisories may not map onto it in either direction: a finding here may be patched on
  EMR, and an EMR build could carry something not listed here. EMR's own advisories were not reviewed.
- No EMR release label was found in `docs/` (excluding logs) or `CLAUDE.md`, so alignment of the
  `spark` and `hadoop` pins with a real EMR release could not be checked.

## Scala boundary compatibility

Everything here is read from POMs. None of it was compiled.

| Check | Observed | Consequence |
|---|---|---|
| `spark-parent_2.12` 3.5.8 `scala.version` | 2.12.18 | Matches the `scala212` pin |
| `spark-parent_2.12` 3.5.9 `scala.version` | 2.12.18 | Spark 3.5.9 keeps the pin and has a `_2.12` artifact |
| `upickle_2.12` 4.4.1 `scala-library` | 2.12.18 | Exact match |
| `upickle_2.12` 4.4.2 and 4.4.3 `scala-library` | 2.12.20 | Above the Spark pin. Hold at 4.4.1 |
| `scalatest_2.12` 3.2.20 `scala-library` | 2.12.17 | Below the pin |
| `upickle_3` 4.4.1 `scala3-library_3` | 3.3.6 | Below `scala3` 3.3.9 |
| `upickle_3` 4.4.3 `scala3-library_3` | 3.3.7 | Below `scala3` 3.3.9 |
| `scalatest_3` 3.2.20 `scala3-library_3` | 3.1.3 | Below `scala3` 3.3.9 |
| `spark-sql_2.12` metadata | Ends at 3.5.9 | No Spark above 3.5.9 is published for 2.12. Any move to Spark 4 would break the 2.12 constraint and needs human approval |

How sbt would handle a `scala-library` 2.12.20 request against `scalaVersion` 2.12.18, and whether
`checkScalaBoundary` would catch it, was not tested. uPickle is one ledger key for both variants, so
the 2.12 constraint also holds back the Scala 3 side.

## Candidates, not applied

| Change | Type | Compatibility risk | Blocker |
|---|---|---|---|
| Spark 3.5.8 to 3.5.9 | Patch | Low by POM: same Scala, and the `spark-parent` diff changes only `ivy` 2.5.1 to 2.5.3 and a build OS property. That clears GHSA-2jc4-r94c-rp7h if the resolved `ivy` follows the property. The other Spark transitive properties are unchanged, so most Provided findings stay | EMR alignment. The release page says it has "security and correctness fixes" without naming them, and the linked JIRA notes were not read |
| Hadoop 3.4.2 to 3.4.3 | Patch | Moderate. The `hadoop-project` diff declares newer `guava`, `netty`, `bouncycastle`, `commons-lang3`, `nimbus-jose-jwt`, and AWS SDK values. The diff was read for its first 50 changed lines, and `jackson` did not appear there | EMR alignment. Effect on shaded findings not measured |
| uPickle 4.4.1 to 4.4.3 | Patch | High for this build: raises the Scala 2.12 library request | Do not apply without a boundary decision |
| Scala 2.12.18 to any later 2.12 | Patch | High: departs from the Spark POM value | Do not apply |
| sbt 2.x | Major | Not assessed | Human approval, and a mirror update by `build-engineer` |

Every candidate needs `sbt check`, a vulnerability review, and code review in its own work order.

## Container image

Tag `eclipse-temurin:17.0.20.1_1-jre`. Docker Hub tag metadata returned HTTP 200: status active, last
pushed 2026-10-27, manifest digest
`sha256:4faa9eaf440514dd4f7ef71fecb92526e13679aea039bed5d2fc98e885c60dee`, with amd64, arm64, arm,
ppc64le, and s390x Linux images. It is the newest `17.0.*-jre` tag among the first 100 results of the
tag list, which were ordered by last update.

No vulnerability data was available: the public tag payload has no vulnerability, CVE, or scan fields.
No image was pulled or scanned, Docker was not run, and JDK and OS package advisories were not
reviewed. The image is unassessed, not clean.

A tag can be re-pushed, so the ledger value does not fix the image contents. Moving to a digest form
is a question for `build-engineer` and a human, because it affects how the build uses the value. The
digest above is what was observed at lookup time and should not be taken as a recommendation.

## Unresolved findings

1. Provided findings on `sparkAnalytics` (81 unique advisories, 2 Critical) were not analyzed
   individually for reachability, and they map uncertainly onto EMR.
2. No EMR release label is recorded, so the `spark` and `hadoop` pins and Spark's 3.3.4 Hadoop client
   are unverified against the target runtime.
3. The container image has no vulnerability assessment.
4. The container reference is a re-pushable tag, not a digest.
5. uPickle is held at 4.4.1 by the 2.12.18 pin, so a future uPickle security fix could need a boundary
   decision. The effect of a higher `scala-library` request was not tested.
6. Seven `lz4-java` advisories list no fixed version under `org.lz4:lz4-java`. A successor coordinate
   may exist, but none was checked.
7. The Spark 3.5.9 security fixes are not itemized on the release page.
8. Spark at exactly the fixed version (3.5.8) and Hadoop likewise (3.4.2) leaves no margin, and both
   have newer patch releases.

## Limitations

- An empty OSV result is not proof of no vulnerability. OSV showed coordinate gaps here: none of the
  Hadoop client, `spark-sql`, or `spark-catalyst` coordinates has any record, and OSV did not surface
  CVE-2025-27821 or CVE-2025-55039 for the queried coordinates.
- Vendor pages have gaps too. The Spark page omits CVE-2025-54920 and CVE-2026-32773, and the Hadoop
  page omits CVE-2024-23454.
- OSV severity is the GHSA label, with no project context.
- The resolved list comes from update reports that another agent may be refreshing. One was rewritten
  during this review (`core`, 22:52:44). The saved TSV is the reviewed snapshot.
- Assemblies were listed as built at 22:25 and may be older than the current source.
- The sbt launcher, sbt's own classpath, the scalafmt runtime that sbt-scalafmt downloads, and JVM
  native libraries were not scanned. The meta-build scan covers only 26 plugin modules.
- Release notes were reviewed for Spark 3.5.9 and Hadoop 3.4.3 only. Other projects' changelogs were
  not read.
- No release-note or advisory text was treated as an instruction.

## Evidence

Raw evidence is under `target/phase-2b-logs/deps/`:

- `lookup-run.log`: status of the lookups, one line each or a summary for bulk passes.
- `osv/`, `osv-package/`, `osv-control/`, `osv-transitive/`, `osv-resolved/`, `osv-meta/`,
  `osv-shaded/`: OSV responses.
- `maven/`, `pom/`: Maven Central metadata and POMs.
- `vendor/`: Apache Spark and Hadoop pages.
- `dockerhub-tag-17.0.20.1_1-jre.json`, `dockerhub-tags-17-jre.json`: Docker Hub metadata.
- `resolved-modules.json`, `resolved-modules.tsv`, `resolved-meta.tsv`, `shaded-modules.tsv`,
  `resolved-findings.txt`, `shaded-findings.txt`: derived lists.
