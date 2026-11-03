#!/bin/sh
# Runs sbt on Java 17 in an empty network namespace, with only loopback up, in coursier offline mode.
# Usage: offline-sbt.sh <sbt args...>
exec timeout "${SBT_TIMEOUT:-900}" unshare --map-current-user --net --keep-caps sh -c '
  ip link set lo up 2>/dev/null || true
  export COURSIER_MODE=offline
  exec sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 -Dsbt.offline=true -Dsbt.color=false -Dsbt.supershell=false "$@" </dev/null
' sh "$@"
