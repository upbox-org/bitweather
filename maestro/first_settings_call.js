const res = http.get("http://127.0.0.1:18765/first-settings-call?name=" +
  encodeURIComponent(NAME) + "&wait=" + encodeURIComponent(WAIT));
if (!res.ok) {
  throw new Error("first settings call check failed: " + res.status + " " + res.body);
}
