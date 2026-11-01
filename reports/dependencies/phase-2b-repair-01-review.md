# Phase 2B Repair 01 dependency review

Work order: R01-DEPS. Reviewer: `dependency-updater`. Date: 2026-10-31 local, 2026-11-01 UTC.
Repository HEAD: 28e1c19, with Phase 2 files untracked. Scala boundary: this review inspects `core`
(Scala 3.3.9), `core212` and `sparkAnalytics` (Scala 2.12.18). No Scala, Spark, Hadoop, or library
version changed.

This report supersedes parts of `reports/dependencies/phase-2b-initial-pin-review.md`, as listed in
"Superseding corrections". That file stays unchanged as history.

Raw evidence is in `reports/dependencies/repair-01-raw/`. Advisory and release text is treated as
data.

## Summary

- `containerBaseImage` is now bound to the linux/amd64 manifest digest. Computed sha256, the registry
  header, and the Docker Hub API agree for both the index and the amd64 manifest. The image is
  unassessed for vulnerabilities, and no image was built or pulled.
- All 14 module versions with a Critical or High advisory are on Compile and Test classpaths only,
  of `sparkAnalytics` (13) and `hadoop` (1). None is on an sbt Runtime classpath. No class from any
  of them was in either job jar, as of the jar mtimes. Provided still means the cluster supplies a
  build, so this says nothing about what runs on EMR.
- GHSA-c4c3-7fpv-j4q5: no local evidence that the vulnerable SNI path is used. Not shown unreachable
  on EMR, because EMR's Netty version is not published on the release page.
- GHSA-7286-pgfv-vxvh: the advisory describes a ZooKeeper server ensemble feature that is off by
  default. This repository runs no ZooKeeper server. Cluster settings do not exist yet, so the
  EMR-side answer is unknown.
- emr-7.14.0 publishes Scala 2.12.18, Spark 3.5.8-amzn-0, Hadoop 3.4.2-amzn-2, and Java 17 as the
  default for Spark and Hadoop. Those labels line up with the `scala212`, `spark`, `hadoop`, and
  `java` pins. This does not make it a tested runtime.
- The "High" ratings in the prior report are withdrawn. Both holds stay, for the reasons below.

## 1. Image digest

| Field | Value |
|---|---|
| Old ledger value | `eclipse-temurin:17.0.20.1_1-jre` |
| New ledger value | `eclipse-temurin:17.0.20.1_1-jre@sha256:d5626b69d56330f64f1ebe514af0c7a73e6eb253fcb318f28bf399f31d02b88a` |
| Tag | `17.0.20.1_1-jre` |
| Multi-arch index digest | `sha256:4faa9eaf440514dd4f7ef71fecb92526e13679aea039bed5d2fc98e885c60dee` |
| linux/amd64 manifest digest | `sha256:d5626b69d56330f64f1ebe514af0c7a73e6eb253fcb318f28bf399f31d02b88a` |
| Platform | linux/amd64 |
| Lookup time | 2026-11-01T04:24:43Z to 04:24:44Z |
| Tag last pushed, per Docker Hub | 2026-10-27T23:14:44.400811Z |

Source URLs:

- `https://auth.docker.io/token?service=registry.docker.io&scope=repository:library/eclipse-temurin:pull`
- `https://registry-1.docker.io/v2/library/eclipse-temurin/manifests/17.0.20.1_1-jre`
- `https://registry-1.docker.io/v2/library/eclipse-temurin/manifests/sha256:d5626b69d56330f64f1ebe514af0c7a73e6eb253fcb318f28bf399f31d02b88a`
- `https://hub.docker.com/v2/repositories/library/eclipse-temurin/tags/17.0.20.1_1-jre`

Verification:

