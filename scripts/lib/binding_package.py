#!/usr/bin/env python3
"""binding_package.py: PURE decisions and byte transforms for scripts/package-binding.sh (WO-P13-B1).
Owner: infra-engineer.

PURE in the sense of scripts/lib/_sclib.py: it reads only the files named on its command line
(and, for `classpath`, the lstat metadata of each classpath entry), writes nothing but stdout and
stderr, spawns no process, opens no connection, and creates, changes or deletes no file.
The byte-producing subcommands (p12-input, archive-create, archive-extract, manifest-build) build
their output completely in memory and print it on stdout only after every check passed; on any
refusal they print REASON and VERDICT on STDERR and nothing on stdout. The caller pipes stdout
into scripts/lib/new_file.py (a NEW file, O_EXCL) and removes that file when this program exits
non-zero (scripts/package-binding.sh, pb_emit_new).

The binding bytes are opaque here. Nothing in this file normalizes, repairs or re-serializes a
binding; it parses a binding only to READ bucket, indexName, releaseId and logicalIndex after the
P7 CLI verified the exact bytes. Provenance never goes into binding.json, and no versionId is
required or emitted.

Subcommands:
  classpath --stdout F --p7-root R
      The classpath rule (see CLASSPATH RULE below). Prints ENTRIES, IN_CHECKOUT, JARS and
      SHA256 (hex SHA-256 of F's bytes).
  java-version --stderr F
      F is the standard error of `<JDK>/bin/java -version`. Its first line must be
      `openjdk version "17..."` or `java version "17..."`. Prints JAVA_VERSION, JAVA_VERSION_LINE.
  cli-report --command render|verify --path P --stdout F --stderr F
      Parses the stdout of ONE successful P7 IndexBindingTool call (the caller already checked
      that its exit status was 0). stdout must be exactly one LF-terminated line,
        render: CREATED output=<P> bytes=<n> sha256:<64 hex>
        verify: OK path=<P> bytes=<n> sha256:<64 hex>
      with <P> equal to --path. render must report CREATED: the output path is always new, so
      UNCHANGED means a pre-existing file and is refused. stderr must be empty.
      Prints CLI_STATUS, CLI_BYTES, CLI_SHA256 (sha256:<hex>).
  digest --file F
      Prints BYTES and SHA256 (sha256:<hex>) of F's exact bytes, computed here independently of
      the P7 CLI.
  p12-select --preview F --target RELEASE/LOGICAL
      Selects EXACTLY the key RELEASE/LOGICAL of the P12 output preview map. No default, no
      "first" entry: a missing key is refused (exit 4). Checks the entry (see P12 ENTRY RULE)
      and prints RELEASE_ID, LOGICAL_INDEX, VECTOR_BUCKET, INDEX_NAME, LOCATOR_BUCKET,
      LOCATOR_KEY, ZONE_PREFIX, RELATIVE_KEY, NAMESPACE_PREFIX.
  p12-input --preview F --target RELEASE/LOGICAL
      The same selection and checks, then prints the render input on stdout: the selected
      entry's binding_input object, and nothing else, re-serialized as
        json.dumps(obj, ensure_ascii=False, indent=2, separators=(",", ": "), sort_keys=False)
      encoded as UTF-8 and followed by one LF. Key order is the preview's order. No field is
      added, removed or overridden. The preview is parsed strictly (duplicate keys, NaN and
      Infinity refused) and any non-integer number inside binding_input is refused, so every
      value is reproduced exactly; the output is parsed again and must equal the selected
      object, types included. P7 render decodes this input and writes its own canonical bytes.
  binding-check --binding F --locator-bucket B --locator-key K
                [--expect-release-id R --expect-logical-index L]
      Reads (never rewrites) the P7-verified binding F: bucket, indexName, releaseId and
      logicalIndex must be non-empty strings and no versionId key may appear anywhere. The
      locator must satisfy the LOCATOR RULE. Prints RELEASE_ID, LOGICAL_INDEX, VECTOR_BUCKET,
      INDEX_NAME, LOCATOR_BUCKET, LOCATOR_KEY, ZONE_PREFIX, RELATIVE_KEY.
  archive-create --member-file F --expect-bytes N --expect-sha256 sha256:HEX
      F's bytes must have length N and that digest. Prints the deterministic archive (ARCHIVE
      RULE) holding exactly those bytes.
  archive-extract --archive A --expect-archive-sha256 HEX
      A's SHA-256 must equal HEX. A must be exactly an archive this rule creates: one member,
      name binding.json, type regular file (links, directories, devices, FIFOs, sparse, pax and
      GNU long-name headers refused), mode 0644, mtime 0, uid/gid 0, empty uname/gname, and the
      whole archive must be byte-identical to a fresh archive-create of the member. Prints the
      member's bytes.
  manifest-build  (options listed in build_manifest(); every value is checked)
      Prints binding-package-manifest.json (schema scholarchain-binding-package-v1).
  manifest-check --manifest M --archive A --standalone S --label L
                 [--readback R --cli-bytes N --cli-sha256 sha256:HEX]
      Checks M's schema, that it names A and S, that A's size and SHA-256 and S's length and
      digest equal what M records, and that no versionId key appears. With --readback, R (the
      member extracted from A) and the P7 verify report of R must also equal M's member record.
      Prints ARCHIVE_SHA256, MEMBER_BYTES, MEMBER_SHA256.

CLASSPATH RULE (sbt `export storage/Runtime/fullClasspath`, captured stdout only):
  - the file is non-empty, at most 1 MiB, UTF-8, and is exactly ONE line terminated by a single
    LF: no other LF, no CR, no space, tab or other control character anywhere;
  - the line split on ':' gives entries; each is non-empty, absolute, normalized (no '.', '..'
    or '//' segment, no trailing '/'), unique, not a symbolic link, and exists as a directory or
    as a regular file whose name ends in .jar;
  - entries inside the P7 checkout (--p7-root, a physical path) are exactly two directories:
    <root>/modules/storage/target/scala-3.X.Y/classes and <root>/modules/core/target/scala-3.X.Y/classes
    (storage is Scala 3 and may depend on core only);
  - Scala boundary: no entry under <root>/.variants/ (core212) and no jar whose file name holds
    `_2.12` (a Scala 2.12 artifact).
  Anything else is refused (exit 1); java is then never started.

P12 ENTRY RULE (infra/terraform/examples/v0-serving-v1-preparing.output.preview.json at the
pinned P12 revision; values are LOCAL_PREVIEW declarations, not applied outputs):
  - the entry has release_id, logical_index, index_name, vector_bucket, binding, binding_input,
    expected_definition and optionally index_arn (informational, unused), nothing else;
  - binding has exactly bucket, key, namespace_prefix, relative_key, zone_prefix;
  - binding_input has exactly the fifteen P7 wire fields;
  - release_id == binding_input.releaseId == RELEASE and logical_index ==
    binding_input.logicalIndex == LOGICAL; index_name == binding_input.indexName; vector_bucket ==
    binding_input.bucket; expected_definition equals binding_input on indexName, dataType,
    dimension, distanceMetric and nonFilterableMetadataKeys;
  - the LOCATOR RULE holds for binding.bucket and binding.key, with binding.relative_key and
    binding.zone_prefix equal to the derived values, and namespace_prefix ==
    [<zone_prefix>/]vector-index-bindings/v2/.

LOCATOR RULE:
  relative_key = "vector-index-bindings/v2/bucket=<binding bucket>/index=<binding indexName>/binding.json"
  key == zone_prefix + "/" + relative_key   when zone_prefix is not empty
  key == relative_key                       when zone_prefix is empty (P12 README: "empty when
                                            the zone is the whole bucket")
  zone_prefix: slash-separated segments, each starting with a letter or digit and using only
  letters, digits, '.', '_', '=', '-'; no '..', no leading or trailing slash (P12 prefix grammar).
  locator bucket: 3 to 63 of [a-z0-9.-], starting and ending with a letter or digit, no '..'.

ARCHIVE RULE: an uncompressed POSIX ustar archive written by Python tarfile (USTAR_FORMAT) with
one member `binding.json`: type regular file, mode 0644, mtime 0, uid 0, gid 0, empty uname and
gname, bytes exactly the verified binding, followed by tarfile's end-of-archive blocks and record
padding (10240-byte records). The same member bytes always give the same archive bytes with the
same tarfile implementation; archive-create builds it twice and requires equality.

Exit codes: 0 ok, 1 gate failure, 2 usage or unreadable input, 4 refused.
"""

