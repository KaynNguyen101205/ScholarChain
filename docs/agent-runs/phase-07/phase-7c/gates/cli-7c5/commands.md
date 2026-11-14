# External-JVM CLI evidence: commands (WO-7C-5, record 060)

- This directory archives the run from record 060. The files were copied byte-exactly from
  `modules/storage/target/phase7c-cli-evidence/`.
- The extra-LF fixture was copied from
  `modules/storage/target/adv-index-binding-tool-15881308545325267015/binding-extra-lf.json`.
- The resolved classpath for this run is in `classpath.txt`.

## Setup

Run from `/home/namkhanh/ScholarChain-phase07-storage`.

Classpath:

```
CP=$(sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 --error "export storage/Runtime/fullClasspath" | tail -1)
```

JVM:
- binary: `/usr/lib/jvm/java-17-openjdk-amd64/bin/java`
- version: `openjdk version "17.0.21.0.3" 2026-10-24`

## The three Java processes

Each is a separate JVM. Its exit status was captured with `$?`.

| # | Command (`$J` = the JVM above) | Java exit | Output files |
|---|---|---|---|
| 1 | `$J -cp "$CP" scholarchain.storage.vectors.IndexBindingTool render modules/storage/target/phase7c-cli-evidence/render-input.json modules/storage/target/phase7c-cli-evidence/binding.json` | 0 | `render.stdout`, `render.stderr`, `render.exit` |
| 2 | `$J -cp "$CP" scholarchain.storage.vectors.IndexBindingTool verify modules/storage/target/phase7c-cli-evidence/binding.json` | 0 | `verify.stdout`, `verify.stderr`, `verify.exit` |
| 3 | `$J -cp "$CP" scholarchain.storage.vectors.IndexBindingTool verify modules/storage/target/adv-index-binding-tool-15881308545325267015/binding-extra-lf.json` | 3 | `verify-extra-lf.stdout`, `verify-extra-lf.stderr`, `verify-extra-lf.exit` |

The wrapper shell's own exit status belongs to its last `echo`. It is not any Java process's exit
status.

## Archived files and how they map to the original paths

| Archived file | Original location | Bytes | SHA-256 |
|---|---|---|---|
| `render-input.json` | phase7c-cli-evidence | — | `3f76b327233a77d06b1b18aa9619cb1794613187db09d299bb6f610a85f9db5c` |
| `binding.json` | phase7c-cli-evidence | 898 | `9e8b2779bfb16e7bee2bd2f1d09ab3da7867e2e6ac0f602fb013336953a10f99` |
| `binding-extra-lf.json` | adv-index-binding-tool-15881308545325267015 | 899 | `af3ffdd1f682043be31c0e489f448d5d613176704439385a37d07034f4960aea` |

The extra-LF file is the valid `binding.json` followed by one 0x0A byte.
