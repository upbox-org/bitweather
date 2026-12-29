const align = (typeof ALIGN === "undefined" || ALIGN === null) ? "" : String(ALIGN);
const url = "http://127.0.0.1:18765/app-page" + (align ? "?align=" + encodeURIComponent(align) : "");
const res = http.get(url);
if (!res.ok) {
  throw new Error("app page redraw failed: " + res.status + " " + res.body);
}