import hashlib
import io
import json
import os
import re
import stat
import sys
import tarfile

sys.dont_write_bytecode = True
import importlib.util as _ilu

_here = os.path.dirname(os.path.realpath(__file__))
L = sys.modules.get("sc__sclib")
if L is None:
    _spec = _ilu.spec_from_file_location("sc__sclib", os.path.join(_here, "_sclib.py"))
    L = _ilu.module_from_spec(_spec)
    sys.modules["sc__sclib"] = L
    _spec.loader.exec_module(L)

SCHEMA = "scholarchain-binding-package-v1"
LABELS = ("LOCAL_FIXTURE", "LOCAL_PREVIEW")
MODES = ("render-input", "rendered-binding", "p12-preview")
MEMBER = "binding.json"
TOOL = "scholarchain.storage.vectors.IndexBindingTool"
P12_PATH = "infra/terraform/examples/v0-serving-v1-preparing.output.preview.json"
SCOPE = (
    "P13 local packaging only. Nothing was published. P14 publishes create-only under separate "
    "authorization; no object version identifier is recorded or required."
)

CP_MAX = 1 << 20
BINDING_MAX = 1 << 20
ARCHIVE_MAX = 4 << 20
DIGEST = re.compile(r"^sha256:[0-9a-f]{64}$")
SCALA3_DIR = r"scala-3\.[0-9]+\.[0-9]+"
BUCKET = re.compile(r"^[a-z0-9][a-z0-9.-]{1,61}[a-z0-9]$")
PREFIX_SEGMENT = re.compile(r"^[A-Za-z0-9][A-Za-z0-9._=-]*$")
JAVA_LINE = re.compile(r'^(?:openjdk|java) version "(17(?:\.[0-9]+)*)"(?: [^\x00-\x1f]*)?$')
RENDER_LINE = re.compile(r"^render: (CREATED|UNCHANGED) output=(.+) bytes=([0-9]+) sha256:([0-9a-f]{64})$")
VERIFY_LINE = re.compile(r"^verify: OK path=(.+) bytes=([0-9]+) sha256:([0-9a-f]{64})$")
TARGET = re.compile(r"^[^/\x00-\x20\x7f]{1,128}/[^/\x00-\x20\x7f]{1,128}$")
WIRE_FIELDS = (
    "schemaVersion", "releaseId", "logicalIndex", "bucket", "indexName", "dataType", "dimension",
    "distanceMetric", "nonFilterableMetadataKeys", "metadataSchema", "embeddingModel",
    "embeddingConfigRevision", "generation", "modelFingerprint", "declaredMode",
)
ENTRY_REQUIRED = ("release_id", "logical_index", "index_name", "vector_bucket", "binding", "binding_input", "expected_definition")
ENTRY_OPTIONAL = ("index_arn",)
BINDING_LOC_KEYS = ("bucket", "key", "namespace_prefix", "relative_key", "zone_prefix")
DEFINITION_KEYS = ("indexName", "dataType", "dimension", "distanceMetric", "nonFilterableMetadataKeys")


def _sha(data):
    return hashlib.sha256(data).hexdigest()


def _no_control(value, where):
    if not isinstance(value, str) or any(ord(c) < 0x20 or ord(c) == 0x7F for c in value):
        L.fail(L.EX_REFUSED, "BAD_VALUE", "%s holds a control character or is not a string" % where)
    return value


def _walk_keys(obj):
    if isinstance(obj, dict):
        for k, v in obj.items():
            yield k
            yield from _walk_keys(v)
    elif isinstance(obj, list):
        for v in obj:
            yield from _walk_keys(v)


