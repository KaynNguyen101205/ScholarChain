#!/usr/bin/env bash
# Second pass in the same isolated copy. $1 is the relative marker path, only hashed and statted.
set -uo pipefail
MARKER=$1
REPO=/home/namkhanh/ScholarChain
ISO=$REPO/target/phase-2b-iso/work
PRISTINE=$REPO/target/phase-2b-iso/pristine
LOGS=$REPO/target/phase-2b-logs/iso
J=/usr/lib/jvm/java-17-openjdk-amd64
RESULTS=$LOGS/results-2.tsv
SBT="sbt -java-home $J -Dsbt.supershell=false -Dsbt.color=false"
cd "$ISO" || exit 1
listing() { find . -type f -not -path './target/*' -not -path '*/target/*' -not -name "$(basename "$MARKER")" -print0 | sort -z | xargs -0 sha256sum; }
observe() { if [ -f "$MARKER" ]; then printf 'present sha256=%s mtime=%s' "$(sha256sum "$MARKER" | cut -d' ' -f1)" "$(stat -c %y "$MARKER")"; else printf absent; fi; }
restored() { listing | diff - "$LOGS/manifest-snapshot.sha256" > /dev/null && echo restored || echo NOT-RESTORED; }
run_case() {
  local name=$1 cmd=$2 mutation=$3 before after rc same=changed
  timeout 200 $SBT fmt > "$LOGS/$name-fmt.log" 2>&1 </dev/null
  before=$(observe)
  timeout 420 $SBT "$cmd" > "$LOGS/$name.log" 2>&1 </dev/null
  rc=$?
  after=$(observe)
  [ "$before" = "$after" ] && same=unchanged
  printf '%s\t%s\texit=%s\tmarker=%s\tbefore=[%s]\tafter=[%s]\tmutation=%s\n' "$name" "$cmd" "$rc" "$same" "$before" "$after" "$mutation" >> "$RESULTS"
  cp "$PRISTINE/build.sbt" build.sbt
  printf 'restore-%s\t%s\n' "$name" "$(restored)" >> "$RESULTS"
}
cat > "$LOGS/../mutate.py" <<'EOF'
import sys
old, new = sys.argv[1].encode().decode('unicode_escape'), sys.argv[2].encode().decode('unicode_escape')
s = open('build.sbt').read()
assert old in s
open('build.sbt', 'w').write(s.replace(old, new))
EOF
M="python3 -I $LOGS/../mutate.py"
S='  .in(file("modules/storage"))\n  .dependsOn(core)\n  .settings(scala3Project, testedProject)'

$M "$S" '  .in(file("modules/storage"))\n  .dependsOn(core)\n  .settings(\n    scala3Project,\n    testedProject,\n    libraryDependencies += "org.typelevel" % "cats-kernel_2.12" % "2.12.0"\n  )'
run_case 12-boundary-212-artifact-on-scala3 check "storage gained org.typelevel:cats-kernel_2.12:2.12.0, formatted"

$M '    Test / fork := true,' '    libraryDependencies += "org.typelevel" % "cats-kernel_3" % "2.12.0",\n    Test / fork := true,'
run_case 13-boundary-3-artifact-on-spark check "sparkAnalytics gained org.typelevel:cats-kernel_3:2.12.0, formatted"

$M '  .in(file("modules/hadoop"))\n  .dependsOn(core)\n  .settings(\n    scala3Project,' '  .in(file("modules/hadoop"))\n  .dependsOn(core)\n  .settings(\n    Compile / unmanagedClasspath += (ThisBuild / baseDirectory).value / ".variants/core212/target/scala-2.12/classes",\n    scala3Project,'
run_case 14-boundary-core212-output-on-hadoop check "hadoop gained the core212 classes directory through unmanagedClasspath, graph unchanged"

mkdir -p modules/core/src/main/scala/scholarchain/probe
printf 'package scholarchain.probe\n\nobject JarProbe {\n  val name: String = "probe"\n}\n' > modules/core/src/main/scala/scholarchain/probe/JarProbe.scala
timeout 300 $SBT packageJobs > "$LOGS/20-iso-packagejobs.log" 2>&1 </dev/null
printf 'iso-packageJobs\texit=%s\n' "$?" >> "$RESULTS"
mv modules/core/src/main/scala/scholarchain/probe/JarProbe.scala "$LOGS/../JarProbe.scala.removed"
rmdir modules/core/src/main/scala/scholarchain/probe modules/core/src/main/scala/scholarchain modules/core/src/main/scala 2>/dev/null
printf 'restore-packaging\t%s\n' "$(restored)" >> "$RESULTS"

timeout 200 $SBT 'set services/Docker/dockerExecCommand := Seq("/bin/false")' services/Docker/stage > "$LOGS/21-iso-docker-stage.log" 2>&1 </dev/null
printf 'iso-docker-stage\texit=%s\n' "$?" >> "$RESULTS"
printf 'done\n' >> "$RESULTS"
