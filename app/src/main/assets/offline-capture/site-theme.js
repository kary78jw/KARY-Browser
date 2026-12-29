/* KARY: report a top-level document's decorative theme color locally.
 * No network requests, screenshots, site rules or persistent theme history. */
(() => {
  "use strict";
  function chosen(metas, matches, parse) {
    for (const meta of metas) {
      if (String(meta.name).toLowerCase() !== "theme-color") continue;
      if (meta.media && !matches(meta.media)) continue;
      const color = parse(meta.content);
      if (color) return color;
    }
    return "";
  }
  function hexOpaque(rgba) {
    if (!rgba || rgba.length !== 4 || rgba[3] !== 255) return "";
    return "#" + Array.from(rgba).slice(0,3).map(x => x.toString(16).padStart(2,"0")).join("");
  }
  if (typeof module === "object" && module.exports) {
    module.exports = {chosen, hexOpaque}; return;
  }
  if (window !== window.top) return;
  const canvas = document.createElement("canvas");
  canvas.width = canvas.height = 1;
  const ctx = canvas.getContext("2d", {willReadFrequently:true});
  function parse(raw) {
    const value = String(raw || "").trim();
    if (!ctx || !value || value.length > 128 || /^(?:currentcolor|inherit|initial|unset|revert(?:-layer)?)$/i.test(value)
        || !CSS.supports("color", value)) return "";
    try {
      // CSS.supports can accept context-dependent values, so require a real canvas color.
      ctx.fillStyle = "#010203"; ctx.fillStyle = value;
      const a = ctx.fillStyle;
      ctx.fillStyle = "#040506"; ctx.fillStyle = value;
      if (a !== ctx.fillStyle) return "";
      ctx.clearRect(0,0,1,1); ctx.fillRect(0,0,1,1);
      return hexOpaque(ctx.getImageData(0,0,1,1).data);
    } catch (_) { return ""; }
  }
  function headerColor() {
    // Only a visible, solid, wide, actual header at the document's top is a fallback.
    // Do not sample whatever happens to be under the browser while scrolling.
    if (Math.abs(window.scrollY) > 4) return "";
    for (const el of [...document.querySelectorAll("header,[role=banner]")].slice(0,16)) {
      const r = el.getBoundingClientRect(), s = getComputedStyle(el);
      if (r.width < innerWidth * .8 || r.height < 24 || r.top < -4 || r.top > 56 ||
          s.visibility !== "visible" || Number(s.opacity) !== 1 || s.backgroundImage !== "none") continue;
      const color = parse(s.backgroundColor);
      if (color) return color;
    }
    return "";
  }
  let last = "", knownUrl = "", fallbackUrl = "", fallback = "", timer = 0, poll = 0, media = [];
  function clearMedia() {
    for (const q of media) q.removeEventListener("change",schedule);
    media = [];
  }
  function publish() {
    if (document.hidden) return;
    const url = location.href;
    const metas = [...document.querySelectorAll('meta[name]')].filter(m => m.name.toLowerCase() === "theme-color").slice(0,32)
      .map(m => ({name:m.name,content:m.content,media:m.getAttribute("media") || ""}));
    clearMedia();
    for (const m of metas) {
      if (!m.media) continue;
      try {const q=matchMedia(m.media); q.addEventListener("change",schedule); media.push(q);} catch (_) {}
    }
    const declared = chosen(metas, x => matchMedia(x).matches, parse);
    if (fallbackUrl !== url) {fallbackUrl=url; fallback="";}
    if (!declared && Math.abs(window.scrollY) <= 4) fallback=headerColor();
    const color = declared || fallback;
    const sig = url + "\n" + color;
    knownUrl = url;
    if (sig === last) return;
    last = sig;
    // The native side validates the actual sender, session, current URL and hex value.
    browser.runtime.sendNativeMessage("kary_site_theme",{type:"theme",url,color}).catch(() => {
      if (last === sig) last = "";
    });
  }
  function schedule() {
    clearTimeout(timer);
    if (!document.hidden) timer = setTimeout(publish,120);
  }
  function visible() {
    clearInterval(poll); poll=0;
    if (!document.hidden) {
      last=""; schedule();
      // SPA history changes do not always emit popstate. Only compare the URL;
      // never scan the DOM periodically or respond to scroll events.
      poll=setInterval(() => {if (location.href !== knownUrl) schedule();},1200);
    }
  }
  window.addEventListener("pageshow", e => {if(e.isTrusted)visible();});
  window.addEventListener("pagehide", e => {if(e.isTrusted){clearInterval(poll);clearTimeout(timer);clearMedia();last="";}});
  window.addEventListener("popstate",schedule);
  window.addEventListener("hashchange",schedule);
  document.addEventListener("visibilitychange",visible);
  if (document.head) {
    const observer = new MutationObserver(records => {
      if (records.some(r => r.target.nodeName === "META" ||
          r.type === "childList" && [...r.addedNodes,...r.removedNodes].some(n => n.nodeName === "META"))) schedule();
    });
    observer.observe(document.head,{subtree:true,childList:true,attributes:true,attributeFilter:["name","content","media"]});
  }
  // Fallback header paint becomes available after styles finish loading.
  if (document.readyState !== "complete") window.addEventListener("load",schedule,{once:true});
  visible();
})();