def _refuse_version_id(obj, what):
    if "versionId" in set(_walk_keys(obj)):
        L.fail(L.EX_REFUSED, "VERSION_ID_PRESENT", "%s carries a versionId key; the binding package never records one" % what)


# ------------------------------------------------------------------ classpath and java


def classpath(stdout_path, p7_root):
    if not os.path.isabs(p7_root) or os.path.normpath(p7_root) != p7_root:
        L.fail(L.EX_USAGE, "BAD_ARGUMENT", "--p7-root must be an absolute normalized path")
    data = L.read_bytes(stdout_path, CP_MAX, "sbt classpath stdout")
    if len(data) > CP_MAX:
        L.fail(L.EX_GATE, "CLASSPATH_TOO_LARGE", "the sbt stdout exceeds %d bytes" % CP_MAX)
    if not data.strip():
        L.fail(L.EX_GATE, "CLASSPATH_EMPTY", "sbt printed an empty or whitespace-only classpath")
    if not data.endswith(b"\n") or data.count(b"\n") != 1:
        L.fail(L.EX_GATE, "CLASSPATH_NOT_ONE_LINE", "sbt stdout must be exactly one LF-terminated line (found %d LF)" % data.count(b"\n"))
    try:
        line = data[:-1].decode("utf-8")
    except UnicodeDecodeError:
        L.fail(L.EX_GATE, "CLASSPATH_NOT_UTF8", "the classpath line is not UTF-8")
    if any(ord(c) <= 0x20 or ord(c) == 0x7F for c in line):
        L.fail(L.EX_GATE, "CLASSPATH_BAD_CHARACTER", "the classpath line holds whitespace or a control character")
    entries = line.split(":")
    seen = set()
    jars = 0
    inside = []
    storage = re.compile(r"^%s/modules/storage/target/%s/classes$" % (re.escape(p7_root), SCALA3_DIR))
    core = re.compile(r"^%s/modules/core/target/%s/classes$" % (re.escape(p7_root), SCALA3_DIR))
    for i, e in enumerate(entries):
        where = "classpath entry %d" % (i + 1)
        if not e:
            L.fail(L.EX_GATE, "CLASSPATH_EMPTY_ENTRY", "%s is empty" % where)
        if not e.startswith("/") or os.path.normpath(e) != e or e.startswith("//"):
            L.fail(L.EX_GATE, "CLASSPATH_NOT_ABSOLUTE", "%s is not an absolute normalized path: %s" % (where, e))
        if e in seen:
            L.fail(L.EX_GATE, "CLASSPATH_DUPLICATE", "%s repeats %s" % (where, e))
        seen.add(e)
        try:
            st = os.lstat(e)
        except OSError:
            L.fail(L.EX_GATE, "CLASSPATH_ENTRY_MISSING", "%s does not exist: %s" % (where, e))
        if stat.S_ISLNK(st.st_mode):
            L.fail(L.EX_GATE, "CLASSPATH_ENTRY_SYMLINK", "%s is a symbolic link: %s" % (where, e))
        if stat.S_ISREG(st.st_mode):
            if not e.endswith(".jar"):
                L.fail(L.EX_GATE, "CLASSPATH_ENTRY_TYPE", "%s is a file that is not a .jar: %s" % (where, e))
            jars += 1
            if "_2.12" in os.path.basename(e):
                L.fail(L.EX_GATE, "SCALA_BOUNDARY", "%s is a Scala 2.12 artifact: %s" % (where, e))
        elif not stat.S_ISDIR(st.st_mode):
            L.fail(L.EX_GATE, "CLASSPATH_ENTRY_TYPE", "%s is neither a directory nor a regular .jar file: %s" % (where, e))
        if e == p7_root or e.startswith(p7_root + "/"):
            if e.startswith(p7_root + "/.variants/"):
                L.fail(L.EX_GATE, "SCALA_BOUNDARY", "%s is under .variants/ (core212): %s" % (where, e))
            inside.append(e)
    n_storage = sum(1 for e in inside if storage.match(e))
    n_core = sum(1 for e in inside if core.match(e))
    if n_storage != 1 or n_core != 1 or len(inside) != 2:
        L.fail(
            L.EX_GATE,
            "CLASSPATH_CHECKOUT_ENTRIES",
            "entries inside the P7 checkout must be exactly the storage and core Scala 3 class directories; found %s" % inside,
        )
    if not all(os.path.isdir(e) for e in inside):
        L.fail(L.EX_GATE, "CLASSPATH_ENTRY_TYPE", "a P7 class directory is not a directory")
    return [("ENTRIES", len(entries)), ("IN_CHECKOUT", len(inside)), ("JARS", jars), ("SHA256", _sha(data))]


def java_version(stderr_path):
    data = L.read_bytes(stderr_path, 64 * 1024, "java -version output")
    try:
        text = data.decode("utf-8")
    except UnicodeDecodeError:
        L.fail(L.EX_GATE, "JAVA_VERSION_UNREADABLE", "java -version output is not UTF-8")
    first = text.split("\n", 1)[0].rstrip("\r")
    m = JAVA_LINE.match(first)
    if not m:
        L.fail(L.EX_GATE, "JAVA_NOT_17", "java -version first line is not a Java 17 version line: %r" % first[:200])
    return [("JAVA_VERSION", m.group(1)), ("JAVA_VERSION_LINE", first)]


# ------------------------------------------------------------------ P7 CLI reports and digests


