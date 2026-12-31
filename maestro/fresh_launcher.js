const res = http.get("http://127.0.0.1:18765/fresh-launcher");
if (!res.ok) {
  throw new Error("fresh launcher failed: " + res.status + " " + res.body);
}
