# The k3d run

What produced the Kubernetes results in [FINDINGS.md](../FINDINGS.md). From a project with the patch applied, after `./mvnw package`:

```sh
docker build -f app-server/src/main/docker/Dockerfile.jvm -t shop-app-server:hb app-server
docker build -t shop-ui-hono:hb ui-hono
k3d cluster create hb88 --kubeconfig-update-default=false -p 18443:443@loadbalancer
k3d image import shop-app-server:hb shop-ui-hono:hb -c hb88
k() { docker exec -i k3d-hb88-server-0 kubectl "$@"; }
k create ns a
k apply -n a -f - < kubernetes/deployment.yaml
sed 's/shop.example/a.example/' ingress.yaml | k apply -n a -f -

node load.mjs a.example /tmp/stop                 # in a second terminal: k rollout restart -n a deploy/shop; then touch /tmp/stop
bash crash.sh a KILL . 12                         # the Render server crashes
bash crash.sh a STOP . 45                         # ... hangs
k3d cluster delete hb88
```
