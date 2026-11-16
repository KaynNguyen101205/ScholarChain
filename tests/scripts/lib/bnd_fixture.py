"""tests/scripts/lib/bnd_fixture.py: fixtures for the BND cases (WO-P13-T1B).

Owner: test-engineer. Writes only the output path named on its command line.
  preview <out> <variant>       a synthetic P12 output preview (shape of
                                infra/terraform/examples/v0-serving-v1-preparing.output.preview.json
                                at P12 e5dfa84; FICTIONAL values, LOCAL_PREVIEW). Variants:
                                ok, rid-mismatch, lidx-mismatch, locator-key, relative-key,
                                namespace, unknown-entry-key, unknown-binding-key, extra-wire-field
  tar <kind> <member file> <out>  an archive for archive-extract. Kinds: canonical, wrong-name,
                                extra-member, symlink, hardlink, directory, fifo, header-mtime,
                                header-mode, pax, traversal, gnu-format
  tamper-tar <archive>          rewrites <archive> IN PLACE as the canonical archive of its member
                                with "float32" replaced by "float64" (same length, still canonical
                                JSON): a well-formed archive of other bytes, so only a digest
                                check or the later cmp can notice it.
"""
import copy
import io
import json
import sys
import tarfile

TARGETS = ("v0/researcher-profile-v1", "v1/researcher-profile-v1", "v1/paper-abstract-v1")
INDEX = {"v0/researcher-profile-v1": "ix-test0v0rp", "v1/researcher-profile-v1": "ix-test1v1rp", "v1/paper-abstract-v1": "ix-test1v1pa"}
KEYS = ["chunkId", "embeddingConfigRevision", "embeddingModel", "metadataSchema", "runId", "textHash", "textS3Uri"]


def entry(target):
    rid, lidx = target.split("/")
    ix = INDEX[target]
    rel = "vector-index-bindings/v2/bucket=example-sc-vectors/index=%s/binding.json" % ix
    bi = {
        "bucket": "example-sc-vectors",
        "dataType": "float32",
        "declaredMode": "ENHANCED",
        "dimension": 8,
        "distanceMetric": "cosine",
        "embeddingConfigRevision": "fictional-config-r2",
        "embeddingModel": "fictional-embed-8d",
        "generation": {"fingerprintId": "efp1-" + "6" * 64, "logicalIndex": lidx},
        "indexName": ix,
        "logicalIndex": lidx,
        "metadataSchema": "storage-vector-metadata-v1",
        "modelFingerprint": "efp1-" + "fedcba9876543210" * 4,
        "nonFilterableMetadataKeys": list(KEYS),
        "releaseId": rid,
        "schemaVersion": "storage-vector-index-binding-v2",
    }
    return {
        "binding": {
            "bucket": "example-sc-semantic-context",
            "key": "sc-example/" + rel,
            "namespace_prefix": "sc-example/vector-index-bindings/v2/",
            "relative_key": rel,
            "zone_prefix": "sc-example",
        },
        "binding_input": bi,
        "expected_definition": {k: copy.deepcopy(bi[k]) for k in ("dataType", "dimension", "distanceMetric", "indexName", "nonFilterableMetadataKeys")},
        "index_arn": "arn:aws:s3vectors:us-east-1:111122223333:bucket/example-sc-vectors/index/%s" % ix,
        "index_name": ix,
        "logical_index": lidx,
        "release_id": rid,
        "vector_bucket": "example-sc-vectors",
    }


