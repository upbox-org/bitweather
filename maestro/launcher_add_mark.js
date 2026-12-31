const res = http.get("http://127.0.0.1:18765/launcher-add-mark?name=" + encodeURIComponent(NAME));
if (!res.ok) {
  throw new Error("launcher add mark failed: " + res.status + " " + res.body);
}