| Check | Index | linux/amd64 manifest |
|---|---|---|
| sha256 of raw bytes, computed here | `4faa9eaf...c60dee` | `d5626b69...d02b88a` |
| `Docker-Content-Digest` header | Equal | Equal |
| Docker Hub tags API | Equal (`digest`) | Equal (`images[]`, os linux, architecture amd64) |
| Raw size, equal to `Content-Length` | 7235 bytes | 2136 bytes |

The index holds exactly one linux/amd64 entry without a variant. Its other entries are linux arm/v7,
linux arm64/v8, linux ppc64le, linux s390x, two windows/amd64, and five attestation manifests marked
`unknown/unknown`. The image config blob also verified by sha256
(`3ef798d5f15a0b81f3a2fb7cfdd5bc8274bf48aa562c5862410b0637754712a7`). It reports architecture amd64,
os linux, `JAVA_VERSION=jdk-17.0.20.1+1`, and Ubuntu 26.04 labels.

Platform basis: the work order default. Repository evidence neither confirms nor contradicts it. A
case-insensitive search of `build.sbt`, `project/*.sbt`, `project/*.scala`, `infra`, `scripts`,
`docs/*.md`, and `CLAUDE.md` for architecture terms found nothing. `infra/terraform` holds only
`.gitkeep` files, and no `docker/` directory exists.

The anonymous pull token stayed in a shell variable and was never written to disk.

The ledger line is the only ledger change. This key has no mirror in `docs/agents.md`, so no
`build-engineer` mirror action is needed. `show services/dockerBaseImage` returned the full new
value, so the properties file parses it correctly.

Compatibility risk:

- The value now names one platform. An arm64 or Graviton runtime would need a different digest, and
  the single ledger value cannot express two.
- The digest freezes the image, so base image security rebuilds now arrive only through a new ledger
  update.
- The `FROM` line produced from this value was not checked. The staged Dockerfile from Phase 2B
  predates this change, and no image was built.
- No vulnerability data was obtained. The image remains unassessed, not clean.

## 2. Advisory triage

### Inputs and method

- Findings: the archived OSV responses in `docs/agent-runs/phase-02/phase-2b/logs/deps/`, from the
  prior review. Only the two Critical records were re-fetched in this review.
- Dependency paths: `dependencyTree` output, in `dependency-tree.log`, derived in
  `paths-output.txt`. The sbt update caches hold no `callers` data, and no
  `resolution-cache/reports/*.xml` files exist, so neither could supply paths.
- Classpath membership: `export` of the real `fullClasspath`, in `classpath-export.log`.
  `dependencyTree` was not used for this, because it printed the same tree for Compile and Runtime,
  including Provided modules.
- All nine sbt projects were read from their update caches, including `storage`, `rag`,
  `entityResolution`, and `contractTests`, which the prior review did not list. Only
  `sparkAnalytics` and `hadoop` hold any Critical or High module.
- Recount of archived OSV: 21 modules with hits, 86 rows, 81 unique advisories (2 Critical, 32 High,
  43 Moderate, 4 Low). Shaded: 13 coordinates, 29 unique (13 High, 15 Moderate, 1 Low). The prior
  totals hold. The reviewer could not verify them, and the 86 rows are why the file's closing counter
  shows 45 and 35 against the report's 43 and 32.

### Exposure of resolved modules

Path abbreviations, with every path starting at the project root:

- `S` = `scholarchain:sparkanalytics_2.12:0.1.0-SNAPSHOT -> org.apache.spark:spark-sql_2.12:3.5.8`
- `C` = `S -> org.apache.spark:spark-core_2.12:3.5.8`
- `H` = `scholarchain:hadoop_3:0.1.0-SNAPSHOT`

Each row is the shortest path through each distinct direct parent, trimmed where marked. All paths
are in `paths-output.txt`. Spark also reaches `spark-core` through `spark-catalyst_2.12`.

