const res = http.get("http://127.0.0.1:18765/settle-screen");
if (!res.ok) {
  throw new Error("FAIL: screen did not settle: " + res.status + " " + res.body);
}
