const res = http.get("http://127.0.0.1:18765/home-widget");
if (!res.ok) {
  throw new Error("home widget failed: " + res.status + " " + res.body);
}
