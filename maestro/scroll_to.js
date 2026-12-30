const target = (typeof TARGET === "undefined" || TARGET === null) ? "" : String(TARGET);
if (!target) {
  throw new Error("scroll_to.js needs TARGET");
}
const res = http.get("http://127.0.0.1:18765/scroll-to?id=" + encodeURIComponent(target));
if (!res.ok) {
  throw new Error("scroll ConfigActivity failed: " + res.status + " " + res.body);
}
