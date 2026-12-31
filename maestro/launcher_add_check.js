const wait = (typeof WAIT === "undefined") ? "15000" : WAIT;
const res = http.get("http://127.0.0.1:18765/launcher-add-check?name=" +
  encodeURIComponent(NAME) + "&wait=" + encodeURIComponent(wait));
if (!res.ok) {
  throw new Error("launcher add check failed: " + res.status + " " + res.body);
}
