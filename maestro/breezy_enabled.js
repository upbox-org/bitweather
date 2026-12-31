const res = http.get("http://127.0.0.1:18765/breezy-enabled?enabled=" +
  encodeURIComponent(ENABLED));
if (!res.ok) {
  throw new Error("Breezy enable/disable failed: " + res.status + " " + res.body);
}
