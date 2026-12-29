/* Original KARY capture: a static, self-contained HTML snapshot. No page code is executed offline. */
(() => {
  "use strict";
  const MAX_CHARS = 16 * 1024 * 1024, MAX_RESOURCE = 3 * 1024 * 1024;
  const MAX_FETCHES = 180, MAX_RAW = 10 * 1024 * 1024, CHUNK = 48 * 1024;
  let port = null, working = false;
  function connect() {
    if (port) return;
    try {
      const p = browser.runtime.connectNative("kary_offline");
      port = p;
      p.onDisconnect.addListener(() => { if(port === p)port = null; });
      p.onMessage.addListener(async msg => {
        if(!msg || msg.command !== "capture" || typeof msg.id !== "string") return;
        if(working) { p.postMessage({type:"error",id:msg.id});return; }
        working = true;
        try {
          if(msg.url !== location.href) throw new Error("navigation");
          const result = await capture();
          if(msg.url !== location.href) throw new Error("navigation");
          for(let i=0,n=0;i<result.html.length;i+=CHUNK,n++){
            p.postMessage({type:"chunk",id:msg.id,index:n,data:result.html.slice(i,i+CHUNK)});
          }
          p.postMessage({type:"done",id:msg.id,url:location.href,missing:result.missing,title:result.title});
        } catch(e) { try{p.postMessage({type:"error",id:msg.id});}catch(_){} }
        finally {working=false;}
      });
    } catch(_) {port=null;}
  }
  connect();
  window.addEventListener("pageshow",connect);
  async function capture(){
    const headline = document.querySelector('article h1, [itemprop="headline"], main h1');
    const ogTitle = document.querySelector('meta[property="og:title"], meta[name="twitter:title"]');
    const title = [headline?.textContent, ogTitle?.content, document.querySelector("h1")?.textContent, document.title].map(v=>(v||"").replace(/\s+/g," ").trim()).find(Boolean)?.slice(0,300)||"";
    const baseURL = document.baseURI, original = document.documentElement, cloned = original.cloneNode(true);
    let missing=0, raw=0, fetched=0, active=0, waiters=[];
    const cache = new Map(), deadline = Date.now()+42000;
    const allowed = u => /^https?:\/\//i.test(u);
    function absolute(v,base){try{return new URL(v,base).href;}catch(_){return "";}}
    const take = async()=>{if(active>=6)await new Promise(r=>waiters.push(r));active++;};
    const give = ()=>{active--;if(waiters.length)waiters.shift()();};
    async function read(url){
      if(!allowed(url)||fetched>=MAX_FETCHES||Date.now()>deadline)throw new Error("limit");
      fetched++;await take();
      const controller=new AbortController(),timer=setTimeout(()=>controller.abort(),8000);
      try{
        if(Date.now()>deadline)throw new Error("timeout");
        const response=await fetch(url,{credentials:"same-origin",cache:"force-cache",signal:controller.signal,referrerPolicy:"no-referrer"});
        if(!response.ok)throw new Error("resource");
        const len=Number(response.headers.get("content-length")||0);
        if(len>MAX_RESOURCE || !response.body)throw new Error("size");
        const reader=response.body.getReader(),parts=[];let total=0;
        try{for(;;){const item=await reader.read();if(item.done)break;total+=item.value.length;
          if(total>MAX_RESOURCE || raw+total>MAX_RAW)throw new Error("size");parts.push(item.value);}}
        finally{try{await reader.cancel();}catch(_){}}
        if(raw+total>MAX_RAW)throw new Error("size");raw+=total;
        return new Blob(parts,{type:(response.headers.get("content-type")||"application/octet-stream").split(";")[0]});
      }finally{clearTimeout(timer);give();}
    }
    function asData(blob){return new Promise((ok,fail)=>{const r=new FileReader();r.onload=()=>ok(r.result);r.onerror=fail;r.readAsDataURL(blob);});}
    async function data(rawURL,base){
      if(!rawURL)return "";
      if(/^data:(image\/|font\/|application\/(font|vnd.ms-fontobject|octet-stream))/i.test(rawURL)){
        if(rawURL.length<=MAX_RESOURCE*1.4)return rawURL;missing++;return "";
      }
      if(rawURL.startsWith("#"))return rawURL;
      const url=absolute(rawURL,base);
      if(!allowed(url)){missing++;return "";}
      if(!cache.has(url))cache.set(url,(async()=>{try{return await asData(await read(url));}catch(_){missing++;return "";}})());
      return cache.get(url);
    }
    async function rewriteCSS(css,base,depth=0){
      if(css.length>MAX_RESOURCE){missing++;return "";}
      // Inline imports before rewriting URL references, subject to depth/size limits.
      const imports=[...css.matchAll(/@import\s+(?:url\(\s*['"]?([^)'"]+)['"]?\s*\)|['"]([^'"]+)['"])\s*([^;]*);/gi)];
      for(const m of imports){
        let text="";
        if(depth<2)try{const u=absolute((m[1]||m[2]).trim(),base);text=await rewriteCSS(await (await read(u)).text(),u,depth+1);
          if(m[3].trim())text="@media "+m[3].trim()+"{"+text+"}";}catch(_){missing++;}
        else missing++;
        css=css.replace(m[0],()=>text);
      }
      const matches=[...css.matchAll(/url\(\s*(?:"([^"]*)"|'([^']*)'|([^)]*))\s*\)/gi)];
      const values=await Promise.all(matches.map(m=>data((m[1]??m[2]??m[3]??"").trim(),base)));
      let out="",last=0;
      for(let i=0;i<matches.length;i++){const m=matches[i];out+=css.slice(last,m.index)+'url("'+(values[i]||"data:,").replace(/"/g,"%22")+'")';last=m.index+m[0].length;}
      return (out+css.slice(last)).replace(/<\/style/gi,"<\\/style");
    }
    const live=[original,...original.querySelectorAll("*")], copies=[cloned,...cloned.querySelectorAll("*")];
    if(live.length>60000) throw new Error("too many nodes");
    const jobs=[];
    for(let i=0;i<live.length;i++){
      const el=live[i],copy=copies[i],tag=el.localName.toLowerCase();
      if(/^(script|iframe|frame|object|embed|base|noscript|portal|source|track)$/.test(tag)){if(/^(iframe|frame)$/.test(tag))missing++;copy.remove();continue;}
      if(tag==="meta" && (copy.hasAttribute("http-equiv")||copy.hasAttribute("charset"))){copy.remove();continue;}
      if(tag==="link"){
        if(el.relList && el.relList.contains("stylesheet")){
          const href=el.href;const st=document.createElement("style");copy.replaceWith(st);
          jobs.push((async()=>{try{
            let css;
            try{css=[...el.sheet.cssRules].map(x=>x.cssText).join("\n");}catch(_){css=await (await read(href)).text();}
            st.textContent=await rewriteCSS(css,href||baseURL);if(el.media)st.media=el.media;
          }catch(_){missing++;}})());
        }else copy.remove();
        continue;
      }
      for(const a of [...copy.attributes]){
        const n=a.name.toLowerCase();
        if(n.startsWith("on")||["srcdoc","ping","action","formaction","autofocus","srcset","sizes","integrity","nonce","crossorigin","target"].includes(n))copy.removeAttribute(a.name);
      }
      if(tag==="img"){
        const src=el.currentSrc||el.src;copy.removeAttribute("src");
        copy.removeAttribute("loading");jobs.push((async()=>{const v=await data(src,baseURL);if(v)copy.setAttribute("src",v);})());
      }else if(tag==="canvas"){
        try{const img=document.createElement("img");img.src=el.toDataURL("image/png");img.style.cssText=copy.style.cssText;
          if(img.src.length>MAX_RESOURCE*1.4)throw new Error();img.width=el.width;img.height=el.height;copy.replaceWith(img);}
        catch(_){missing++;}
      }else if(tag==="video"||tag==="audio"){
        copy.removeAttribute("src");copy.removeAttribute("autoplay");copy.removeAttribute("controls");
        if(tag==="video"){copy.removeAttribute("poster");const poster=el.poster;jobs.push((async()=>{const v=await data(poster,baseURL);if(v)copy.setAttribute("poster",v);})());}
      }else if(tag==="image" && el.namespaceURI==="http://www.w3.org/2000/svg"){
        const src=el.getAttribute("href")||el.getAttribute("xlink:href");copy.removeAttribute("href");copy.removeAttribute("xlink:href");
        jobs.push((async()=>{const v=await data(src,baseURL);if(v)copy.setAttribute("href",v);})());
      }else{
        copy.removeAttribute("src");copy.removeAttribute("poster");copy.removeAttribute("background");
        for(const name of ["href","xlink:href"]){const v=copy.getAttribute(name);if(v&&!v.startsWith("#"))copy.removeAttribute(name);}
      }
      if(tag==="style")jobs.push((async()=>{copy.textContent=await rewriteCSS(el.textContent||"",baseURL);})());
      if(copy.hasAttribute("style"))jobs.push((async()=>{copy.setAttribute("style",await rewriteCSS(el.getAttribute("style")||"",baseURL));})());
      // Never preserve user-entered/default controls, autofill, checked or selected state.
      if(["input","textarea","select","option"].includes(tag)){
        for(const attr of [...copy.attributes])if(["value","checked","selected","placeholder","autocomplete","aria-valuetext","aria-valuenow"].includes(attr.name.toLowerCase())||attr.name.startsWith("data-"))copy.removeAttribute(attr.name);
        if(tag==="textarea")copy.textContent="";
        if(tag==="select")copy.replaceChildren();
        if(tag!=="option")copy.setAttribute("disabled","");
      }
      if(tag==="button")copy.setAttribute("disabled","");
      if(copy.hasAttribute("contenteditable")){
        if(el.getAttribute("contenteditable")!=="false")copy.replaceChildren();
        copy.removeAttribute("contenteditable");
      }

    }
    await Promise.all(jobs);
    // Force an offline-only security policy, even if a page contains unexpected markup.
    let head=cloned.querySelector("head");if(!head){head=document.createElement("head");cloned.prepend(head);}
    const charset=document.createElement("meta");charset.setAttribute("charset","utf-8");
    const csp=document.createElement("meta");csp.setAttribute("http-equiv","Content-Security-Policy");
    csp.content="default-src 'none'; img-src data:; style-src 'unsafe-inline' data:; font-src data:; media-src data:; form-action 'none'; base-uri 'none'; frame-src 'none'; connect-src 'none'; object-src 'none';";
    head.prepend(csp);head.prepend(charset);
    const html="<!DOCTYPE html>\n"+cloned.outerHTML;
    if(html.length>MAX_CHARS)throw new Error("snapshot too large");
    return {html,missing,title};
  }
})();