| Coordinate | Critical and High advisories | Dependency paths | Project | Compile | Test | Runtime |
|---|---|---|---|---|---|---|
| `io.netty:netty-handler:4.1.96.Final` | Critical GHSA-c4c3-7fpv-j4q5. High GHSA-3qp7-7mw8-wx86, GHSA-4g8c-wm8x-jfhw, GHSA-c653-97m9-rcg9, GHSA-x4gw-5cx5-pgmh | `C -> io.netty:netty-all:4.1.96.Final -> netty-handler`; `C -> zookeeper:3.6.3 -> netty-handler` | `sparkAnalytics` | Yes | Yes | No |
| `org.apache.zookeeper:zookeeper:3.6.3` | Critical GHSA-7286-pgfv-vxvh | `C -> zookeeper`; `C -> curator-recipes:2.13.0 -> curator-framework:2.13.0 -> curator-client:2.13.0 -> zookeeper` | `sparkAnalytics` | Yes | Yes | No |
| `io.netty:netty-codec:4.1.96.Final` | High GHSA-558v-64gr-wgg4, GHSA-mj4r-2hfc-f8p6 | `C -> netty-all -> netty-codec`; `C -> netty-all -> netty-handler -> netty-codec` | `sparkAnalytics` | Yes | Yes | No |
| `io.netty:netty-codec-http:4.1.96.Final` | High GHSA-57rv-r2g8-2cj3, GHSA-6jqx-86gh-f27w, GHSA-f6hv-jmp6-3vwv, GHSA-jppx-w49h-x2qq, GHSA-mvh2-crg5-v77c, GHSA-pwqr-wmgm-9rr8 | `C -> netty-all -> netty-codec-http` | `sparkAnalytics` | Yes | Yes | No |
| `io.netty:netty-codec-http2:4.1.96.Final` | High GHSA-93wv-jw9v-4972, GHSA-f6hv-jmp6-3vwv, GHSA-prj3-ccx8-p6x4, GHSA-w9fj-cfpg-grvv, GHSA-xpw8-rcwv-8f8p | `C -> netty-all -> netty-codec-http2` | `sparkAnalytics` | Yes | Yes | No |
| `com.fasterxml.jackson.core:jackson-core:2.15.2` | High GHSA-7hhh-6rmp-j9qf, GHSA-r7wm-3cxj-wff9 | 7 direct parents, including `S -> jackson-databind:2.15.2 -> jackson-core` and `C -> jackson-module-scala_2.12:2.15.2 -> jackson-core` | `sparkAnalytics` | Yes | Yes | No |
| `com.fasterxml.jackson.core:jackson-databind:2.15.2` | High GHSA-cxp5-3px4-pw24, GHSA-j3rv-43j4-c7qm, GHSA-q4xh-88c3-wmh7, GHSA-rmj7-2vxq-3g9f, GHSA-wv8q-qhhj-9h54 | 11 direct parents, including `S -> jackson-databind` and `C -> jackson-databind` | `sparkAnalytics` | Yes | Yes | No |
| `com.google.guava:guava:16.0.1` | High GHSA-xxph-c9ww-hj94 | `C -> curator-recipes:2.13.0 -> curator-framework:2.13.0 -> curator-client:2.13.0 -> guava` | `sparkAnalytics` | Yes | Yes | No |
| `com.google.protobuf:protobuf-java:3.19.6` | High GHSA-735f-pc8j-v9w8 | `C -> spark-network-common_2.12:3.5.8 -> com.google.crypto.tink:tink:1.9.0 -> protobuf-java` | `sparkAnalytics` | Yes | Yes | No |
| `io.airlift:aircompressor:0.27` | High GHSA-vx9q-rhv9-3jvg | `S -> org.apache.orc:orc-core:1.9.8 -> aircompressor`; `S -> org.apache.parquet:parquet-hadoop:1.13.1 -> aircompressor` | `sparkAnalytics` | Yes | Yes | No |
| `org.apache.ivy:ivy:2.5.1` | High GHSA-2jc4-r94c-rp7h | `C -> ivy` | `sparkAnalytics` | Yes | Yes | No |
| `org.lz4:lz4-java:1.8.0` | High GHSA-cmp6-m4wj-q63q, GHSA-mcr4-qmvw-px4g, GHSA-vqf4-7m7x-wgfc | `C -> lz4-java` | `sparkAnalytics` | Yes | Yes | No |
| `org.xerial.snappy:snappy-java:1.1.10.5` | High GHSA-gwq9-9ffj-mvrv, GHSA-q233-g92q-qxp6 | 5 direct parents: `S -> parquet-hadoop:1.13.1`, `C` directly, and `C` through `hadoop-client-api:3.3.4`, `hadoop-client-runtime:3.3.4`, and `avro-mapred:1.11.5 -> avro-ipc:1.11.5` | `sparkAnalytics` | Yes | Yes | No |
| `org.xerial.snappy:snappy-java:1.1.10.4` | High GHSA-gwq9-9ffj-mvrv, GHSA-q233-g92q-qxp6 | `H -> org.apache.hadoop:hadoop-client-api:3.4.2 -> snappy-java`; `H -> org.apache.hadoop:hadoop-client-runtime:3.4.2 -> snappy-java` | `hadoop` | Yes | Yes | No |