def cli_report(command, path, stdout_path, stderr_path):
    if command not in ("render", "verify"):
        L.fail(L.EX_USAGE, "BAD_ARGUMENT", "--command must be render or verify")
    err = L.read_bytes(stderr_path, 1 << 20, "P7 CLI stderr")
    if err:
        L.fail(L.EX_GATE, "CLI_STDERR_NOT_EMPTY", "the P7 %s call exited 0 but wrote %d bytes to stderr" % (command, len(err)))
    out = L.read_bytes(stdout_path, 1 << 20, "P7 CLI stdout")
    if not out.endswith(b"\n") or out.count(b"\n") != 1 or b"\r" in out:
        L.fail(L.EX_GATE, "CLI_REPORT_SHAPE", "the P7 %s stdout must be exactly one LF-terminated line" % command)
    try:
        line = out[:-1].decode("utf-8")
    except UnicodeDecodeError:
        L.fail(L.EX_GATE, "CLI_REPORT_SHAPE", "the P7 %s stdout is not UTF-8" % command)
    if command == "render":
        m = RENDER_LINE.match(line)
        if not m:
            L.fail(L.EX_GATE, "CLI_REPORT_SHAPE", "unexpected render report: %r" % line[:300])
        status, rpath, n, hexd = m.groups()
        if status != "CREATED":
            L.fail(L.EX_GATE, "RENDER_NOT_CREATED", "render reported %s; the output path must be new" % status)
    else:
        m = VERIFY_LINE.match(line)
        if not m:
            L.fail(L.EX_GATE, "CLI_REPORT_SHAPE", "unexpected verify report: %r" % line[:300])
        status = "OK"
        rpath, n, hexd = m.groups()
    if rpath != path:
        L.fail(L.EX_GATE, "CLI_REPORT_PATH", "the P7 %s report names %r, not %r" % (command, rpath, path))
    return [("CLI_STATUS", status), ("CLI_BYTES", int(n)), ("CLI_SHA256", "sha256:" + hexd)]


def digest(path, limit=BINDING_MAX):
    data = L.read_bytes(path, limit, "file to digest")
    if len(data) > limit:
        L.fail(L.EX_REFUSED, "INPUT_TOO_LARGE", "%s exceeds %d bytes" % (path, limit))
    return data, [("BYTES", len(data)), ("SHA256", "sha256:" + _sha(data))]


# ------------------------------------------------------------------ locator and P12 selection


def zone_prefix_ok(prefix, where):
    if prefix == "":
        return prefix
    if len(prefix) > 512 or prefix.startswith("/") or prefix.endswith("/") or ".." in prefix:
        L.fail(L.EX_REFUSED, "BAD_ZONE_PREFIX", "%s violates the prefix grammar: %r" % (where, prefix))
    for seg in prefix.split("/"):
        if not PREFIX_SEGMENT.match(seg):
            L.fail(L.EX_REFUSED, "BAD_ZONE_PREFIX", "%s has a bad segment %r" % (where, seg))
    return prefix


def bucket_ok(bucket, where):
    if not isinstance(bucket, str) or not BUCKET.match(bucket) or ".." in bucket:
        L.fail(L.EX_REFUSED, "BAD_LOCATOR_BUCKET", "%s is not a valid bucket name: %r" % (where, bucket))
    return bucket


def relative_key(vector_bucket, index_name):
    return "vector-index-bindings/v2/bucket=%s/index=%s/binding.json" % (vector_bucket, index_name)


def locator(loc_bucket, loc_key, vector_bucket, index_name):
    """LOCATOR RULE. Returns (zone_prefix, relative_key)."""
    bucket_ok(loc_bucket, "locator bucket")
    _no_control(loc_key, "locator key")
    rel = relative_key(vector_bucket, index_name)
    if loc_key == rel:
        zone = ""
    elif loc_key.endswith("/" + rel):
        zone = loc_key[: -(len(rel) + 1)]
        if zone == "":
            L.fail(L.EX_REFUSED, "LOCATOR_MISMATCH", "the locator key starts with '/'")
    else:
        L.fail(L.EX_REFUSED, "LOCATOR_MISMATCH", "locator key %r is not [<zone_prefix>/]%s" % (loc_key, rel))
    zone_prefix_ok(zone, "zone prefix of the locator key")
    if (zone + "/" + rel if zone else rel) != loc_key:
        L.fail(L.EX_REFUSED, "LOCATOR_MISMATCH", "locator key does not rebuild from its zone prefix")
    return zone, rel


def _no_float(obj, where):
    if isinstance(obj, float):
        L.fail(L.EX_REFUSED, "NON_INTEGER_NUMBER", "%s holds a non-integer number; exact re-serialization is not guaranteed" % where)
    if isinstance(obj, dict):
        for k, v in obj.items():
            _no_float(v, "%s.%s" % (where, k))
    elif isinstance(obj, list):
        for i, v in enumerate(obj):
            _no_float(v, "%s[%d]" % (where, i))


def _str_field(obj, key, where):
    v = obj.get(key)
    if not isinstance(v, str) or not v:
        L.fail(L.EX_REFUSED, "WRONG_TYPE", "%s.%s must be a non-empty string" % (where, key))
    return _no_control(v, "%s.%s" % (where, key))


