# Phase 4F: human authorization of the whitespace exception, staging and one local commit

## Order (human order 6, received 2026-11-04, verbatim)

> I approve preserving the 1,612 trailing-whitespace findings in the
> 18 evidence files listed in proposal 57. This exception applies only
> to those files. Preserve their bytes and report diff --check honestly
> as failing with the approved findings.
>
> Include 57-commit-checks.txt in the commit scope. Finalize the
> proposal, literal allowlist and SHA-256 inventory accordingly.
> If an authorization record is required, include it and report the
> exact final totals and full hashes. Avoid generating further
> untracked verification records outside the finalized scope.
>
> Authorize staging and one normal local commit for the accepted 4F
> scope, subject to these checks:
>
> - main remains at 0bd448ce672f10fbc9d10fda92fd6f8ec089eac8;
> - the reviewed snapshot, delta and archived repository files have
>   not drifted;
> - the finalized scope contains only the approved 4F work and closure
>   records, including 57-commit-checks.txt;
> - stage only through the literal allowlist, never git add -A;
> - verify the exact staged path set and every staged inventory blob;
> - git diff --cached --check reports only the approved 1,612 findings
>   in the 18 listed files, with matching per-file counts.
>
> Use the proposed commit message, updated to state that I approved
> the whitespace exception. Keep Phase 4 and all outstanding items open.
> OpenAlex, Crossref and ORCID are the planned three datasets beyond
> DBLP; a replacement is needed only if one remains unavailable.
>
> If these checks match, commit with hooks enabled, without amend.
> Then verify the commit parent, path set, blobs, message and final
> working-tree status. Report the full commit SHA.
>
> Stop and report any unexpected difference. No push, cleanup, source
> changes, historical-evidence edits or expensive gate reruns without
> drift.

## Orchestrator notes

- **This record is the authorization record.** It is in the commit scope.
- **Whitespace exception:** it applies only to the 18 files and 1,612 lines listed in `57` §3. `git diff --cached --check` is reported as **failing** with exactly those findings. It is not reported as passing.
- **Datasets:** the human states that OpenAlex, Crossref and ORCID are the planned three datasets beyond DBLP, and a replacement is needed only if one stays unavailable. This supersedes the wording in `56` §4.1 ("the third dataset is undecided") and in `next-slice-4f/01` §6 item 3. Those records are not edited. Job 2 (N2) stays **OPEN**: only OpenAlex is normalized, Crossref needs an acquisition order, and ORCID needs DEC-3 and G2.
- **`57-commit-checks.txt`:** its first line says it is "not in the allowlist or inventory". That was true when it was written. This order supersedes it, and the file is kept byte-exact as verification evidence.
- **Drift check before finalizing** (output kept outside the repository, as ordered):
  - HEAD is `0bd448ce672f10fbc9d10fda92fd6f8ec089eac8` on `main`, with 0 staged;
  - `raw-4f-delta.sha256`: 86 of 86 OK;
  - the source path-set snapshot (483 paths) is byte-identical to `gates/s6-2/hashes/s6-2.post.sha256`;
  - the archive is `235f255a…f654`, and 2,189 of 2,189 archived repository files equal the live files;
  - the `57` inventory had 0 failures before finalizing.
- **No expensive gate was rerun,** because nothing drifted.
