"""Work order 5A-DS-REDACT (record 877, under human order record 876 item 1): keyed redaction of the held-out pool-01 work
pairs in datasets/sampling-policy/openalex-venue-year-v1.json.

Offline, stdlib only, no network and no process use. Every subcommand takes --private PATH, the private exclusion input that
the orchestrator keeps outside Git. That path must lie outside the repository, be a regular file and be readable by its owner
only; otherwise the script refuses before reading it.

  redact       Rewrites the policy file in place, replacing each raw value string at the listed JSON pointers with
               digest(v) = "hmac-sha256:" + HMAC-SHA256(K, UTF-8 bytes of v) in lowercase hex, and changes no other byte, so
               substituting the raw values back reproduces the original bytes exactly. Writes the attestation
               openalex-venue-year-v1.redaction.json beside it. Idempotent: an already redacted file whose attestation
               agrees is left unchanged; any disagreement is refused.
  verify       Reconstructs the original bytes from the sanitized file and the private input and checks their SHA-256 and
               Git blob ID against the attestation, and every attestation field.
  equivalence  Recomputes the pool-01 work pairs as the policy's pairs_derived_from states (DOI equality between the two
               pinned tracked samples), digests them and requires set equality with the sanitized policy's digest pairs;
               then, if the pinned b2 minimized records are present in the ignored cache, requires that matching them by
               work-ID digest and by raw work ID selects the same records.
  enumeration  Counts how many of the redacted values are recovered by enumerating every DBLP key and OpenAlex work ID in
               the local samples and cache: by plain SHA-256 (the unkeyed construction), by HMAC under keys derived from
               public strings (no key), and, as a control, under the real key.

Output is pass or fail lines, counts and digests only. No raw DBLP key, OpenAlex work ID, key byte or private-file content is
ever printed, logged or written to the repository. Exit codes: 0 pass, 1 a check failed, 2 refused.
"""
from __future__ import annotations

import argparse
import gzip
import hashlib
import hmac
import json
import os
import re
import stat
import sys
import tempfile
import xml.etree.ElementTree as ET
from pathlib import Path
from typing import Any, Callable, Iterable, Iterator, Optional, TextIO

REPO_ROOT = Path(__file__).resolve().parents[2]

POLICY_PATH = "datasets/sampling-policy/openalex-venue-year-v1.json"
ATTESTATION_PATH = "datasets/sampling-policy/openalex-venue-year-v1.redaction.json"
PRIVATE_SCHEMA = "venue-year-v1-private-exclusions-v1"
ATTESTATION_SCHEMA = "openalex-venue-year-v1-redaction-v1"
ATTESTED_REDACTION = "ATTESTED_REDACTION"  # the pin status a consumer accepts as an informational note
# Review 907 A-1: an attestation cannot vouch for itself. A consumer accepts a redaction only when the policy's bytes are the
# reviewed sanitized bytes AND the attestation's bytes are the reviewed attestation, both pinned here per policy path as
# (sanitized policy SHA-256, attestation SHA-256). Any other edit, even with a matching attestation, stays a pin mismatch.
REVIEWED_REDACTIONS: dict[str, tuple[str, str]] = {
    POLICY_PATH: ("a2e0a470694745c7b22587d892598a4a2d5fa7c1dfe1ea17602fa86363d76fcf",
                  "0a26917c5b2eace7b2d0b4e28038c66f05f9cce73348285721c2b5d065decb94"),
}
KEY_ID_LABEL = "scholarchain-venue-year-v1-key-id"
DIGEST_PREFIX = "hmac-sha256:"
PAIRS_POINTER = "/exclusions/pool_01_work_pairs"
PAIR_FIELDS = ("dblp_key", "openalex_work_id")
CONSTRUCTION = (
    'digest(v) = "hmac-sha256:" + lowercase hex of HMAC-SHA256(K, UTF-8 bytes of v), where K is a 32-byte secret key held '
    'outside Git. keyFingerprint = lowercase hex of HMAC-SHA256(K, UTF-8 bytes of "scholarchain-venue-year-v1-key-id"). '
    "Each value at redactedPointers is replaced in place by its digest and no other byte changes, so substituting the raw "
    "values back reproduces the original bytes, whose SHA-256 is originalSha256 and whose Git blob ID is originalGitBlob."
)
PRIVATE_MEMBERS = frozenset({"schema", "policyPath", "originalPolicySha256", "originalPolicyGitBlob", "hmacKeyHex", "pairs"})
ATTESTATION_MEMBERS = ("schema", "policyPath", "originalSha256", "originalGitBlob", "sanitizedSha256", "construction",
                       "keyFingerprint", "privateInputSha256", "redactedPointers")

