"""Extract failing test names and the first assertion line of each, from a unittest log (harness only)."""
import re, sys
text = open(sys.argv[1]).read()
blocks = re.split(r"\n={50,}\n", text)
for b in blocks[1:]:
    lines = b.split("\n")
    head = lines[0]
    err = next((l for l in lines if l.startswith(("AssertionError", "KeyError", "TypeError", "AttributeError", "ValueError"))), "")
    print(head[:200]); print("    " + err[:260])
