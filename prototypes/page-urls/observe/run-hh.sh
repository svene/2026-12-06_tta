#!/bin/sh
# usage: run-hh.sh <variant>   starts the hh jar with -Dproto.boost=<variant>, observes, stops it (by its own PID)
P=/home/se/.claude/jobs/2471a2d4/tmp/proto19
v=$1
cd $P/hh && java -Dquarkus.http.port=8091 -Dproto.boost=$v -jar app-server/target/quarkus-app/quarkus-run.jar > $P/hh-$v.log 2>&1 &
pid=$!
for i in $(seq 1 30); do curl -sf -o /dev/null localhost:8091/restaurant && break; sleep 1; done
cd $P/observe && RESERVE=1 PW_DIR=$P/hh/e2e-playwright node observe.mjs http://localhost:8091 "hh nav $v" > $P/out-hh-$v.txt 2>&1
kill $pid; wait $pid 2>/dev/null