def p12_select(preview_path, target):
    if not isinstance(target, str) or not TARGET.match(target):
        L.fail(L.EX_USAGE, "BAD_ARGUMENT", "--target must be <releaseId>/<logicalIndex>")
    rid, lidx = target.split("/")
    doc = L.load_json(preview_path, "P12 output preview")
    if not isinstance(doc, dict):
        L.fail(L.EX_REFUSED, "WRONG_TYPE", "the P12 preview must be a JSON object keyed releaseId/logicalIndex")
    if target not in doc:
        L.fail(L.EX_REFUSED, "TARGET_NOT_FOUND", "key %r is not in the P12 preview; keys: %s" % (target, ", ".join(sorted(doc))))
    entry = L.expect_keys(doc[target], "preview[%s]" % target, ENTRY_REQUIRED, ENTRY_OPTIONAL)
    loc = L.expect_keys(entry["binding"], "preview[%s].binding" % target, BINDING_LOC_KEYS)
    bi = entry["binding_input"]
    if not isinstance(bi, dict) or set(bi) != set(WIRE_FIELDS) or len(bi) != len(WIRE_FIELDS):
        got = sorted(bi) if isinstance(bi, dict) else type(bi).__name__
        L.fail(L.EX_REFUSED, "BINDING_INPUT_FIELDS", "binding_input must hold exactly the 15 P7 wire fields; found %s" % got)
    _no_float(bi, "binding_input")
    _refuse_version_id(bi, "binding_input")
    w = "preview[%s]" % target
    for k in ("release_id", "logical_index", "index_name", "vector_bucket"):
        _str_field(entry, k, w)
    for k in BINDING_LOC_KEYS:
        if not isinstance(loc[k], str):
            L.fail(L.EX_REFUSED, "WRONG_TYPE", "%s.binding.%s must be a string" % (w, k))
        _no_control(loc[k], "%s.binding.%s" % (w, k))
    b_rid = _str_field(bi, "releaseId", w + ".binding_input")
    b_lidx = _str_field(bi, "logicalIndex", w + ".binding_input")
    b_bucket = _str_field(bi, "bucket", w + ".binding_input")
    b_index = _str_field(bi, "indexName", w + ".binding_input")
    if not (entry["release_id"] == b_rid == rid and entry["logical_index"] == b_lidx == lidx):
        L.fail(L.EX_REFUSED, "TARGET_MISMATCH", "release_id, logical_index and binding_input releaseId/logicalIndex must equal the selected key %r" % target)
    if entry["index_name"] != b_index or entry["vector_bucket"] != b_bucket:
        L.fail(L.EX_REFUSED, "TARGET_MISMATCH", "index_name/vector_bucket differ from binding_input indexName/bucket")
    ed = L.expect_keys(entry["expected_definition"], w + ".expected_definition", DEFINITION_KEYS)
    for k in DEFINITION_KEYS:
        if ed[k] != bi[k] or type(ed[k]) is not type(bi[k]):
            L.fail(L.EX_REFUSED, "DEFINITION_MISMATCH", "expected_definition.%s differs from binding_input.%s" % (k, k))
    zone, rel = locator(loc["bucket"], loc["key"], b_bucket, b_index)
    if loc["relative_key"] != rel:
        L.fail(L.EX_REFUSED, "LOCATOR_MISMATCH", "binding.relative_key %r is not %r" % (loc["relative_key"], rel))
    if loc["zone_prefix"] != zone:
        L.fail(L.EX_REFUSED, "LOCATOR_MISMATCH", "binding.key %r is not binding.zone_prefix + '/' + relative_key" % loc["key"])
    ns = (zone + "/" if zone else "") + "vector-index-bindings/v2/"
    if loc["namespace_prefix"] != ns:
        L.fail(L.EX_REFUSED, "LOCATOR_MISMATCH", "binding.namespace_prefix %r is not %r" % (loc["namespace_prefix"], ns))
    facts = [
        ("RELEASE_ID", rid), ("LOGICAL_INDEX", lidx), ("VECTOR_BUCKET", b_bucket), ("INDEX_NAME", b_index),
        ("LOCATOR_BUCKET", loc["bucket"]), ("LOCATOR_KEY", loc["key"]), ("ZONE_PREFIX", zone),
        ("RELATIVE_KEY", rel), ("NAMESPACE_PREFIX", ns),
    ]
    return bi, facts


def p12_input_bytes(bi):
    text = json.dumps(bi, ensure_ascii=False, indent=2, separators=(",", ": "), sort_keys=False) + "\n"
    data = text.encode("utf-8")
    again = L.parse_json_bytes(data, "re-serialized binding_input")
    if not _same(again, bi):
        L.fail(L.EX_GATE, "RESERIALIZATION_MISMATCH", "the re-serialized binding_input does not parse back to the selected object")
    return data


def _same(a, b):
    if type(a) is not type(b):
        return False
    if isinstance(a, dict):
        return list(a) == list(b) and all(_same(a[k], b[k]) for k in a)
    if isinstance(a, list):
        return len(a) == len(b) and all(_same(x, y) for x, y in zip(a, b))
    return a == b


def binding_check(path, loc_bucket, loc_key, exp_rid, exp_lidx):
    data = L.read_bytes(path, BINDING_MAX, "verified binding")
    obj = L.parse_json_bytes(data, "verified binding")
    if not isinstance(obj, dict):
        L.fail(L.EX_REFUSED, "WRONG_TYPE", "the binding must be a JSON object")
    _refuse_version_id(obj, "the binding")
    rid = _str_field(obj, "releaseId", "binding")
    lidx = _str_field(obj, "logicalIndex", "binding")
    vb = _str_field(obj, "bucket", "binding")
    ix = _str_field(obj, "indexName", "binding")
    if (exp_rid is None) != (exp_lidx is None):
        L.fail(L.EX_USAGE, "BAD_ARGUMENT", "--expect-release-id and --expect-logical-index go together")
    if exp_rid is not None and (rid != exp_rid or lidx != exp_lidx):
        L.fail(L.EX_REFUSED, "TARGET_MISMATCH", "the binding is %s/%s, the selected target is %s/%s" % (rid, lidx, exp_rid, exp_lidx))
    zone, rel = locator(loc_bucket, loc_key, vb, ix)
    return [
        ("RELEASE_ID", rid), ("LOGICAL_INDEX", lidx), ("VECTOR_BUCKET", vb), ("INDEX_NAME", ix),
        ("LOCATOR_BUCKET", loc_bucket), ("LOCATOR_KEY", loc_key), ("ZONE_PREFIX", zone), ("RELATIVE_KEY", rel),
    ]


# ------------------------------------------------------------------ archive


def build_tar(member_bytes):
    buf = io.BytesIO()
    with tarfile.open(fileobj=buf, mode="w", format=tarfile.USTAR_FORMAT) as t:
        ti = tarfile.TarInfo(MEMBER)
        ti.size = len(member_bytes)
        ti.mtime = 0
        ti.mode = 0o644
        ti.uid = 0
        ti.gid = 0
        ti.uname = ""
        ti.gname = ""
        ti.type = tarfile.REGTYPE
        t.addfile(ti, io.BytesIO(member_bytes))
    return buf.getvalue()


def archive_create(member_file, exp_bytes, exp_sha):
    data, _ = digest(member_file)
    if len(data) != exp_bytes or "sha256:" + _sha(data) != exp_sha:
        L.fail(L.EX_GATE, "MEMBER_MISMATCH", "the member file is %d bytes sha256:%s, expected %d bytes %s" % (len(data), _sha(data), exp_bytes, exp_sha))
    a = build_tar(data)
    if build_tar(data) != a:
        L.fail(L.EX_GATE, "ARCHIVE_NOT_DETERMINISTIC", "two builds of the archive differ")
    return a


