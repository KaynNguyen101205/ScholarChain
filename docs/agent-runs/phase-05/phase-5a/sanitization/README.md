# Sanitized publication history: how a reader verifies it

Human order: record 876, items 1–2. Built by the orchestrator. The tool and the map in this directory are tracked so that any reader of the sanitized branch can rerun every check below.

## What was changed

Exactly one file was substituted, in every commit that contains it: `datasets/sampling-policy/openalex-venue-year-v1.json`. It first appears in original commit `c31f9bc` and is unchanged through original `f8dc8b4`, so it is substituted in 30 commits.

| | SHA-256 | git blob |
|---|---|---|
| Original bytes (held only in the private local history) | `1c010d5caea3e2e41fbd445b051771981316bfdd46d136226c54139c9ead9ef8` | `c19394440c72addb3c5e390d676bd9f7e2821534` |
| Sanitized bytes (on this branch) | `a2e0a470694745c7b22587d892598a4a2d5fa7c1dfe1ea17602fa86363d76fcf` | `2fbba009bd87d8d963c94f1742146d0acc2d9bff` |

The two versions differ only in 10 JSON string values: the DBLP key and OpenAlex work ID of 5 held-out pool-01 work pairs. Each value is replaced in place by `hmac-sha256:<hex>`, a keyed digest whose key is kept outside Git. Every other byte of the file is unchanged.

`datasets/sampling-policy/openalex-venue-year-v1.redaction.json` attests to the substitution. It lists the original and sanitized SHA-256 values, the original git blob, the 10 redacted JSON pointers, the construction, and a key fingerprint.

Every other tree entry, and every commit header and message (author, committer, dates, text), is byte-identical to the original. The base `origin/main` (`234cc8c`) and the first outgoing commit `62fb992`, which predates the file, are unchanged. Commit IDs change only because of the substituted blob and the parents that follow from it.

## Commit map

`commit-map.tsv` has one row per commit, oldest first, with four columns: original commit, sanitized commit, original tree, sanitized tree. Commits that the frozen evidence cites:

| Role | Original | Sanitized |
|---|---|---|
| C4: evaluation code commit; the freeze manifest pins `commit:32b660f…` | `32b660f38778eeee5d4fcd7b6451cae38a1f0eb9` | `2c7ae27…` (see map) |
| C5: freeze commit; record 753's tree `4a797420…` | `d672e2e45082cd3e7a8982d5b69b2bebf26c6369` | `0f2dfbb…` (tree `1ac44202…`) |
| C7: the published held-out report | `6b192f9…` | `1bd0fda…` |
| The commit that introduced the policy | `c31f9bc…` | `bd50212…` |
| Original tip of `main` | `f8dc8b4cda26bdba4980e14c9e7bae982a1ba704` | `07c494e1ddca884ed3bda0e6e3519d1d912d2e53` |

## Check 1: reproduce every original commit ID from this branch alone

```sh
python3 -I -B docs/agent-runs/phase-05/phase-5a/sanitization/history_substitution.py verify \
  234cc8ccafaa29a6a35791bcc91c0465b687d8df <sanitized tip or any later commit> \
  datasets/sampling-policy/openalex-venue-year-v1.json \
  c19394440c72addb3c5e390d676bd9f7e2821534 docs/agent-runs/phase-05/phase-5a/sanitization/commit-map.tsv
```

The base is the fixed commit `234cc8c…`. That was `origin/main` when the branch was built. Do not use the moving ref `origin/main`: once the sanitized branch is published, it would resolve to the sanitized tip and the check would see no commits.

`verify` writes tree objects into the local object store, through `git mktree --missing`. Those trees reference the original policy blob, which is absent, so `git fsck` may report missing blobs for them. The check writes no ref.

For each rewritten commit, the tool:

