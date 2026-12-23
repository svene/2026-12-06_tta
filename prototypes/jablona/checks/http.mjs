// The same requests to the original (8091) and the prototype (8092) at the same time, the answers compared byte for byte.
import {writeFileSync} from "node:fs";
const A="http://127.0.0.1:8091", B="http://127.0.0.1:8092";
const HDRS=["content-type","cache-control","vary","location","hx-trigger"];
const norm=s=>s.replace(/\/assets\/[^/"]+\//g,"/assets/V/").replace(/\d{4}-\d\d-\d\dT[\d:.]+Z/g,"ISO").replace(/\b\d{1,2}:\d\d(:\d\d)?([\s\u202f\u00a0][AP]M)?/g,"TIME");
const LANGS=[["en",{"accept-language":"en-US,en;q=0.9"}],["de",{"accept-language":"de-DE,de;q=0.9,en;q=0.5"}],["de-CH",{"accept-language":"de-CH"}],["cookie-de",{"accept-language":"en-US",cookie:"lang=de"}],["cookie-en",{"accept-language":"de",cookie:"lang=en"}],["fr",{"accept-language":"fr"}],["none",{}]];
const MODES=[["page",{accept:"text/html,application/xhtml+xml,*/*;q=0.8"}],["htmx",{accept:"text/html","hx-request":"true"}],["full",{accept:"text/html","hx-request":"true","hx-request-type":"full"}],["json",{accept:"application/json"}],["any",{accept:"*/*"}]];
let n=0,same=0; const diffs=[]; const seen=new Map(); const problems=new Set();
async function one(base,path,init){const r=await fetch(base+path,{redirect:"manual",...init});const h={};for(const k of HDRS){let v=r.headers.get(k);if(v!==null){h[k]=v.replace(base,"")}}
 return {status:r.status,h,body:norm(await r.text()),}}
async function cmp(stage,label,path,init){let a,b;for(let t=0;t<4;t++){[a,b]=await Promise.all([one(A,path,init),one(B,path,init)]);if(JSON.stringify(a)===JSON.stringify(b))break;await new Promise(r=>setTimeout(r,120))}
 n++;const k=label.split(" ")[0]+" "+a.status;seen.set(k,(seen.get(k)??0)+1);
 if(a.status>=400&&/json/.test(a.h["content-type"]??""))problems.add(a.body);
 if(JSON.stringify(a)===JSON.stringify(b))same++;else diffs.push({stage,label,path,a,b});}
const form=o=>new URLSearchParams(o).toString();
async function reads(stage,paths){for(const p of paths)await Promise.all(LANGS.flatMap(([l,lh])=>MODES.map(([m,mh])=>cmp(stage,`${m} ${l}`,p,{headers:{...lh,...mh}}))))}
async function post(stage,path,data,langs=[LANGS[1]]){for(const [l,lh] of langs)await cmp(stage,`post ${l}`,path,{method:"POST",body:form(data),headers:{...lh,accept:"text/html","hx-request":"true","content-type":"application/x-www-form-urlencoded"}})}
const PAGES=["/","/restaurant","/tables","/kitchen"];
const COMP=["RestaurantPage","ReservationForm","PendingBookings","OccupiedTables","TablesPage","KitchenPage","KitchenOrders",...[1,2,3,4,5].flatMap(t=>[`TableOrders?id=${t}`,`OrderForm?id=${t}`,`TableOrderList?id=${t}`]),...[1,2,3,4,5,6,7].map(i=>`PendingBooking?id=${i}`)].map(p=>"/uiroute/"+p);
const BAD=["/uiroute/Nope","/uiroute/OrderForm","/uiroute/OrderForm?id=99","/uiroute/OrderForm?id=x","/uiroute/PendingBooking?id=99","/uipage/Tables","/nope","/uiroute/"];
await reads("empty",[...PAGES,...COMP,...BAD]);
// every kind of invalid form, in every language
for(const d of [{},{name:"",persons:""},{name:"",persons:"0"},{name:"a",persons:"0"},{name:"a",persons:"-3"},{name:" ",persons:"2"},{name:"a",persons:"x"},{name:"a",persons:"2.5"},{name:"a",persons:"99999999999"}])await post("invalid","/reservations",d,LANGS);
for(const t of [1,5,99,"x"])await post("not occupied",`/tables/${t}/leave`,{},LANGS);
await post("not occupied","/tables/1/orders",{item:"Pasta",quantity:"1"},LANGS);
// more guests than tables, names that need escaping
for(const d of [{name:`O'Neil <b>&"x"</b>`,persons:2},{name:"Müller ${1} {$x}",persons:1},{name:"Ç`a`",persons:4},{name:"Big",persons:20},{name:"Long",persons:3}])await post("reserve","/reservations",d);
await reads("pending",[...PAGES,...COMP]);
await new Promise(r=>setTimeout(r,Number(process.argv[2]??9000)));
await reads("decided",[...PAGES,...COMP]);
const occ=await (await fetch(A+"/uiroute/OccupiedTables")).json();const t=occ.vm.items.map(i=>i.number);
for(const d of [{},{item:"",quantity:""},{item:"",quantity:"0"},{item:"a",quantity:"0"},{item:"a",quantity:"1e3"},{item:"a",quantity:"100000"},{item:"x".repeat(500),quantity:"1"}])await post("invalid order",`/tables/${t[0]}/orders`,d,LANGS);
for(const [i,x] of t.entries()){await post("order",`/tables/${x}/orders`,{item:`<i>Pasta</i> & 'x' ${i}`,quantity:i+1});await post("order",`/tables/${x}/orders`,{item:"Wein",quantity:1})}
await reads("ordered at once",["/kitchen","/uiroute/KitchenOrders",`/uiroute/TableOrders?id=${t[0]}`]);
await new Promise(r=>setTimeout(r,2500));
await reads("ordered",[...PAGES,...COMP]);
await post("leave",`/tables/${t[0]}/leave`,{});
await reads("left",[...PAGES,...COMP]);
console.log(`${same} of ${n} answers the same`,Object.fromEntries(seen),"tables",t,"distinct problem bodies",problems.size);
writeFileSync(new URL("diffs.json",import.meta.url),JSON.stringify(diffs,null,1));
const g=new Map();for(const d of diffs){let i=0;while(d.a.body[i]===d.b.body[i]&&i<d.a.body.length)i++;const k=`${d.a.status}/${d.b.status} ${JSON.stringify(d.a.h)===JSON.stringify(d.b.h)?"":JSON.stringify(d.a.h)+" | "+JSON.stringify(d.b.h)} A:${JSON.stringify(d.a.body.slice(Math.max(0,i-30),i+50))} B:${JSON.stringify(d.b.body.slice(Math.max(0,i-30),i+50))}`;g.set(k,[...(g.get(k)??[]),`${d.stage}:${d.label}:${d.path}`])}
let c=0;for(const [k,v] of [...g].sort((x,y)=>y[1].length-x[1].length)){if(c++>14)break;console.log(v.length,v[0],"\n  ",k)}
