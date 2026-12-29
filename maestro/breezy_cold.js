const res = http.get("http://127.0.0.1:18765/breezy-cold?delay=" + encodeURIComponent(DELAY));
if (!res.ok) {
  throw new Error("could not prepare a slow Breezy start: " + res.status + " " + res.body);
}
