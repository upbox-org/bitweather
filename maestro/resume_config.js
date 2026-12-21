const res = http.get("http://127.0.0.1:18765/resume-config");
if (!res.ok) {
  throw new Error("resume ConfigActivity failed: " + res.status + " " + res.body);
}
