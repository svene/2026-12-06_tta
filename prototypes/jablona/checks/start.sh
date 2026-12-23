#!/usr/bin/env bash
# start.sh <original> <prototype> <confirm-delay>: starts both packaged applications, until Ctrl-C.
# The original on 8091 with its Render server on 3091, the prototype on 8092.
export TZ=Europe/Berlin
trap 'kill $(jobs -p) 2>/dev/null' EXIT
PORT=3091 HOST=127.0.0.1 node "$1/ui-hono/dist/server.mjs" &
java -Dquarkus.http.port=8091 -Dquarkus.http.host=127.0.0.1 -Drender-server.url=http://127.0.0.1:3091 \
  -Drestaurant.confirm-delay="$3" -jar "$1/app-server/target/quarkus-app/quarkus-run.jar" &
java -Dquarkus.http.port=8092 -Dquarkus.http.host=127.0.0.1 \
  -Drestaurant.confirm-delay="$3" -jar "$2/app-server/target/quarkus-app/quarkus-run.jar" &
wait
