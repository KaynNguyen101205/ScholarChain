#!/usr/bin/env python3
"""Same path and different bytes, under names the license and README rules could capture."""
import pathlib, sys, zipfile
out = pathlib.Path(sys.argv[1])
PATHS = ["org/synth/License.class", "org/synth/License.tasty", "org/synth/notice.json",
         "org/synth/Notice.scala", "org/synth/README.class", "org/synth/Readme.tasty"]
for i, path in enumerate(PATHS):
    for side in "ab":
        with zipfile.ZipFile(out / f"name{i}-{side}.jar", "w") as z:
            z.writestr(path, f"{path} {side}")
print(PATHS)
