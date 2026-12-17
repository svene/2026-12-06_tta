# SSE through the Front server in a real cluster

Prototype for [#28](https://github.com/svene/2026-12-06_tta/issues/28), run on 2026-12-17.

**Answer: yes, the stream holds**, from the browser through the Ingress and the Front server to Quarkus, with the generated 30 s heartbeat. The delivery rule stays. Two conditions: Envoy Gateway's request timeout is off for the route (already documented), and the answer carries `X-Accel-Buffering: no` (missing in Scaffolder 1.6.0).

## Setup

A project of Scaffolder 1.6.0 (`--hono-in-front --validation`) with its generated `kubernetes/deployment.yaml`, on k3d 5.9.0 (one node, k3s 1.35.5), HTTP without TLS. Deployed twice: heartbeat 30 s as generated, and off (`UI_EVENTS_HEARTBEAT=24h`). In front: Traefik 3.6.13, F5 NGINX Ingress Controller 5.8.2 (nginx 1.31.11), Envoy Gateway 1.10.1 (Envoy 1.40.2), all with their defaults.

## Idle limits

`check.mjs` held one stream per route for 758 s, without reconnecting. `browser.mjs` held one page per route in Chromium for 458 s, then a reservation was posted.

| Route | Heartbeat 30 s | Heartbeat off | Channel openings in the browser, on / off |
|---|---|---|---|
| Traefik | open after 758 s | cut at 300 s | 1 / 2 |
| F5 NGINX | open after 758 s | cut at 60 s | 1 / 8 |
| Envoy Gateway, defaults | **cut at 15 s** | cut at 15 s | 28 / 28 |
| Envoy Gateway, `timeouts.request: 0s` | open after 758 s | cut at 300 s | 1 / 2 |

- Behind Traefik it is Node's `fetch` in the Front server that cuts at 300 s (`UND_ERR_BODY_TIMEOUT` in its log). Behind Envoy with the request timeout off, Envoy's own idle limit is 300 s too; the run does not tell the two apart.
- On the streams still open at the end, a UI event arrived about 10 ms after the POST.
- Every page on these eight routes reconnected by itself after a cut and showed the event at the end. An event that falls into a gap is caught up by `ChannelOpened`; that was not tried here.
- No streams pile up: after the clients left, 0 to 1 connections to Quarkus remained per pod.

## Buffering

nginx with its default `proxy_buffering on` (`plain-nginx.yaml`), streams watched for 95 s:

| | As generated | With `X-Accel-Buffering: no` |
|---|---|---|
| nginx 1.28.3 | **nothing arrives, not even the headers** | streams at once |
| nginx 1.31.11 | streams at once | streams at once |

In the browser behind nginx 1.28.3, the page as generated never opened its channel in 458 s (7 requests) and got no UI event; with the header it opened once and got it.

Likely cause, not verified: nginx speaks HTTP/1.1 to the upstream by default since 1.29.7, HTTP/1.0 before, and only forwards chunk by chunk with 1.1. The header works on both, and the Front server passes it on unchanged.

## What follows

1. Scaffolder: `UiEventsSSE` sends `X-Accel-Buffering: no`, with a test.
2. tta docs: the header in the Server push rules, the measured table in "Keep-alive and proxies", #28 out of "Still to find out".

## Not tried

TLS and HTTP/2 at the Ingress, more than one replica, NGINX Gateway Fabric, limits outside the cluster (cloud load balancers, NAT).

## Run it again

Build and import the images as in the generated README, then apply `controllers.yaml`, `apps.yaml`, `routes.yaml` and `plain-nginx.yaml` (it needs an image `shop-app-server:accel` with the header added), and run `check.mjs` and `browser.mjs` against the node's IP and the controllers' node ports.
