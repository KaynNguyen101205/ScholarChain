#!/usr/bin/env bash
OUT=/home/namkhanh/ScholarChain/target/phase-2b-logs/deps
mkdir -p "$OUT/osv-control" "$OUT/osv-package"
# positive controls: older versions expected to carry advisories, proving the query shape works
for pv in org.apache.spark:spark-core_2.12@3.3.0 org.apache.hadoop:hadoop-common@3.3.0 org.scala-lang:scala-library@2.13.8 ; do
  n=${pv%@*}; v=${pv#*@}; f="$OUT/osv-control/${n//:/__}__$v.json"
  code=$(curl -sS -m 20 -o "$f" -w '%{http_code}' -X POST https://api.osv.dev/v1/query -H 'Content-Type: application/json' -d "{\"package\":{\"name\":\"$n\",\"ecosystem\":\"Maven\"},\"version\":\"$v\"}" 2>&1)
  echo "CONTROL $n $v exit=$? http=$code bytes=$(stat -c %s "$f")"
done
# package-wide: all advisories for the package, no version
for n in org.scala-sbt:sbt org.scala-lang:scala3-library_3 org.scala-lang:scala3-compiler_3 org.scala-lang:scala-library org.scala-lang:scala-compiler org.scalameta:scalafmt-core_2.13 org.apache.hadoop:hadoop-client-api org.apache.hadoop:hadoop-client-runtime org.apache.hadoop:hadoop-common org.apache.hadoop:hadoop-hdfs org.scalatest:scalatest_3 org.scalatest:scalatest_2.12 org.apache.spark:spark-sql_2.12 org.apache.spark:spark-core_2.12 org.apache.spark:spark-catalyst_2.12 com.lihaoyi:upickle_3 com.lihaoyi:upickle_2.12 com.lihaoyi:ujson_3 com.lihaoyi:ujson_2.12 com.eed3si9n:sbt-assembly_2.12_1.0 com.github.sbt:sbt-native-packager_2.12_1.0 org.scalameta:sbt-scalafmt_2.12_1.0; do
  f="$OUT/osv-package/${n//:/__}.json"
  code=$(curl -sS -m 20 -o "$f" -w '%{http_code}' -X POST https://api.osv.dev/v1/query -H 'Content-Type: application/json' -d "{\"package\":{\"name\":\"$n\",\"ecosystem\":\"Maven\"}}" 2>&1)
  echo "PKG $n exit=$? http=$code bytes=$(stat -c %s "$f")"
done
