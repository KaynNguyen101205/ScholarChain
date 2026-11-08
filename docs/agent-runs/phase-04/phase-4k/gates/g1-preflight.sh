#!/bin/bash
# G-1 preflight: sbt and the dataset suite must never run at the same time,
# and only one sbt may run. Run this from a file, so its own command line
# does not match the patterns. Exit 0 = free; exit 1 = busy (do not start sbt).
if pgrep -f 'unittest discover|sbt-launch|xsbt.boot|sbt\.ForkMain' >/dev/null; then
  echo "G-1 BUSY: an sbt or dataset-suite process is running; do not start sbt now"
  exit 1
fi
echo "G-1 FREE"
