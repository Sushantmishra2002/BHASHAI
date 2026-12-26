// Matches Android VoiceFrames. The public channel carries only authenticated ciphertext.
const rate = 16000, size = 1920
const bytes = (s) => Uint8Array.from(atob(s), c => c.charCodeAt(0))
function encode(value) {
  const v = Math.max(-32768, Math.min(32767, Math.round(value * 32768)))
  const mag = Math.min(Math.abs(v), 32635) + 132
  const exp = 24 - Math.clz32(mag)
  return ~((v < 0 ? 128 : 0) | (exp << 4) | ((mag >> (exp + 3)) & 15)) & 255
}
function decode(x) {
  const u = ~x & 255
  const v = (((u & 15) * 8 + 132) << ((u >> 4) & 7)) - 132
  return (u & 128 ? -v : v) / 32768
}
export async function startRelay(s, params, connected, fail) {
  const ctx = s.context
  const key = await crypto.subtle.importKey("raw", bytes(params.secret), "AES-GCM", false, ["encrypt", "decrypt"])
  if (ctx.state === "closed") throw Error("Call ended")
  const topic = "realtime:voice-" + s.id
  const src = ctx.createMediaStreamSource(s.stream)
  const processor = ctx.createScriptProcessor(2048, 1, 1)
  const socket = new WebSocket("wss://vnbewutmzvillddbehyf.supabase.co/realtime/v1/websocket?vsn=1.0.0&apikey=" + encodeURIComponent(params.key))
  let joined = false, stopped = false, last = 0, seq = 0, next = 0, ticks = 0
  let lastAudio = performance.now()
  const send = (event, ref, payload, channel = topic) => {
    if (!stopped && socket.readyState === 1)
      socket.send(JSON.stringify({topic: channel, event, ref: String(ref), payload}))
  }
  const watch = setInterval(() => {
    if (performance.now() - lastAudio > (last ? 12000 : 25000)) fail()
    else if (++ticks % 15 === 0) send("heartbeat", "h" + ticks, {}, "phoenix")
  }, 1000)
  socket.onopen = () => send("phx_join", 1, {config:{private:false,broadcast:{self:false,ack:false}}})
  socket.onclose = socket.onerror = () => { if (!stopped) fail() }
  socket.onmessage = async ({data}) => {
    if (stopped || typeof data !== "string" || data.length > 4400) return
    try {
      const {topic: channel, event, payload} = JSON.parse(data)
      if (channel !== topic) return
      if (event === "phx_reply") {
        if (payload.status === "ok") joined = true
        else fail()
        return
      }
      if (event === "phx_error" || event === "phx_close") return fail()
      if (event !== "broadcast" || payload.event !== "audio") return
      const wire = bytes(payload.payload.frame)
      if (wire.length !== size + 33) return
      const raw = await crypto.subtle.decrypt({name:"AES-GCM",iv:wire.subarray(0,12)},key,wire.subarray(12))
      const frame = new Uint8Array(raw), n = new DataView(raw).getUint32(1)
      if (stopped || frame[0] !== (s.caller ? 0 : 1) || n <= last) return
      const buf = ctx.createBuffer(1, size, rate), out = buf.getChannelData(0)
      for (let i = 0; i < size; i++) out[i] = decode(frame[i + 5])
      const player = ctx.createBufferSource()
      player.buffer = buf
      player.connect(ctx.destination)
      if (next < ctx.currentTime || next > ctx.currentTime + 0.5) next = ctx.currentTime + 0.06
      player.start(next)
      next += size / rate
      lastAudio = performance.now()
      if (!last) connected()
      last = n
    } catch { /* Discard invalid or unauthenticated packets. */ }
  }
  async function transmit(frame, n) {
    frame[0] = s.caller ? 1 : 0
    new DataView(frame.buffer).setUint32(1, n)
    const iv = crypto.getRandomValues(new Uint8Array(12))
    const cipher = await crypto.subtle.encrypt({name:"AES-GCM",iv},key,frame)
    const wire = new Uint8Array(size + 33)
    wire.set(iv)
    wire.set(new Uint8Array(cipher),12)
    send("broadcast", n+1, {type:"broadcast",event:"audio",payload:{frame:btoa(String.fromCharCode(...wire))}})
  }
  let frame = new Uint8Array(size + 5), pos = 5, phase = 0
  processor.onaudioprocess = e => {
    if (stopped || !joined) return
    const samples = e.inputBuffer.getChannelData(0)
    for (const sample of samples) {
      phase += rate
      if (phase < ctx.sampleRate) continue
      phase -= ctx.sampleRate
      frame[pos++] = encode(sample)
      if (pos === frame.length) {
        if (socket.bufferedAmount < 12000) transmit(frame, ++seq).catch(fail)
        frame = new Uint8Array(size + 5)
        pos = 5
      }
    }
  }
  src.connect(processor)
  processor.connect(ctx.destination)
  return {close() {
    stopped = true
    clearInterval(watch)
    processor.onaudioprocess = null
    processor.disconnect()
    src.disconnect()
    socket.close()
  }}
}
