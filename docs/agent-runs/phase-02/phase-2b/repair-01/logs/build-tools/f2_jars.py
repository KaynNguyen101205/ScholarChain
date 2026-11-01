#!/usr/bin/env python3
"""Builds the F2 merge fixtures. Usage: f2_jars.py <fixtures-f2 directory>"""
import pathlib, sys, zipfile
home = pathlib.Path(sys.argv[1])
out = home / "jars"
out.mkdir(exist_ok=True)
base = (home / "classes-base/org/synth/mr/Versioned.class").read_bytes()
v17 = (home / "classes-v17/org/synth/mr/Versioned.class").read_bytes()
SIGS = ["SIGNER.SF", "SIGNER.RSA", "SIGNER.DSA", "SIGNER.EC", "SIG-SYNTH", "lower.sf"]
PLUGIN = "META-INF/org/apache/logging/log4j/core/config/plugins/Log4j2Plugins.dat"
SERVICE = "META-INF/services/org.synth.Service"
def jar(name, entries):
    with zipfile.ZipFile(out / name, "w") as z:
        for path, data in entries.items():
            z.writestr(path, data)
common = {"META-INF/MANIFEST.MF": "Manifest-Version: 1.0\n", "shared/Same.class": b"identical"}
for s in SIGS:
    common["META-INF/" + s] = "sig"
jar("ok-a.jar", {**common,
    "META-INF/INDEX.LIST": "JarIndex-Version: 1.0\n",
    SERVICE: "org.synth.impl.A\norg.synth.impl.Shared\n",
    "META-INF/native/linux-x86_64/libsynth.so": b"\x7fELFsynth",
    PLUGIN: b"plugin-data-a",
    "org/synth/mr/Versioned.class": base,
    "META-INF/versions/17/org/synth/mr/Versioned.class": v17,
    "META-INF/versions/9/module-info.class": b"mod",
    "module-info.class": b"mod-a",
    "META-INF/LICENSE": "license a\n", "META-INF/NOTICE": "notice a\n", "LICENSE": "root license a\n",
    "META-INF/maven/org.synth/a/pom.properties": "version=1\n",
    "reference.conf": "a = 1\n"})
jar("ok-b.jar", {**common,
    SERVICE: "org.synth.impl.B\norg.synth.impl.Shared\n",
    "module-info.class": b"mod-b",
    "META-INF/LICENSE": "license b\n", "META-INF/NOTICE": "notice b\n", "LICENSE": "root license b\n",
    "META-INF/nested/keep.rsa": "not a signature location\n",
    "META-INF/maven/org.synth/b/pom.properties": "version=1\n",
    "reference.conf": "b = 2\n"})
for kind, path in [("class", "org/synth/Clash.class"), ("plugin", PLUGIN),
                   ("native", "META-INF/native/libclash.so"),
                   ("mr", "META-INF/versions/17/org/synth/Clash.class")]:
    jar(f"conflict-{kind}-a.jar", {path: b"bytes-a"})
    jar(f"conflict-{kind}-b.jar", {path: b"bytes-b"})
print(sorted(p.name for p in out.iterdir()))
