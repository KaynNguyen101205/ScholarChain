"""tests/scripts/lib/java_stub.py: stub JVM emulating P7 IndexBindingTool (WO-P13-T1B).

Owner: test-engineer. Called only by tests/scripts/lib/stubs/java-binding as
  python3 -I -B java_stub.py <jdk dir> <java argv...>
Never a real JVM. Behaviour comes from <jdk dir>/java.env (KEY=VALUE lines):

  java -version                      prints an OpenJDK 17 version line on stderr, exit 0.
  java -cp CP <TOOL> render IN OUT   faithful by default: decodes IN, writes the canonical P7 bytes
                                     json.dumps(obj, indent=2, sort_keys=True, ensure_ascii=False)
                                     + LF to OUT through O_EXCL (exit 5 when OUT exists with other
                                     bytes, UNCHANGED when identical), prints
                                     `render: CREATED output=OUT bytes=N sha256:HEX`.
      RENDER_EXIT=N                  exit N at once, writing NOTHING (models P7 2/3/4/5 refusals).
      RENDER_SET_RELEASE=R           the rendered content carries releaseId R (a wrong binding).
      RENDER_LIE=bytes|sha           the report states a different length or digest.
  java -cp CP <TOOL> verify P        faithful by default: exit 0 and
                                     `verify: OK path=P bytes=N sha256:HEX` when P's bytes equal
                                     the canonical rendering of their content; otherwise
                                     `verify: INVALID ...` on stderr and exit 3 (the P7 behaviour
                                     on the extra-LF fixture, record 060).
      The phase is READBACK when P lies under a `readback` directory, INITIAL otherwise.
      VERIFY_EXIT_INITIAL / VERIFY_EXIT_READBACK=N   forced exit N for that phase (nothing written).
      VERIFY_LIE_INITIAL / VERIFY_LIE_READBACK=bytes|sha   the report states a different value.
      TAMPER_READBACK=readback-file|archive|standalone     before reporting on the READBACK copy,
                                     change one byte of that file (the report keeps the digest of
                                     the bytes as they were when verify read them).
The stub never modifies a file except the render output and an explicit TAMPER_READBACK target.
"""
import hashlib
import json
import os
import sys

TOOL = "scholarchain.storage.vectors.IndexBindingTool"


def env(jdk):
    out = {}
    try:
        with open(os.path.join(jdk, "java.env")) as f:
            for line in f:
                line = line.rstrip("\n")
                if line and not line.startswith("#"):
                    k, _, v = line.partition("=")
                    out[k] = v
    except FileNotFoundError:
        pass
    return out


def canonical(data):
    obj = json.loads(data.decode("utf-8"))
    return (json.dumps(obj, indent=2, sort_keys=True, ensure_ascii=False) + "\n").encode("utf-8")


def report(prefix, path, data, lie):
    n, h = len(data), hashlib.sha256(data).hexdigest()
    if lie == "bytes":
        n += 1
    elif lie == "sha":
        h = hashlib.sha256(data + b"lie").hexdigest()
    return "%s%s bytes=%d sha256:%s\n" % (prefix, path, n, h)


def flip_one_byte(path):
    with open(path, "rb") as f:
        b = bytearray(f.read())
    # The last byte of a binding is LF; the archive's member data starts at offset 512.
    i = 512 if path.endswith(".tar") else len(b) - 2
    b[i] = ord("X") if b[i] != ord("X") else ord("Y")
    with open(path, "wb") as f:
        f.write(bytes(b))


def main(argv):
    jdk, args = argv[0], argv[1:]
    e = env(jdk)
    if args == ["-version"]:
        sys.stderr.write('openjdk version "17.0.21" 2026-10-24\nOpenJDK Runtime Environment (stub)\nOpenJDK 64-Bit Server VM (stub)\n')
        return 0
    if len(args) < 4 or args[0] != "-cp" or args[2] != TOOL:
        sys.stderr.write("stub java: unexpected arguments\n")
        with open(os.path.join(jdk, "calls.log"), "a") as f:
            f.write("UNEXPECTED java\n")
        return 97
    with open(os.path.join(jdk, "cp.log"), "a") as f:
        f.write(args[1] + "\n")
    cmd, rest = args[3], args[4:]
    if cmd == "render" and len(rest) == 2:
        src, out = rest
        rc = int(e.get("RENDER_EXIT", "0"))
        if rc:
            sys.stderr.write("render: FAILED (stub exit %d)\n" % rc)
            return rc
        with open(src, "rb") as f:
            obj = json.loads(f.read().decode("utf-8"))
        if "RENDER_SET_RELEASE" in e:
            obj["releaseId"] = e["RENDER_SET_RELEASE"]
        data = (json.dumps(obj, indent=2, sort_keys=True, ensure_ascii=False) + "\n").encode("utf-8")
        if os.path.lexists(out):
            with open(out, "rb") as f:
                if f.read() == data:
                    sys.stdout.write(report("render: UNCHANGED output=", out, data, None))
                    return 0
            sys.stderr.write("render: CONFLICT output=%s\n" % out)
            return 5
        fd = os.open(out, os.O_WRONLY | os.O_CREAT | os.O_EXCL | os.O_NOFOLLOW, 0o644)
        with os.fdopen(fd, "wb") as f:
            f.write(data)
        sys.stdout.write(report("render: CREATED output=", out, data, e.get("RENDER_LIE")))
        return 0
    if cmd == "verify" and len(rest) == 1:
        path = rest[0]
        phase = "READBACK" if os.path.basename(os.path.dirname(path)) == "readback" else "INITIAL"
        forced = e.get("VERIFY_EXIT_" + phase)
        if forced is not None and int(forced) != 0:
            sys.stderr.write("verify: FAILED path=%s (stub forced exit %s)\n" % (path, forced))
            return int(forced)
        with open(path, "rb") as f:
            data = f.read()
        try:
            ok = canonical(data) == data
        except ValueError:
            ok = False
        if not ok:
            sys.stderr.write(report("verify: INVALID path=", path, data, None))
            sys.stderr.write("  binding bytes are not the canonical rendering of their content\n")
            return 3
        if phase == "READBACK" and e.get("TAMPER_READBACK"):
            run = os.path.dirname(os.path.dirname(path))
            target = {
                "readback-file": path,
                "archive": os.path.join(run, "package", "binding-package.tar"),
                "standalone": os.path.join(run, "package", "binding.json"),
            }[e["TAMPER_READBACK"]]
            flip_one_byte(target)
            with open(os.path.join(jdk, "tamper.log"), "a") as f:
                f.write("TAMPERED %s\n" % target)
        sys.stdout.write(report("verify: OK path=", path, data, e.get("VERIFY_LIE_" + phase)))
        return 0
    sys.stderr.write("stub java: unexpected IndexBindingTool arguments\n")
    with open(os.path.join(jdk, "calls.log"), "a") as f:
        f.write("UNEXPECTED java\n")
    return 97


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
