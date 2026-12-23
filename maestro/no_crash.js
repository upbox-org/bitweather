const res = http.get("http://127.0.0.1:18765/no-crash");
if (!res.ok) {
  throw new Error("crash check failed: " + res.status + " " + res.body);
}