def archive_extract(archive, exp_sha):
    data = L.read_bytes(archive, ARCHIVE_MAX, "binding archive")
    if len(data) > ARCHIVE_MAX:
        L.fail(L.EX_REFUSED, "INPUT_TOO_LARGE", "the archive exceeds %d bytes" % ARCHIVE_MAX)
    if _sha(data) != exp_sha:
        L.fail(L.EX_GATE, "ARCHIVE_DIGEST_MISMATCH", "archive sha256 %s is not the recorded %s" % (_sha(data), exp_sha))
    if len(data) % 512 or data[257:263] != b"ustar\x00":
        L.fail(L.EX_REFUSED, "ARCHIVE_NOT_USTAR", "the archive is not a POSIX ustar archive")
    try:
        with tarfile.open(fileobj=io.BytesIO(data), mode="r:") as t:
            members = t.getmembers()
            if len(members) != 1:
                L.fail(L.EX_REFUSED, "ARCHIVE_MEMBERS", "the archive must hold exactly one member, found %d" % len(members))
            m = members[0]
            if m.name != MEMBER:
                L.fail(L.EX_REFUSED, "ARCHIVE_MEMBER_NAME", "member name %r is not %s" % (m.name, MEMBER))
            if m.type != tarfile.REGTYPE or not m.isreg() or m.islnk() or m.issym():
                L.fail(L.EX_REFUSED, "ARCHIVE_MEMBER_TYPE", "member type %r is not a regular file" % m.type)
            if m.pax_headers:
                L.fail(L.EX_REFUSED, "ARCHIVE_PAX", "pax headers are not allowed")
            if (m.mode, m.mtime, m.uid, m.gid, m.uname, m.gname) != (0o644, 0, 0, 0, "", ""):
                L.fail(L.EX_REFUSED, "ARCHIVE_MEMBER_HEADER", "member header fields differ from the archive rule")
            f = t.extractfile(m)
            if f is None:
                L.fail(L.EX_REFUSED, "ARCHIVE_MEMBER_TYPE", "member has no file data")
            content = f.read(m.size + 1)
    except tarfile.TarError as e:
        L.fail(L.EX_REFUSED, "ARCHIVE_MALFORMED", "the archive cannot be read: %s" % e)
    if len(content) != m.size:
        L.fail(L.EX_REFUSED, "ARCHIVE_MALFORMED", "member data is truncated")
    if build_tar(content) != data:
        L.fail(L.EX_REFUSED, "ARCHIVE_NOT_CANONICAL", "the archive is not byte-identical to the archive rule's rendering of its member")
    return content


# ------------------------------------------------------------------ manifest

BUILD_OPTS = (
    "label", "created-at", "mode", "archive", "standalone", "input-file", "cli-bytes", "cli-sha256",
    "locator-bucket", "locator-key", "zone-prefix", "relative-key", "release-id", "logical-index",
    "vector-bucket", "index-name", "p7-revision", "p7-checkout", "classpath-file", "classpath-sha256",
    "classpath-entries", "java-home", "java-binary", "java-version", "java-version-line",
    "p12-revision", "p12-blob", "p12-target", "p12-preview", "p13-head", "p13-dirty",
)


def _read_limited(path, limit=ARCHIVE_MAX):
    data = L.read_bytes(path, limit, path)
    if len(data) > limit:
        L.fail(L.EX_REFUSED, "INPUT_TOO_LARGE", path)
    return data


