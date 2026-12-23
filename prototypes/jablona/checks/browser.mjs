// The same steps in Chromium on the original (8091) and the prototype (8092); what the User sees at each step is compared.
import {createRequire} from "node:module";
import {writeFileSync} from "node:fs";
// playwright from the folder this runs in
const {chromium}=createRequire(process.cwd()+"/")("playwright");
const locale=process.argv[2]; // en-US or de-DE
const browser=await chromium.launch({executablePath:process.env.CHROMIUM});
const norm=s=>s.replace(/\/assets\/[^/"]+\//g,"/assets/V/").replace(/\b\d{1,2}:\d\d(:\d\d)?([\s\u202f\u00a0][AP]M)?/g,"TIME").replace(/\d+(?= (?:seconds?|sec|Sekunden?|Sek|s)\b)/g,"N");
async function run(base){
 const log=[]; const ctx=await browser.newContext({locale,baseURL:base,timezoneId:"Europe/Berlin"}); const reqs=new Set(), con=[];
 const open=async(url)=>{const p=await ctx.newPage();
  p.on("console",m=>{if(m.type()!=="log")con.push(m.type()+": "+norm(m.text().replaceAll(base,"")))});p.on("pageerror",e=>con.push("pageerror "+e.message));
  p.on("request",r=>{const h=r.headers();reqs.add([r.method(),norm(r.url().replace(base,"")),h["hx-request"],h["hx-request-type"],h["accept"],r.postData()].join(" "))});
  await p.goto(url);await p.waitForFunction(()=>document.querySelector("#ui-events-channel"));await p.waitForTimeout(600);return p};
 const snap=async(name,p)=>{log.push([name,await p.evaluate(()=>{
   const clone=document.documentElement.cloneNode(true);
   return {url:location.pathname+location.search,title:document.title,lang:document.documentElement.lang,text:document.body.innerText,html:clone.outerHTML,
    values:[...document.querySelectorAll("input,select")].map(i=>`${i.id||i.getAttribute("aria-label")}=${i.value}|${i.validationMessage}|${i.matches(":user-invalid")}`),
    focus:document.activeElement?.id??"",banner:(b=>b&&!b.hidden?b.textContent:"")(document.getElementById("error-banner"))}})])};
 const step=(p)=>p.waitForTimeout(500);
 const a=await open("/restaurant"), b=await open("/restaurant"), k=await open("/kitchen");
 await snap("restaurant",a);await snap("kitchen",k);
 // native validation: empty, then not positive
 await a.click('#reservation-name');await a.click('form[hx-post="/reservations"] button');await step(a);await snap("empty form blocked",a);
 await a.fill("#reservation-name","A");await a.fill("#reservation-persons","0");await a.click('form[hx-post="/reservations"] button');await step(a);await snap("0 persons blocked",a);
 // past the browser's own checks: problem details
 await a.evaluate(()=>document.querySelector('form[hx-post="/reservations"]').noValidate=true);
 await a.fill("#reservation-name"," ");await a.fill("#reservation-persons","0");await a.click('form[hx-post="/reservations"] button');await step(a);await snap("server: blank",a);
 await a.fill("#reservation-name","A");await a.click('form[hx-post="/reservations"] button');await step(a);await snap("server: 0 persons",a);
 // typed text in b survives a's request; push shows it in b
 await b.fill("#reservation-name","typed in b");
 await a.fill("#reservation-name","O'Neil <b>&\"x\"</b>");await a.fill("#reservation-persons","2");await a.click('form[hx-post="/reservations"] button');
 await a.waitForSelector('[data-booking-state="waiting"]');await b.waitForSelector('[data-booking-state="waiting"]');await step(a);
 await snap("waiting a",a);await snap("waiting b",b);
 await a.waitForSelector('#occupied-tables .box form[hx-post$="/orders"]',{timeout:9000});await b.waitForSelector('#occupied-tables .box form[hx-post$="/orders"]',{timeout:9000});await step(a);await step(a);
 await snap("seated a",a);await snap("seated b",b);
 // orders: blocked, refused by the server, placed; the kitchen and b hear of it
 const of='#occupied-tables form[hx-post$="/orders"]';
 await a.click(of+' button');await step(a);await snap("order blocked",a);
 await a.evaluate(s=>document.querySelector(s).noValidate=true,of);await a.fill(of+' [name=item]',"Pasta");await a.fill(of+' [name=quantity]',"0");await a.click(of+' button');await step(a);await snap("order refused",a);
 await b.fill(of+' [name=item]',"typed in b too");
 await a.fill(of+' [name=quantity]',"3");await a.click(of+' button');await a.waitForTimeout(2500);
 await snap("ordered a",a);await snap("ordered b",b);await snap("ordered kitchen",k);
 // a request nobody can seat
 await a.fill("#reservation-name","Big");await a.fill("#reservation-persons","30");await a.click('form[hx-post="/reservations"] button');
 await a.waitForSelector('[data-booking-state="declined"]',{timeout:9000});await step(a);await snap("declined",a);
 // boosted navigation, history, one push channel throughout
 await a.evaluate(()=>{window.__same=1;window.__ch=document.getElementById("ui-events-channel")});
 await a.click(`nav a[href="/tables"]`);await a.waitForSelector("#tables");await step(a);await snap("tables",a);
 await a.click(`nav a[href="/kitchen"]`);await a.waitForSelector("#kitchen-orders");await step(a);await snap("kitchen by menu",a);
 log.push(["same document, same channel",await a.evaluate(()=>[window.__same,window.__ch===document.getElementById("ui-events-channel"),window.__ch?.isConnected])]);
 await a.goBack();await a.waitForSelector("#tables");await step(a);await snap("back",a);
 // the guests leave in b: pushed? the kitchen
 await b.click('#occupied-tables form[hx-post$="/leave"] button');await step(b);await step(b);await snap("left b",b);await snap("left kitchen",k);
 // the other language, kept by the cookie
 const other=locale.startsWith("de")?"en":"de";
 await a.selectOption("#language select",other);await a.waitForLoadState("load");await a.waitForTimeout(700);await snap("switched",a);
 await a.click(`nav a[href="/restaurant"]`);await a.waitForSelector("#reservation-name");await step(a);await a.click('form[hx-post="/reservations"] button');await step(a);await snap("switched restaurant",a);
 // errors: the banner
 await a.route("**/reservations",r=>r.fulfill({status:500,contentType:"application/problem+json",body:'{"status":500}'}));
 await a.fill("#reservation-name","x");await a.fill("#reservation-persons","1");await a.click('form[hx-post="/reservations"] button');await step(a);await snap("500",a);
 await a.unroute("**/reservations");await a.route("**/reservations",r=>r.abort());await a.click('form[hx-post="/reservations"] button');await step(a);await snap("offline",a);
 await a.goto("/uiroute/OrderForm?id=99");log.push(["404 page",await a.evaluate(()=>document.body.innerText)]);
 await ctx.close();
 return {log,reqs:[...reqs].sort(),con};
}
const [x,y]=await Promise.all([run("http://127.0.0.1:8091"),run("http://127.0.0.1:8092")]);
await browser.close();
let same=0;const N=s=>norm(typeof s==="string"?s:JSON.stringify(s));
x.log.forEach(([name,v],i)=>{const w=y.log[i][1];if(typeof v!=="object"||Array.isArray(v)){N(v)===N(w)?same++:console.log("DIFF",name,N(v),N(w));return}
 const bad=Object.keys(v).filter(k=>N(v[k])!==N(w[k]));if(!bad.length)same++;else for(const k of bad){const p=N(v[k]),q=N(w[k]);let j=0;while(p[j]===q[j]&&j<p.length)j++;console.log("DIFF",name,k,"\n A",p.slice(Math.max(0,j-80),j+120),"\n B",q.slice(Math.max(0,j-80),j+120))}});
console.log(locale,`${same} of ${x.log.length} steps the same;`,"requests same:",JSON.stringify(x.reqs)===JSON.stringify(y.reqs),x.reqs.length,"console same:",JSON.stringify(x.con)===JSON.stringify(y.con),x.con.length);
if(JSON.stringify(x.reqs)!==JSON.stringify(y.reqs))console.log("only A",x.reqs.filter(r=>!y.reqs.includes(r)),"only B",y.reqs.filter(r=>!x.reqs.includes(r)));
console.log(x.con.slice(0,6),y.con.slice(0,6));
for(const n of ["empty form blocked","0 persons blocked","server: blank","server: 0 persons","order refused","declined","switched","switched restaurant","500","offline","same document, same channel"]){const v=y.log.find(l=>l[0]===n)[1];console.log(" -",n,":",Array.isArray(v)?v:JSON.stringify({t:v.title,v:v.values,f:v.focus,b:v.banner}).slice(0,330))}
writeFileSync(new URL(`browser-${locale}.json`,import.meta.url),JSON.stringify({x,y},null,1));
