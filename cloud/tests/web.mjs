import { handle } from "../supabase/functions/bhshai/api.js"
import { webTools } from "../supabase/functions/bhshai/browser.js"
import assert from "node:assert/strict"
const origin = "https://sushantmishra2002.github.io"
const send = (method, from = origin) =>
  handle(new Request("https://test.invalid/bhshai/v1/browser/ask", { method, headers: { Origin: from } }), {
    testing: true,
  })
assert.equal((await send("OPTIONS")).headers.get("access-control-allow-origin"), origin)
assert.equal((await send("POST", "https://example.org")).status, 403)
assert.equal((await send("POST")).status, 401)
const data = { path: "browser/translate", throttle: async () => {}, check: assert.ok, json: (x) => x }
const translated = (from, to) => webTools({ ...data, b: { from, to, text: "Sample" } })
let calls = []
globalThis.fetch = async (url, o) => {
  calls.push(new URL(url).host)
  if (calls.at(-1) === "translate.wmcloud.org")
    return Response.json({ translation: "Result", targetlanguage: JSON.parse(o.body).target_language })
  return Response.json([[["Sample"]], null, "de"])
}
assert.equal((await translated("auto", "brx")).text, "Result")
assert.deepEqual(calls, ["translate.googleapis.com", "translate.wmcloud.org"])
await assert.rejects(translated("en", "unlisted"))
globalThis.fetch = async (url, o) => {
  assert.equal(url, "https://ai-gateway.kilo.ai/api/v1/chat/completions")
  assert.ok(JSON.parse(o.body).model.endsWith(":free"))
  return Response.json({ choices: [{ message: { content: "OK" } }] })
}
assert.equal((await webTools({ ...data, path: "browser/ask", b: { turns: [], question: "Hello" } })).text, "OK")
console.log("Web origin, authorization, provider routing and fixed free model checks passed.")
