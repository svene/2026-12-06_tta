const U="http://127.0.0.1:8080";
const t = async (name, xff, host) => {
  const h={"X-Forwarded-For":xff,"X-Forwarded-Proto":"https","X-Forwarded-Host":host};
  const p=await (await fetch(U+"/probe",{headers:h})).json();
  const r=await fetch(U+"/protected",{headers:h,redirect:"manual"});
  const l=await fetch(U+"/j_security_check",{method:"POST",redirect:"manual",headers:{...h,"content-type":"application/x-www-form-urlencoded"},body:"j_username=probe&j_password=probe"});
  console.log(`${name}\n   client ${p.client}   login redirect ${r.headers.get("location")}\n   cookie ${l.headers.getSetCookie().map(x=>x.replace(/(credential=)[^;]*/,"$1…")).join(" || ")}`);
};
console.log("== decided rule (keep proto+host, append to XFF)");
await t("traefik honest","10.42.0.8, 10.42.0.13","shop.traefik.test");
await t("traefik forged","10.42.0.8, 10.42.0.13","shop.traefik.test");
await t("nginx honest","10.42.0.8, 10.42.0.14","shop.nginx.test");
await t("nginx forged","6.6.6.6, 10.42.0.8, 10.42.0.14","shop.nginx.test");
await t("envoy honest (sends no X-Forwarded-Host: Host header)","10.42.0.8, 10.42.0.18","shop.envoy.test");
await t("envoy forged","6.6.6.6, 10.42.0.8, 10.42.0.18","evil.example");
console.log("== variant (keep proto, host from Host, XFF = one address: rightmost untrusted)");
await t("envoy forged","10.42.0.8","shop.envoy.test");
