n=$1; how=$2 # $3 unused, $4 seconds
k(){ docker exec -i k3d-hb88-server-0 kubectl "$@"; }
pid=$(docker exec k3d-hb88-server-0 sh -c "crictl inspect -o go-template --template '{{.info.pid}}' \$(crictl ps -q --name ui-hono --label io.kubernetes.pod.namespace=$n | head -1)")
[ "$pid" -gt 1 ] && docker exec k3d-hb88-server-0 cat /proc/$pid/cmdline | tr '\0' ' ' | grep -q server.mjs || { echo "wrong pid $pid"; exit 1; }
docker exec k3d-hb88-server-0 cat /proc/$pid/cmdline | tr '\0' ' '; echo "(pid $pid, $n $how)"
end=$(( $(date +%s) + $4 )); t0=$(date +%s%N); last=
docker exec k3d-hb88-server-0 kill -$how $pid
while [ $(date +%s) -lt $end ]; do
 p=$(curl -sk -m 5 -o /dev/null -w '%{http_code}:%{content_type}' --resolve $n.example:18443:127.0.0.1 -H 'Accept: text/html' https://$n.example:18443/tables)
 j=$(curl -sk -m 5 -o /dev/null -w '%{http_code}' --resolve $n.example:18443:127.0.0.1 https://$n.example:18443/tables)
 now="page $p, JSON $j"; [ "$now" != "$last" ] && echo "$n $how +$(( ($(date +%s%N)-t0)/1000000 ))ms $now"; last=$now; sleep .05
done
k get pod -n $n -l app=shop --no-headers
