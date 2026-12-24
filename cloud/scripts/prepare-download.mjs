import { readFile, writeFile, mkdir } from "node:fs/promises"
import { createHash } from "node:crypto"
import { join } from "node:path"
import { fileURLToPath } from "node:url"

const source = new URL("../supabase/functions/download/index.ts", import.meta.url)
const [, , apk, output = "release-parts"] = process.argv
if (!apk) throw new Error("Usage: node scripts/prepare-download.mjs path/to/BHSHAI-Connect.apk [output]")
const code = await readFile(source, "utf8")
const file = JSON.parse(code.match(/^const file=(.+)$/m)[1])
const release = code.match(/bucket\+"\/([\d-]+)\/"/)[1]
const data = await readFile(apk)
const digest = bytes => createHash("sha256").update(bytes).digest("hex")
if (data.length !== file.size || digest(data) !== file.hash) {
  throw new Error("APK does not match the published version in " + fileURLToPath(source))
}
const out = join(output, release)
await mkdir(out, { recursive: true })
if (Math.ceil(data.length / file.chunk) !== file.parts.length) throw new Error("Part count mismatch")
for (const [i, expected] of file.parts.entries()) {
  const bytes = data.subarray(i * file.chunk, (i + 1) * file.chunk)
  if (digest(bytes) !== expected) throw new Error("Part " + i + " does not match the release")
  await writeFile(join(out, expected + ".bin"), bytes, { flag: "wx" })
}
console.log("Verified and wrote " + file.parts.length + " parts in " + out)
