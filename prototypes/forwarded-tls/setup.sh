#!/bin/sh
# Creates the k3d cluster tta48. Argument: a project of Scaffolder 1.7.0 with probe.patch applied (see FINDINGS.md).
set -eu
cd "$(dirname "$0")"
shop=$1
k() { docker exec -i k3d-tta48-server-0 kubectl "$@"; }
# A starting k3s can drop a connection: try again
apply() { for _ in 1 2 3 4 5 6; do k apply -f - < "$1" && return; sleep 5; done; return 1; }

(cd "$shop" && ./mvnw -q package -DskipTests)
docker build -f "$shop/app-server/src/main/docker/Dockerfile.jvm" -t tta48-app-server:probe "$shop/app-server"
docker build -t tta48-ui-hono:1.7.0 "$shop/ui-hono"

k3d cluster create tta48 --image rancher/k3s:v1.35.5-k3s1 --no-lb --kubeconfig-update-default=false --kubeconfig-switch-context=false
k3d image import tta48-app-server:probe tta48-ui-hono:1.7.0 -c tta48

tls=$(mktemp -d); trap 'rm -rf "$tls"' EXIT
openssl req -x509 -newkey rsa:2048 -nodes -days 30 -keyout "$tls/key" -out "$tls/crt" -subj /CN=tta48 \
  -addext "subjectAltName=DNS:*.traefik.test,DNS:*.nginx.test,DNS:*.envoy.test"
printf 'apiVersion: v1\nkind: Secret\ntype: kubernetes.io/tls\nmetadata: {name: tls}\ndata:\n  tls.crt: %s\n  tls.key: %s\n' \
  "$(base64 -w0 "$tls/crt")" "$(base64 -w0 "$tls/key")" > "$tls/secret.yaml"
apply "$tls/secret.yaml"

for f in controllers app echo; do apply $f.yaml; done
until k get crd httproutes.gateway.networking.k8s.io && k -n envoy-gateway-system get deploy envoy-gateway && k get ingressclass nginx; do sleep 5; done >/dev/null 2>&1
sleep 5
apply routes.yaml
k rollout status deploy/shop --timeout=180s
k wait --for=condition=Ready pod/client --timeout=90s
