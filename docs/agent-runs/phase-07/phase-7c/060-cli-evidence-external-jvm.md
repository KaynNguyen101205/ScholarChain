# Record 060: WO-7C-5 external-JVM CLI evidence (orchestrator, owner-authorized option 2)

- This run was authorized by the owner on 2026-11-14, under option 2: project-local output under
  `modules/storage/target/`, with nothing written to the scratchpad.
- It is a new, separate execution. It does not cure or close PD-7C-5 (record 053 §3 and its
  addendum), which remains open.
- Acceptance and commit are still pending.

## 1. Preconditions

- **Reviewed source unchanged.** `sha256sum -c gates/check-7c5/pre-check.sha256` reports 5/5 OK, so
  the reviewed and tested files are byte-identical to record 059. The passing 7,052-test gate
  (record 058) and the R11 review (record 057) therefore still apply.
- **Output directory.** A new directory, `modules/storage/target/phase7c-cli-evidence/`, holds all of
  this task's output. It is git-ignored build output.
- **Fixture input.**
  - The orchestrator wrote `render-input.json` with the Write tool. Its content is the synthetic input
    from the acceptance package: the `IndexBindingToolAdversarialSpec` render input, with shuffled
    keys, irregular whitespace and `embeddingModel` `adv-model-"q"\v1`.
  - Its hash is `3f76b327233a77d06b1b18aa9619cb1794613187db09d299bb6f610a85f9db5c`.
  - `cmp` shows it is byte-identical to the test's `render-input.json` from the final-gate run, in
    `modules/storage/target/adv-index-binding-tool-18399511242380520077/`.
- **Classpath.**
  - Exported from the existing compiled snapshot with
    `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 --error "export storage/Runtime/fullClasspath"`.
  - The last line was captured into a shell variable and also saved to
    `phase7c-cli-evidence/classpath.txt`. The export's stderr was empty.
- **JVM.** `/usr/lib/jvm/java-17-openjdk-amd64/bin/java`, version `openjdk version "17.0.21.0.3"
  2026-10-24`.

## 2. The three separate JVM processes

Each `java` process was started separately. Its own exit status (`$?`) was written to a `.exit`
file, and its stdout and stderr were redirected to files. These are the raw logs, kept in
`phase7c-cli-evidence/`.

The surrounding Bash shell finished with exit 0. That status belongs to the final `echo` of the
wrapper script, **not** to any Java process.

| # | argv after `java -cp "$CP"` | Java exit | stdout | stderr |
|---|---|---|---|---|
| 1 | `scholarchain.storage.vectors.IndexBindingTool render modules/storage/target/phase7c-cli-evidence/render-input.json modules/storage/target/phase7c-cli-evidence/binding.json` | **0** | `render: CREATED output=modules/storage/target/phase7c-cli-evidence/binding.json bytes=898 sha256:9e8b2779bfb16e7bee2bd2f1d09ab3da7867e2e6ac0f602fb013336953a10f99` | (empty) |
| 2 | `scholarchain.storage.vectors.IndexBindingTool verify modules/storage/target/phase7c-cli-evidence/binding.json` | **0** | `verify: OK path=modules/storage/target/phase7c-cli-evidence/binding.json bytes=898 sha256:9e8b2779bfb16e7bee2bd2f1d09ab3da7867e2e6ac0f602fb013336953a10f99` | (empty) |
| 3 | `scholarchain.storage.vectors.IndexBindingTool verify modules/storage/target/adv-index-binding-tool-15881308545325267015/binding-extra-lf.json` | **3** | (empty) | `verify: INVALID path=modules/storage/target/adv-index-binding-tool-15881308545325267015/binding-extra-lf.json bytes=899 sha256:af3ffdd1f682043be31c0e489f448d5d613176704439385a37d07034f4960aea` followed by `  binding bytes are not the canonical rendering of their content` |

Raw log files and their hashes:

| File | Hash |
|---|---|
| `render.exit` | `9a271f2a…` (contents `0`) |
| `render.stdout` | `2c4fec92…` |
| `render.stderr` | empty |
| `verify.exit` | `9a271f2a…` (contents `0`) |
| `verify.stdout` | `d6caa25e…` |
| `verify.stderr` | empty |
| `verify-extra-lf.exit` | `1121cfcc…` (contents `3`) |
| `verify-extra-lf.stdout` | empty |
| `verify-extra-lf.stderr` | `0bb5b0cb…` |

## 3. Independent measurement

The orchestrator used `stat`, `sha256sum`, `cmp`, `tail` and `od` on the raw bytes, without the tool.

**`phase7c-cli-evidence/binding.json`:**
- 898 bytes;
- `sha256:9e8b2779bfb16e7bee2bd2f1d09ab3da7867e2e6ac0f602fb013336953a10f99`;
- mode `-rw-r--r--` (0644, as R10-1 requires).