def build_manifest(a):
    label = a.need("label")
    if label not in LABELS:
        L.fail(L.EX_USAGE, "BAD_ARGUMENT", "--label must be one of %s" % ", ".join(LABELS))
    mode = a.need("mode")
    if mode not in MODES:
        L.fail(L.EX_USAGE, "BAD_ARGUMENT", "--mode must be one of %s" % ", ".join(MODES))
    if (mode == "p12-preview") != (label == "LOCAL_PREVIEW"):
        L.fail(L.EX_USAGE, "BAD_ARGUMENT", "LOCAL_PREVIEW goes with p12-preview mode only")
    L.parse_ts(a.need("created-at"), "--created-at")
    archive, standalone = a.need("archive"), a.need("standalone")
    for p in (archive, standalone, a.need("input-file"), a.need("classpath-file"), a.need("p7-checkout"), a.need("java-home")):
        if not os.path.isabs(p):
            L.fail(L.EX_USAGE, "BAD_ARGUMENT", "paths must be absolute: %s" % p)
    adata = _read_limited(archive)
    sdata, sfacts = digest(standalone)
    s_sha = dict(sfacts)["SHA256"]
    cli_bytes = int(L.expect_str(a.need("cli-bytes"), "--cli-bytes", re.compile(r"^[0-9]{1,9}$")))
    cli_sha = L.expect_str(a.need("cli-sha256"), "--cli-sha256", DIGEST)
    if (len(sdata), s_sha) != (cli_bytes, cli_sha):
        L.fail(L.EX_GATE, "DIGEST_MISMATCH", "the standalone binding differs from the P7 verify report")
    if archive_extract(archive, _sha(adata)) != sdata:
        L.fail(L.EX_GATE, "ARCHIVE_MEMBER_MISMATCH", "the archive member is not the standalone binding")
    idata = _read_limited(a.need("input-file"), BINDING_MAX)
    cdata = _read_limited(a.need("classpath-file"), CP_MAX)
    cp_sha = L.expect_str(a.need("classpath-sha256"), "--classpath-sha256", L.SHA256)
    if _sha(cdata) != cp_sha:
        L.fail(L.EX_GATE, "DIGEST_MISMATCH", "the classpath file changed after validation")
    jv = a.need("java-version")
    if not re.match(r"^17(\.[0-9]+)*$", jv):
        L.fail(L.EX_REFUSED, "JAVA_NOT_17", "--java-version must be a Java 17 version")
    zone, rel = locator(a.need("locator-bucket"), a.need("locator-key"), a.need("vector-bucket"), a.need("index-name"))
    if zone != a.get("zone-prefix", "") or rel != a.need("relative-key"):
        L.fail(L.EX_GATE, "LOCATOR_MISMATCH", "zone prefix or relative key disagree with the locator")
    files = {}
    for item in a.multi["source-file"]:
        rel_p, _, hexd = item.partition("=")
        L.safe_repo_relative(rel_p, "--source-file path")
        L.expect_str(hexd, "--source-file digest", L.SHA256)
        if rel_p in files:
            L.fail(L.EX_USAGE, "BAD_ARGUMENT", "--source-file %s given twice" % rel_p)
        files[rel_p] = hexd
    if "scripts/package-binding.sh" not in files or "scripts/lib/binding_package.py" not in files:
        L.fail(L.EX_USAGE, "BAD_ARGUMENT", "the packaging script and binding_package.py digests are required")
    p12 = None
    if mode == "p12-preview":
        p12 = {
            "revision": L.expect_str(a.need("p12-revision"), "--p12-revision", L.SHA40),
            "path": P12_PATH,
            "blob": L.expect_str(a.need("p12-blob"), "--p12-blob", re.compile(r"^([0-9a-f]{40}|[0-9a-f]{64})$")),
            "target": L.expect_str(a.need("p12-target"), "--p12-target", TARGET),
            "previewSha256": _sha(_read_limited(a.need("p12-preview"), L.MAX_JSON_BYTES)),
            "valuesStatus": "LOCAL_PREVIEW: declaration preview values, not applied Terraform outputs",
        }
        if p12["target"] != "%s/%s" % (a.need("release-id"), a.need("logical-index")):
            L.fail(L.EX_GATE, "TARGET_MISMATCH", "the P12 target differs from the binding's releaseId/logicalIndex")
    else:
        for k in ("p12-revision", "p12-blob", "p12-target", "p12-preview"):
            if a.get(k) is not None:
                L.fail(L.EX_USAGE, "BAD_ARGUMENT", "--%s is only valid in p12-preview mode" % k)
    m = {
        "schema": SCHEMA,
        "label": label,
        "createdAt": a.need("created-at"),
        "scope": SCOPE,
        "mode": mode,
        "archive": {"path": archive, "format": "ustar", "bytes": len(adata), "sha256": _sha(adata)},
        "member": {
            "path": MEMBER, "bytes": len(sdata), "sha256": s_sha,
            "mode": "0644", "mtime": 0, "uid": 0, "gid": 0, "uname": "", "gname": "",
        },
        "standaloneBinding": {"path": standalone, "bytes": len(sdata), "sha256": s_sha},
        "locator": {"bucket": a.need("locator-bucket"), "key": a.need("locator-key"), "zonePrefix": zone, "relativeKey": rel},
        "target": {
            "releaseId": a.need("release-id"), "logicalIndex": a.need("logical-index"),
            "vectorBucket": a.need("vector-bucket"), "indexName": a.need("index-name"),
        },
        "input": {"path": a.need("input-file"), "bytes": len(idata), "sha256": _sha(idata)},
        "p7": {
            "revision": L.expect_str(a.need("p7-revision"), "--p7-revision", L.SHA40),
            "checkout": a.need("p7-checkout"),
            "tool": TOOL,
            "classpathFile": a.need("classpath-file"),
            "classpathSha256": cp_sha,
            "classpathEntries": L.expect_int(int(L.expect_str(a.need("classpath-entries"), "--classpath-entries", re.compile(r"^[0-9]{1,5}$"))), "--classpath-entries", 1, 100000),
            "verify": {"bytes": cli_bytes, "sha256": cli_sha},
        },
        "java": {
            "home": a.need("java-home"), "binary": a.need("java-binary"), "version": jv,
            "versionLine": _no_control(a.need("java-version-line"), "--java-version-line"),
        },
        "p12": p12,
        "p13Source": {
            "head": L.expect_str(a.need("p13-head"), "--p13-head", L.SHA40),
            "dirty": L.bool_arg(a.need("p13-dirty"), "--p13-dirty"),
            "files": files,
        },
    }
    _refuse_version_id(m, "the manifest")
    return (json.dumps(m, indent=2, sort_keys=False, ensure_ascii=True) + "\n").encode("ascii")


MANIFEST_KEYS = ("schema", "label", "createdAt", "scope", "mode", "archive", "member", "standaloneBinding", "locator", "target", "input", "p7", "java", "p12", "p13Source")


