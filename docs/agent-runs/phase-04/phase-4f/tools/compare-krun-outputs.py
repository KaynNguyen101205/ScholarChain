"""Phase 4F step 6 (orchestrator; answers 53 finding 1). Compares the output lines of two k-run directories.

Usage: python3 -I -B compare-krun-outputs.py <k-run-dir-A> <k-run-dir-B> <run-name>...
For each run name, every line of every Hadoop part file is collected per (job, named output) as a multiset; the two
k-run directories must hold identical multisets. The run IDs are the same in both (fixed by k-runs.sh), so nothing is
masked. Prints per run the line count and the verdict; exits 0 only if every run is identical.
"""
import collections, os, sys


def ms(root):
    out = collections.Counter()
    for d, _, fs in os.walk(root):
        for f in fs:
            if f.startswith("part-"):
                rel = os.path.relpath(d, root).split("/")
                key = rel[-3] + "/" + rel[-1]
                with open(os.path.join(d, f), "rb") as fh:
                    out.update((key, l) for l in fh.read().split(b"\n") if l)
    return out


def main(argv):
    a, b, names = argv[0], argv[1], argv[2:]
    ok = True
    for n in names:
        x, y = ms(os.path.join(a, n, "runs")), ms(os.path.join(b, n, "runs"))
        same = x == y and sum(x.values()) > 0
        ok &= same
        print(f"{n}: lines A={sum(x.values())} B={sum(y.values())} outputs={len({k for k, _ in x})} identical={same}")
    print("k-run outputs " + ("IDENTICAL" if ok else "DIFFER"))
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