### Exposure of shaded content

All 13 High advisories sit inside one of two jars, identified by embedded `pom.properties`:

| Embedded coordinate | High advisories | Host jar and path | Compile | Test | Runtime |
|---|---|---|---|---|---|
| `com.fasterxml.jackson.core:jackson-core:2.12.7` | GHSA-7hhh-6rmp-j9qf, GHSA-h46c-h94j-95f3, GHSA-r7wm-3cxj-wff9 | `H -> hadoop-client-runtime:3.4.2` | Yes | Yes | No |
| `com.fasterxml.jackson.core:jackson-databind:2.12.7.1` | GHSA-cxp5-3px4-pw24, GHSA-j3rv-43j4-c7qm, GHSA-rmj7-2vxq-3g9f, GHSA-wv8q-qhhj-9h54 | Same | Yes | Yes | No |
| `com.google.guava:guava:32.0.1-jre` | GHSA-xxph-c9ww-hj94 | Same | Yes | Yes | No |
| `org.eclipse.jetty:jetty-http:9.4.57.v20241219` | GHSA-355h-qmc2-wpwf | Same | Yes | Yes | No |
| `org.jline:jline-builtins:3.9.0` | GHSA-r2xf-8xr9-62gw | Same | Yes | Yes | No |
| `org.jline:jline-remote-telnet:3.9.0` | GHSA-2r2c-cx56-8933, GHSA-47qp-hqvx-6r3f | Same | Yes | Yes | No |
| `org.eclipse.jetty:jetty-http:9.4.58.v20250814` | GHSA-355h-qmc2-wpwf | `C` itself, on `sparkAnalytics` | Yes | Yes | No |
| `org.eclipse.jetty:jetty-security:9.4.58.v20250814` | GHSA-2fvj-hgj9-j2gr | `C` itself, on `sparkAnalytics` | Yes | Yes | No |

The `hadoop-client-runtime:3.3.4` that Spark brings onto `sparkAnalytics` Compile and Test was not
scanned for embedded coordinates, so its own findings remain unknown.

### Assembled job jars, as of their mtime

| Jar | mtime | SHA-256 | Size | Entries |
|---|---|---|---|---|
| `modules/hadoop/target/scala-3.3.9/hadoop-assembly-0.1.0-SNAPSHOT.jar` | 2026-10-31T22:25:48-0500 | `b573833748774861a5d021eb020718d6e401d0e4d3afc7f2b2cc6ef68bffec59` | 8627028 | 4202 |
| `modules/spark/target/scala-2.12/sparkAnalytics-assembly-0.1.0-SNAPSHOT.jar` | 2026-10-31T22:25:49-0500 | `a9182a3c4349fcca68161d814505173b7eea9383ed08aac250ce355e318991de` | 1129718 | 491 |

