const url = "http://127.0.0.1:18765/breezy-permission?mode=" + encodeURIComponent(MODE);
const res = http.get(url);
if (!res.ok) {
  throw new Error("Breezy permission change failed: " + res.status + " " + res.body);
}
