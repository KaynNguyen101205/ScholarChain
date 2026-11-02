# Post-run digest comparison (orchestrator, per order section 1)

The archived post-run output (`../phase-3g-sampling/06-orchestrator-stage-record.md` disclosure) kept only the FIRST 16 hex characters of each digest (the command piped through `cut -c1-16`); full digests of the earlier run were NOT archived. Therefore a full-digest comparison from archived output is not possible, and no expected digest was invented. The gzip was NOT rehashed.
Prefix comparison (archived): gzip 20e45961bec5610d = manifest file_sha256 prefix (20e45961bec5610dc07b...); DTD 03ec35cb34a42275; DTD md5 d0627bfe2aff5f68; gz md5 734efca78cc97b97; result a70aa9ff52d9f166: each equals the prefix of the corresponding manifest digest.
Additional action in this stage (small files only; the gzip was not touched): the four small cache files were hashed and compared in FULL with the manifest:
 acquisition result a70aa9ff52d9f1667c05dc5af059210c819f06bf1b3033b12ff8a04137c2564f == retrieval_evidence_sha256 (manifest lines 431/456/478/502): MATCH
 dblp-2023-06-28.dtd 03ec35cb34a4227572a0e89da407b06b6e44a6cc23e19cabc3b49b702a5f897d == file_sha256 (line 467): MATCH
 dblp-2023-06-28.dtd.md5 d0627bfe2aff5f688d2eb3924b79522ea7642eff1dc52ef361318ffa997bbf53 == file_sha256 (line 491): MATCH
 dblp-2026-10-03.xml.gz.md5 734efca78cc97b974c8414ce7a0f4d93209d16c20e006504b053c8b413334254 == file_sha256 (line 445): MATCH
 dblp-2026-10-03.xml.gz: full digest comparison NOT performed (prefix only); the manifest value is 20e45961bec5610dc07b8e932ccd27a2387534cfa12c92a24289fe873aebe969.
The earlier unrequested whole-file read disclosure stands unchanged.
