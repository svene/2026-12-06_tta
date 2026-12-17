const t = async (name, h) => { const r = await fetch("http://127.0.0.1:8080/probe",{headers:h}); const j = await r.json(); console.log(name.padEnd(34), j.client.padEnd(26), j.uri, j.secure); };
await t("no headers", {});
await t("XFF a, b, c", {"X-Forwarded-For":"1.1.1.1, 2.2.2.2, 3.3.3.3"});
await t("XFF a, b, trusted 127.0.0.1", {"X-Forwarded-For":"1.1.1.1, 2.2.2.2, 127.0.0.1"});
await t("XFF one + proto https", {"X-Forwarded-For":"1.1.1.1","X-Forwarded-Proto":"https","X-Forwarded-Host":"shop.example"});
await t("proto https,http", {"X-Forwarded-Proto":"https, http","X-Forwarded-Host":"shop.example, other.example"});
await t("XFF ::ffff:1.1.1.1", {"X-Forwarded-For":"::ffff:1.1.1.1"});
await t("XFP https + X-Forwarded-Port 443", {"X-Forwarded-For":"1.1.1.1","X-Forwarded-Proto":"https","X-Forwarded-Host":"shop.example","X-Forwarded-Port":"443"});
await t("XFP https + X-Forwarded-Port 8443", {"X-Forwarded-Proto":"https","X-Forwarded-Host":"shop.example","X-Forwarded-Port":"8443"});
