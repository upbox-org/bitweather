const res = http.get("http://127.0.0.1:18765/app-page");
if (!res.ok) {
  throw new Error("app page redraw failed: " + res.status + " " + res.body);
}
