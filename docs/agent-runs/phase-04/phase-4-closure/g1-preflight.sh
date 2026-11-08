#!/bin/bash
# G-1 preflight: sbt and the dataset suite must never run at the same time,
# and only one sbt may run. Exit 0 = free; exit 1 = busy (do not start sbt).
#
# Waiting shells whose command line names this script are waiters, not
# runners, and are ignored. Before this rule, a loop of the form
# "until g1-preflight.sh; do sleep; done && python3 -m unittest discover ..."
# matched itself and reported BUSY forever.
#
# Run this script from a file. Do not wrap it in a shell loop that also
# contains the test command.
busy=$(pgrep -af 'unittest discover|sbt-launch|xsbt.boot|sbt\.ForkMain' | grep -v -e 'g1-preflight' -e 'pgrep -af' || true)
if [ -n "$busy" ]; then
  echo "G-1 BUSY: an sbt or dataset-suite process is running; do not start sbt now"
  exit 1
fi
echo "G-1 FREE"
