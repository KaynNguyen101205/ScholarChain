# Record 557: b2-lane commit result (human order 556 §1, approving record 555 D1–D4)

Orchestrator, observed.

- **Commit:** `4aec975631231849e7604aba8d8812aa385e9c1e`. Parent `f4771b29d61f7a14d4fd60b98971f00265a47e19`; that HEAD was rechecked before staging, with an empty index.
- **Pre-stage recheck:**
  - Inventory sha256 bbb48147…, unchanged.
  - All 42 working-file blobs match `inventory.sha256` (`sha256sum -c`).
  - `jobs-md-lane-only.patch` applied to `HEAD:JOBS.md` gives 0b05f876…, the inventory value.
  - Allowlist (44) = inventory paths + `inventory.sha256`.
- **Staging:** `git apply --cached commit-b2-lane/jobs-md-lane-only.patch`, then `git add` of the other 43 allowlisted paths.
  - Staged names equal the allowlist: 41 A, 3 M.
  - Every staged blob equals the inventory, and the staged `inventory.sha256` is bbb48147….
- **After the commit:**
  - Committed paths equal the allowlist, and every committed blob equals the inventory.
  - The raw commit message is byte-identical to `commit-message.txt`.
  - The index is empty.
- **Working `JOBS.md`:** unchanged at 1076f067…. Its difference from the new HEAD is exactly the A17 hunks (the HEAD^→69569a52 changed lines, line for line), so the A17 hunks are preserved for P5.
- **Approved decisions as applied:**
  - D1: 40 whitespace context lines committed byte-for-byte.
  - D2: `pool/` excluded; a reviewed label-free builder copy outside `pool/` is a separate later deliverable.
  - D3: the dangling citations are tracked below.
  - D4: records naming the gold-directory path included.
- **Unresolved citations to track:** 256, 268, 435, 456 and 499 (P3); 500, 521, 530 and 534 (dataset b2 lane); 169 (outside both); 05 (always excluded).
- **Push:** none. `main` is 7 ahead of `origin/main`.
