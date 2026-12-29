const res = http.get("http://127.0.0.1:18765/stays-home?time=" + encodeURIComponent(TIME));
if (!res.ok) {
  throw new Error("home screen was covered: " + res.status + " " + res.body);
}
