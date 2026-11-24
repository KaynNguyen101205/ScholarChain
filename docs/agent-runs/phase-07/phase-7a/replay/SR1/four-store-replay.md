# Phase 7A four-store replay and partial-failure experiment (LOCAL FIXTURE RESULTS)

- Synthetic fixture only; fakes model only the record-003 behaviors each store documents. AWS RESULTS: NOT RUN.
- Every load uses a fresh loader over retained fake backends; nothing remembers earlier calls.
- Counts: S3 objects (6 artifacts + manifest + completion pointer); Neptune load files; DynamoDB items (6 EntityLinkCache + 6 ArtifactRegistry + 1 EvidenceBundle); S3 Vectors vectors (5 in 3 indexes). retried counts extra attempts.
- After a lost acknowledgement the retry finds this load's own write, so created is a lower bound.
- Interrupted loads: S3 crash after 3 object writes; Neptune after 16 element inserts; DynamoDB after 5 item writes; S3 Vectors after 3 vector writes (one batch partially applied).
- Rows labelled idempotency compare key sets and content hashes whose expected values the code under test computes from a clean input: they show that repeats and recoveries converge to the clean state, not that the clean state is correct.

Rows: 188. Mismatches: 0.

| Store | Step | Metric | Expected | Actual | Match |
|---|---|---|---|---|---|
| S3 | 1 clean load | created/unchanged/rejected/retried/failed | created=8 unchanged=0 rejected=0 retried=0 failed=0 | created=8 unchanged=0 rejected=0 retried=0 failed=0 | yes |
| S3 | 1 clean load | logical count | 8 | 8 | yes |
| S3 | 1 clean load | stable key set (idempotency; expected from the code under test) | 8 keys, sha256:f21cb4aee46711d90a8dbe953b6b8aec3ae362776967a6b58ef47a6867adac58 | 8 keys, sha256:f21cb4aee46711d90a8dbe953b6b8aec3ae362776967a6b58ef47a6867adac58 | yes |
| S3 | 1 clean load | canonical content hash (idempotency; expected from the code under test) | sha256:355251b27207d9fa32766ae5aae19407e12e7c984cd3ec65027bd4cd5af6a7db | sha256:355251b27207d9fa32766ae5aae19407e12e7c984cd3ec65027bd4cd5af6a7db | yes |
| S3 | 1 clean load | completion | consumable through its completion pointer | consumable through its completion pointer | yes |
| S3 | 1 clean load | evidence pointer -> supporting works | dblp:synthetic/phase7a/work-1,dblp:synthetic/phase7a/work-2 | dblp:synthetic/phase7a/work-1,dblp:synthetic/phase7a/work-2 | yes |
| S3 | 2 identical repeat | created/unchanged/rejected/retried/failed | created=0 unchanged=8 rejected=0 retried=0 failed=0 | created=0 unchanged=8 rejected=0 retried=0 failed=0 | yes |
| S3 | 2 identical repeat | logical count | 8 | 8 | yes |
| S3 | 2 identical repeat | stable key set (idempotency; expected from the code under test) | 8 keys, sha256:f21cb4aee46711d90a8dbe953b6b8aec3ae362776967a6b58ef47a6867adac58 | 8 keys, sha256:f21cb4aee46711d90a8dbe953b6b8aec3ae362776967a6b58ef47a6867adac58 | yes |
| S3 | 2 identical repeat | canonical content hash (idempotency; expected from the code under test) | sha256:355251b27207d9fa32766ae5aae19407e12e7c984cd3ec65027bd4cd5af6a7db | sha256:355251b27207d9fa32766ae5aae19407e12e7c984cd3ec65027bd4cd5af6a7db | yes |
| S3 | 2 identical repeat | completion | consumable through its completion pointer | consumable through its completion pointer | yes |
| S3 | 2 identical repeat | evidence pointer -> supporting works | dblp:synthetic/phase7a/work-1,dblp:synthetic/phase7a/work-2 | dblp:synthetic/phase7a/work-1,dblp:synthetic/phase7a/work-2 | yes |
| S3 | 3 interrupted load | outcome | interrupted (SimulatedCrash) | interrupted (SimulatedCrash) | yes |
| S3 | 3 interrupted load | logical count | 3 | 3 | yes |
| S3 | 3 interrupted load | stored items are a subset of the clean state, each with clean content | yes | yes | yes |
| S3 | 3 interrupted load | completion | not consumable | not consumable | yes |
| S3 | 3 interrupted load | evidence pointer -> supporting works | unresolved | unresolved | yes |
| S3 | 4 recovery, fresh loader | created/unchanged/rejected/retried/failed | created=5 unchanged=3 rejected=0 retried=0 failed=0 | created=5 unchanged=3 rejected=0 retried=0 failed=0 | yes |
| S3 | 4 recovery, fresh loader | logical count | 8 | 8 | yes |
| S3 | 4 recovery, fresh loader | stable key set (idempotency; expected from the code under test) | 8 keys, sha256:f21cb4aee46711d90a8dbe953b6b8aec3ae362776967a6b58ef47a6867adac58 | 8 keys, sha256:f21cb4aee46711d90a8dbe953b6b8aec3ae362776967a6b58ef47a6867adac58 | yes |
| S3 | 4 recovery, fresh loader | canonical content hash (idempotency; expected from the code under test) | sha256:355251b27207d9fa32766ae5aae19407e12e7c984cd3ec65027bd4cd5af6a7db | sha256:355251b27207d9fa32766ae5aae19407e12e7c984cd3ec65027bd4cd5af6a7db | yes |
| S3 | 4 recovery, fresh loader | completion | consumable through its completion pointer | consumable through its completion pointer | yes |
| S3 | 4 recovery, fresh loader | evidence pointer -> supporting works | dblp:synthetic/phase7a/work-1,dblp:synthetic/phase7a/work-2 | dblp:synthetic/phase7a/work-1,dblp:synthetic/phase7a/work-2 | yes |
| S3 | 5 further replay | created/unchanged/rejected/retried/failed | created=0 unchanged=8 rejected=0 retried=0 failed=0 | created=0 unchanged=8 rejected=0 retried=0 failed=0 | yes |
| S3 | 5 further replay | logical count | 8 | 8 | yes |
| S3 | 5 further replay | stable key set (idempotency; expected from the code under test) | 8 keys, sha256:f21cb4aee46711d90a8dbe953b6b8aec3ae362776967a6b58ef47a6867adac58 | 8 keys, sha256:f21cb4aee46711d90a8dbe953b6b8aec3ae362776967a6b58ef47a6867adac58 | yes |
| S3 | 5 further replay | canonical content hash (idempotency; expected from the code under test) | sha256:355251b27207d9fa32766ae5aae19407e12e7c984cd3ec65027bd4cd5af6a7db | sha256:355251b27207d9fa32766ae5aae19407e12e7c984cd3ec65027bd4cd5af6a7db | yes |
| S3 | 5 further replay | completion | consumable through its completion pointer | consumable through its completion pointer | yes |
| S3 | 5 further replay | evidence pointer -> supporting works | dblp:synthetic/phase7a/work-1,dblp:synthetic/phase7a/work-2 | dblp:synthetic/phase7a/work-1,dblp:synthetic/phase7a/work-2 | yes |
| S3 | 6 lost acknowledgement | created/unchanged/rejected/retried/failed | created=7 unchanged=1 rejected=0 retried=1 failed=0 | created=7 unchanged=1 rejected=0 retried=1 failed=0 | yes |
| S3 | 6 lost acknowledgement | logical count | 8 | 8 | yes |
| S3 | 6 lost acknowledgement | stable key set (idempotency; expected from the code under test) | 8 keys, sha256:f21cb4aee46711d90a8dbe953b6b8aec3ae362776967a6b58ef47a6867adac58 | 8 keys, sha256:f21cb4aee46711d90a8dbe953b6b8aec3ae362776967a6b58ef47a6867adac58 | yes |
| S3 | 6 lost acknowledgement | canonical content hash (idempotency; expected from the code under test) | sha256:355251b27207d9fa32766ae5aae19407e12e7c984cd3ec65027bd4cd5af6a7db | sha256:355251b27207d9fa32766ae5aae19407e12e7c984cd3ec65027bd4cd5af6a7db | yes |
| S3 | 6 lost acknowledgement | completion | consumable through its completion pointer | consumable through its completion pointer | yes |
| S3 | 6 lost acknowledgement | evidence pointer -> supporting works | dblp:synthetic/phase7a/work-1,dblp:synthetic/phase7a/work-2 | dblp:synthetic/phase7a/work-1,dblp:synthetic/phase7a/work-2 | yes |
| Neptune | 1 clean load | created/unchanged/rejected/retried/failed | created=10 unchanged=0 rejected=0 retried=0 failed=0 | created=10 unchanged=0 rejected=0 retried=0 failed=0 | yes |
| Neptune | 1 clean load | staged load objects (10 CSV + manifest) | created=11 unchanged=0 rejected=0 retried=0 failed=0 | created=11 unchanged=0 rejected=0 retried=0 failed=0 | yes |
| Neptune | 1 clean load | COAUTHORED_WITH duplicates and weight | 1 relationship, jointPublicationCount=2 | 1 relationship, jointPublicationCount=2 | yes |
| Neptune | 1 clean load | logical count | 31 | 31 | yes |
| Neptune | 1 clean load | stable key set (idempotency; expected from the code under test) | 31 keys, sha256:65a92e9a79bea08094196b1cbaa80b09f980a2d8d362e2eba68c55f4b6b81132 | 31 keys, sha256:65a92e9a79bea08094196b1cbaa80b09f980a2d8d362e2eba68c55f4b6b81132 | yes |
| Neptune | 1 clean load | canonical content hash (idempotency; expected from the code under test) | sha256:6c2e82194273cd340b3b387218bbe257eb069c60905335a04fc92a7e93e4fba2 | sha256:6c2e82194273cd340b3b387218bbe257eb069c60905335a04fc92a7e93e4fba2 | yes |
| Neptune | 1 clean load | completion | 10/10 load files loaded | 10/10 load files loaded | yes |
| Neptune | 1 clean load | evidence pointer -> supporting works | dblp:synthetic/phase7a/work-1,dblp:synthetic/phase7a/work-2; Work nodes AUTHORED by both endpoints | dblp:synthetic/phase7a/work-1,dblp:synthetic/phase7a/work-2; Work nodes AUTHORED by both endpoints | yes |
| Neptune | 2 identical repeat | created/unchanged/rejected/retried/failed | created=0 unchanged=10 rejected=0 retried=0 failed=0 | created=0 unchanged=10 rejected=0 retried=0 failed=0 | yes |
| Neptune | 2 identical repeat | staged load objects (10 CSV + manifest) | created=0 unchanged=11 rejected=0 retried=0 failed=0 | created=0 unchanged=11 rejected=0 retried=0 failed=0 | yes |
| Neptune | 2 identical repeat | COAUTHORED_WITH duplicates and weight | 1 relationship, jointPublicationCount=2 | 1 relationship, jointPublicationCount=2 | yes |
| Neptune | 2 identical repeat | logical count | 31 | 31 | yes |
| Neptune | 2 identical repeat | stable key set (idempotency; expected from the code under test) | 31 keys, sha256:65a92e9a79bea08094196b1cbaa80b09f980a2d8d362e2eba68c55f4b6b81132 | 31 keys, sha256:65a92e9a79bea08094196b1cbaa80b09f980a2d8d362e2eba68c55f4b6b81132 | yes |
| Neptune | 2 identical repeat | canonical content hash (idempotency; expected from the code under test) | sha256:6c2e82194273cd340b3b387218bbe257eb069c60905335a04fc92a7e93e4fba2 | sha256:6c2e82194273cd340b3b387218bbe257eb069c60905335a04fc92a7e93e4fba2 | yes |
| Neptune | 2 identical repeat | completion | 10/10 load files loaded | 10/10 load files loaded | yes |
| Neptune | 2 identical repeat | evidence pointer -> supporting works | dblp:synthetic/phase7a/work-1,dblp:synthetic/phase7a/work-2; Work nodes AUTHORED by both endpoints | dblp:synthetic/phase7a/work-1,dblp:synthetic/phase7a/work-2; Work nodes AUTHORED by both endpoints | yes |
| Neptune | 3 interrupted load | outcome | interrupted (SimulatedCrash) | interrupted (SimulatedCrash) | yes |
| Neptune | 3 interrupted load | logical count | 16 | 16 | yes |
| Neptune | 3 interrupted load | stored items are a subset of the clean state, each with clean content | yes | yes | yes |
| Neptune | 3 interrupted load | completion | 5/10 load files loaded | 5/10 load files loaded | yes |
| Neptune | 3 interrupted load | evidence pointer -> supporting works | unresolved | unresolved | yes |
| Neptune | 4 recovery, fresh loader | created/unchanged/rejected/retried/failed | created=5 unchanged=5 rejected=0 retried=0 failed=0 | created=5 unchanged=5 rejected=0 retried=0 failed=0 | yes |
| Neptune | 4 recovery, fresh loader | staged load objects (10 CSV + manifest) | created=0 unchanged=11 rejected=0 retried=0 failed=0 | created=0 unchanged=11 rejected=0 retried=0 failed=0 | yes |
| Neptune | 4 recovery, fresh loader | COAUTHORED_WITH duplicates and weight | 1 relationship, jointPublicationCount=2 | 1 relationship, jointPublicationCount=2 | yes |
| Neptune | 4 recovery, fresh loader | logical count | 31 | 31 | yes |
| Neptune | 4 recovery, fresh loader | stable key set (idempotency; expected from the code under test) | 31 keys, sha256:65a92e9a79bea08094196b1cbaa80b09f980a2d8d362e2eba68c55f4b6b81132 | 31 keys, sha256:65a92e9a79bea08094196b1cbaa80b09f980a2d8d362e2eba68c55f4b6b81132 | yes |
| Neptune | 4 recovery, fresh loader | canonical content hash (idempotency; expected from the code under test) | sha256:6c2e82194273cd340b3b387218bbe257eb069c60905335a04fc92a7e93e4fba2 | sha256:6c2e82194273cd340b3b387218bbe257eb069c60905335a04fc92a7e93e4fba2 | yes |
| Neptune | 4 recovery, fresh loader | completion | 10/10 load files loaded | 10/10 load files loaded | yes |
| Neptune | 4 recovery, fresh loader | evidence pointer -> supporting works | dblp:synthetic/phase7a/work-1,dblp:synthetic/phase7a/work-2; Work nodes AUTHORED by both endpoints | dblp:synthetic/phase7a/work-1,dblp:synthetic/phase7a/work-2; Work nodes AUTHORED by both endpoints | yes |
| Neptune | 5 further replay | created/unchanged/rejected/retried/failed | created=0 unchanged=10 rejected=0 retried=0 failed=0 | created=0 unchanged=10 rejected=0 retried=0 failed=0 | yes |
| Neptune | 5 further replay | staged load objects (10 CSV + manifest) | created=0 unchanged=11 rejected=0 retried=0 failed=0 | created=0 unchanged=11 rejected=0 retried=0 failed=0 | yes |
| Neptune | 5 further replay | COAUTHORED_WITH duplicates and weight | 1 relationship, jointPublicationCount=2 | 1 relationship, jointPublicationCount=2 | yes |
| Neptune | 5 further replay | logical count | 31 | 31 | yes |
| Neptune | 5 further replay | stable key set (idempotency; expected from the code under test) | 31 keys, sha256:65a92e9a79bea08094196b1cbaa80b09f980a2d8d362e2eba68c55f4b6b81132 | 31 keys, sha256:65a92e9a79bea08094196b1cbaa80b09f980a2d8d362e2eba68c55f4b6b81132 | yes |
| Neptune | 5 further replay | canonical content hash (idempotency; expected from the code under test) | sha256:6c2e82194273cd340b3b387218bbe257eb069c60905335a04fc92a7e93e4fba2 | sha256:6c2e82194273cd340b3b387218bbe257eb069c60905335a04fc92a7e93e4fba2 | yes |
| Neptune | 5 further replay | completion | 10/10 load files loaded | 10/10 load files loaded | yes |
| Neptune | 5 further replay | evidence pointer -> supporting works | dblp:synthetic/phase7a/work-1,dblp:synthetic/phase7a/work-2; Work nodes AUTHORED by both endpoints | dblp:synthetic/phase7a/work-1,dblp:synthetic/phase7a/work-2; Work nodes AUTHORED by both endpoints | yes |
| Neptune | 6 lost acknowledgement | created/unchanged/rejected/retried/failed | created=0 unchanged=10 rejected=0 retried=1 failed=0 | created=0 unchanged=10 rejected=0 retried=1 failed=0 | yes |
| Neptune | 6 lost acknowledgement | staged load objects (10 CSV + manifest) | created=11 unchanged=0 rejected=0 retried=0 failed=0 | created=11 unchanged=0 rejected=0 retried=0 failed=0 | yes |
| Neptune | 6 lost acknowledgement | COAUTHORED_WITH duplicates and weight | 1 relationship, jointPublicationCount=2 | 1 relationship, jointPublicationCount=2 | yes |
| Neptune | 6 lost acknowledgement | logical count | 31 | 31 | yes |
| Neptune | 6 lost acknowledgement | stable key set (idempotency; expected from the code under test) | 31 keys, sha256:65a92e9a79bea08094196b1cbaa80b09f980a2d8d362e2eba68c55f4b6b81132 | 31 keys, sha256:65a92e9a79bea08094196b1cbaa80b09f980a2d8d362e2eba68c55f4b6b81132 | yes |
| Neptune | 6 lost acknowledgement | canonical content hash (idempotency; expected from the code under test) | sha256:6c2e82194273cd340b3b387218bbe257eb069c60905335a04fc92a7e93e4fba2 | sha256:6c2e82194273cd340b3b387218bbe257eb069c60905335a04fc92a7e93e4fba2 | yes |
| Neptune | 6 lost acknowledgement | completion | 10/10 load files loaded | 10/10 load files loaded | yes |
| Neptune | 6 lost acknowledgement | evidence pointer -> supporting works | dblp:synthetic/phase7a/work-1,dblp:synthetic/phase7a/work-2; Work nodes AUTHORED by both endpoints | dblp:synthetic/phase7a/work-1,dblp:synthetic/phase7a/work-2; Work nodes AUTHORED by both endpoints | yes |
| DynamoDB | 1 clean load | created/unchanged/rejected/retried/failed | created=13 unchanged=0 rejected=0 retried=0 failed=0 | created=13 unchanged=0 rejected=0 retried=0 failed=0 | yes |
| DynamoDB | 1 clean load | logical count | 13 | 13 | yes |
| DynamoDB | 1 clean load | stable key set (idempotency; expected from the code under test) | 13 keys, sha256:52a8224fcfdf7daee908e92fef50b135ef559a44f77099c9f1bdb0c349a467af | 13 keys, sha256:52a8224fcfdf7daee908e92fef50b135ef559a44f77099c9f1bdb0c349a467af | yes |
| DynamoDB | 1 clean load | canonical content hash (idempotency; expected from the code under test) | sha256:4cc97e5a813fe6d7b92be6c621c0e02dfb1d24dd678f844454af955371c3eb19 | sha256:4cc97e5a813fe6d7b92be6c621c0e02dfb1d24dd678f844454af955371c3eb19 | yes |
| DynamoDB | 1 clean load | completion | 13/13 items readable and valid | 13/13 items readable and valid | yes |
| DynamoDB | 1 clean load | evidence pointer -> supporting works | dblp:synthetic/phase7a/work-1,dblp:synthetic/phase7a/work-2 | dblp:synthetic/phase7a/work-1,dblp:synthetic/phase7a/work-2 | yes |
| DynamoDB | 2 identical repeat | created/unchanged/rejected/retried/failed | created=0 unchanged=13 rejected=0 retried=0 failed=0 | created=0 unchanged=13 rejected=0 retried=0 failed=0 | yes |
| DynamoDB | 2 identical repeat | logical count | 13 | 13 | yes |
| DynamoDB | 2 identical repeat | stable key set (idempotency; expected from the code under test) | 13 keys, sha256:52a8224fcfdf7daee908e92fef50b135ef559a44f77099c9f1bdb0c349a467af | 13 keys, sha256:52a8224fcfdf7daee908e92fef50b135ef559a44f77099c9f1bdb0c349a467af | yes |
| DynamoDB | 2 identical repeat | canonical content hash (idempotency; expected from the code under test) | sha256:4cc97e5a813fe6d7b92be6c621c0e02dfb1d24dd678f844454af955371c3eb19 | sha256:4cc97e5a813fe6d7b92be6c621c0e02dfb1d24dd678f844454af955371c3eb19 | yes |
| DynamoDB | 2 identical repeat | completion | 13/13 items readable and valid | 13/13 items readable and valid | yes |
| DynamoDB | 2 identical repeat | evidence pointer -> supporting works | dblp:synthetic/phase7a/work-1,dblp:synthetic/phase7a/work-2 | dblp:synthetic/phase7a/work-1,dblp:synthetic/phase7a/work-2 | yes |
| DynamoDB | 3 interrupted load | outcome | interrupted (SimulatedCrash) | interrupted (SimulatedCrash) | yes |
| DynamoDB | 3 interrupted load | logical count | 5 | 5 | yes |
| DynamoDB | 3 interrupted load | stored items are a subset of the clean state, each with clean content | yes | yes | yes |
| DynamoDB | 3 interrupted load | completion | 5/13 items readable and valid | 5/13 items readable and valid | yes |
| DynamoDB | 3 interrupted load | evidence pointer -> supporting works | unresolved | unresolved | yes |
| DynamoDB | 4 recovery, fresh loader | created/unchanged/rejected/retried/failed | created=8 unchanged=5 rejected=0 retried=0 failed=0 | created=8 unchanged=5 rejected=0 retried=0 failed=0 | yes |
| DynamoDB | 4 recovery, fresh loader | logical count | 13 | 13 | yes |
| DynamoDB | 4 recovery, fresh loader | stable key set (idempotency; expected from the code under test) | 13 keys, sha256:52a8224fcfdf7daee908e92fef50b135ef559a44f77099c9f1bdb0c349a467af | 13 keys, sha256:52a8224fcfdf7daee908e92fef50b135ef559a44f77099c9f1bdb0c349a467af | yes |
| DynamoDB | 4 recovery, fresh loader | canonical content hash (idempotency; expected from the code under test) | sha256:4cc97e5a813fe6d7b92be6c621c0e02dfb1d24dd678f844454af955371c3eb19 | sha256:4cc97e5a813fe6d7b92be6c621c0e02dfb1d24dd678f844454af955371c3eb19 | yes |
| DynamoDB | 4 recovery, fresh loader | completion | 13/13 items readable and valid | 13/13 items readable and valid | yes |
| DynamoDB | 4 recovery, fresh loader | evidence pointer -> supporting works | dblp:synthetic/phase7a/work-1,dblp:synthetic/phase7a/work-2 | dblp:synthetic/phase7a/work-1,dblp:synthetic/phase7a/work-2 | yes |
| DynamoDB | 5 further replay | created/unchanged/rejected/retried/failed | created=0 unchanged=13 rejected=0 retried=0 failed=0 | created=0 unchanged=13 rejected=0 retried=0 failed=0 | yes |
| DynamoDB | 5 further replay | logical count | 13 | 13 | yes |
| DynamoDB | 5 further replay | stable key set (idempotency; expected from the code under test) | 13 keys, sha256:52a8224fcfdf7daee908e92fef50b135ef559a44f77099c9f1bdb0c349a467af | 13 keys, sha256:52a8224fcfdf7daee908e92fef50b135ef559a44f77099c9f1bdb0c349a467af | yes |
| DynamoDB | 5 further replay | canonical content hash (idempotency; expected from the code under test) | sha256:4cc97e5a813fe6d7b92be6c621c0e02dfb1d24dd678f844454af955371c3eb19 | sha256:4cc97e5a813fe6d7b92be6c621c0e02dfb1d24dd678f844454af955371c3eb19 | yes |
| DynamoDB | 5 further replay | completion | 13/13 items readable and valid | 13/13 items readable and valid | yes |
| DynamoDB | 5 further replay | evidence pointer -> supporting works | dblp:synthetic/phase7a/work-1,dblp:synthetic/phase7a/work-2 | dblp:synthetic/phase7a/work-1,dblp:synthetic/phase7a/work-2 | yes |
| DynamoDB | 6 lost acknowledgement | created/unchanged/rejected/retried/failed | created=12 unchanged=1 rejected=0 retried=1 failed=0 | created=12 unchanged=1 rejected=0 retried=1 failed=0 | yes |
| DynamoDB | 6 lost acknowledgement | logical count | 13 | 13 | yes |
| DynamoDB | 6 lost acknowledgement | stable key set (idempotency; expected from the code under test) | 13 keys, sha256:52a8224fcfdf7daee908e92fef50b135ef559a44f77099c9f1bdb0c349a467af | 13 keys, sha256:52a8224fcfdf7daee908e92fef50b135ef559a44f77099c9f1bdb0c349a467af | yes |
| DynamoDB | 6 lost acknowledgement | canonical content hash (idempotency; expected from the code under test) | sha256:4cc97e5a813fe6d7b92be6c621c0e02dfb1d24dd678f844454af955371c3eb19 | sha256:4cc97e5a813fe6d7b92be6c621c0e02dfb1d24dd678f844454af955371c3eb19 | yes |
| DynamoDB | 6 lost acknowledgement | completion | 13/13 items readable and valid | 13/13 items readable and valid | yes |
| DynamoDB | 6 lost acknowledgement | evidence pointer -> supporting works | dblp:synthetic/phase7a/work-1,dblp:synthetic/phase7a/work-2 | dblp:synthetic/phase7a/work-1,dblp:synthetic/phase7a/work-2 | yes |
| S3 Vectors | 1 clean load | created/unchanged/rejected/retried/failed | created=5 unchanged=0 rejected=0 retried=0 failed=0 | created=5 unchanged=0 rejected=0 retried=0 failed=0 | yes |
| S3 Vectors | 1 clean load | text objects in ordinary S3 | created=5 unchanged=0 rejected=0 retried=0 failed=0 | created=5 unchanged=0 rejected=0 retried=0 failed=0 | yes |
| S3 Vectors | 1 clean load | logical count | 5 | 5 | yes |
| S3 Vectors | 1 clean load | stable key set (idempotency; expected from the code under test) | 5 keys, sha256:eb4a7af7e89dade2e2b7a636afd90e52c3eda2214a1fe010994da111cb819553 | 5 keys, sha256:eb4a7af7e89dade2e2b7a636afd90e52c3eda2214a1fe010994da111cb819553 | yes |
| S3 Vectors | 1 clean load | canonical content hash (idempotency; expected from the code under test) | sha256:9269dbfb4745b208abf8b486085c34b245f325b677478cac4f7003bc4bb309d1 | sha256:9269dbfb4745b208abf8b486085c34b245f325b677478cac4f7003bc4bb309d1 | yes |
| S3 Vectors | 1 clean load | completion | 5/5 vectors stored identically, text resolved by hash | 5/5 vectors stored identically, text resolved by hash | yes |
| S3 Vectors | 1 clean load | evidence pointer -> supporting works | dblp:synthetic/phase7a/work-1,dblp:synthetic/phase7a/work-2 | dblp:synthetic/phase7a/work-1,dblp:synthetic/phase7a/work-2 | yes |
| S3 Vectors | 2 identical repeat | created/unchanged/rejected/retried/failed | created=0 unchanged=5 rejected=0 retried=0 failed=0 | created=0 unchanged=5 rejected=0 retried=0 failed=0 | yes |
| S3 Vectors | 2 identical repeat | text objects in ordinary S3 | created=0 unchanged=5 rejected=0 retried=0 failed=0 | created=0 unchanged=5 rejected=0 retried=0 failed=0 | yes |
| S3 Vectors | 2 identical repeat | logical count | 5 | 5 | yes |
| S3 Vectors | 2 identical repeat | stable key set (idempotency; expected from the code under test) | 5 keys, sha256:eb4a7af7e89dade2e2b7a636afd90e52c3eda2214a1fe010994da111cb819553 | 5 keys, sha256:eb4a7af7e89dade2e2b7a636afd90e52c3eda2214a1fe010994da111cb819553 | yes |
| S3 Vectors | 2 identical repeat | canonical content hash (idempotency; expected from the code under test) | sha256:9269dbfb4745b208abf8b486085c34b245f325b677478cac4f7003bc4bb309d1 | sha256:9269dbfb4745b208abf8b486085c34b245f325b677478cac4f7003bc4bb309d1 | yes |
| S3 Vectors | 2 identical repeat | completion | 5/5 vectors stored identically, text resolved by hash | 5/5 vectors stored identically, text resolved by hash | yes |
| S3 Vectors | 2 identical repeat | evidence pointer -> supporting works | dblp:synthetic/phase7a/work-1,dblp:synthetic/phase7a/work-2 | dblp:synthetic/phase7a/work-1,dblp:synthetic/phase7a/work-2 | yes |
| S3 Vectors | 3 interrupted load | outcome | interrupted (SimulatedCrash) | interrupted (SimulatedCrash) | yes |
| S3 Vectors | 3 interrupted load | logical count | 3 | 3 | yes |
| S3 Vectors | 3 interrupted load | stored items are a subset of the clean state, each with clean content | yes | yes | yes |
| S3 Vectors | 3 interrupted load | completion | 3/5 vectors stored identically, text resolved by hash | 3/5 vectors stored identically, text resolved by hash | yes |
| S3 Vectors | 3 interrupted load | evidence pointer -> supporting works | unresolved | unresolved | yes |
| S3 Vectors | 4 recovery, fresh loader | created/unchanged/rejected/retried/failed | created=2 unchanged=3 rejected=0 retried=0 failed=0 | created=2 unchanged=3 rejected=0 retried=0 failed=0 | yes |
| S3 Vectors | 4 recovery, fresh loader | text objects in ordinary S3 | created=1 unchanged=4 rejected=0 retried=0 failed=0 | created=1 unchanged=4 rejected=0 retried=0 failed=0 | yes |
| S3 Vectors | 4 recovery, fresh loader | logical count | 5 | 5 | yes |
| S3 Vectors | 4 recovery, fresh loader | stable key set (idempotency; expected from the code under test) | 5 keys, sha256:eb4a7af7e89dade2e2b7a636afd90e52c3eda2214a1fe010994da111cb819553 | 5 keys, sha256:eb4a7af7e89dade2e2b7a636afd90e52c3eda2214a1fe010994da111cb819553 | yes |
| S3 Vectors | 4 recovery, fresh loader | canonical content hash (idempotency; expected from the code under test) | sha256:9269dbfb4745b208abf8b486085c34b245f325b677478cac4f7003bc4bb309d1 | sha256:9269dbfb4745b208abf8b486085c34b245f325b677478cac4f7003bc4bb309d1 | yes |
| S3 Vectors | 4 recovery, fresh loader | completion | 5/5 vectors stored identically, text resolved by hash | 5/5 vectors stored identically, text resolved by hash | yes |
| S3 Vectors | 4 recovery, fresh loader | evidence pointer -> supporting works | dblp:synthetic/phase7a/work-1,dblp:synthetic/phase7a/work-2 | dblp:synthetic/phase7a/work-1,dblp:synthetic/phase7a/work-2 | yes |
| S3 Vectors | 5 further replay | created/unchanged/rejected/retried/failed | created=0 unchanged=5 rejected=0 retried=0 failed=0 | created=0 unchanged=5 rejected=0 retried=0 failed=0 | yes |
| S3 Vectors | 5 further replay | text objects in ordinary S3 | created=0 unchanged=5 rejected=0 retried=0 failed=0 | created=0 unchanged=5 rejected=0 retried=0 failed=0 | yes |
| S3 Vectors | 5 further replay | logical count | 5 | 5 | yes |
| S3 Vectors | 5 further replay | stable key set (idempotency; expected from the code under test) | 5 keys, sha256:eb4a7af7e89dade2e2b7a636afd90e52c3eda2214a1fe010994da111cb819553 | 5 keys, sha256:eb4a7af7e89dade2e2b7a636afd90e52c3eda2214a1fe010994da111cb819553 | yes |
| S3 Vectors | 5 further replay | canonical content hash (idempotency; expected from the code under test) | sha256:9269dbfb4745b208abf8b486085c34b245f325b677478cac4f7003bc4bb309d1 | sha256:9269dbfb4745b208abf8b486085c34b245f325b677478cac4f7003bc4bb309d1 | yes |
| S3 Vectors | 5 further replay | completion | 5/5 vectors stored identically, text resolved by hash | 5/5 vectors stored identically, text resolved by hash | yes |
| S3 Vectors | 5 further replay | evidence pointer -> supporting works | dblp:synthetic/phase7a/work-1,dblp:synthetic/phase7a/work-2 | dblp:synthetic/phase7a/work-1,dblp:synthetic/phase7a/work-2 | yes |
| S3 Vectors | 6 lost acknowledgement | created/unchanged/rejected/retried/failed | created=3 unchanged=2 rejected=0 retried=2 failed=0 | created=3 unchanged=2 rejected=0 retried=2 failed=0 | yes |
| S3 Vectors | 6 lost acknowledgement | text objects in ordinary S3 | created=5 unchanged=0 rejected=0 retried=0 failed=0 | created=5 unchanged=0 rejected=0 retried=0 failed=0 | yes |
| S3 Vectors | 6 lost acknowledgement | logical count | 5 | 5 | yes |
| S3 Vectors | 6 lost acknowledgement | stable key set (idempotency; expected from the code under test) | 5 keys, sha256:eb4a7af7e89dade2e2b7a636afd90e52c3eda2214a1fe010994da111cb819553 | 5 keys, sha256:eb4a7af7e89dade2e2b7a636afd90e52c3eda2214a1fe010994da111cb819553 | yes |
| S3 Vectors | 6 lost acknowledgement | canonical content hash (idempotency; expected from the code under test) | sha256:9269dbfb4745b208abf8b486085c34b245f325b677478cac4f7003bc4bb309d1 | sha256:9269dbfb4745b208abf8b486085c34b245f325b677478cac4f7003bc4bb309d1 | yes |
| S3 Vectors | 6 lost acknowledgement | completion | 5/5 vectors stored identically, text resolved by hash | 5/5 vectors stored identically, text resolved by hash | yes |
| S3 Vectors | 6 lost acknowledgement | evidence pointer -> supporting works | dblp:synthetic/phase7a/work-1,dblp:synthetic/phase7a/work-2 | dblp:synthetic/phase7a/work-1,dblp:synthetic/phase7a/work-2 | yes |
| Cross-store | A1 clean publication | outcome | published | published | yes |
| Cross-store | A1 clean publication | stage actions | S3 loaded from PENDING; NEPTUNE loaded from PENDING; S3_VECTORS loaded from PENDING; DYNAMODB loaded from PENDING | S3 loaded from PENDING; NEPTUNE loaded from PENDING; S3_VECTORS loaded from PENDING; DYNAMODB loaded from PENDING | yes |
| Cross-store | A1 clean publication | ledger | run PUBLISHED; S3 VERIFIED, NEPTUNE VERIFIED, S3_VECTORS VERIFIED, DYNAMODB VERIFIED | run PUBLISHED; S3 VERIFIED, NEPTUNE VERIFIED, S3_VECTORS VERIFIED, DYNAMODB VERIFIED | yes |
| Cross-store | A1 clean publication | last object written | local-fixture-bucket/zone-reports/runs/run=run-31d1b67903273e03efc7ccaecf17c2f7/_PUBLISHED.json | local-fixture-bucket/zone-reports/runs/run=run-31d1b67903273e03efc7ccaecf17c2f7/_PUBLISHED.json | yes |
| Cross-store | A1 clean publication | publication pointer | Created | Created | yes |
| Cross-store | A1 clean publication | run | consumable | consumable | yes |
| Cross-store | A1 clean publication | Neptune content hash (idempotency; expected from the code under test) | sha256:6c2e82194273cd340b3b387218bbe257eb069c60905335a04fc92a7e93e4fba2 | sha256:6c2e82194273cd340b3b387218bbe257eb069c60905335a04fc92a7e93e4fba2 | yes |
| Cross-store | A1 clean publication | DynamoDB content hash (idempotency; expected from the code under test) | sha256:4cc97e5a813fe6d7b92be6c621c0e02dfb1d24dd678f844454af955371c3eb19 | sha256:4cc97e5a813fe6d7b92be6c621c0e02dfb1d24dd678f844454af955371c3eb19 | yes |
| Cross-store | A1 clean publication | S3 Vectors content hash (idempotency; expected from the code under test) | sha256:9269dbfb4745b208abf8b486085c34b245f325b677478cac4f7003bc4bb309d1 | sha256:9269dbfb4745b208abf8b486085c34b245f325b677478cac4f7003bc4bb309d1 | yes |
| Cross-store | A2 identical replay | outcome | published | published | yes |
| Cross-store | A2 identical replay | stage actions | no stage loaded | no stage loaded | yes |
| Cross-store | A2 identical replay | publication pointer | Unchanged | Unchanged | yes |
| Cross-store | B1 crash in S3_VECTORS stage | outcome | interrupted (SimulatedCrash) | interrupted (SimulatedCrash) | yes |
| Cross-store | B1 crash in S3_VECTORS stage | ledger | run LOADING; S3 VERIFIED, NEPTUNE VERIFIED, S3_VECTORS LOADING, DYNAMODB PENDING | run LOADING; S3 VERIFIED, NEPTUNE VERIFIED, S3_VECTORS LOADING, DYNAMODB PENDING | yes |
| Cross-store | B1 crash in S3_VECTORS stage | run | not consumable | not consumable | yes |
| Cross-store | B2 recovery | outcome | published | published | yes |
| Cross-store | B2 recovery | stage actions | S3 skipped: VERIFIED; NEPTUNE skipped: VERIFIED; S3_VECTORS loaded from LOADING; DYNAMODB loaded from PENDING | S3 skipped: VERIFIED; NEPTUNE skipped: VERIFIED; S3_VECTORS loaded from LOADING; DYNAMODB loaded from PENDING | yes |
| Cross-store | B2 recovery | ledger | run PUBLISHED; S3 VERIFIED, NEPTUNE VERIFIED, S3_VECTORS VERIFIED, DYNAMODB VERIFIED | run PUBLISHED; S3 VERIFIED, NEPTUNE VERIFIED, S3_VECTORS VERIFIED, DYNAMODB VERIFIED | yes |
| Cross-store | B2 recovery | run | consumable | consumable | yes |
| Cross-store | B2 recovery | S3 Vectors content hash (idempotency; expected from the code under test) | sha256:9269dbfb4745b208abf8b486085c34b245f325b677478cac4f7003bc4bb309d1 | sha256:9269dbfb4745b208abf8b486085c34b245f325b677478cac4f7003bc4bb309d1 | yes |
| Cross-store | C1 NEPTUNE stage fails | outcome | not published | not published | yes |
| Cross-store | C1 NEPTUNE stage fails | ledger | run FAILED; S3 VERIFIED, NEPTUNE FAILED, S3_VECTORS PENDING, DYNAMODB PENDING | run FAILED; S3 VERIFIED, NEPTUNE FAILED, S3_VECTORS PENDING, DYNAMODB PENDING | yes |
| Cross-store | C1 NEPTUNE stage fails | run | not consumable | not consumable | yes |
| Cross-store | C2 recovery | outcome | published | published | yes |
| Cross-store | C2 recovery | stage actions | S3 skipped: VERIFIED; NEPTUNE loaded from FAILED; S3_VECTORS loaded from PENDING; DYNAMODB loaded from PENDING | S3 skipped: VERIFIED; NEPTUNE loaded from FAILED; S3_VECTORS loaded from PENDING; DYNAMODB loaded from PENDING | yes |
| Cross-store | C2 recovery | ledger | run PUBLISHED; S3 VERIFIED, NEPTUNE VERIFIED, S3_VECTORS VERIFIED, DYNAMODB VERIFIED | run PUBLISHED; S3 VERIFIED, NEPTUNE VERIFIED, S3_VECTORS VERIFIED, DYNAMODB VERIFIED | yes |
| Cross-store | D1 crash before the pointer | outcome | interrupted (SimulatedCrash) | interrupted (SimulatedCrash) | yes |
| Cross-store | D1 crash before the pointer | ledger | run PUBLISHED; S3 VERIFIED, NEPTUNE VERIFIED, S3_VECTORS VERIFIED, DYNAMODB VERIFIED | run PUBLISHED; S3 VERIFIED, NEPTUNE VERIFIED, S3_VECTORS VERIFIED, DYNAMODB VERIFIED | yes |
| Cross-store | D1 crash before the pointer | run | not consumable | not consumable | yes |
| Cross-store | D2 recovery | outcome | published | published | yes |
| Cross-store | D2 recovery | stage actions | no stage loaded | no stage loaded | yes |
| Cross-store | D2 recovery | publication pointer | Created | Created | yes |
| Cross-store | D2 recovery | run | consumable | consumable | yes |
