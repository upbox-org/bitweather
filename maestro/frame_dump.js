const res = http.get("http://127.0.0.1:18765/uiautomator-dump?name=" +
  encodeURIComponent(NAME));
if (!res.ok) {
  throw new Error("uiautomator dump failed: " + res.status + " " + res.body);
}