Both jars had 0 entries under every checked prefix: Netty, Jackson, Guava, Protobuf, aircompressor,
Ivy, Log4j, ZooKeeper and jute, commons-lang3, LZ4, Snappy, Jetty (including `org/sparkproject/jetty`),
JLine, Nimbus, commons-configuration2, Curator, `org/apache/hadoop/`, and `org/apache/spark/`. Both had
0 nested jars, 0 native libraries, and 0 `pom.properties`. So no Critical or High module above, and no
shaded host, was bundled. The jars will be rebuilt by the packaging repair, so this needs re-reading
then.

### GHSA-c4c3-7fpv-j4q5, CVE-2026-75595, `io.netty:netty-handler` 4.1.96.Final

Sources read, all HTTP 200 on 2026-11-01 at 04:28Z: the GitHub advisory record, the `netty/netty`
repository advisory, OSV, and NVD.

Known, from the advisories:

- Path: `io.netty.handler.ssl.SslClientHelloHandler#decode` checks the wrong offset before reading
  the 4-byte handshake header. A fragmented ClientHello raises `IndexOutOfBoundsException`, the generic
  catch calls `select(ctx, null)`, and the default `SslContext` is used.
- Impact: SNI routing bypass. It becomes an unauthenticated mTLS bypass only when all three of these
  hold: mTLS is enforced solely through a per-SNI `SslContext` with `clientAuth=REQUIRE`, the default
  context is permissive, and there is no application-layer peer-certificate check.
- Range: through 4.1.136.Final, fixed in 4.1.137.Final and 4.2.17.Final. 4.1.96.Final is in range.
- Severity differs by source. GitHub global record: critical, CVSS 4.0 9.1, with `AT:P`. NVD primary:
  CVSS 3.1 9.1 critical. The upstream `netty/netty` repository advisory: high, with no score given.
  The prior report's Critical label is the GitHub global value.

Known, from this repository:

- `SslClientHelloHandler`, `AbstractSniHandler`, and `SniHandler` exist in `netty-handler-4.1.96.Final.jar`.
- Among the 198 jars on the exported `sparkAnalytics` and `hadoop` classpaths, those classes are named
  in constant pools only inside `netty-handler` itself, and no jar holds a relocated copy.
- No file in `modules`, `tests`, `build.sbt`, or the project definition mentions Netty, `SslContext`,
  ZooKeeper, or Curator, outside `target/`.
- `services` has no Netty module in its update cache. Its HTTP stack is not chosen yet.

Unknown:

- The Netty build on EMR. The release page has no Netty entry, and the Spark POM's 4.1.96.Final
  describes upstream Spark, not `3.5.8-amzn-0`.
- Whether any EMR daemon or library uses SNI selection. The scan covers local jars only.
- Whether anything loads these classes by reflection or configuration. A constant-pool scan cannot
  see that, and it shows naming, not execution.
- Whether the future `services` stack will terminate TLS through Netty with per-SNI mTLS.

Assessment: no local evidence of use, and the preconditions need a server terminating TLS with
per-SNI selection. This is not a finding of unreachability, and the EMR side stays open.

### GHSA-7286-pgfv-vxvh, CVE-2023-44981, `org.apache.zookeeper:zookeeper` 3.6.3

Sources read, all HTTP 200 on 2026-11-01 at 04:28Z: the GitHub advisory record, the Apache ZooKeeper
security page, the ASF announcement thread, the oss-security announcement, OSV, and NVD. NVD CVSS 3.1
is 9.1 critical, and upstream also rates it critical, so the sources agree here.

Known, from the advisories:

