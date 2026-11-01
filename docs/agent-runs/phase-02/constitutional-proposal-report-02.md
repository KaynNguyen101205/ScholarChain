STATUS: COMPLETE (narrow revision, proposal only). I ran no commands and changed no files. There are three one-for-one line replacements, so all hunk headers and counts stay as they were. `guard-dangerous.sh` and `guard-cases.tsv` are untouched, so no guard authority opens beyond `project/versions.properties`.

## Replacement 1: docs/agents.md, `project/*` refinement

OLD:
```text
+- `project/*` belongs to `build-engineer`, except that version values in the single dependency ledger, `project/versions.properties`, belong to `dependency-updater`. `build-engineer` creates the ledger, owns its structure (keys, layout, and how the build reads it), and sets the initial values during Phase 2 creation. After that, `dependency-updater` changes version values only.
```

NEW:
```text
+- `project/*` belongs to `build-engineer`, except that version values of existing keys in the single dependency ledger, `project/versions.properties`, belong to `dependency-updater`. `build-engineer` creates the ledger, owns its structure (keys, layout, and how the build reads it), and sets the first value of a new key inside a structural work order, in any phase. `dependency-updater` updates version values of keys that already exist, and nothing else in the ledger.
```

## Replacement 2: build-engineer.md, ledger law

OLD:
```text
+- You create the version ledger and own its structure. `dependency-updater` owns its version values after creation. Details are in `docs/agents.md`.
```

NEW:
```text
+- You create the version ledger, own its structure, and set the first value of a new key inside a structural work order. `dependency-updater` updates the values of existing keys. Details are in `docs/agents.md`.
```

## Replacement 3: dependency-updater.md, first law

OLD:
```text
+- Change version values only, at the ledger path `project/versions.properties`, using Edit, never Write. Never change its keys or layout. For a structure change or a missing ledger, return `BLOCKED-ON` for `build-engineer`.
```

NEW:
```text
+- Change version values of existing keys only, at the ledger path `project/versions.properties`, using Edit, never Write. Never add a key or change keys or layout. For a missing key, a structure change, or a missing ledger, return `BLOCKED-ON` for `build-engineer`.
```

## Item 3: build-engineer.md Refusal line

No change. A first value is structural work, not version-only maintenance, so "other than mirror updates" stays correct. The mirror law's "This is your only version-only work." also stays true. Adding wording here would duplicate Replacement 2.

## Consistency check, by reading only

**Previous report text that this revision supersedes:**
- Open issue 3 (new ledger keys after Phase 2) is resolved by the human decision. Remove it.
- Section 2 and Section 4 are unchanged. The only widening is still the `dependency-updater` path.

**Still true, no replacement needed:**
- The mirror bullet in `docs/agents.md`. Mirror ownership is unchanged.
- The "Ledger writes" limits row. Adding a key is a structure edit, so "cannot separate structure edits from value edits" covers it, and the guard will not stop `dependency-updater` from adding a key. Only the role law and code review do.
- The frontmatter descriptions, and the matrix row for `dependency-updater` ("Version values in the approved dependency ledger"). That row is general and the refinement narrows it.
- The `dependency-updater` Refusal line and Procedure step 3.

**New items for a human:**
- **Gate gap:** a first value set by `build-engineer` does not pass the `dependency-updater` gate of vulnerability review. Its gate is only `sbt check` and code review. I did not add a rule because the decision does not cover this. A human may want the review to cover first values.
- **Mirrored keys:** the first ledger value of a mirrored key, and its mirror, are both set by `build-engineer` in the structural work order. That fits the decision, and no separate rule is needed.

## Verification

Everything is NOT RUN: `git apply --check`, `bash -n`, the executable-bit check, `test-guard.sh`, and `validate-agent-files.sh`. Nothing here is a PASS for the proposed state.

## Ratification

Awaiting human ratification.
