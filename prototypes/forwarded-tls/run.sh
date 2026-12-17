#!/bin/sh
# Runs the three checks in the cluster tta48.
set -eu
cd "$(dirname "$0")"
k() { docker exec -i k3d-tta48-server-0 kubectl "$@"; }
envoy=$(k -n envoy-gateway-system get svc -l gateway.envoyproxy.io/owning-gateway-name=envoy -o jsonpath='{.items[0].metadata.name}')
k exec -i client -- env ENVOY="$envoy.envoy-gateway-system" sh < check.sh
echo "=== access log"
k logs deploy/shop -c app-server | grep ACCESS | grep -v health | tail -12
for f in direct rule; do
  echo "=== $f.mjs, straight to Quarkus inside the pod"
  k exec -i deploy/shop -c ui-hono -- node --input-type=module - < $f.mjs
done