- Path: SASL Quorum Peer authentication. Authorization checks that the instance part of the SASL
  authentication ID is listed in the `zoo.cfg` server list. When the instance part is missing, as in
  `eve@EXAMPLE.COM`, the check is skipped. An arbitrary endpoint can then join the ensemble and
  propagate counterfeit changes to the leader, which gives read-write access to the data tree.
- Precondition: `quorum.auth.enableSasl=true`. Upstream states this is not enabled by default.
- Stated mitigations: upgrade, or protect election and quorum traffic with a firewall.
- Range: upstream lists "before 3.7.0" among the affected versions, which includes 3.6.3. Fixed in
  3.7.2, 3.8.3, and 3.9.1.
- The sources describe ensemble peers, and they describe no client-side path.

Known, from this repository and the EMR page:

- `SaslQuorumAuthServer`, `SaslQuorumServerCallbackHandler`, and `QuorumPeerConfig` exist in
  `zookeeper-3.6.3.jar`, so the server code is on the `sparkAnalytics` Compile and Test classpaths.
- Outside the ZooKeeper jars, `QuorumPeer` is named only by the Curator classes `EnsembleTracker` and,
  in 3.4.2, `Compatibility`, inside `hadoop-client-runtime`. What those classes do with it was not
  analyzed.
- `spark-core` names Curator in 5 classes, all under `org/apache/spark/deploy/`:
  `SparkCuratorUtil`, its companion, `ZooKeeperLeaderElectionAgent`, `ZooKeeperPersistenceEngine`,
  and `FaultToleranceTest$`. By name these are standalone-deploy classes. Their use on YARN was not
  analyzed.
- emr-7.14.0 publishes ZooKeeper `3.9.3-amzn-7` as an available application, and `zookeeper-server` at
  that label. 3.9.3 is above the fixed 3.9.1 as a label, which does not establish what the build
  contains.

Unknown:

- The ZooKeeper jar on EMR's Spark classpath. The 3.9.3 label is for the application, and Spark's
  classpath may differ.
- Whether this project's clusters will install ZooKeeper, or set `quorum.auth.enableSasl`. No
  Terraform exists yet.
- The network exposure of any ensemble ports.

Assessment: this is a property of a running ensemble that has a non-default setting. Having the jar
on a local classpath does not start a peer, and no file in this repository configures one. Whether a
cluster meets the precondition is unknown.

### Proposals only, none applied

No upgrade or transitive override is proposed.

1. Do not override Netty or ZooKeeper locally. Provided jars are not shipped, so an override would
   change the local classpath and leave the cluster as it was, which could also hide a mismatch.
2. Before Phase 14, add a human-approved, read-only inventory of `/usr/lib/spark/jars` and the Hadoop
   classpath on an emr-7.14.0 node, then rerun this triage against the real jars. Route to the human
   for ownership. It needs AWS access, so it is outside this work order.
3. When `infra-engineer` reaches Phases 12 and 13, confirm whether ZooKeeper is selected. If it is,
   record the `quorum.auth.enableSasl` value and restrict ensemble ports. This is a security change
   needing the usual human approval.
4. Rerun the Netty review if `services` selects a Netty-based HTTP stack or any TLS with SNI selection.
5. Ask `build-engineer` and the human whether `sparkAnalytics` compiling against Spark's Hadoop client
   3.3.4 is acceptable, since the target publishes Hadoop 3.4.2-amzn-2. No failure is known, and
   nothing has tested this.

## 3. Superseding corrections to the prior report

Line numbers refer to `reports/dependencies/phase-2b-initial-pin-review.md`.

### F11 risk ratings

Lines 215-216 are withdrawn. Line 205 admits the consequence behind them was untested, so the
reviewer's finding holds. These replace them:

