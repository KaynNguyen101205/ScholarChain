#!/usr/bin/env bash
OUT=/home/namkhanh/ScholarChain/target/phase-2b-logs/deps
mkdir -p "$OUT/pom" "$OUT/vendor"
pom() { # path name
  curl -sS -m 20 -o "$OUT/pom/$2" -w "POM $2 http=%{http_code}\n" "https://repo1.maven.org/maven2/$1/$2"
}
pom org/apache/spark/spark-parent_2.12/3.5.9 spark-parent_2.12-3.5.9.pom
pom com/lihaoyi/upickle_2.12/4.4.1 upickle_2.12-4.4.1.pom
pom com/lihaoyi/upickle_2.12/4.4.3 upickle_2.12-4.4.3.pom
pom com/lihaoyi/upickle_3/4.4.1 upickle_3-4.4.1.pom
pom com/lihaoyi/upickle_3/4.4.3 upickle_3-4.4.3.pom
pom org/scalatest/scalatest_2.12/3.2.20 scalatest_2.12-3.2.20.pom
pom org/scalatest/scalatest_3/3.2.20 scalatest_3-3.2.20.pom
pom org/apache/hadoop/hadoop-project/3.4.2 hadoop-project-3.4.2.pom
pom org/apache/hadoop/hadoop-project/3.4.3 hadoop-project-3.4.3.pom
curl -sS -m 20 -L -o "$OUT/vendor/spark-security.html" -w 'VENDOR spark-security http=%{http_code}\n' https://spark.apache.org/security.html
curl -sS -m 20 -L -o "$OUT/vendor/hadoop-cve-list.html" -w 'VENDOR hadoop-cve http=%{http_code}\n' https://hadoop.apache.org/cve_list.html
curl -sS -m 20 -L -o "$OUT/vendor/spark-release-3-5-9.html" -w 'VENDOR spark-3.5.9 http=%{http_code}\n' https://spark.apache.org/releases/spark-release-3-5-9.html
curl -sS -m 20 -L -o "$OUT/vendor/hadoop-release-3.4.3.html" -w 'VENDOR hadoop-3.4.3 http=%{http_code}\n' https://hadoop.apache.org/release/3.4.3.html