def preview(variant):
    doc = {t: entry(t) for t in TARGETS}
    e = doc["v1/researcher-profile-v1"]
    if variant == "ok":
        pass
    elif variant == "rid-mismatch":
        e["binding_input"]["releaseId"] = "v0"
    elif variant == "lidx-mismatch":
        e["binding_input"]["logicalIndex"] = "paper-abstract-v1"
    elif variant == "locator-key":
        e["binding"]["key"] = e["binding"]["key"].replace("index=ix-test1v1rp", "index=ix-test1v1pa")
    elif variant == "relative-key":
        e["binding"]["relative_key"] = e["binding"]["relative_key"].replace("index=ix-test1v1rp", "index=ix-test1v1pa")
    elif variant == "namespace":
        e["binding"]["namespace_prefix"] = "sc-example/vector-index-bindings/v1/"
    elif variant == "unknown-entry-key":
        e["notes"] = "an entry key outside the P12 entry rule"
    elif variant == "unknown-binding-key":
        e["binding"]["version_id"] = "x"
    elif variant == "extra-wire-field":
        e["binding_input"]["publishedBy"] = "x"
    else:
        sys.exit("bnd_fixture: unknown preview variant %s" % variant)
    return (json.dumps(doc, indent=2) + "\n").encode("utf-8")


def info(name, size, **kw):
    ti = tarfile.TarInfo(name)
    ti.size, ti.mtime, ti.mode, ti.uid, ti.gid, ti.uname, ti.gname = size, 0, 0o644, 0, 0, "", ""
    ti.type = tarfile.REGTYPE
    for k, v in kw.items():
        setattr(ti, k, v)
    return ti


def build(member, kind):
    fmt = {"pax": tarfile.PAX_FORMAT, "gnu-format": tarfile.GNU_FORMAT}.get(kind, tarfile.USTAR_FORMAT)
    buf = io.BytesIO()
    with tarfile.open(fileobj=buf, mode="w", format=fmt) as t:
        if kind in ("canonical", "gnu-format"):
            t.addfile(info("binding.json", len(member)), io.BytesIO(member))
        elif kind == "wrong-name":
            t.addfile(info("binding2.json", len(member)), io.BytesIO(member))
        elif kind == "traversal":
            t.addfile(info("../binding.json", len(member)), io.BytesIO(member))
        elif kind == "extra-member":
            t.addfile(info("binding.json", len(member)), io.BytesIO(member))
            t.addfile(info("extra.txt", 3), io.BytesIO(b"x\n\n"))
        elif kind == "symlink":
            t.addfile(info("binding.json", 0, type=tarfile.SYMTYPE, linkname="/etc/hostname"))
        elif kind == "hardlink":
            t.addfile(info("binding.json", 0, type=tarfile.LNKTYPE, linkname="other.json"))
        elif kind == "directory":
            t.addfile(info("binding.json", 0, type=tarfile.DIRTYPE, mode=0o755))
        elif kind == "fifo":
            t.addfile(info("binding.json", 0, type=tarfile.FIFOTYPE))
        elif kind == "header-mtime":
            t.addfile(info("binding.json", len(member), mtime=1), io.BytesIO(member))
        elif kind == "header-mode":
            t.addfile(info("binding.json", len(member), mode=0o755), io.BytesIO(member))
        elif kind == "pax":
            t.addfile(info("binding.json", len(member), pax_headers={"comment": "x"}), io.BytesIO(member))
        else:
            sys.exit("bnd_fixture: unknown tar kind %s" % kind)
    return buf.getvalue()


def main(a):
    if a[0] == "preview":
        data = preview(a[2])
        out = a[1]
    elif a[0] == "tar":
        with open(a[2], "rb") as f:
            data = build(f.read(), a[1])
        out = a[3]
    elif a[0] == "tamper-tar":
        with open(a[1], "rb") as f:
            with tarfile.open(fileobj=io.BytesIO(f.read()), mode="r:") as t:
                m = t.getmembers()[0]
                b = bytearray(t.extractfile(m).read())
        # Same length, still canonical JSON: only the archive digest (or the later cmp) differs.
        if b.count(b'"float32"') != 1:
            sys.exit("bnd_fixture: tamper-tar needs exactly one \"float32\" in the member")
        data = build(bytes(b).replace(b'"float32"', b'"float64"'), "canonical")
        out = a[1]
    else:
        sys.exit("bnd_fixture: unknown command")
    with open(out, "wb") as f:
        f.write(data)


if __name__ == "__main__":
    main(sys.argv[1:])
