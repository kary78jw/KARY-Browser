// Optional host fixture: run with jsdom@26.1.0 installed in a trusted test environment.
const {JSDOM}=require('jsdom');
const assert=require('node:assert/strict'),fs=require('node:fs');
(async()=>{
 const dom=new JSDOM('<!DOCTYPE html><html><head><title>원본</title><link rel="stylesheet" href="/theme.css"><script>window.harmful=true</script></head><body><h1 class="sample">원본 페이지</h1><img src="/photo.png"><input type="password" value="do-not-copy"><input value="private-input"><textarea>private-textarea</textarea><select><option value="private-option" selected>private-selection</option></select><div contenteditable="true">private-editable</div><input type="checkbox" checked><form action="/upload"><button onclick="alert(1)">Go</button></form><a href="https://other.test/">Link</a></body></html>',{url:'https://snapshot.test/',runScripts:'outside-only'});
 const w=dom.window,output=[];let capture;
 w.Blob.prototype.text=function(){return new Promise((ok,fail)=>{const r=new w.FileReader();r.onload=()=>ok(r.result);r.onerror=fail;r.readAsText(this);});};
 w.fetch=async url=>{
  if(url.endsWith('/theme.css'))return new Response('.sample{color:rgb(20,40,60);background-image:url(/photo.png)}',{headers:{'Content-Type':'text/css'}});
  if(url.endsWith('/photo.png'))return new Response(Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+a3XcAAAAASUVORK5CYII=','base64'),{headers:{'Content-Type':'image/png'}});
  throw Error('unexpected network');
 };
 w.browser={runtime:{connectNative:()=>({onDisconnect:{addListener(){}},onMessage:{addListener(fn){capture=fn;}},postMessage(msg){output.push(msg);}})}};
 w.eval(fs.readFileSync(require('node:path').join(__dirname,'../app/src/main/assets/offline-capture/capture.js'),'utf8'));
 await capture({command:'capture',id:'test',url:w.location.href});
 const end=output.at(-1);assert.equal(end.type,'done');assert.equal(end.missing,0);assert.equal(end.title,'원본 페이지');
 const html=output.filter(x=>x.type==='chunk').sort((a,b)=>a.index-b.index).map(x=>x.data).join('');
 assert(html.includes('원본 페이지'));assert(html.includes('data:image/png;base64,'));assert(html.includes('rgb(20,40,60)'));
 assert(html.includes('Content-Security-Policy'));assert(!html.includes('do-not-copy'));assert(!/private-(input|textarea|option|selection|editable)|checked=""/.test(html));assert(!/<script\b/i.test(html));assert(!/onclick=|action=|https:\/\/other.test/i.test(html));
 const saved=new JSDOM(html,{url:'https://offline.invalid/'});
 assert.equal(saved.window.document.querySelector('h1').textContent,'원본 페이지');
 assert.equal(saved.window.getComputedStyle(saved.window.document.querySelector('h1')).color,'rgb(20, 40, 60)');
 assert(saved.window.document.querySelector('img').src.startsWith('data:image/png;base64,'));
 saved.window.close();w.close();
 console.log('Offline HTML capture: article title, DOM, CSS, embedded image, password removal, disabled script and form checks passed');
})().catch(e=>{console.error(e);process.exit(1)});