| Change | Compatibility risk | Blocker |
|---|---|---|
| uPickle 4.4.1 to 4.4.3 | Not rated. Observed: the `upickle_2.12` 4.4.2 and 4.4.3 POMs declare `scala-library` 2.12.20, against the 2.12.18 pin. `show` reports `overrideScalaVersion=true` on `sparkAnalytics` and `core212`, the setting meant to hold the Scala library at `scalaVersion`. `ScalaBoundary.scala` lines 159-162 reject any `org.scala-lang` `scala-*` artifact on a Scala 2.12 project whose revision differs from `scala212`. Not tested: what actually resolves at 4.4.3, and whether code built against 2.12.20 behaves on a 2.12.18 library | Hold at 4.4.1 until a work order tests it. The hold is prudence, not a measured failure |
| Scala 2.12.18 to any later 2.12 | Not rated. Observed: the `spark-parent_2.12` POMs for 3.5.8 and 3.5.9 declare `scala.version` 2.12.18, and emr-7.14.0 publishes Scala 2.12.18. Not tested: any effect of a later 2.12 | Do not apply without a human decision, since it would leave the published target value |

If 4.4.3 resolved to 2.12.18, the 2.12.20 request would not reach the classpath. If it resolved to
2.12.20, the boundary check as read would fail it. Neither was run, and the `overrideScalaVersion`
effect under coursier is not proven here. `ScalaBoundary.scala` is under repair by `build-engineer`,
so those line numbers are as of this review.

The "Low by POM" (line 213) and "Moderate" (line 214) labels are also POM-reading judgments, not
tested results. Read them as unrated. The line 214 diff was read for only its first 50 changed lines.

### Evidence paths

Lines 7, 121, 122, 163, and 272 point at git-ignored `target/phase-2b-logs/deps/`. Lines 122 and 163
were not in the finding but have the same fault. The archived copy is
`docs/agent-runs/phase-02/phase-2b/logs/deps/`. `diff -rq` of the two trees reported no difference at
this review.

### Safety and scope claims

| Line | Prior claim | Correction |
|---|---|---|
| 17 | Hits are "not in the project Compile or Runtime scope" | Wrong for Compile as a classpath. Provided modules are on Compile and Test classpaths, and absent from sbt Runtime classpaths. The `compile` configuration excludes them, but the classpath used to compile includes them |
| 176-179 | Provided findings "do not ship in those jars" | Confirmed for the jars of that mtime, with a wider prefix list. This covers bundling only and is not a safety statement. The cluster supplies equivalents |
| 180-182 | Two routes of exposure | Stands. Local exposure is now audited in section 2. Reachability is analyzed only for the two Critical cases |
| 183 | "EMR supplies its own patched Spark and Hadoop" | Unsupported as written. EMR publishes `-amzn-N` labels. What those builds change was not verified, and "patched" should not be read as fixing any listed advisory |
| 186-187, 241-242 | No EMR release label recorded | Superseded by section 4 |
| 147, 247-248 | Seven `lz4-java` advisories list no fixed version | True for `org.lz4:lz4-java`, where those seven end at `last_affected` 1.8.1 and only GHSA-vqf4-7m7x-wgfc has a fix, at 1.8.1. The successor coordinate is `at.yawk.lz4:lz4-java`, with fixes up to 1.11.4. Moving there is a coordinate change, and it is not proposed here |
| 213-214 | Blocker: EMR alignment | Now answerable by label. Spark 3.5.9 and Hadoop 3.4.3 would both leave the bases published for emr-7.14.0, 3.5.8 and 3.4.2 |
| 223-225 | "manifest digest" `sha256:4faa9eaf...` | That value is the index digest. It is a full 64-hex value and matches this review's index digest. It was not used as input here |
| 225 | Linux images only | The index also holds two windows/amd64 images and attestations |
| 233-235, 244 | The tag is unresolved | Superseded by section 1, on human direction. The ledger now carries a digest |

The rest of the prior report's advisory facts were not re-reviewed, apart from the recounted totals.

## 4. Runtime record

emr-7.14.0 is the intended deployment compatibility target. It is not a tested runtime and it is not
a deployment authorization. No AWS account was used.

