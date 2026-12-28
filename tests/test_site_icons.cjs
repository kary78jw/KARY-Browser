const assert=require("node:assert/strict");
const {permitted,candidates,readResource,MAX_RESOURCE}=require("../app/src/main/assets/offline-capture/site-icons.js");
const page="https://sample.test/a/page";
const list=candidates([
  {rel:"stylesheet",href:"/style.css"},
  {rel:"apple-touch-icon",href:"/touch.png",sizes:"180x180"},
  {rel:"shortcut icon",href:"/favicon.ico",sizes:"16x16"},
  {rel:"icon",href:"icons/32.png",sizes:"32x32"},
  {rel:"icon",href:"http://sample.test/unsafe.png"},
  {rel:"icon",href:"https://user:pass@sample.test/secret"}
],page,page);
assert.equal(list[0],"https://sample.test/a/icons/32.png");
assert.equal(list.filter(x=>x==="https://sample.test/favicon.ico").length,1);
assert(!list.some(x=>x.includes("style.css")||x.includes("unsafe")||x.includes("secret")));
assert.equal(permitted("javascript:alert(1)",page,page),"");
assert.equal(permitted("file:///private/a",page,page),"");
assert.equal(permitted("data:text/html,hello",page,page),"");
assert.equal(permitted("",page,page),"");
assert.equal(permitted("data:image/png;base64,AAAA",page,page),"data:image/png;base64,AAAA");
assert.equal(permitted("http://cdn.test/a.png",page,page),"");
assert.equal(permitted("https://cdn.test/a.png",page,page),"https://cdn.test/a.png");
assert.deepEqual(candidates([],page,page),["https://sample.test/favicon.ico"]);
assert(candidates(Array.from({length:20},(_,n)=>({rel:"icon",href:"/i"+n})),page,page).length<=4);
function response(bytes,headers={},url="https://sample.test/icon"){
  let sent=false;
  return {ok:true,url,headers:{get:k=>headers[k]||null},body:{getReader:()=>({read:async()=>sent?{done:true}:(sent=true,{done:false,value:bytes}),cancel:async()=>{}})}};
}
(async()=>{
 let opts;
 const b=await readResource("https://sample.test/icon",page,async(u,o)=>{opts=o;return response(new Uint8Array(20),{"content-type":"image/png"})});
 assert.equal(b.size,20);assert.equal(b.type,"image/png");
 assert.equal(opts.credentials,"same-origin");assert.equal(opts.referrerPolicy,"no-referrer");
 await assert.rejects(readResource("https://sample.test/icon",page,async()=>response(new Uint8Array(1),{"content-length":String(MAX_RESOURCE+1)})),/size/);
 await assert.rejects(readResource("https://sample.test/icon",page,async()=>response(new Uint8Array(MAX_RESOURCE+1))),/size/);
 await assert.rejects(readResource("https://sample.test/icon",page,async()=>response(new Uint8Array(1),{},"http://sample.test/icon")),/response/);
 console.log("Site icon candidate selection, private lookup and bounded response tests passed.");
})().catch(e=>{console.error(e);process.exit(1)});
