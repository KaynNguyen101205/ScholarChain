# shellcheck shell=bash
# package.sh cases (WO-P13-T1 item 3). Stub sbt and stub docker only; run in the disposable clone.

pkg_stub() { # pkg_stub <query mode> <main class> [packageJobs exit]
  h_env SBT_MODE package
  h_env SBT_JDK "$H_JDK"
  h_env PKG_CLONE "$CLONE"
  h_env PKG_QUERY "$1"
  h_env PKG_MAIN "$2"
  h_env PKG_JOBS_EXIT "${3:-0}"
  h_env DOCKER_STUB_MODE local
}

pkg_cleanup() { # removes the two stub jars (gitignored target/ files) so the next case starts clean
  rm -f -- "$CLONE/modules/hadoop/target/scala-3.3.9/scholarchain-hadoop-assembly-0.1.0.jar" \
    "$CLONE/modules/spark/target/scala-2.12/scholarchain-spark-assembly-0.1.0.jar"
}

HJ_REL=modules/hadoop/target/scala-3.3.9/scholarchain-hadoop-assembly-0.1.0.jar
SJ_REL=modules/spark/target/scala-2.12/scholarchain-spark-assembly-0.1.0.jar

package_cases() {
  local S=$CLONE/scripts/package.sh M

  h_case PKG-01 "package.sh, clean tree, services without a main class: jars and manifest recorded (40-hex SHA, dirty=false, SHA-256), SERVICE_IMAGE=PENDING exit 3, no docker call"
  pkg_stub normal NONE
  h_expect "clone is clean before the run" h_clone_clean
  h_run "$CLONE" bash "$S" --evidence-dir "$EV"
  M=$EV/package-manifest.json
  h_expect "exit 3" rc_is 3
  h_expect "SERVICE_IMAGE=PENDING(D-12) printed" out_has '^SERVICE_IMAGE=PENDING\(D-12\)$'
  h_expect "manifest written" test -f "$M"
  h_expect "sourceCommit is the clone's full 40-hex HEAD" json_is "$M" sourceCommit "\"$CLONE_HEAD\""
  h_expect "dirty=false" json_is "$M" dirty false
  h_expect "hadoop artifact path" json_is "$M" artifacts.0.path "\"$HJ_REL\""
  h_expect "hadoop SHA-256 equals the jar bytes" json_is "$M" artifacts.0.sha256 "\"$(sha_of "$CLONE/$HJ_REL")\""
  h_expect "hadoop size equals the jar" json_is "$M" artifacts.0.sizeBytes "$(stat -c %s "$CLONE/$HJ_REL")"
  h_expect "hadoop is Scala 3 on core" json_is "$M" artifacts.0.coreVariant '"core"'
  h_expect "spark SHA-256 equals the jar bytes" json_is "$M" artifacts.1.sha256 "\"$(sha_of "$CLONE/$SJ_REL")\""
  h_expect "spark is Scala 2.12 on core212" json_is "$M" artifacts.1.coreVariant '"core212"'
  h_expect "serviceImage PENDING" json_is "$M" serviceImage.status '"PENDING"'
  h_expect "registryDigest null" json_is "$M" serviceImage.registryDigest null
  h_expect "EVIDENCE.txt records the manifest SHA-256" f_has "$EV/EVIDENCE.txt" "^package-manifest-sha256: $(sha_of "$M")\$"
  h_expect "exactly two sbt calls (packageJobs, one read-only query)" calls_count '^sbt ' 2
  h_expect "no docker call" calls_lack '^docker'
  h_expect "no unexpected stub call" calls_lack UNEXPECTED
  h_end
  pkg_cleanup

  h_case PKG-02 "package.sh with an untracked file: the manifest records dirty=true"
  pkg_stub normal NONE
  printf 'untracked\n' >"$CLONE/sc-p13-dirty-marker.txt"
  h_run "$CLONE" bash "$S" --evidence-dir "$EV"
  rm -f -- "$CLONE/sc-p13-dirty-marker.txt"
  h_expect "exit 3" rc_is 3
  h_expect "dirty=true" json_is "$EV/package-manifest.json" dirty true
  h_expect "source step shows dirty=true" out_has 'source OK commit=[0-9a-f]{40} dirty=true'
  h_end
  pkg_cleanup

  h_case PKG-03 "package.sh: two hadoop paths in the sbt show output fail closed (JAR_PATH_AMBIGUOUS, exit 1, no manifest)"
  pkg_stub ambiguous NONE
  h_run "$CLONE" bash "$S" --evidence-dir "$EV"
  h_expect "exit 1" rc_is 1
  h_expect "REASON=JAR_PATH_AMBIGUOUS" out_has 'REASON=JAR_PATH_AMBIGUOUS'
  h_expect "no manifest" is_absent "$EV/package-manifest.json"
  h_expect "no docker call" calls_lack '^docker'
  h_end
  pkg_cleanup

  h_case PKG-04 "package.sh: a missing spark path in the sbt show output fails closed (exit 1, no manifest)"
  pkg_stub missing-spark NONE
  h_run "$CLONE" bash "$S" --evidence-dir "$EV"
  h_expect "exit 1" rc_is 1
  h_expect "REASON=JAR_PATH_AMBIGUOUS" out_has 'REASON=JAR_PATH_AMBIGUOUS'
  h_expect "no manifest" is_absent "$EV/package-manifest.json"
  h_end
  pkg_cleanup

  h_case PKG-05 "package.sh: no mainClass line in the sbt show output fails closed (MAIN_CLASS_UNKNOWN, exit 1)"
  pkg_stub no-main-line NONE
  h_run "$CLONE" bash "$S" --evidence-dir "$EV"
  h_expect "exit 1" rc_is 1
  h_expect "REASON=MAIN_CLASS_UNKNOWN" out_has 'REASON=MAIN_CLASS_UNKNOWN'
  h_expect "no manifest" is_absent "$EV/package-manifest.json"
  h_end
  pkg_cleanup

  h_case PKG-06 "package.sh: a hadoop jar path outside modules/hadoop is not accepted (exit 1)"
  pkg_stub outside NONE
  h_run "$CLONE" bash "$S" --evidence-dir "$EV"
  h_expect "exit 1" rc_is 1
  h_expect "no manifest" is_absent "$EV/package-manifest.json"
  h_end
  pkg_cleanup

  h_case PKG-07 "package.sh: a reported jar that does not exist fails closed (JAR_MISSING, exit 1)"
  pkg_stub not-a-file NONE
  h_run "$CLONE" bash "$S" --evidence-dir "$EV"
  h_expect "exit 1" rc_is 1
  h_expect "REASON=JAR_MISSING" out_has 'REASON=JAR_MISSING'
  h_end
  pkg_cleanup

  h_case PKG-08 "package.sh: packageJobs failing behind a [success] line fails exit 1; no path query, no manifest"
  pkg_stub normal NONE 1
  h_run "$CLONE" bash "$S" --evidence-dir "$EV"
  h_expect "exit 1" rc_is 1
  h_expect "packageJobs FAIL exit=1 marker" out_has 'packageJobs FAIL exit=1'
  h_expect "one sbt call only" calls_count '^sbt ' 1
  h_expect "no manifest" is_absent "$EV/package-manifest.json"
  h_end
  pkg_cleanup

  h_case PKG-09 "package.sh with a single services main class: stub dockerLocal, local image ID and git-<SHA> tag recorded (never a registry digest), exit 0"
  pkg_stub normal scholarchain.services.query.QueryApiMain
  h_run "$CLONE" bash "$S" --evidence-dir "$EV"
  M=$EV/package-manifest.json
  h_expect "exit 0" rc_is 0
  h_expect "serviceImage LOCAL_IMAGE" json_is "$M" serviceImage.status '"LOCAL_IMAGE"'
  h_expect "tag is <alias name>:git-<HEAD>" json_is "$M" serviceImage.tag "\"scholarchain-services:git-$CLONE_HEAD\""
  h_expect "registryDigest null" json_is "$M" serviceImage.registryDigest null
  h_expect "docker image inspect called once" calls_count '^docker image inspect' 1
  h_expect "docker tag called once" calls_count '^docker tag ' 1
  h_expect "no docker push" calls_lack '^docker push'
  h_expect "no unexpected stub call" calls_lack UNEXPECTED
  h_end
  pkg_cleanup

  h_case PKG-10 "package.sh --force: refused exit 4, no sbt or docker call"
  pkg_stub normal NONE
  h_run "$CLONE" bash "$S" --force --evidence-dir "$EV"
  h_expect "exit 4" rc_is 4
  h_expect "no stub call" calls_empty
  h_end

  h_expect_clean_after_package
}

h_expect_clean_after_package() {
  h_case PKG-11 "package.sh cases leave the disposable clone clean (stub jars are ignored and removed)"
  h_expect "clone clean" h_clone_clean
  RC=0
  h_end
}
