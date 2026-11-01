#!/usr/bin/env python3
"""Builds the synthetic Maven repository used by the build-gate cases.

Usage: python3 -I synth_repo.py <repo directory>

Layout: <repo>/org/synth/<artifact>/1.0/<artifact>-1.0.{jar,pom}
Every POM has no dependency, except plain-wrapper, which depends on foo_3.3.9.
Each jar holds one text resource, so no Scala library comes in with it.
"""
import pathlib
import sys
import zipfile

ARTIFACTS = [
    "foo_3",
    "foo_2.12",
    "foo_3.3.9",
    "foo_2.12.17",
    "foo_sjs1_3",
    "foo_2.12_1.0",
    "foo_3d",
    "lib_3_core",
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

DEPENDENCY = """
  <dependencies>
    <dependency>
      <groupId>org.synth</groupId>
      <artifactId>{name}</artifactId>
      <version>1.0</version>
    </dependency>
  </dependencies>"""


def write(repo, name, deps=""):
    home = repo / "org" / "synth" / name / "1.0"
    home.mkdir(parents=True, exist_ok=True)
    (home / f"{name}-1.0.pom").write_text(POM.format(name=name, deps=deps))
    with zipfile.ZipFile(home / f"{name}-1.0.jar", "w") as jar:
        jar.writestr(f"synth/{name}.txt", name + "\n")


def main():
    repo = pathlib.Path(sys.argv[1])
    for artifact in ARTIFACTS:
        write(repo, artifact)
    write(repo, "plain-wrapper", DEPENDENCY.format(name="foo_3.3.9"))
    print(f"{len(ARTIFACTS) + 1} artifacts in {repo}")


if __name__ == "__main__":
    main()
