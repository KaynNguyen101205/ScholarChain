# Ruling K1: group and conflict keys must be normalization fixed points (orchestrator)

**Source.** test-engineer's exposing gate `t1-contracts` (`15`; `gates/t1/`), which exited 1 with 641 passed and 1 failed. The failed test was "a DOI key in a group or conflict is NFC and lower case (03 s6)".

**Cause.**
- `ExactIdentifierGroup` and `ExactIdentifierConflict` check `normalizedValue` and `normalizedValues` only as tokens.
- `03` §6 says DOI values are NFC, lower case and well formed.
- domain-engineer's report `13` read §6 as not binding on these two records ("checked as a token only"). test-engineer's report `15` read it as binding.

**Ruling. `03` §6 binds both records, and in a stronger, uniform form.** Every key a group or conflict carries must be a **fixed point of the normalizer**, `SourceIdentifierNormalization.normalize(namespace, v) == Some(v)`. This covers:
- the group's `normalizedValue`;
- the conflict's `normalizedValue` scalar;
- every entry of the conflict's `normalizedValues`.

It applies to all four indexable namespaces. A valid normalized DOI, a bare checksum-valid ORCID iD, a bare `A<digits>` and a bare `W<digits>` are fixed points. `10.5555/CONTRACT.SHARED`, an NFD form, `10.5555/cafÉ` and `fixture-openalex:W1` are not.

**Why.**
- An inline group's key is not bound to its members' values: members carry no value, as `15` RISKS notes. An oversize record carries no members at all.
- So the record must itself refuse a key that no observation could ever have produced. The fixed-point rule is the one check that is exact for every namespace and needs no list of special cases.

**Scope.**
- It is additive validation in `ExactIdentifiers.scala`. No wire field changes and no schema version changes, because v1 has never been published.
- Owner: domain-engineer. Gate `c1-check-2`.
- test-engineer then reruns the contract gate as `t1-contracts-2`, adding a test for a non-DOI fixture key, such as `fixture-openalex:W1` in an `openalex-work` group.
- The exposing gate `t1-contracts` is kept as the record of the defect.
