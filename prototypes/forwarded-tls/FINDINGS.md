# X-Forwarded-* behind an Ingress that ends TLS

Prototype for [#48](https://github.com/svene/2026-12-06_tta/issues/48), run on 2026-12-17. The results and the rule they led to are in [this comment](https://github.com/svene/2026-12-06_tta/issues/48#issuecomment-7817109207); this folder holds what is needed to run it again.

## Files

- `probe.patch`: what was added to the generated project: `GET /probe` (the scheme, host and client address Quarkus sees), form login (user and password `probe`) and an access log.
- `setup.sh`: builds the images and creates the k3d cluster `tta48`, with a fresh self-signed certificate.
- `controllers.yaml`, `routes.yaml`: F5 NGINX Ingress Controller and Envoy Gateway next to k3s's Traefik; hosts `shop.<controller>.test` and `echo.<controller>.test`, all with TLS.
- `app.yaml`: the generated `kubernetes/deployment.yaml` with the prototype's images.
- `echo.yaml`: a pod that answers the headers and the socket address it received, and the pod `client` that calls the controllers.
- `check.sh`: honest and forged requests through each controller. Runs in `client`.
- `direct.mjs`: which headers Quarkus believes, and which `X-Forwarded-For` entry. Runs in the app's pod.
- `rule.mjs`: what Quarkus makes of the headers each rule would send. They are written into the script, with the pod addresses of the first run; the rules are not built.

## Run it again

With the jar of Scaffolder 1.7.0, from this folder:

```sh
java -jar tta-scaffolder.jar /tmp/shop --non-interactive --yes --group-id org.acme --artifact-id shop --package org.acme.shop \
  --hono-in-front --no-htmx-hono --no-kafka --no-avro --no-validation --no-openapi --no-playwright
git -C /tmp/shop apply "$PWD/probe.patch"
./setup.sh /tmp/shop
./run.sh
k3d cluster delete tta48
```

To try a changed Front server: build its image as `tta48-ui-hono:1.7.0`, import it with `k3d image import`, set `TRUSTED_PROXIES` in `app.yaml`, apply it, restart the deployment and run `run.sh`.
