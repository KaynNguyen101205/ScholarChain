#!/usr/bin/env bash
OUT=/home/namkhanh/ScholarChain/target/phase-2b-logs/deps
mkdir -p "$OUT/osv-transitive"
curl -sS -m 20 -o "$OUT/pom/upickle_2.12-4.4.2.pom" -w 'POM upickle_2.12-4.4.2 http=%{http_code}\n' https://repo1.maven.org/maven2/com/lihaoyi/upickle_2.12/4.4.2/upickle_2.12-4.4.2.pom
while read -r pkg v; do
  [ -z "$pkg" ] && continue
  f="$OUT/osv-transitive/${pkg//:/__}__$v.json"
  code=$(curl -sS -m 20 -o "$f" -w '%{http_code}' -X POST https://api.osv.dev/v1/query -H 'Content-Type: application/json' -d "{\"package\":{\"name\":\"$pkg\",\"ecosystem\":\"Maven\"},\"version\":\"$v\"}" 2>&1)
  echo "TRANS $pkg $v exit=$? http=$code bytes=$(stat -c %s "$f")"
done <<'LIST'
org.apache.hadoop:hadoop-common 3.3.4
org.apache.hadoop:hadoop-client-api 3.3.4
org.apache.hadoop:hadoop-client-runtime 3.3.4
com.fasterxml.jackson.core:jackson-databind 2.15.2
com.fasterxml.jackson.core:jackson-core 2.15.2
io.netty:netty-codec-http 4.1.96.Final
io.netty:netty-codec-http2 4.1.96.Final
io.netty:netty-handler 4.1.96.Final
org.apache.avro:avro 1.11.5
org.apache.ivy:ivy 2.5.1
org.apache.ivy:ivy 2.5.3
org.apache.parquet:parquet-hadoop 1.13.1
org.apache.parquet:parquet-avro 1.13.1
org.apache.orc:orc-core 1.9.8
org.apache.commons:commons-compress 1.23.0
org.apache.commons:commons-lang3 3.12.0
org.apache.logging.log4j:log4j-core 2.20.0
org.apache.derby:derby 10.14.2.0
org.apache.zookeeper:zookeeper 3.6.3
org.apache.hive:hive-exec 2.3.9
org.apache.arrow:arrow-vector 12.0.1
org.apache.arrow:arrow-memory-netty 12.0.1
com.google.protobuf:protobuf-java 3.23.4
org.xerial.snappy:snappy-java 1.1.10.5
org.eclipse.jetty:jetty-server 9.4.58.v20250814
org.eclipse.jetty:jetty-http 9.4.58.v20250814
com.lihaoyi:upickle-core_3 4.4.1
com.lihaoyi:upack_3 4.4.1
com.lihaoyi:upickle-implicits_3 4.4.1
com.lihaoyi:geny_3 1.1.1
LIST
