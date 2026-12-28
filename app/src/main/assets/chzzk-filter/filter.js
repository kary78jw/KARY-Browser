/* KARY first-party, narrowly scoped CHZZK network filter.
 * The VETA endpoints are advertising requests documented in:
 * https://github.com/AdguardTeam/AdguardFilters/issues/179148
 * https://github.com/uBlockOrigin/uAssets/issues/34177
 * No API response rewriting, player instrumentation or ad-detection spoofing.
 */
"use strict";
(() => {
  const AD_HOSTS = new Set(["veta.naver.com", "nam.veta.naver.com"]);
  const RESOURCE_TYPES = new Set(["xmlhttprequest", "script", "image", "media", "object", "other"]);
  const AD_PATH = /^\/(?:vas|gfp|call)(?:\/|$)/;

  function parseWebUrl(raw) {
    try {
      const url = new URL(raw);
      return (url.protocol === "https:" || url.protocol === "http:") &&
        !url.username && !url.password ? url : null;
    } catch (_) {
      return null;
    }
  }

  function isChzzk(url) {
    return url !== null && (url.hostname === "chzzk.naver.com" ||
      url.hostname.endsWith(".chzzk.naver.com"));
  }

  function shouldCancel(details) {
    // Fail open if the request is not attributable to a browser tab and CHZZK document.
    if (!details || !Number.isInteger(details.tabId) || details.tabId < 0 ||
        !RESOURCE_TYPES.has(details.type) ||
        (details.method !== "GET" && details.method !== "POST")) return false;

    const target = parseWebUrl(details.url);
    if (!target || !AD_HOSTS.has(target.hostname) || !AD_PATH.test(target.pathname)) return false;

    // documentUrl is the embedding page; originUrl is used only if no document URL is available.
    // A known foreign document must never be treated as CHZZK even if originUrl says otherwise.
    const document = parseWebUrl(details.documentUrl);
    const initiator = document || parseWebUrl(details.originUrl);
    return isChzzk(initiator);
  }

  // Leave OPTIONS/CORS probes, page navigation, login, chat, playlists and content CDN
  // traffic alone. No outbound requests, tracking or stored browsing history.
  browser.webRequest.onBeforeRequest.addListener(
    details => shouldCancel(details) ? {cancel: true} : {},
    { urls: ["*://veta.naver.com/*", "*://nam.veta.naver.com/*"] },
    ["blocking"]
  );
})();
