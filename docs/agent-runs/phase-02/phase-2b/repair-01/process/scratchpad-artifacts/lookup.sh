#!/usr/bin/env bash
# Public read-only lookups. Sends only package coordinates.
OUT=/home/namkhanh/ScholarChain/target/phase-2b-logs/deps
osv() { # group:artifact version
  local f="$OUT/osv/${1//[:]/__}__$2.json"
  local code
  code=$(curl -sS -m 20 -o "$f" -w '%{http_code}' -X POST https://api.osv.dev/v1/query \
    -H 'Content-Type: application/json' \
    -d "{\"package\":{\"name\":\"$1\",\"ecosystem\":\"Maven\"},\"version\":\"$2\"}" 2>&1)
  echo "OSV $1 $2 exit=$? http=$code bytes=$(stat -c %s "$f" 2>/dev/null)"
}
mvnmeta() { # group artifact
  local p="${1//.//}/$2"
  local f="$OUT/maven/$1__$2.maven-metadata.xml"
  local code
  code=$(curl -sS -m 20 -o "$f" -w '%{http_code}' "https://repo1.maven.org/maven2/$p/maven-metadata.xml" 2>&1)
  echo "MVN $1:$2 exit=$? http=$code bytes=$(stat -c %s "$f" 2>/dev/null)"
}
while read -r g a v; do
  [ -z "$g" ] && continue
  osv "$g:$a" "$v"
  mvnmeta "$g" "$a"
done <<'LIST'
org.scala-sbt sbt 1.13.1
org.scala-lang scala3-library_3 3.3.9
org.scala-lang scala3-compiler_3 3.3.9
org.scala-lang scala-library 2.12.18
org.scala-lang scala-compiler 2.12.18
org.scalameta scalafmt-core_2.13 3.11.5
org.apache.hadoop hadoop-client-api 3.4.2
org.apache.hadoop hadoop-client-runtime 3.4.2
org.apache.hadoop hadoop-common 3.4.2
org.apache.hadoop hadoop-hdfs 3.4.2
org.scalatest scalatest_3 3.2.20
org.scalatest scalatest_2.12 3.2.20
org.apache.spark spark-sql_2.12 3.5.8
org.apache.spark spark-core_2.12 3.5.8
org.apache.spark spark-catalyst_2.12 3.5.8
com.lihaoyi upickle_3 4.4.1
com.lihaoyi upickle_2.12 4.4.1
com.lihaoyi ujson_3 4.4.1
com.lihaoyi ujson_2.12 4.4.1
com.eed3si9n sbt-assembly_2.12_1.0 2.5.0
com.github.sbt sbt-native-packager_2.12_1.0 1.13.0
org.scalameta sbt-scalafmt_2.12_1.0 2.6.2
LIST
# Spark parent POM, for the Scala and Hadoop versions Spark itself pins.
curl -sS -m 20 -o "$OUT/maven/spark-parent_2.12-3.5.8.pom" -w 'POM spark-parent http=%{http_code}\n' https://repo1.maven.org/maven2/org/apache/spark/spark-parent_2.12/3.5.8/spark-parent_2.12-3.5.8.pom
echo "POM exit=$?"
# Docker Hub tag metadata only, no image pull.
curl -sS -m 20 -o "$OUT/dockerhub-tag-17.0.20.1_1-jre.json" -w 'HUB tag http=%{http_code}\n' https://hub.docker.com/v2/repositories/library/eclipse-temurin/tags/17.0.20.1_1-jre
echo "HUB exit=$?"
curl -sS -m 20 -o "$OUT/dockerhub-tags-17-jre.json" -w 'HUB list http=%{http_code}\n' 'https://hub.docker.com/v2/repositories/library/eclipse-temurin/tags?name=17.0&page_size=100&ordering=last_updated'
echo "HUB exit=$?"
