const res = http.get("http://127.0.0.1:18765/redraw-widgets");
if (!res.ok) {
  throw new Error("redraw widgets failed: " + res.status + " " + res.body);
}
