"use strict";
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");
const root = path.join(__dirname, "../app/src/main/assets/chzzk-filter");
const m = JSON.parse(fs.readFileSync(path.join(root, "manifest.json"), "utf8"));
let listener, registration, count = 0;
vm.runInNewContext(fs.readFileSync(path.join(root, "filter.js"), "utf8"), {
  URL,
  browser: {webRequest: {onBeforeRequest: {addListener: (cb, filter, extra) => {
    listener = cb;
    registration = JSON.parse(JSON.stringify({filter, extra}));
  }}}}
});
function check(v, label) { assert.ok(v, label); count++; }
check(m.manifest_version === 2, "MV2");
check(m.browser_specific_settings.gecko.id === "chzzk-filter@kary.browser", "ID");
check(m.permissions.length === 5 && !m.permissions.includes("<all_urls>") &&
      !m.permissions.includes("nativeMessaging") && !m.permissions.includes("storage"), "minimum permissions");
check(m.background.scripts.join() === "filter.js", "bundled entry");
check(typeof listener === "function" && registration.extra.join() === "blocking", "blocking listener");
check(registration.filter.urls.join() === "*://veta.naver.com/*,*://nam.veta.naver.com/*", "destination scope");
const base = {
  tabId: 1, type: "xmlhttprequest", method: "GET",
  url: "https://nam.veta.naver.com/gfp/v1?x=1",
  documentUrl: "https://chzzk.naver.com/live/channel"
};
const result = overrides => listener({...base, ...overrides}).cancel === true;
check(result({}), "GFP ad");
check(result({url:"https://veta.naver.com/vas", method:"POST"}), "VAS ad");
check(result({url:"https://nam.veta.naver.com/call?a=1"}), "call ad");
check(result({type:"image"}), "ad image");
check(result({type:"media"}), "ad media");
check(result({type:"script"}), "ad script");
check(result({documentUrl:"https://m.chzzk.naver.com/"}), "CHZZK subdomain");
check(result({documentUrl:undefined, originUrl:"https://chzzk.naver.com/"}), "origin fallback");
check(!result({method:"OPTIONS"}), "preflight stays");
check(!result({method:"HEAD"}), "HEAD stays");
check(!result({documentUrl:"https://www.naver.com/"}), "other Naver site unaffected");
check(!result({documentUrl:"https://play.example.org/", originUrl:"https://chzzk.naver.com/"}), "foreign document");
check(!result({documentUrl:"https://notchzzk.naver.com/"}), "lookalike origin");
check(!result({documentUrl:"https://chzzk.naver.com.example.org/"}), "suffix attack");
check(!result({documentUrl:undefined, originUrl:undefined}), "unknown origin");
check(!result({tabId:-1}), "background request");
check(!result({tabId:undefined}), "unknown tab");
check(!result({url:"https://nam.veta.naver.com.evil.com/gfp/v1"}), "lookalike destination");
check(!result({url:"https://nam.veta.naver.com/vaseline"}), "path boundary");
check(!result({url:"https://nam.veta.naver.com/unrelated"}), "unknown path");
check(!result({url:"https://api.chzzk.naver.com/service/v1/channels"}), "channel API");
check(!result({url:"https://nid.naver.com/nidlogin.login"}), "login");
check(!result({url:"https://video-chzzk.pstatic.net/content/playlist.m3u8", type:"media"}), "content playback");
check(!result({url:"https://example.org/chat",type:"websocket"}), "chat");
check(!result({type:"main_frame"}), "top-level navigation");
check(!result({type:"sub_frame"}), "frame navigation");
check(!result({type:"websocket"}), "websocket");
check(!result({url:"invalid"}), "malformed request");
check(!result({url:"https://user:pass@nam.veta.naver.com/gfp/v1"}), "userinfo");
console.log("CHZZK filter: "+count+" checks passed");
