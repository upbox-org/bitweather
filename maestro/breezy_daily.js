const res = http.get("http://127.0.0.1:18765/breezy-daily");
if (!res.ok) {
  throw new Error("breezy daily list check failed: " + res.status + " " + res.body);
}
