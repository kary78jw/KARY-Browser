/* KARY: render a page's declared favicon locally in Gecko. No favicon lookup service. */
(() => {
  "use strict";
  const MAX_RESOURCE = 512 * 1024, MAX_TRIES = 4, OUTPUT = 32, MAX_PNG = 24576;
  function permitted(raw, base, page) {
    try {
      if (typeof raw !== "string" || !raw.trim()) return "";
      const u = new URL(raw, base), p = new URL(page);
      if (u.protocol === "data:") {
        return /^data:image\/(?:png|jpe?g|gif|webp|svg\+xml|x-icon|vnd\.microsoft\.icon|avif|bmp)(?:;|,)/i.test(u.href)
          && u.href.length <= MAX_RESOURCE * 1.4 ? u.href : "";
      }
      if (!["https:", "http:"].includes(u.protocol) || u.username || u.password ||
          (p.protocol === "https:" && u.protocol !== "https:")) return "";
      u.hash = "";
      return u.href;
    } catch (_) { return ""; }
  }
  function candidates(links, base, page) {
    const found = [];
    for (const item of links) {
      const rel = String(item.rel || "").toLowerCase().split(/\s+/);
      const regular = rel.includes("icon"), touch = rel.includes("apple-touch-icon") || rel.includes("apple-touch-icon-precomposed");
      if (!regular && !touch) continue;
      const url = permitted(item.href, base, page);
      if (!url || found.some(x => x.url === url)) continue;
      const sizes = String(item.sizes || "").toLowerCase();
      const best = [...sizes.matchAll(/(\d+)x(\d+)/g)].reduce((d,m) => {
        const side = Math.min(Number(m[1]), Number(m[2]));
        return Math.min(d, Math.abs(side - 32) + (side < 16 ? 200 : 0));
      }, 50);
      found.push({url, score: (regular ? 0 : 300) + (sizes === "any" ? 0 : best)});
    }
    found.sort((a,b) => a.score-b.score);
    const list = found.slice(0,MAX_TRIES-1).map(x => x.url);
    const fallback = permitted("/favicon.ico", new URL(page).origin, page);
    if (fallback && !list.includes(fallback)) list.push(fallback);
    return list;
  }
  async function readResource(url, page, fetcher = fetch) {
    const controller = new AbortController(), timer = setTimeout(() => controller.abort(), 3500);
    try {
      const res = await fetcher(url, {credentials:"same-origin", cache:"force-cache",
        referrerPolicy:"no-referrer", signal:controller.signal});
      if (!res.ok || !res.body || (res.url && !permitted(res.url, page, page))) throw Error("icon response");
      const size = Number(res.headers.get("content-length") || 0);
      if (size > MAX_RESOURCE) throw Error("icon size");
      const mime = (res.headers.get("content-type") || "application/octet-stream").split(";")[0];
      const reader = res.body.getReader(), chunks = [];
      let total = 0;
      try {
        for (;;) {
          const {done,value} = await reader.read();
          if (done) break;
          total += value.byteLength;
          if (total > MAX_RESOURCE) throw Error("icon size");
          chunks.push(value);
        }
      } finally { try { await reader.cancel(); } catch (_) {} }
      if (!total) throw Error("empty icon");
      return new Blob(chunks,{type:mime});
    } finally { clearTimeout(timer); }
  }
  // Only helpers are exported for the node regression suite; content script runs in Gecko.
  if (typeof module === "object" && module.exports) {
    module.exports = {permitted,candidates,readResource,MAX_RESOURCE};
    return;
  }
  async function asImage(blob) {
    if (typeof createImageBitmap === "function") {
      try { return await createImageBitmap(blob); } catch (_) {}
    }
    const objectURL = URL.createObjectURL(blob), image = new Image();
    try {
      await new Promise((resolve,reject) => {
        const timer = setTimeout(() => reject(Error("icon decode timeout")), 2000);
        image.onload = () => { clearTimeout(timer);resolve(); };
        image.onerror = () => { clearTimeout(timer);reject(Error("icon decode")); };
        image.src = objectURL;
      });
      return image;
    } finally { URL.revokeObjectURL(objectURL); }
  }
  async function toPng(blob) {
    const img = await asImage(blob);
    try {
      const w = img.naturalWidth || img.width, h = img.naturalHeight || img.height;
      if (!w || !h || w > 2048 || h > 2048) throw Error("icon dimensions");
      const canvas = document.createElement("canvas");
      canvas.width = canvas.height = OUTPUT;
      const ctx = canvas.getContext("2d");
      const scale = OUTPUT / Math.max(w,h);
      ctx.drawImage(img,(OUTPUT-w*scale)/2,(OUTPUT-h*scale)/2,w*scale,h*scale);
      const data = canvas.toDataURL("image/png"), png = data.split(",")[1] || "";
      if (!data.startsWith("data:image/png;base64,") || !png || png.length > MAX_PNG) throw Error("icon output");
      return png;
    } finally { if (typeof img.close === "function") img.close(); }
  }
  let lastSignature = "", queued = 0, runs = 0, generation = 0;
  async function publish() {
    const url = location.href;
    const links = [...document.querySelectorAll("link[rel][href]")].slice(0,64)
      .map(link => ({rel:link.rel, href:link.getAttribute("href"), sizes:link.getAttribute("sizes")}));
    const list = candidates(links,document.baseURI,url), signature = url + "\n" + list.join("\n");
    if (!list.length || lastSignature === signature || runs >= 4) return;
    lastSignature = signature; runs++;
    const ticket = ++generation;
    for (const src of list) {
      try {
        const png = await toPng(await readResource(src,url));
        if (ticket !== generation || location.href !== url) return;
        await browser.runtime.sendNativeMessage("kary_site_icon",{type:"icon",url,png});
        return;
      } catch (_) { if (ticket !== generation || location.href !== url) return; }
    }
  }
  function schedule() {
    clearTimeout(queued);
    queued = setTimeout(() => { publish().catch(()=>{}); }, 250);
  }
  schedule();
  window.addEventListener("pageshow",e => { if(e.isTrusted)schedule(); });
  window.addEventListener("pagehide",e => { if(e.isTrusted){generation++;lastSignature="";runs=0;clearTimeout(queued);} });
  if (document.head && typeof MutationObserver === "function") {
    const observer = new MutationObserver(schedule);
    observer.observe(document.head,{subtree:true,childList:true,attributes:true,attributeFilter:["rel","href","sizes"]});
  }
})();
