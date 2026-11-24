# Record 026a: P8-S13 documentation fix and review P8-CR13 (APPROVE)

## P8-S13 (storage-engineer, documentation only, STATUS: COMPLETE)

Only `modules/storage/EMBEDDING-LOCAL.md` changed: `64690a10...dfbc` -> `8d8069a9a31cd4cb0072255ff9147c77492ab81ed44c79db72397e4815848cb3`
(verified). No `.scala` file changed in this order (verified: `EmbeddingIngestion.scala` `93736766...`,
`MetadataRecords.scala` `c507f351...`). No sbt run. Edits: resume branch 3 (~407-411), PB1 residual 1
(~606-611), Authority rule (~712-726): "never changes" now covers only the compared source-document fields;
the metadata `runId`, the uncompared provenance `runId` (record 023 rule 3) and the identity-bound `textHash`
can change; CM-6c (Rb -> Ra) stated.

## P8-CR13 (code-reviewer), verdict APPROVE

The CR12 LOW finding is resolved in the Markdown; the three passages match `reconcileOne`/`compose`
(`EmbeddingIngestion.scala:703-790`) and `sourceDocumentDigest` (`MetadataRecords.scala:143-164`); no sentence
still makes the unqualified claim. INFO: I-1 the provenance row of the field-class table (~702) could add "(rule
below)" or "`runId` not compared"; I-2 "nothing changes for the chunk" (~744) means nothing is written;
I-3 the deferred scaladoc `MetadataRecords.scala:175-176` remains an open follow-up; I-4 the `reconcileCarried`
scaladoc is consistent.
