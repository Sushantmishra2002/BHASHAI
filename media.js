import { startRelay } from "./relay.js"
async function checkedModule(path, expected) {
  const bytes = await (await fetch("https://cdn.jsdelivr.net/npm/" + path, { credentials: "omit" })).arrayBuffer()
  const actual = Array.from(new Uint8Array(await crypto.subtle.digest("SHA-256", bytes)), (n) =>
    n.toString(16).padStart(2, "0"),
  ).join("")
  if (expected !== actual) throw Error("Document reader unavailable. Retry later.")
  return URL.createObjectURL(new Blob([bytes], { type: "text/javascript" }))
}
let pdf, zip
export async function attachment(file) {
  if (file.size > 12 * 1024 * 1024) throw Error("Choose a file under 12 MB.")
  if (file.type.startsWith("image/")) return { photo: await photo(file, 1450, 440000) }
  let text = ""
  if (/\.pdf$/i.test(file.name)) {
    if (!pdf) {
      const lib = await import(
        await checkedModule(
          "pdfjs-dist@4.10.38/legacy/build/pdf.min.mjs",
          "44ec6f011027ee77791386b66c14876a5fc29e20bf0433c07c6726fff7212b72",
        )
      )
      lib.GlobalWorkerOptions.workerSrc = await checkedModule(
        "pdfjs-dist@4.10.38/legacy/build/pdf.worker.min.mjs",
        "bd88805178a26c729db8c0107a5b630cb900ec070f4d8c7529a3e45530afd41d",
      )
      pdf = lib
    }
    const doc = await pdf.getDocument({ data: await file.arrayBuffer(), isEvalSupported: false }).promise
    try {
      if (doc.numPages > 30) throw Error("Choose a PDF of up to 30 pages.")
      for (let i = 1; i <= doc.numPages; i++) {
        const page = await doc.getPage(i),
          body = (await page.getTextContent()).items.map((x) => x.str).join(" ")
        if (!body.trim()) throw Error("Page " + i + " has no readable text. Attach it as a photo.")
        text += `\n[Page ${i}]\n${body}`
      }
    } finally {
      await doc.destroy()
    }
  } else if (/\.docx$/i.test(file.name)) {
    zip ??= await import(
      await checkedModule(
        "fflate@0.8.2/esm/browser.js",
        "8cc1f687e0159e977addb6b85e274dbd11e622cf151f4fcb7b85d49622ea43e7",
      )
    )
    const xml = zip.unzipSync(new Uint8Array(await file.arrayBuffer()), {
      filter: (f) => f.name === "word/document.xml" && f.originalSize < 6000000,
    })["word/document.xml"]
    if (!xml) throw Error("Unsupported DOCX.")
    const dom = new DOMParser().parseFromString(zip.strFromU8(xml), "application/xml")
    text = Array.from(dom.getElementsByTagNameNS("*", "p"), (p) => p.textContent).join("\n")
  } else if (/\.(txt|csv|md)$/i.test(file.name)) text = await file.text()
  else throw Error("Choose an image, PDF, DOCX or plain text.")
  if (!text.trim() || text.length > 80000) throw Error("Use a document with 1–80,000 readable characters.")
  return { text }
}
export async function photo(file, size, max) {
  if (file.size > 18000000) throw Error("Choose a smaller photo.")
  const img = new Image()
  img.src = URL.createObjectURL(file)
  try {
    await img.decode()
    const canvas = document.createElement("canvas")
    for (let quality = 0.88; quality > 0.32; quality -= 0.1, size *= 0.8) {
      const scale = Math.min(1, size / Math.max(img.width, img.height))
      canvas.width = Math.max(1, Math.round(img.width * scale))
      canvas.height = Math.max(1, Math.round(img.height * scale))
      const ctx = canvas.getContext("2d")
      ctx.fillStyle = "#fff"
      ctx.fillRect(0, 0, canvas.width, canvas.height)
      ctx.drawImage(img, 0, 0, canvas.width, canvas.height)
      const data = canvas.toDataURL("image/jpeg", quality).split(",")[1]
      if (data.length < max) return data
    }
    throw Error("Choose a smaller photo.")
  } finally {
    URL.revokeObjectURL(img.src)
  }
}
function release(stream) {
  stream?.getTracks().forEach((track) => track.stop())
}
async function microphone() {
  if (!navigator.mediaDevices?.getUserMedia) throw Error("Open in Safari with microphone access.")
  return navigator.mediaDevices.getUserMedia({ audio: { echoCancellation: true, noiseSuppression: true } })
}
export async function recorder(done) {
  const stream = await microphone()
  let rec,
    timer,
    discard = false,
    chunks = []
  try {
    rec = new MediaRecorder(stream)
    rec.ondataavailable = (e) => chunks.push(e.data)
    rec.onstop = () => {
      release(stream)
      clearTimeout(timer)
      if (!discard) done(wav(new Blob(chunks, { type: rec.mimeType })))
    }
    rec.start()
  } catch (e) {
    release(stream)
    throw e
  }
  function stop() {
    if (rec.state !== "inactive") rec.stop()
  }
  timer = setTimeout(stop, 12000)
  return {
    stop,
    cancel() {
      discard = true
      stop()
      release(stream)
    },
  }
}
async function wav(blob) {
  const ctx = new OfflineAudioContext(1, 1, 16000)
  const audio = await ctx.decodeAudioData(await blob.arrayBuffer())
  const samples = audio.getChannelData(0).subarray(0, 192000)
  const bytes = new Uint8Array(44 + 2 * samples.length),
    v = new DataView(bytes.buffer)
  const label = (offset, t) => bytes.set(new TextEncoder().encode(t), offset)
  label(0, "RIFF")
  label(8, "WAVEfmt ")
  label(36, "data")
  for (const [i, n] of [
    [4, bytes.length - 8],
    [16, 16],
    [24, 16000],
    [28, 32000],
    [40, bytes.length - 44],
  ])
    v.setUint32(i, n, true)
  for (const [i, n] of [
    [20, 1],
    [22, 1],
    [32, 2],
    [34, 16],
  ])
    v.setUint16(i, n, true)
  samples.forEach((n, i) => v.setInt16(44 + i * 2, Math.max(-1, Math.min(n, 1)) * 32767, true))
  let s = ""
  for (let i = 0; i < bytes.length; i += 8176) s += String.fromCharCode(...bytes.subarray(i, i + 8176))
  return btoa(s)
}
export function voiceCalls(api, toast, I, paintAvatar) {
  const modal = document.querySelector("#phone"),
    remote = document.querySelector("#remote")
  let active,
    running = false,
    checking = false,
    interval
  const post = (path, data) => api("calls/" + path, data)
  function handled(id) {
    try { return localStorage.getItem("bhshai.handled") === id } catch { return false }
  }
  function consume(s) {
    if (s.incoming) try { localStorage.setItem("bhshai.handled", s.id) } catch {}
  }
  function end(notify = true, msg = "") {
    const s = active
    if (!s) return
    active = null
    consume(s)
    clearTimeout(s.fallback)
    s.relay?.close()
    s.context?.close().catch(() => {})
    clearTimeout(s.timer)
    clearTimeout(s.limit)
    s.pc?.close()
    release(s.stream)
    remote.srcObject = null
    modal.close()
    if (notify && s.id) post("end", { id: s.id }).catch(() => {})
    if (msg) toast(msg)
  }
  modal.oncancel = (e) => {
    e.preventDefault()
    end()
  }
  function show(s, title) {
    modal.innerHTML = `<section class="empty"><span class="avatar"></span><h2></h2><p></p><div class="row"><button class="secondary"></button><button class="danger">${I("phone-off")} ${s.incoming ? "Decline" : "End"}</button></div><button id="listen" hidden>Tap for audio</button></section>`
    modal.querySelector("h2").textContent = "@" + s.username
    paintAvatar(modal.querySelector(".avatar"), s)
    s.label = modal.querySelector("p")
    s.label.textContent = title
    modal.querySelector(".danger").onclick = () => end()
    const b = modal.querySelector(".secondary")
    const listen = modal.querySelector("#listen")
    listen.onclick = async () => {
      if (s.relaying) await s.context.resume()
      else await remote.play()
      listen.hidden = true
    }
    b.innerHTML = s.incoming ? I("phone") + " Answer" : I("mic-off") + " Mute"
    b.onclick = async () => {
      if (s.incoming) {
        b.disabled = true
        s.answering = true
        consume(s)
        try {
          await prepare(s)
          if (active !== s) return
          await post("accept", { id: s.id, media: "web" })
          if (active !== s) return
          clearTimeout(s.limit)
          s.incoming = false
          show(s, "Connecting…")
          pulse(s)
        } catch (e) {
          if (active === s) end(true, e.message)
        }
      } else {
        const track = s.stream?.getAudioTracks()[0]
        if (!track) return
        track.enabled = !track.enabled
        b.innerHTML = track.enabled ? I("mic-off") + " Mute" : I("mic") + " Unmute"
      }
    }
    if (!modal.open) modal.showModal()
  }
  async function prepare(s) {
    const Audio = window.AudioContext || window.webkitAudioContext
    if (Audio) {
      s.context = new Audio()
      s.context.resume().catch(() => {})
    }
    const stream = await microphone()
    if (active !== s) {
      release(stream)
      return
    }
    s.stream = stream
    const pc = (s.pc = new RTCPeerConnection({
      iceServers: [{ urls: ["stun:stun.l.google.com:19302", "stun:stun.cloudflare.com:3478"] }],
    }))
    pc.addTrack(stream.getAudioTracks()[0], stream)
    pc.ontrack = (e) => {
      if (active !== s) return
      remote.srcObject = e.streams[0] || new MediaStream([e.track])
      remote.play().catch(() => {
        if (s === active) modal.querySelector("#listen").hidden = false
      })
    }
    pc.onconnectionstatechange = () => {
      if (s !== active || s.relaying) return
      if (pc.connectionState === "connected") {
        s.label.textContent = "Connected"
        clearTimeout(s.limit)
        s.connected = true
      }
      if (pc.connectionState === "disconnected") {
        s.connected = false
        s.label.textContent = "Reconnecting…"
        scheduleRelay(s, 5000)
        clearTimeout(s.limit)
        s.limit = setTimeout(() => { if (active === s && !s.connected) end(true, "Connection lost.") }, 15000)
      }
      if (pc.connectionState === "failed") scheduleRelay(s, 0)
    }
  }
  function scheduleRelay(s, delay) {
    clearTimeout(s.fallback)
    s.fallback = setTimeout(async () => {
      if (active !== s || s.relaying || s.connected) return
      if (!s.canRelay) return end(true, "Update both apps and try again.")
      try {
        await post("relay", {id:s.id})
      } catch {
        if (s === active && !s.relaying) scheduleRelay(s, 2000)
      }
    }, delay)
  }
  async function relay(s, params) {
    if (s.relaying) return
    if (!s.context) return end(true, "Audio unavailable. Update your browser.")
    s.relaying = true
    s.connected = false
    clearTimeout(s.fallback)
    clearTimeout(s.limit)
    s.pc.onconnectionstatechange = s.pc.ontrack = null
    s.pc.close()
    remote.srcObject = null
    s.label.textContent = "Connecting audio…"
    modal.querySelector("#listen").hidden = s.context.state === "running"
    const audio = await startRelay(s, params, () => {
      if (active !== s) return
      s.connected = true
      s.label.textContent = "Connected"
    }, () => {
      if (active === s) end(true, "Audio connection lost. Try calling again.")
    })
    if (active !== s) audio.close()
    else s.relay = audio
  }
  async function signal(s) {
    const pc = s.pc
    await pc.setLocalDescription(s.caller ? await pc.createOffer() : await pc.createAnswer())
    if (pc.iceGatheringState !== "complete")
      await new Promise((resolve) => {
        const timer = setTimeout(resolve, 4000)
        pc.onicegatheringstatechange = () => {
          if (pc.iceGatheringState === "complete") {
            clearTimeout(timer)
            resolve()
          }
        }
      })
    if (active === s) await post("signal", { id: s.id, sdp: pc.localDescription.sdp })
  }
  async function pulse(s) {
    if (active !== s) return
    try {
      const r = await post("pulse", { id: s.id, connected: !!s.connected })
      if (active !== s) return
      if (r.state === "ended") return end(false, "Call ended")
      s.retries = 0
      if (r.state === "upgrade") return end(true, "Update both apps and try again.")
      if (r.state === "accepted" && r.media === "relay") await relay(s, r)
      else if (r.state === "accepted") {
        if (!s.accepted) {
          s.accepted = true
          s.canRelay = r.media === "web"
          if (s.canRelay) scheduleRelay(s, 12000)
          clearTimeout(s.limit)
          s.limit = setTimeout(() => {
            if (active === s) end(true, "Could not connect on this network.")
          }, 40000)
          s.label.textContent = "Connecting…"
          if (s.caller) await signal(s)
        }
        if (r.remote && !s.pc.remoteDescription) {
          await s.pc.setRemoteDescription({ type: s.caller ? "answer" : "offer", sdp: r.remote })
          if (!s.caller) await signal(s)
        }
      }
      if (active === s) s.timer = setTimeout(() => pulse(s), s.connected ? 5500 : 1250)
    } catch (e) {
      if (active !== s) return
      if (e.message.startsWith("Connection unavailable") && !s.retries) {
        s.retries = 1
        s.timer = setTimeout(() => pulse(s), 1000)
      } else end(true, e.message)
    }
  }
  async function dial(person) {
    if (active || !person?.following || !person.follower) return
    const s = (active = { caller: true, username: person.username, peer: person.id, photo: person.photo })
    show(s, "Opening microphone…")
    try {
      await prepare(s)
      if (active !== s) return
      const r = await post("start", { peer: person.id, media: "web" })
      if (active !== s) return post("end", { id: r.id })
      s.id = r.id
      s.label.textContent = "Calling…"
      pulse(s)
    } catch (e) {
      if (active === s) end(true, e.message)
    }
  }
  async function check() {
    if (
      !running ||
      document.hidden ||
      checking ||
      (active && !active.incoming) ||
      document.querySelector(".speech.active")
    )
      return
    checking = true
    try {
      const before = active
      const r = await api("calls/incoming")
      if (!running || before !== active || active?.answering) return
      if (active?.incoming && active.id !== r.id) end(false, "Call ended")
      if (running && !active && r.state === "ringing") {
        if (handled(r.id)) return
        const s = (active = { ...r, incoming: true })
        show(s, "Incoming voice call")
        s.limit = setTimeout(() => {
          if (active === s) end(false, "Missed call")
        }, r.remaining)
        navigator.vibrate?.([300, 120, 300])
      }
    } catch {
    } finally {
      checking = false
    }
  }
  window.addEventListener("pagehide", () => end())
  document.addEventListener("visibilitychange", check)
  navigator.serviceWorker?.addEventListener("message", e => {if(e.data === "call")check()})
  return {
    dial,
    busy: () => !!active,
    start() {
      if (running) return
      running = true
      interval = setInterval(check, 7500)
      check()
    },
    stop() {
      running = false
      clearInterval(interval)
      end()
    },
  }
}
