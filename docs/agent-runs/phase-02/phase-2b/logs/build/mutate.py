import sys
old, new = sys.argv[1].encode().decode('unicode_escape'), sys.argv[2].encode().decode('unicode_escape')
s = open('build.sbt').read()
assert old in s
open('build.sbt', 'w').write(s.replace(old, new))