def manifest_check(a):
    m = L.load_json(a.need("manifest"), "binding package manifest", 1 << 20)
    L.expect_keys(m, "manifest", MANIFEST_KEYS)
    _refuse_version_id(m, "the manifest")
    if m["schema"] != SCHEMA:
        L.fail(L.EX_REFUSED, "BAD_SCHEMA", "schema is not %s" % SCHEMA)
    if m["label"] not in LABELS or m["label"] != a.need("label"):
        L.fail(L.EX_REFUSED, "BAD_LABEL", "manifest label %r is not %r" % (m["label"], a.need("label")))
    if (m["label"] == "LOCAL_PREVIEW") != (m["p12"] is not None):
        L.fail(L.EX_REFUSED, "BAD_LABEL", "LOCAL_PREVIEW and the p12 record go together")
    ar = L.expect_keys(m["archive"], "manifest.archive", ("path", "format", "bytes", "sha256"))
    mem = L.expect_keys(m["member"], "manifest.member", ("path", "bytes", "sha256", "mode", "mtime", "uid", "gid", "uname", "gname"))
    sb = L.expect_keys(m["standaloneBinding"], "manifest.standaloneBinding", ("path", "bytes", "sha256"))
    L.expect_keys(m["locator"], "manifest.locator", ("bucket", "key", "zonePrefix", "relativeKey"))
    L.expect_keys(m["target"], "manifest.target", ("releaseId", "logicalIndex", "vectorBucket", "indexName"))
    if ar["path"] != a.need("archive") or ar["format"] != "ustar":
        L.fail(L.EX_GATE, "MANIFEST_ARCHIVE", "the manifest does not name this archive")
    adata = _read_limited(a.need("archive"))
    if (len(adata), _sha(adata)) != (ar["bytes"], ar["sha256"]):
        L.fail(L.EX_GATE, "ARCHIVE_DIGEST_MISMATCH", "the archive on disk differs from the manifest")
    if mem["path"] != MEMBER or (mem["mode"], mem["mtime"], mem["uid"], mem["gid"], mem["uname"], mem["gname"]) != ("0644", 0, 0, 0, "", ""):
        L.fail(L.EX_GATE, "MANIFEST_MEMBER", "the manifest member record differs from the archive rule")
    L.expect_str(mem["sha256"], "manifest.member.sha256", DIGEST)
    if sb["path"] != a.need("standalone") or (sb["bytes"], sb["sha256"]) != (mem["bytes"], mem["sha256"]):
        L.fail(L.EX_GATE, "MANIFEST_STANDALONE", "the standalone record differs")
    sdata, sf = digest(a.need("standalone"))
    if (len(sdata), dict(sf)["SHA256"]) != (mem["bytes"], mem["sha256"]):
        L.fail(L.EX_GATE, "DIGEST_MISMATCH", "the standalone binding on disk differs from the manifest")
    pv = m["p7"].get("verify") if isinstance(m["p7"], dict) else None
    if not isinstance(pv, dict) or (pv.get("bytes"), pv.get("sha256")) != (mem["bytes"], mem["sha256"]):
        L.fail(L.EX_GATE, "DIGEST_MISMATCH", "the recorded P7 verify report differs from the member")
    rb = a.get("readback")
    if rb is not None:
        rdata, rf = digest(rb)
        cli = (int(L.expect_str(a.need("cli-bytes"), "--cli-bytes", re.compile(r"^[0-9]{1,9}$"))), L.expect_str(a.need("cli-sha256"), "--cli-sha256", DIGEST))
        if (len(rdata), dict(rf)["SHA256"]) != (mem["bytes"], mem["sha256"]) or cli != (mem["bytes"], mem["sha256"]):
            L.fail(L.EX_GATE, "READBACK_MISMATCH", "the read-back member, its P7 verify report and the manifest disagree")
        if rdata != sdata:
            L.fail(L.EX_GATE, "READBACK_MISMATCH", "the read-back member differs from the standalone binding")
    return [("ARCHIVE_SHA256", ar["sha256"]), ("MEMBER_BYTES", mem["bytes"]), ("MEMBER_SHA256", mem["sha256"])]


# ------------------------------------------------------------------ main


def _bytes_out(fn):
    """Byte-producing subcommands: stdout gets the bytes or nothing; refusals go to stderr."""
    try:
        data = fn()
    except L.Refusal as r:
        verdict = {L.EX_GATE: "FAIL", L.EX_USAGE: "USAGE", L.EX_REFUSED: "REFUSED"}.get(r.code, "FAIL")
        sys.stderr.write("REASON=%s\n%s%sVERDICT=%s\n" % (r.reason, r.detail, "\n" if r.detail else "", verdict))
        sys.stderr.flush()
        return r.code
    sys.stdout.buffer.write(data)
    sys.stdout.buffer.flush()
    return L.EX_OK


def main(argv):
    if not argv or argv[0] in ("-h", "--help"):
        sys.stdout.write(__doc__)
        return L.EX_OK if argv else L.EX_USAGE
    cmd, rest = argv[0], argv[1:]
    if cmd == "classpath":
        a = L.Args(rest, ("stdout", "p7-root"))
        L.emit("CLASSPATH_VALID", classpath(a.need("stdout"), a.need("p7-root")))
        return L.EX_OK
    if cmd == "java-version":
        a = L.Args(rest, ("stderr",))
        L.emit("JAVA_17", java_version(a.need("stderr")))
        return L.EX_OK
    if cmd == "cli-report":
        a = L.Args(rest, ("command", "path", "stdout", "stderr"))
        L.emit("CLI_OK", cli_report(a.need("command"), a.need("path"), a.need("stdout"), a.need("stderr")))
        return L.EX_OK
    if cmd == "digest":
        a = L.Args(rest, ("file",))
        L.emit("DIGESTED", digest(a.need("file"))[1])
        return L.EX_OK
    if cmd == "p12-select":
        a = L.Args(rest, ("preview", "target"))
        L.emit("TARGET_SELECTED", p12_select(a.need("preview"), a.need("target"))[1])
        return L.EX_OK
    if cmd == "p12-input":
        return _bytes_out(lambda: p12_input_bytes(p12_select(*_need(rest, ("preview", "target")))[0]))
    if cmd == "binding-check":
        a = L.Args(rest, ("binding", "locator-bucket", "locator-key", "expect-release-id", "expect-logical-index"))
        L.emit("LOCATOR_CONSISTENT", binding_check(a.need("binding"), a.need("locator-bucket"), a.need("locator-key"), a.get("expect-release-id"), a.get("expect-logical-index")))
        return L.EX_OK
    if cmd == "archive-create":
        def run():
            a = L.Args(rest, ("member-file", "expect-bytes", "expect-sha256"))
            n = int(L.expect_str(a.need("expect-bytes"), "--expect-bytes", re.compile(r"^[0-9]{1,9}$")))
            return archive_create(a.need("member-file"), n, L.expect_str(a.need("expect-sha256"), "--expect-sha256", DIGEST))
        return _bytes_out(run)
    if cmd == "archive-extract":
        def run():
            a = L.Args(rest, ("archive", "expect-archive-sha256"))
            return archive_extract(a.need("archive"), L.expect_str(a.need("expect-archive-sha256"), "--expect-archive-sha256", L.SHA256))
        return _bytes_out(run)
    if cmd == "manifest-build":
        return _bytes_out(lambda: build_manifest(L.Args(rest, BUILD_OPTS, repeatable=("source-file",))))
    if cmd == "manifest-check":
        a = L.Args(rest, ("manifest", "archive", "standalone", "label", "readback", "cli-bytes", "cli-sha256"))
        L.emit("MANIFEST_VALID", manifest_check(a))
        return L.EX_OK
    L.fail(L.EX_USAGE, "BAD_ARGUMENT", "unknown subcommand %s" % cmd)


def _need(rest, names):
    a = L.Args(rest, names)
    return [a.need(n) for n in names]


if __name__ == "__main__":
    L.main_guard(main)
