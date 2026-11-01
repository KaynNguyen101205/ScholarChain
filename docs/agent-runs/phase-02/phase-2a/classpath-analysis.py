#!/usr/bin/env python3
"""Classify the exported sbt classpaths. Reads logs/verification/06 and 08. Application and meta-build separately."""
import re, sys, os
base = os.path.join(os.path.dirname(os.path.abspath(__file__)), "logs", "verification")
projects = "core core212 hadoop entityResolution sparkAnalytics storage rag services contractTests".split()
configs = "Compile Runtime Test".split()
def cplines(name):
    return [l.strip() for l in open(os.path.join(base, name), errors="replace") if l.startswith("/")]
lines = cplines("06-classpath-export.log")
order = [(p, c) for p in projects for c in configs]
print(f"exported classpaths: {len(lines)} of {len(order)} expected")
if len(lines) != len(order): sys.exit("count mismatch")
fail = 0
for (p, c), line in zip(order, lines):
    es = line.split(":")
    names = [e.rsplit("/", 1)[-1] for e in es]
    jars = [n for n in names if n.endswith(".jar")]
    internal = sorted({re.sub(r"^.*ScholarChain/", "", e) for e in es if not e.endswith(".jar")})
    s3 = [n for n in jars if re.search(r"(_3-|scala3-|tasty-)", n)]
    s212 = [n for n in jars if "_2.12" in n]
    s213 = [n for n in jars if "_2.13" in n]
    lib = sorted(n for n in jars if re.match(r"scala-(library|reflect)", n))
    spark = [n for n in jars if n.startswith("spark-")]
    hadoopj = [n for n in jars if n.startswith("hadoop-")]
    aws = [n for n in jars if re.search(r"aws", n)]
    print(f"\n{p}/{c}: {len(es)} entries, _3 {len(s3)}, _2.12 {len(s212)}, _2.13 {len(s213)}, spark {len(spark)}, hadoop {len(hadoopj)}, aws-named {len(aws)}")
    print("  scala libs:", lib, [n for n in s3 if n.startswith("scala3-library")])
    print("  internal:", internal)
    if aws: print("  aws-named jars:", aws)
    if s213: print("  _2.13 jars:", s213[:12])
    spark_branch = p in ("core212", "sparkAnalytics")
    if spark_branch and s3: fail += 1; print("  VIOLATION Scala 3 on Spark branch:", s3)
    if spark_branch and any("modules/core/target" in i for i in internal): fail += 1; print("  VIOLATION core on Spark branch")
    if not spark_branch and s212: fail += 1; print("  VIOLATION _2.12 on Scala 3 project:", s212)
    if not spark_branch and any(".variants/core212" in i for i in internal): fail += 1; print("  VIOLATION core212 on Scala 3 project")
    if p == "sparkAnalytics" and c == "Compile" and not any(".variants/core212" in i for i in internal): fail += 1; print("  VIOLATION no core212")
print("\napplication boundary violations:", fail)
meta = [l for l in cplines("08-metabuild.log") if ":" in l]
print("\nMETA-BUILD (sbt plugin classpath, not an application config):")
for line in meta:
    names = [e.rsplit("/", 1)[-1] for e in line.split(":")]
    print(" entries", len(names), "_2.12", sum("_2.12" in n for n in names), "_3", sum(bool(re.search(r"_3-", n)) for n in names),
          "plugins", sorted(n for n in names if re.search(r"sbt-(scalafmt|assembly|native-packager)", n)))
