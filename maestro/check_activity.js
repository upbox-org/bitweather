const wait = (typeof WAIT === "undefined") ? "0" : WAIT;
const url = "http://127.0.0.1:18765/activity?name=" +
  encodeURIComponent(NAME) + "&expect=" + encodeURIComponent(EXPECT) +
  "&wait=" + encodeURIComponent(wait);
const res = http.get(url);
if (!res.ok) {
  throw new Error("activity check failed: " + res.status + " " + res.body);
}
