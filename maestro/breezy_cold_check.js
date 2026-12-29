const res = http.get("http://127.0.0.1:18765/breezy-cold-check");
if (!res.ok) {
  throw new Error("Breezy did not start slowly from the tap: " + res.status + " " + res.body);
}
