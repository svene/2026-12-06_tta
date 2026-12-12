#!/bin/sh
# usage: run-hif.sh <variant>   starts Quarkus (8093) and the Front server (8092, PROTO_BOOST=<variant>), observes, stops both by PID
P=/home/se/.claude/jobs/2471a2d4/tmp/proto19
v=$1
cd $P/hif && java -Dquarkus.http.port=8093 -jar app-server/target/quarkus-app/quarkus-run.jar > $P/hif-q-$v.log 2>&1 &
qpid=$!
for i in $(seq 1 40); do curl -sf -o /dev/null localhost:8093/uiroute/ReservationPage && break; sleep 1; done
cd $P/hif && PORT=8092 UPSTREAM=http://127.0.0.1:8093 PROTO_BOOST=$v node ui-hono/dist/server.mjs > $P/hif-f-$v.log 2>&1 &
fpid=$!
for i in $(seq 1 20); do curl -sf -o /dev/null localhost:8092/restaurant && break; sleep 1; done
{
  for h in "" "-H HX-Request:true" "-H HX-Request:true -H HX-Request-Type:partial" "-H HX-Request:true -H HX-Boosted:true -H HX-Request-Type:full" "-H HX-Request-Type:full -H HX-History-Restore-Request:true"; do
    echo "=== curl /frontend-demo $h"; curl -s -D - $h localhost:8092/frontend-demo | grep -iE '^(HTTP|content-type|vary)|<title>|<nav|<main|<body' | head -8
  done
} > $P/out-hif-$v-curl.txt 2>&1
cd $P/observe && RESERVE=1 PW_DIR=$P/hif/e2e-playwright node observe.mjs http://localhost:8092 "hif nav $v" > $P/out-hif-$v.txt 2>&1
kill $fpid $qpid; wait $fpid $qpid 2>/dev/null
true