# Equivalence inputs: (repository-relative path, pinned SHA-256). The two tracked samples and the b2 minimized records are
# pinned exactly as in datasets/dataset-manifest.yaml and record 827 (count_field_presence.py).
DBLP_SAMPLE = ("datasets/samples/dblp-real/dblp-real-sample.xml",
               "93917f5d48e8355e7e6448ccaf649a227d14e0a7630dffb0053d4466094bc2a4")
OPENALEX_SAMPLE = ("datasets/samples/api-pilot/openalex/openalex-works.minimized.jsonl",
                   "e42f707710333f3a2ebdeca930b29b93f89952ac59dc153c4d7a21dec3b2df1f")
B2_MINIMIZED = ("datasets/cache/openalex/openalex-venue-year-2026-11-11-b2/openalex-venue-year-2026-11-11-b2.minimized.jsonl",
                "e510bfc4a7a7c2c6205004a31eb308de1f7f0821251ebd78d4a7ae61e1deaf0d")
ENUMERATION_ROOTS = ("datasets/samples", "datasets/cache")

SHA256_RE = re.compile(r"[0-9a-f]{64}")
SHA1_RE = re.compile(r"[0-9a-f]{40}")
DIGEST_RE = re.compile(r"hmac-sha256:[0-9a-f]{64}")
OPENALEX_PREFIX = "https://openalex.org/"
DOI_PREFIXES = ("https://doi.org/", "http://doi.org/", "https://dx.doi.org/", "http://dx.doi.org/", "doi:")
DBLP_KEY_RES = (re.compile(rb'\bkey="([^"<>\s]+)"'), re.compile(rb'"dblp_key"\s*:\s*"([^"\\]+)"'))
WORK_ID_RE = re.compile(rb"(?<![A-Za-z0-9])(W[0-9]{1,12})(?![A-Za-z0-9])")


class Refusal(Exception):
    """A refusal. Its message never contains a raw value, a key byte or private-file content."""


# ------------------------------------------------------------------------------------------------------------------------
# Primitives
# ------------------------------------------------------------------------------------------------------------------------