1. puts the original blob ID back at the policy path with `git mktree --missing`, which needs only the ID and never the original bytes;
2. rebuilds the original commit object, with the original tree and the original parents;
3. checks that the resulting commit ID and tree ID equal the map.

The orchestrator's run printed `31 of 31 original commits reproduced from the sanitized branch: PASS`. It reproduced `32b660f…`, `d672e2e…`, tree `4a797420…` and `6b192f9…`.

Every commit ID and tree ID cited by the freeze manifest, the published report and the records is therefore derivable from this branch, through the one published blob ID.

## Check 2: content pins

Every file that the freeze manifest, the published report or a record pins by SHA-256 is byte-identical on this branch, except the policy file. Running `sha256sum -c` on those pins at the sanitized image of the cited commit, or at the tip, gives the same result as on the original history. This covers:

- the scorer and tool sources;
- the published report;
- every acceptance record;
- the issued orders.

## Limitations: what still depends on the private original

1. **The original policy bytes.** Forty records, the issued acquisition orders, the dataset manifest and the b1/b2 batch records pin the policy as `1c010d5c…`. On this branch, a reader can verify the following:
   - that the attestation maps the pinned value to the sanitized file;
   - that the sanitized file hashes to `a2e0a470…`;
   - that it contains only the 10 digest strings at the attested pointers;
   - that the original blob ID reproduces every original tree (check 1).

   The private input rebuilds the original bytes deterministically: `redact_venue_year_exclusions.py verify --private <path>` gives SHA-256 `1c010d5c…` and blob `c1939444…`.

   **Concealment is not provided** (record 909, review 907 C-1). The original bytes can also be recovered without the key:
   - the sanitized policy's `pairs_derived_from`, and four records on this branch (80, 108, 110, and the 123 diff), state the derivation rule;
   - the two tracked samples the rule uses are already published;
   - applying the rule and trying at most 5! = 120 pair orders, a reader can confirm the result against the published `1c010d5c…` (pinned in about 40 acceptance and evidence records, whose bytes must not change) or against `c1939444…`.

   The redaction removes the explicit plaintext list, and the audit finding with it. It does not make pool-01 membership unrecoverable. Whether to publish on that basis is the human's decision.
2. **Full-tree content scans.** The L3 leakage counts recorded at the freeze tree (`4a797420…`, record 753) were taken over the original bytes. Rescanning the sanitized image of that tree finds the same tree ID through check 1, but different content in exactly the 10 redacted values. The recorded counts can be reproduced only on the private original commit, or with the private input.
3. **Intermediate commits.** On this branch, each commit from the sanitized image of `c31f9bc` through the sanitized image of `f8dc8b4` contains the sanitized policy together with the dataset validator, capture script and tests of its own time. Those versions compare the policy file against `1c010d5c…`, so checking out such a commit and running its own dataset validator or its policy-pin tests reports a policy hash mismatch.

   Two facts still hold. The executed versions of the validator and the capture script are byte-identical to the originals: their pinned SHA-256 values, such as validator `0cffcf79…`, verify at the sanitized commits. The tip of this branch carries the attestation-aware consumer.
4. **Commands and tests that name an original commit ID.** Many tracked records contain replay commands of the form `git show <original commit>:<path>`. The intermediate sanitized commits also carry the tests of their own time, which name original commit IDs: for example `a57de70e…` (the b2 DRAFT) and `4255f3b2…` (b1). A clone that holds only the sanitized branch lacks those commits, so these commands and tests fail there.

   To replay one, map the original ID to its sanitized image with `commit-map.tsv`. For any path other than the policy file, the sanitized image has byte-identical content. At the tip, the tests already use the sanitized IDs (record 905). No required verification depends on an original commit beyond this mapping, except the content-level items in limitations 1 and 2.
5. **The C4 worktree and the private run artifacts stay local.** These are the detached worktree at the original `32b660f`, the private evaluation directory and the evaluator inputs. They were not changed, and they reproduce the published result from the original bytes.