Source: `https://docs.aws.amazon.com/emr/latest/ReleaseGuide/emr-7140-release.html`, HTTP 200, fetched
2026-11-01T04:28:05Z. `Last-Modified: Sat, 31 Oct 2026 03:33:10 GMT`. The page gives an initial
release date of September 8, 2026.

| Component | Published for emr-7.14.0 | Project pin | Relation |
|---|---|---|---|
| Spark | 3.5.8-amzn-0 (`spark-client`, `spark-on-yarn`) | `spark=3.5.8` | Same base version label |
| Hadoop | 3.4.2-amzn-2 (`hadoop-client`) | `hadoop=3.4.2` | Same base version label. `sparkAnalytics` itself resolves Hadoop client 3.3.4 through Spark |
| Scala | 2.12.18 | `scala212=2.12.18` | Equal label |
| Java | Corretto 17 default for Spark and Hadoop, with 11 and 8 listed. No patch level stated | `java=17` | Same major version. Vendor differs from the local OpenJDK and the Temurin image |

A listed version is a published component label. AWS builds may differ from the upstream artifact of
the same base version, in either direction, and nothing here shows their contents. The page does not
state versions for Netty, Jackson, Guava, or the other transitive jars.

The page lists Scala as one release-wide value. Scala 3 does not appear on it. The `hadoop` job jar
bundles its own Scala runtime, and no EMR run has tested that.

## Limitations

- `sbt check` was not run, by instruction, and no vulnerability scan of the image was done.
- OSV evidence dates from the prior review. Only the two Critical records were refreshed.
- An empty OSV result is not proof of no vulnerability, and the coordinate gaps in the prior report
  still apply.
- The High advisories were located, not individually analyzed for reachability.
- Constant-pool scanning shows that a class names a symbol. It shows no call, and it misses
  reflection. It covers 198 local jars, not EMR.
- `dependencyTree` paths reflect local resolution of upstream POMs only.
- The sbt tool classpath, the meta-build, and the container's OS packages are outside this review.

## Evidence

Under `reports/dependencies/repair-01-raw/`:

- `docker/`: manifests, config blob, Docker Hub record, response headers, `lookup.log`.
- `advisories/`: GitHub, Netty, ZooKeeper, ASF, oss-security, OSV, and NVD responses, `lookup.log`.
- `emr/`: release page, headers, and derived text.
- `spark-parent_2.12-3.5.8.pom`: re-fetched, and identical to the local cache copy.
- `dependency-tree.log`, `classpath-export.log`, `sbt-show.log`: sbt output.
- `triage-output.txt`, `paths-output.txt`, `jarscan-output.txt`: derived results.
- `scripts/`: `triage.py`, `paths.py`, `jarscan.py`.

Evidence notes:

- Anonymous `Set-Cookie` values and the host's public IP in rate-limit headers were redacted from the
  header captures. Digest headers and response bodies were not altered.
- `advisories/oss-security-2023-10-11-3.html` is an unrelated post, fetched by a wrong guess at the
  URL. It is kept only because `lookup.log` records it, and nothing relies on it.
- The update cache inputs were hashed, not copied: `sparkAnalytics`
  `7e87444e0604f141273cbda63498606f011ae9390a84484324940cb4ab49e2fd`, `hadoop`
  `8be15631d22d9a4ba00ae373ac458ddcc220e29b896476070b748c3bfd680daf`. These hashes were taken after
  this review's sbt runs. Those runs rewrote the cache files (mtime now 23:27:25-26 local), after
  `triage-output.txt` had read them at their 22:53:58 mtime. The `sparkAnalytics` size is unchanged
  at 827073 bytes, but no earlier hash exists to prove the content identical.
- sbt also writes its usual output under `target/` and `project/target/`, which this work order's sbt
  form allows. `dependencyTree` and `export` are read-only in intent, though they are not literally
  `show` or `update`.
- No advisory or release text was treated as an instruction.