def sha256_hex(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def git_blob_id(data: bytes) -> str:
    return hashlib.sha1(b"blob %d\0" % len(data) + data).hexdigest()


def digest(key: bytes, value: str) -> str:
    return DIGEST_PREFIX + hmac.new(key, value.encode("utf-8"), hashlib.sha256).hexdigest()


def key_fingerprint(key: bytes) -> str:
    return hmac.new(key, KEY_ID_LABEL.encode("utf-8"), hashlib.sha256).hexdigest()


def pointers_for(count: int) -> list[str]:
    return [f"{PAIRS_POINTER}/{index}/{field}" for index in range(count) for field in PAIR_FIELDS]


def resolve_pointer(document: Any, pointer: str) -> Any:
    node = document
    for token in pointer.split("/")[1:]:
        token = token.replace("~1", "/").replace("~0", "~")
        if isinstance(node, list):
            if not (token.isdigit() and int(token) < len(node)):
                raise KeyError(pointer)
            node = node[int(token)]
        elif isinstance(node, dict):
            node = node[token]
        else:
            raise KeyError(pointer)
    return node


def set_pointer(document: Any, pointer: str, value: Any) -> None:
    parent_pointer, _, last = pointer.rpartition("/")
    parent = resolve_pointer(document, parent_pointer) if parent_pointer else document
    if isinstance(parent, list):
        parent[int(last)] = value
    else:
        parent[last] = value


def string_token(value: str) -> bytes:
    """The exact bytes of value as a JSON string literal; refused when the file could spell it in more than one way."""
    token = json.dumps(value, ensure_ascii=False).encode("utf-8")
    if token != b'"' + value.encode("utf-8") + b'"':
        raise Refusal("a redacted value needs JSON escaping, so a byte-exact substitution cannot be guaranteed")
    return token


def within(path: Path, root: Path) -> bool:
    try:
        path.relative_to(root)
        return True
    except ValueError:
        return False


# ------------------------------------------------------------------------------------------------------------------------
# The private input
# ------------------------------------------------------------------------------------------------------------------------


class Private:
    def __init__(self, raw: bytes, document: dict):
        self.sha256 = sha256_hex(raw)
        self.policy_path: str = document["policyPath"]
        self.original_sha256: str = document["originalPolicySha256"]
        self.original_git_blob: str = document["originalPolicyGitBlob"]
        self.key = bytes.fromhex(document["hmacKeyHex"])
        self.pairs: list[dict] = document["pairs"]

    def values(self) -> list[str]:
        return [pair[field] for pair in self.pairs for field in PAIR_FIELDS]

    def work_ids(self) -> list[str]:
        return [pair["openalex_work_id"] for pair in self.pairs]


def private_location_problem(path: Path, repo_root: Path) -> Optional[str]:
    root = repo_root.resolve()
    literal = Path(os.path.abspath(path))
    if within(literal, root) or within(literal, Path(os.path.abspath(repo_root))):
        return "the private input must lie outside the repository"
    try:
        resolved = path.resolve(strict=True)
    except (OSError, RuntimeError):
        return "the private input is absent or unreadable"
    if within(resolved, root):
        return "the private input must lie outside the repository"
    return None


def load_private(path: Path, repo_root: Path, policy_path: str = POLICY_PATH) -> Private:
    problem = private_location_problem(path, repo_root)
    if problem:
        raise Refusal(problem)
    info = os.stat(path)
    if not stat.S_ISREG(info.st_mode):
        raise Refusal("the private input is not a regular file")
    if info.st_mode & 0o077:
        raise Refusal("the private input must be readable by its owner only (mode 0600 or narrower)")
    raw = Path(path).read_bytes()
    try:
        document = json.loads(raw)
    except ValueError:
        raise Refusal("the private input is not valid JSON") from None
    if not (isinstance(document, dict) and set(document) == PRIVATE_MEMBERS):
        raise Refusal("the private input does not have exactly the expected members")
    if document["schema"] != PRIVATE_SCHEMA:
        raise Refusal("the private input has the wrong schema")
    if document["policyPath"] != policy_path:
        raise Refusal("the private input names a different policy file")
    if not (isinstance(document["originalPolicySha256"], str) and SHA256_RE.fullmatch(document["originalPolicySha256"])):
        raise Refusal("the private input's originalPolicySha256 is malformed")
    if not (isinstance(document["originalPolicyGitBlob"], str) and SHA1_RE.fullmatch(document["originalPolicyGitBlob"])):
        raise Refusal("the private input's originalPolicyGitBlob is malformed")
    if not (isinstance(document["hmacKeyHex"], str) and SHA256_RE.fullmatch(document["hmacKeyHex"])):
        raise Refusal("the private input's key is not 32 bytes of lowercase hex")
    pairs = document["pairs"]
    if not (isinstance(pairs, list) and pairs and all(isinstance(pair, dict) and set(pair) == set(PAIR_FIELDS)
                                                      and all(isinstance(pair[f], str) and pair[f] for f in PAIR_FIELDS)
                                                      for pair in pairs)):
        raise Refusal("the private input's pairs are malformed")
    values = [pair[field] for pair in pairs for field in PAIR_FIELDS]
    if len(set(values)) != len(values):
        raise Refusal("the private input's values are not distinct")
    if any(DIGEST_RE.fullmatch(value) for value in values):
        raise Refusal("the private input holds a digest where a raw value belongs")
    return Private(raw, document)


# ------------------------------------------------------------------------------------------------------------------------
# Redaction and reconstruction (pure functions over bytes)
# ------------------------------------------------------------------------------------------------------------------------


def redact_bytes(original: bytes, private: Private) -> bytes:
    """Replace each raw value at its pointer by its digest and change no other byte."""
    document = json.loads(original)
    try:
        node = resolve_pointer(document, PAIRS_POINTER)
    except KeyError:
        raise Refusal("the policy file has no pool-01 work pairs") from None
    if node != private.pairs:
        raise Refusal("the policy file's pool-01 work pairs differ from the private input")
    expected = json.loads(original)
    sanitized = original
    for pointer, value in zip(pointers_for(len(private.pairs)), private.values()):
        token, replacement = string_token(value), string_token(digest(private.key, value))
        if original.count(token) != 1:
            raise Refusal("a redacted value does not occur exactly once as a JSON string in the policy file")
        if original.count(replacement) != 0:
            raise Refusal("a digest already occurs in the policy file")
        sanitized = sanitized.replace(token, replacement)
        set_pointer(expected, pointer, digest(private.key, value))
    if json.loads(sanitized) != expected:
        raise Refusal("the substitution changed more than the redacted pointers")
    if restore_bytes(sanitized, private) != original:
        raise Refusal("the substitution does not reverse to the original bytes")
    return sanitized


def restore_bytes(sanitized: bytes, private: Private) -> bytes:
    """Substitute the raw values back. Refused unless each digest occurs exactly once."""
    restored = sanitized
    for value in private.values():
        token, replacement = string_token(digest(private.key, value)), string_token(value)
        if sanitized.count(token) != 1:
            raise Refusal("a digest does not occur exactly once in the sanitized policy file")
        restored = restored.replace(token, replacement)
    return restored


def build_attestation(original: bytes, sanitized: bytes, private: Private, policy_path: str) -> bytes:
    attestation = {
        "schema": ATTESTATION_SCHEMA,
        "policyPath": policy_path,
        "originalSha256": sha256_hex(original),
        "originalGitBlob": git_blob_id(original),
        "sanitizedSha256": sha256_hex(sanitized),
        "construction": CONSTRUCTION,
        "keyFingerprint": key_fingerprint(private.key),
        "privateInputSha256": private.sha256,
        "redactedPointers": pointers_for(len(private.pairs)),
    }
    return (json.dumps(attestation, indent=2, ensure_ascii=True) + "\n").encode("ascii")


def attestation_path_for(policy_path: str) -> str:
    if not policy_path.endswith(".json"):
        raise Refusal("a policy path must end in .json")
    return policy_path[: -len(".json")] + ".redaction.json"


def write_atomically(target: Path, data: bytes, mode: int) -> None:
    descriptor, temporary = tempfile.mkstemp(prefix=f".{target.name}.", suffix=".tmp", dir=target.parent)
    try:
        with os.fdopen(descriptor, "wb") as stream:
            stream.write(data)
            stream.flush()
            os.fsync(stream.fileno())
        os.chmod(temporary, mode)
        os.replace(temporary, target)
    finally:
        if os.path.exists(temporary):
            os.unlink(temporary)


# ------------------------------------------------------------------------------------------------------------------------
# Consumer check: a policy file that differs from its pin is accepted only through a matching attestation
# ------------------------------------------------------------------------------------------------------------------------


def attestation_problems(attestation: Any, policy_path: str) -> list[str]:
    """Structural checks that need no private input."""
    if not (isinstance(attestation, dict) and list(attestation) == list(ATTESTATION_MEMBERS)):
        return ["the attestation does not have exactly the expected members in order"]
    problems = []
    if attestation["schema"] != ATTESTATION_SCHEMA:
        problems.append("schema")
    if attestation["policyPath"] != policy_path:
        problems.append("policyPath")
    for name in ("originalSha256", "sanitizedSha256", "keyFingerprint", "privateInputSha256"):
        if not (isinstance(attestation[name], str) and SHA256_RE.fullmatch(attestation[name])):
            problems.append(name)
    if not (isinstance(attestation["originalGitBlob"], str) and SHA1_RE.fullmatch(attestation["originalGitBlob"])):
        problems.append("originalGitBlob")
    if attestation["construction"] != CONSTRUCTION:
        problems.append("construction")
    pointers = attestation["redactedPointers"]
    if not (isinstance(pointers, list) and pointers and len(pointers) % len(PAIR_FIELDS) == 0
            and pointers == pointers_for(len(pointers) // len(PAIR_FIELDS))):
        problems.append("redactedPointers")
    return problems


def attested_redaction(policy_path: str, pinned_sha256: str, policy_bytes: Optional[bytes],
                       attestation_bytes: Optional[bytes],
                       reviewed: Optional[dict[str, tuple[str, str]]] = None) -> tuple[str, str]:
    """(status, note) for a pinned policy file, from its bytes and its attestation's bytes (None when absent). Needs no
    private input. MATCH: the file equals its pin. ATTESTED_REDACTION: it differs, and its attestation records the pinned
    original redacted into exactly these bytes, holding a digest at every redacted pointer; the note is informational and
    must be reported, never swallowed. ATTESTED_REDACTION further needs the policy and attestation bytes to be the reviewed
    pair in reviewed (default REVIEWED_REDACTIONS; review 907 A-1). MISMATCH or MISSING otherwise. The validator and the
    venue-year capture gate call this; so does pin_status()."""
    if policy_bytes is None:
        return "MISSING", f"{policy_path} is absent"
    actual = sha256_hex(policy_bytes)
    if actual == pinned_sha256:
        return "MATCH", f"{policy_path} equals its pin"
    if not policy_path.endswith(".json"):
        return "MISMATCH", f"{policy_path} differs from its pin and cannot carry a redaction attestation"
    attestation_rel = attestation_path_for(policy_path)
    if attestation_bytes is None:
        return "MISMATCH", f"{policy_path} differs from its pin and has no redaction attestation"
    pair = (REVIEWED_REDACTIONS if reviewed is None else reviewed).get(policy_path)
    if pair is None:
        return "MISMATCH", f"{policy_path} has no reviewed redaction"
    if actual != pair[0]:
        return "MISMATCH", f"{policy_path} is not the reviewed sanitized file"
    if sha256_hex(attestation_bytes) != pair[1]:
        return "MISMATCH", f"{attestation_rel} is not the reviewed attestation"
    try:
        attestation = json.loads(attestation_bytes)
    except ValueError:
        return "MISMATCH", f"{attestation_rel} is not valid JSON"
    problems = attestation_problems(attestation, policy_path)
    if problems:
        return "MISMATCH", f"{attestation_rel} is malformed: {', '.join(problems)}"
    if attestation["sanitizedSha256"] != actual:
        return "MISMATCH", f"{attestation_rel} does not attest the current bytes of {policy_path}"
    if attestation["originalSha256"] != pinned_sha256:
        return "MISMATCH", f"{attestation_rel} attests a different original than the pin"
    try:
        document = json.loads(policy_bytes)
        held = [resolve_pointer(document, pointer) for pointer in attestation["redactedPointers"]]
    except (ValueError, KeyError):
        return "MISMATCH", f"{policy_path} lacks a redacted pointer"
    if not all(isinstance(value, str) and DIGEST_RE.fullmatch(value) for value in held):
        return "MISMATCH", f"{policy_path} holds a non-digest value at a redacted pointer"
    return (ATTESTED_REDACTION,
            f"INFO {policy_path} differs from pin {pinned_sha256[:16]}...: {attestation_rel} attests a keyed redaction of "
            f"that original ({len(held)} values) into the current bytes {actual[:16]}...")


def _regular_file_bytes(target: Path) -> Optional[bytes]:
    try:
        if target.is_symlink() or not target.is_file():
            return None
        return target.read_bytes()
    except OSError:
        return None


def pin_status(repo_root: Path, policy_path: str, pinned_sha256: str,
               reviewed: Optional[dict[str, tuple[str, str]]] = None) -> tuple[str, str]:
    """attested_redaction() over the files under repo_root (regular, non-link files only)."""
    attestation = (_regular_file_bytes(repo_root / attestation_path_for(policy_path))
                   if policy_path.endswith(".json") else None)
    return attested_redaction(policy_path, pinned_sha256, _regular_file_bytes(repo_root / policy_path), attestation, reviewed)


# ------------------------------------------------------------------------------------------------------------------------
# Subcommands
# ------------------------------------------------------------------------------------------------------------------------


class Report:
    def __init__(self, out: TextIO):
        self.out, self.failures = out, 0

    def check(self, name: str, passed: bool, detail: str = "") -> None:
        self.failures += 0 if passed else 1
        self.out.write(f"check {name}: {'PASS' if passed else 'FAIL'}{(' ' + detail) if detail else ''}\n")

    def line(self, text: str) -> None:
        self.out.write(text + "\n")


def command_redact(repo_root: Path, private: Private, policy_path: str, report: Report) -> int:
    policy_file, attestation_file = repo_root / policy_path, repo_root / attestation_path_for(policy_path)
    current = policy_file.read_bytes()
    existing = attestation_file.read_bytes() if attestation_file.exists() else None
    report.line(f"policy {policy_path} sha256 before {sha256_hex(current)}")
    if sha256_hex(current) == private.original_sha256:
        if git_blob_id(current) != private.original_git_blob:
            raise Refusal("the policy file's Git blob ID differs from the private input's")
        sanitized = redact_bytes(current, private)
        attestation = build_attestation(current, sanitized, private, policy_path)
        if existing is not None and existing != attestation:
            raise Refusal("an attestation exists and disagrees with this redaction")
        if existing is None:
            write_atomically(attestation_file, attestation, 0o644)
        write_atomically(policy_file, sanitized, stat.S_IMODE(os.stat(policy_file).st_mode))
        report.line(f"REDACTED {len(private.values())} values; policy sha256 after {sha256_hex(sanitized)}; "
                    f"attestation sha256 {sha256_hex(attestation)}")
        return 0
    if existing is None:
        raise Refusal("the policy file is not the original the private input names, and no attestation exists")
    try:
        recorded = json.loads(existing)
    except ValueError:
        raise Refusal("the attestation is not valid JSON") from None
    if not (isinstance(recorded, dict) and recorded.get("sanitizedSha256") == sha256_hex(current)):
        raise Refusal("the policy file is neither the original nor the sanitized file the attestation names")
    original = restore_bytes(current, private)
    if sha256_hex(original) != private.original_sha256 or redact_bytes(original, private) != current:
        raise Refusal("the redacted policy file does not reconstruct the original the private input names")
    if build_attestation(original, current, private, policy_path) != existing:
        raise Refusal("the policy file is already redacted and the attestation disagrees")
    report.line(f"ALREADY_REDACTED: no change; policy sha256 {sha256_hex(current)}")
    return 0


def command_verify(repo_root: Path, private: Private, policy_path: str, report: Report) -> int:
    policy_file, attestation_file = repo_root / policy_path, repo_root / attestation_path_for(policy_path)
    if not (policy_file.is_file() and attestation_file.is_file()):
        raise Refusal("the policy file or its attestation is absent")
    sanitized, attestation_bytes = policy_file.read_bytes(), attestation_file.read_bytes()
    try:
        attestation = json.loads(attestation_bytes)
    except ValueError:
        raise Refusal("the attestation is not valid JSON") from None
    problems = attestation_problems(attestation, policy_path)
    report.check("attestation_structure", not problems, f"({len(problems)} problems)")
    if problems:
        report.line(f"VERIFY FAIL ({report.failures} failed checks)")
        return 1
    report.check("policy_path", attestation["policyPath"] == private.policy_path == policy_path)
    report.check("sanitized_sha256", sha256_hex(sanitized) == attestation["sanitizedSha256"], sha256_hex(sanitized))
    report.check("private_input_sha256", attestation["privateInputSha256"] == private.sha256)
    report.check("key_fingerprint", hmac.compare_digest(attestation["keyFingerprint"], key_fingerprint(private.key)))
    report.check("construction", attestation["construction"] == CONSTRUCTION)
    report.check("redacted_pointers", attestation["redactedPointers"] == pointers_for(len(private.pairs)),
                 f"({len(attestation['redactedPointers'])} pointers)")
    document = json.loads(sanitized)
    held = []
    for pointer in pointers_for(len(private.pairs)):
        try:
            held.append(resolve_pointer(document, pointer))
        except KeyError:
            held.append(None)
    report.check("pointer_digests", held == [digest(private.key, value) for value in private.values()],
                 f"({sum(1 for h, v in zip(held, private.values()) if h == digest(private.key, v))}/{len(held)} match)")
    raw_left = sum(sanitized.count(string_token(value)) for value in private.values())
    report.check("no_raw_value_in_sanitized_file", raw_left == 0, f"({raw_left} occurrences)")
    try:
        original = restore_bytes(sanitized, private)
    except Refusal:
        report.check("reconstruction", False, "(a digest does not occur exactly once)")
        report.line(f"VERIFY FAIL ({report.failures} failed checks)")
        return 1
    actual_sha, actual_blob = sha256_hex(original), git_blob_id(original)
    report.check("original_sha256", actual_sha == attestation["originalSha256"] == private.original_sha256, actual_sha)
    report.check("original_git_blob", actual_blob == attestation["originalGitBlob"] == private.original_git_blob, actual_blob)
    report.check("original_pairs", resolve_pointer(json.loads(original), PAIRS_POINTER) == private.pairs)
    report.check("attestation_bytes", attestation_bytes == build_attestation(original, sanitized, private, policy_path),
                 sha256_hex(attestation_bytes))
    report.line(f"VERIFY {'PASS' if report.failures == 0 else 'FAIL'} ({report.failures} failed checks)")
    return 0 if report.failures == 0 else 1


def normalize_doi(value: Any) -> Optional[str]:
    if not isinstance(value, str):
        return None
    text = value.strip()
    lowered = text.lower()
    for prefix in DOI_PREFIXES:
        if lowered.startswith(prefix):
            text = text[len(prefix):]
            break
    else:
        return None
    return text.lower() or None


def short_work_id(value: Any) -> Optional[str]:
    if isinstance(value, str) and value.startswith(OPENALEX_PREFIX):
        value = value[len(OPENALEX_PREFIX):]
    return value if isinstance(value, str) and re.fullmatch(r"W[0-9]+", value) else None


def dblp_dois(data: bytes) -> dict[str, set[str]]:
    by_key: dict[str, set[str]] = {}
    for element in ET.fromstring(data):
        key = element.get("key")
        if key:
            by_key.setdefault(key, set()).update(d for d in (normalize_doi(ee.text) for ee in element.iter("ee")) if d)
    return by_key


def jsonl_records(data: bytes) -> list[bytes]:
    """Split on newline bytes only: str.splitlines would also split on U+2028 and U+2029, which JSON strings may hold."""
    return data.split(b"\n")


def openalex_dois(data: bytes) -> dict[str, set[str]]:
    by_id: dict[str, set[str]] = {}
    for line in jsonl_records(data):
        if line.strip():
            record = json.loads(line)
            work = short_work_id(record.get("id"))
            if work:
                by_id.setdefault(work, set()).update(d for d in (normalize_doi(record.get("doi")),) if d)
    return by_id


def pinned_bytes(repo_root: Path, entry: tuple[str, str], report: Report, name: str, optional: bool = False) -> Optional[bytes]:
    path, pin = entry
    target = repo_root / path
    if not target.is_file():
        if optional:
            report.line(f"{name}: ABSENT (not checked)")
        else:
            report.check(f"{name}_present", False)
        return None
    data = target.read_bytes()
    report.check(f"{name}_sha256_pinned", sha256_hex(data) == pin, sha256_hex(data))
    return data if sha256_hex(data) == pin else None


def policy_digest_pairs(repo_root: Path, policy_path: str) -> list[tuple[str, str]]:
    node = resolve_pointer(json.loads((repo_root / policy_path).read_bytes()), PAIRS_POINTER)
    return [(pair["dblp_key"], pair["openalex_work_id"]) for pair in node]


def digest_set_sha256(pairs: Iterable[tuple[str, str]]) -> str:
    return sha256_hex("".join(f"{a}\t{b}\n" for a, b in sorted(pairs)).encode("ascii"))


def command_equivalence(repo_root: Path, private: Private, policy_path: str, report: Report,
                        inputs: tuple[tuple[str, str], tuple[str, str], tuple[str, str]]) -> int:
    dblp_entry, openalex_entry, b2_entry = inputs
    sanitized_pairs = policy_digest_pairs(repo_root, policy_path)
    all_digests = all(DIGEST_RE.fullmatch(v) for pair in sanitized_pairs for v in pair)
    report.check("policy_holds_digests_only", all_digests, f"({len(sanitized_pairs)} pairs)")
    dblp, openalex = pinned_bytes(repo_root, dblp_entry, report, "dblp_sample"), pinned_bytes(repo_root, openalex_entry, report, "openalex_sample")
    if dblp is not None and openalex is not None:
        by_doi: dict[str, list[str]] = {}
        for work, dois in openalex_dois(openalex).items():
            for doi in dois:
                by_doi.setdefault(doi, []).append(work)
        derived = {(key, work) for key, dois in dblp_dois(dblp).items() for doi in dois for work in by_doi.get(doi, [])}
        derived_digests = {(digest(private.key, key), digest(private.key, work)) for key, work in derived}
        report.line(f"pool-01 pairs derived by DOI equality: {len(derived)}; policy digest pairs: {len(sanitized_pairs)}; "
                    f"derived digest-pair set sha256 {digest_set_sha256(derived_digests)}; "
                    f"policy digest-pair set sha256 {digest_set_sha256(sanitized_pairs)}")
        report.check("derived_pairs_equal_policy_digest_pairs",
                     derived_digests == set(sanitized_pairs) and len(derived) == len(sanitized_pairs))
    b2 = pinned_bytes(repo_root, b2_entry, report, "b2_minimized", optional=True)
    if b2 is not None:
        raw_ids, digest_ids = set(private.work_ids()), {work for _, work in sanitized_pairs}
        records = by_raw = by_digest = disagree = malformed = 0
        for line in jsonl_records(b2):
            if not line.strip():
                continue
            records += 1
            try:
                record = json.loads(line)
            except ValueError:
                malformed += 1
                continue
            work = short_work_id(record.get("id") if isinstance(record, dict) else None)
            raw_hit = work in raw_ids if work else False
            digest_hit = digest(private.key, work) in digest_ids if work else False
            by_raw, by_digest, disagree = by_raw + raw_hit, by_digest + digest_hit, disagree + (raw_hit != digest_hit)
        report.line(f"b2 minimized records: {records}; matched by raw work ID: {by_raw}; matched by work-ID digest: "
                    f"{by_digest}; per-record disagreements: {disagree}; malformed lines: {malformed}")
        report.check("b2_digest_match_equals_raw_match", by_raw == by_digest and disagree == 0 and malformed == 0)
    report.line(f"EQUIVALENCE {'PASS' if report.failures == 0 else 'FAIL'} ({report.failures} failed checks)")
    return 0 if report.failures == 0 else 1


def iter_lines(path: Path) -> Iterator[bytes]:
    opener: Callable[..., Any] = gzip.open if path.suffix == ".gz" else open
    with opener(path, "rb") as stream:
        yield from stream


def enumerate_candidates(repo_root: Path, include_gz: bool) -> tuple[set[str], set[str], int]:
    dblp_keys: set[str] = set()
    work_ids: set[str] = set()
    files = 0
    for root_name in ENUMERATION_ROOTS:
        base = repo_root / root_name
        if not base.is_dir():
            continue
        for path in sorted(p for p in base.rglob("*") if p.is_file() and not p.is_symlink()):
            if path.suffix == ".gz" and not include_gz:
                continue
            if path.suffix not in (".xml", ".json", ".jsonl", ".csv", ".txt", ".gz"):
                continue
            files += 1
            for line in iter_lines(path):
                for pattern in DBLP_KEY_RES:
                    dblp_keys.update(m.decode("utf-8", "replace") for m in pattern.findall(line))
                work_ids.update(m.decode("ascii") for m in WORK_ID_RE.findall(line))
    return dblp_keys, work_ids, files


def public_candidate_keys(attestation: dict) -> list[bytes]:
    strings = ["", KEY_ID_LABEL, "scholarchain", "ScholarChain", "openalex-venue-year-v1", "venue-year-v1", POLICY_PATH,
               attestation_path_for(POLICY_PATH), ATTESTATION_SCHEMA, PRIVATE_SCHEMA, "hmac-sha256", DIGEST_PREFIX,
               "pool_01_work_pairs", "pool-01", "pool 01", "876", "877", CONSTRUCTION]
    strings += [attestation[name] for name in ("originalSha256", "originalGitBlob", "sanitizedSha256", "privateInputSha256",
                                               "keyFingerprint")]
    keys: list[bytes] = [bytes(32)]
    for text in strings:
        encoded = text.encode("utf-8")
        keys += [encoded, hashlib.sha256(encoded).digest(), hashlib.sha256(encoded).hexdigest().encode("ascii")]
        if SHA256_RE.fullmatch(text) or SHA1_RE.fullmatch(text):
            keys.append(bytes.fromhex(text))
    unique: list[bytes] = []
    for key in keys:
        if key not in unique:
            unique.append(key)
    return unique


def recovered(key: bytes, candidates: Iterable[str], targets: set[str]) -> int:
    found = set()
    for candidate in candidates:
        value = digest(key, candidate)
        if value in targets:
            found.add(value)
    return len(found)


def command_enumeration(repo_root: Path, private: Private, policy_path: str, report: Report, include_gz: bool) -> int:
    attestation_file = repo_root / attestation_path_for(policy_path)
    if not attestation_file.is_file():
        raise Refusal("the attestation is absent; run redact first")
    attestation = json.loads(attestation_file.read_bytes())
    if attestation_problems(attestation, policy_path):
        raise Refusal("the attestation is malformed")
    sanitized_pairs = policy_digest_pairs(repo_root, policy_path)
    targets = {value for pair in sanitized_pairs for value in pair}
    dblp_keys, work_ids, files = enumerate_candidates(repo_root, include_gz)
    candidates = sorted(dblp_keys | work_ids)
    report.line(f"enumerated files: {files} (gz {'included' if include_gz else 'excluded'}); distinct DBLP keys: "
                f"{len(dblp_keys)}; distinct OpenAlex work IDs: {len(work_ids)}; redacted values: {len(targets)}")
    values = private.values()
    present = sum(1 for value in values if value in dblp_keys or value in work_ids)
    plain_targets = {sha256_hex(value.encode("utf-8")) for value in values}
    plain = len({sha256_hex(c.encode("utf-8")) for c in candidates} & plain_targets)
    report.line(f"redacted values present among enumerated public IDs: {present}/{len(values)}")
    report.line(f"recovered by plain SHA-256 (unkeyed construction): {plain}/{len(values)}")
    keys = public_candidate_keys(attestation)
    fingerprint_hits = sum(1 for key in keys if hmac.compare_digest(key_fingerprint(key), attestation["keyFingerprint"]))
    keyless = sum(recovered(key, candidates, targets) for key in keys)
    report.line(f"public-string candidate keys tried: {len(keys)}; keyFingerprint matches: {fingerprint_hits}; "
                f"recovered by HMAC without the key: {keyless}/{len(values)}")
    control = recovered(private.key, candidates, targets)
    report.line(f"control, recovered by HMAC with the real key: {control}/{len(values)}")
    report.check("keyless_recovery_is_zero", keyless == 0 and fingerprint_hits == 0)
    report.check("control_recovers_every_present_value", control == present)
    report.line(f"ENUMERATION {'PASS' if report.failures == 0 else 'FAIL'} ({report.failures} failed checks)")
    return 0 if report.failures == 0 else 1


# ------------------------------------------------------------------------------------------------------------------------
# Command line
# ------------------------------------------------------------------------------------------------------------------------


def parse_args(argv: list[str]) -> argparse.Namespace:
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    sub = parser.add_subparsers(dest="command", required=True)
    for name in ("redact", "verify", "equivalence", "enumeration"):
        command = sub.add_parser(name)
        command.add_argument("--private", required=True, type=Path, help="the private exclusion input, outside the repository")
        command.add_argument("--repo-root", type=Path, default=REPO_ROOT, help=argparse.SUPPRESS)
        if name == "enumeration":
            command.add_argument("--include-gz", action="store_true", help="also stream .gz files (the full DBLP dump)")
    return parser.parse_args(argv)


def main(argv: Optional[list[str]] = None, out: TextIO = sys.stdout, err: TextIO = sys.stderr,
         inputs: tuple[tuple[str, str], tuple[str, str], tuple[str, str]] = (DBLP_SAMPLE, OPENALEX_SAMPLE, B2_MINIMIZED)) -> int:
    args = parse_args(sys.argv[1:] if argv is None else argv)
    report = Report(out)
    try:
        private = load_private(args.private, args.repo_root)
        if args.command == "redact":
            return command_redact(args.repo_root, private, POLICY_PATH, report)
        if args.command == "verify":
            return command_verify(args.repo_root, private, POLICY_PATH, report)
        if args.command == "equivalence":
            return command_equivalence(args.repo_root, private, POLICY_PATH, report, inputs)
        return command_enumeration(args.repo_root, private, POLICY_PATH, report, args.include_gz)
    except Refusal as refusal:
        err.write(f"REFUSED: {refusal}\n")
        return 2


if __name__ == "__main__":
    sys.exit(main())