This meets the required 898 bytes and digest.

**Extra-LF fixture** (`…/adv-index-binding-tool-15881308545325267015/binding-extra-lf.json`):
- 899 bytes;
- `sha256:af3ffdd1f682043be31c0e489f448d5d613176704439385a37d07034f4960aea`;
- `cmp -n 898` shows its first 898 bytes equal the CLI-generated `binding.json`;
- its last byte is `0a`.

It is therefore exactly the valid file followed by one 0x0A byte. This meets the required 899 bytes,
exit 3 and digest.

## 4. Equality with the coordinator evidence

`cmp` shows the CLI-generated `binding.json` is byte-identical to both files the final-gate run used
(record 058):

| Test file | Used by |
|---|---|
| `…/adv-index-binding-tool-18399511242380520077/binding.json` | item 1: seeded at the locator; `execute` Published; stored `bindingSha256` = `sha256:9e8b2779…0f99` |
| `…/adv-index-binding-tool-15881308545325267015/binding.json` | item 2: the valid file that the extra-LF fixture was derived from |

The extra-LF fixture verified in JVM 3 is the exact file whose 899 bytes item 2 seeded. Item 2's
`execute` result was `TargetsRefused` before dispatch, with A=5 and B=P=C=0.

**The equality is established, so the coordinator evidence in records 054, 058 and 059 is reused
unchanged. No integration case was rerun.**

## 5. Literal P13 commands

Run from the worktree root `/home/namkhanh/ScholarChain-phase07-storage`, using the resolved
classpath from this run.

```
CP='/home/namkhanh/ScholarChain-phase07-storage/modules/storage/target/scala-3.3.9/classes:/home/namkhanh/ScholarChain-phase07-storage/modules/core/target/scala-3.3.9/classes:/home/namkhanh/.cache/coursier/v1/https/repo1.maven.org/maven2/org/scala-lang/scala3-library_3/3.3.9/scala3-library_3-3.3.9.jar:/home/namkhanh/.cache/coursier/v1/https/repo1.maven.org/maven2/com/lihaoyi/upickle_3/4.4.1/upickle_3-4.4.1.jar:/home/namkhanh/.cache/coursier/v1/https/repo1.maven.org/maven2/com/typesafe/config/1.4.9/config-1.4.9.jar:/home/namkhanh/.cache/coursier/v1/https/repo1.maven.org/maven2/org/scala-lang/scala-library/2.13.18/scala-library-2.13.18.jar:/home/namkhanh/.cache/coursier/v1/https/repo1.maven.org/maven2/com/lihaoyi/ujson_3/4.4.1/ujson_3-4.4.1.jar:/home/namkhanh/.cache/coursier/v1/https/repo1.maven.org/maven2/com/lihaoyi/upack_3/4.4.1/upack_3-4.4.1.jar:/home/namkhanh/.cache/coursier/v1/https/repo1.maven.org/maven2/com/lihaoyi/upickle-implicits_3/4.4.1/upickle-implicits_3-4.4.1.jar:/home/namkhanh/.cache/coursier/v1/https/repo1.maven.org/maven2/com/lihaoyi/upickle-core_3/4.4.1/upickle-core_3-4.4.1.jar:/home/namkhanh/.cache/coursier/v1/https/repo1.maven.org/maven2/com/lihaoyi/geny_3/1.1.1/geny_3-1.1.1.jar'
/usr/lib/jvm/java-17-openjdk-amd64/bin/java -cp "$CP" scholarchain.storage.vectors.IndexBindingTool render modules/storage/target/phase7c-cli-evidence/render-input.json modules/storage/target/phase7c-cli-evidence/binding.json
/usr/lib/jvm/java-17-openjdk-amd64/bin/java -cp "$CP" scholarchain.storage.vectors.IndexBindingTool verify modules/storage/target/phase7c-cli-evidence/binding.json
/usr/lib/jvm/java-17-openjdk-amd64/bin/java -cp "$CP" scholarchain.storage.vectors.IndexBindingTool verify modules/storage/target/adv-index-binding-tool-15881308545325267015/binding-extra-lf.json
```

**Notes on these commands:**
- The classpath is specific to this machine and this compiled snapshot. On another machine,
  regenerate it with the `export storage/Runtime/fullClasspath` command shown in §1.
- Re-running `render` now that `binding.json` exists would print UNCHANGED with exit 0, because the
  bytes are identical.

## 6. Remaining gaps

- **Not committed.** The output under `modules/storage/target/` is git-ignored build output. It would
  not be committed, and a `clean` would remove it. The values that matter are recorded here.
- **Fake ports only.** The coordinator evidence still comes from fake ports, and AWS was not run.
- **PD-7C-5 stays open.** No operation in this run was denied.
