#!/usr/bin/env bash
# Phase 2B isolated marker and boundary cases. Runs only inside a fresh copy.
# $1 is the relative marker path. This script only hashes and stats it. Only sbt writes it.
set -uo pipefail

MARKER=$1
REPO=/home/namkhanh/ScholarChain
ISO=$REPO/target/phase-2b-iso/work
PRISTINE=$REPO/target/phase-2b-iso/pristine
LOGS=$REPO/target/phase-2b-logs/iso
J=/usr/lib/jvm/java-17-openjdk-amd64
RESULTS=$LOGS/results.tsv
mkdir -p "$ISO" "$PRISTINE" "$LOGS"

cd "$REPO" || exit 1
git ls-files -co --exclude-standard -z | grep -zv '^docs/agent-runs/' | tar --null -T - -cf - | tar -xf - -C "$ISO"
cd "$ISO" || exit 1

mkdir -p modules/hadoop/src/test/scala/scholarchain/compat
cat > modules/hadoop/src/test/scala/scholarchain/compat/HadoopClasspathStandInSpec.scala <<'EOF'
package scholarchain.compat

import org.apache.hadoop.conf.Configuration
import org.scalatest.funsuite.AnyFunSuite

class HadoopClasspathStandInSpec extends AnyFunSuite {
  test("Configuration loads and performs a local operation") {
    val configuration = new Configuration(false)
    configuration.set("scholarchain.probe", "value")
    assert(configuration.get("scholarchain.probe") == "value")
  }
}
EOF
listing() { find . -type f -not -path './target/*' -not -path '*/target/*' -not -name "$(basename "$MARKER")" -print0 | sort -z | xargs -0 sha256sum; }
listing > "$LOGS/manifest-snapshot.sha256"
cp build.sbt "$PRISTINE/build.sbt"
cp modules/hadoop/src/test/scala/scholarchain/compat/HadoopClasspathStandInSpec.scala "$PRISTINE/"

observe() {
  if [ -f "$MARKER" ]; then
    printf 'present sha256=%s mtime=%s' "$(sha256sum "$MARKER" | cut -d' ' -f1)" "$(stat -c %y "$MARKER")"
  else
    printf 'absent'
  fi
}

restored() { listing | diff - "$LOGS/manifest-snapshot.sha256" > /dev/null && echo restored || echo NOT-RESTORED; }

run_case() {
  local name=$1 cmd=$2 mutation=$3
  local before after rc same=changed
  before=$(observe)
  timeout 420 sbt -java-home "$J" -Dsbt.supershell=false -Dsbt.color=false "$cmd" > "$LOGS/$name.log" 2>&1 </dev/null
  rc=$?
  after=$(observe)
  [ "$before" = "$after" ] && same=unchanged
  printf '%s\t%s\texit=%s\tmarker=%s\tbefore=[%s]\tafter=[%s]\tmutation=%s\n' "$name" "$cmd" "$rc" "$same" "$before" "$after" "$mutation" >> "$RESULTS"
}

note_restore() { printf 'restore-%s\t%s\n' "$1" "$(restored)" >> "$RESULTS"; }

run_case 00-baseline-check check "none: unmodified snapshot"

sed -i '/hadoop-client-runtime/d' build.sbt
run_case 01-repro-api-only-hadoop-test hadoop/test "deleted the hadoop-client-runtime dependency line from build.sbt"
cp "$PRISTINE/build.sbt" build.sbt; note_restore 01

mkdir -p modules/storage/src/main/scala
printf 'package scholarchain.probe\n\nobject BrokenCompile {\n  val value: Int = "text"\n}\n' > modules/storage/src/main/scala/BrokenCompile.scala
run_case 02-compile-failure check "added modules/storage/src/main/scala/BrokenCompile.scala with a type error"
rm modules/storage/src/main/scala/BrokenCompile.scala; note_restore 02

F=tests/contracts/src/test/scala/scholarchain/contracts/ProbeFailingSpec.scala
cat > $F <<'EOF'
package scholarchain.contracts

import org.scalatest.funsuite.AnyFunSuite

class ProbeFailingSpec extends AnyFunSuite {
  test("deliberate failure") {
    fail("probe")
  }
}
EOF
run_case 03-required-test-failure check "added $F with one failing test"
run_case 04-direct-marktestrun-failing markTestRun "same failing test, direct markTestRun"
rm $F; note_restore 03-04

A=modules/spark/src/test/scala/scholarchain/compat/ProbeAbortedSpec.scala
cat > $A <<'EOF'
package scholarchain.compat

import org.scalatest.funsuite.AnyFunSuite

class ProbeAbortedSpec extends AnyFunSuite {
  throw new IllegalStateException("probe abort")
}
EOF
run_case 05-aborted-suite check "added $A, whose constructor throws"
rm $A; note_restore 05

H=modules/hadoop/src/test/scala/scholarchain/compat/HadoopClasspathStandInSpec.scala
rm $H
run_case 06-required-zero-tests check "removed the only hadoop test"
cp "$PRISTINE/HadoopClasspathStandInSpec.scala" $H; note_restore 06

printf 'package scholarchain.probe\nobject   ProbeBad{}\n' > modules/storage/src/main/scala/ProbeBad.scala
run_case 07-format-failure check "added misformatted modules/storage/src/main/scala/ProbeBad.scala"
rm modules/storage/src/main/scala/ProbeBad.scala; note_restore 07

python3 -I - <<'EOF'
s = open('build.sbt').read()
old = '.in(file("modules/hadoop"))\n  .dependsOn(core)'
assert old in s
open('build.sbt', 'w').write(s.replace(old, '.in(file("modules/hadoop"))\n  .dependsOn(core212)'))
EOF
run_case 08-boundary-hadoop-on-core212 check "hadoop dependsOn(core212) instead of core"
cp "$PRISTINE/build.sbt" build.sbt; note_restore 08

python3 -I - <<'EOF'
s = open('build.sbt').read()
old = '.dependsOn(core212 % "compile->compile;test->test")'
assert old in s
open('build.sbt', 'w').write(s.replace(old, '.dependsOn(core % "compile->compile;test->test")'))
EOF
run_case 09-boundary-spark-on-core check "sparkAnalytics dependsOn(core) instead of core212"
cp "$PRISTINE/build.sbt" build.sbt; note_restore 09

python3 -I - <<'EOF'
s = open('build.sbt').read()
old = '.in(file("modules/storage"))\n  .dependsOn(core)\n  .settings(scala3Project, testedProject)'
assert old in s
new = old[:-1] + ', libraryDependencies += "org.typelevel" % "cats-kernel_2.12" % "2.12.0")'
open('build.sbt', 'w').write(s.replace(old, new))
EOF
run_case 10-boundary-212-artifact-on-scala3 check "storage gained org.typelevel:cats-kernel_2.12:2.12.0"
cp "$PRISTINE/build.sbt" build.sbt; note_restore 10

python3 -I - <<'EOF'
s = open('build.sbt').read()
old = '"hadoop-client-runtime" % ledger.value("hadoop") % Provided'
assert old in s
open('build.sbt', 'w').write(s.replace(old, '"hadoop-client-runtime" % ledger.value("hadoop")'))
EOF
run_case 11-boundary-provided-leak check "hadoop-client-runtime moved from Provided to Compile scope"
cp "$PRISTINE/build.sbt" build.sbt; note_restore 11

printf 'done\n' >> "$RESULTS"
