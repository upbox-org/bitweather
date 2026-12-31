const res = http.get("http://127.0.0.1:18765/reinstall-app");
if (!res.ok) {
  throw new Error("reinstall failed: " + res.status + " " + res.body);
}
