# Record 350: test-engineer 5A-TE-20 — BLOCKED-ON (safety classifier stop); order 347 not carried out

Stored by the orchestrator. Order `347`.

**Owner report:** a safety classifier stopped the run partway through and withheld the rest of the response; the owner wrote no tests, modified no probes, and did not retry the stopped step in another form. Read-only actions only (listed phase-5a, read records 330 and 346, `sha256sum` of the code under test and tests/datasets files, `git status --short tests/`, read the two guard files). Code under test matches the order (guard 438aad1c…, child sitecustomize 10f2bbe1…, test_cli_and_offline 413287c3…, test_egress_guard b1823ef5…); `tests/datasets/test_network_inspection_probes.py` unchanged (daa9d34e…, record 330). No permission or hook refusal; no network, sbt, scratch or /tmp file, write under datasets/**, or read of the human return file or gold directory.

**State:** tests/datasets still reports the 34 expected static-probe failures (record 346); the independent attempt-to-defeat review and false-positive review of the runtime guard requested by order 347 have not been done.

**Orchestrator disposition:** the order is not re-issued or reworded to get past the classifier. It is returned to the human with options: (a) narrow order 347 to converting the existing 34 probes into defensive regression tests that assert the guard refuses each form (no new bypass development); (b) rely on code review (order 348, running) for the guard and leave the 34 static probes as documented expected failures; (c) other direction from the human.
