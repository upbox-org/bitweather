const res = http.get("http://127.0.0.1:18765/drag-widget-settings?name=" +
  encodeURIComponent(NAME));
if (!res.ok) {
  throw new Error("drag widget to settings failed: " + res.status + " " + res.body);
}
