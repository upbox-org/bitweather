const swipes = (typeof SWIPES === "undefined") ? "5" : SWIPES;
const res = http.get("http://127.0.0.1:18765/scroll-config?swipes=" + encodeURIComponent(swipes));
if (!res.ok) {
  throw new Error("scroll ConfigActivity failed: " + res.status + " " + res.body);
}
