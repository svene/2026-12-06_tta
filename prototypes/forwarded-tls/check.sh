for c in "traefik traefik.kube-system 443" "nginx nginx-ingress-controller.nginx-ingress 443" "envoy $ENVOY 8443"; do set -- $c
 C="curl -sk --max-time 10 --connect-to ::$2:$3"
 echo "##### $1"
 echo "- echo, honest:";  $C https://echo.$1.test/
 echo "- echo, forged:";  $C https://echo.$1.test/ -H 'X-Forwarded-For: 6.6.6.6' -H 'X-Forwarded-Proto: http' -H 'X-Forwarded-Host: evil.example' -H 'Forwarded: for=6.6.6.6;host=evil.example'
 echo "- shop /probe:";   $C https://shop.$1.test/probe; echo
 echo "- redirect:";      $C -i https://shop.$1.test/probe/redirect | grep -iE '^(HTTP|location|set-cookie)'
 echo "- protected page, not logged in:"; $C -i https://shop.$1.test/protected | grep -iE '^(HTTP|location|set-cookie)'
 echo "- login:"; $C -i https://shop.$1.test/j_security_check -d "j_username=probe&j_password=probe" | grep -iE "^(HTTP|location|set-cookie)" | sed -E "s/(credential=)[^;]*/\1…/"
done
