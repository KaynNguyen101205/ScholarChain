#!/usr/bin/env python3
"""Builds the synthetic Maven repository used by the F1 boundary probes.

Layout: <repo>/org/synth/<artifact>/1.0/<artifact>-1.0.{jar,pom}
Every POM has no dependencies, except plain-wrapper, which depends on foo_3.3.9.
Each jar holds one text resource, so no Scala library is involved.
"""
import pathlib
import sys
import zipfile

REPO = pathlib.Path(sys.argv[1])
ARTIFACTS = [
    "foo_3", "foo_2.12", "foo_2.13", "foo_2.11", "foo_2.10",
    "foo_3.3.9", "foo_3.3.8", "foo_3.3.9-RC1", "foo_2.12.18", "foo_2.12.17", "foo_2.13.18",
    "foo_sjs1_3", "foo_native0.5_3", "foo_sjs1_2.12", "foo_native0.5_2.12",
    "foo_sjs1_3.3.9", "foo_2.12_1.0",
    "foo_3.1", "foo_3_2.12", "foo_3d", "bar-v3", "netty-tcnative", "hive_3x", "lib_3_core", "x_3",
]
POM = """<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0">
  <modelVersion>4.0.0</modelVersion>
  <groupId>org.synth</groupId>
  <artifactId>{name}</artifactId>
  <version>1.0</version>
  <packaging>jar</packaging>{deps}
</project>
"""
DEP = """
  <dependencies>
    <dependency>
      <groupId>org.synth</groupId>
      <artifactId>{name}</artifactId>
      <version>1.0</version>
    </dependency>
  </dependencies>"""


def write(name, deps=""):
    home = REPO / "org" / "synth" / name / "1.0"
    home.mkdir(parents=True, exist_ok=True)
    (home / f"{name}-1.0.pom").write_text(POM.format(name=name, deps=deps))
    with zipfile.ZipFile(home / f"{name}-1.0.jar", "w") as jar:
        jar.writestr(f"synth/{name}.txt", name + "\n")


for artifact in ARTIFACTS:
    write(artifact)
write("plain-wrapper", DEP.format(name="foo_3.3.9"))
print(f"{len(ARTIFACTS) + 1} artifacts in {REPO}")
