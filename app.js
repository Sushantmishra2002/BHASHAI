import { icon as I } from "./icons.js"
import { convert } from "./scripts.js"
import { attachment, photo, recorder, voiceCalls } from "./media.js"
const $ = (s) => document.querySelector(s),
  app = $("#app"),
  sheet = $("#sheet"),
  id = () => crypto.randomUUID()
const esc = (s) =>
  String(s ?? "").replace(
    /[&<>"']/g,
    (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[c],
  )
const B = (a, label, ic = "", cls = "", value = "") =>
  `<button type="button" class="${cls}" data-act="${a}" data-value="${esc(value)}">${ic ? I(ic) : ""}${esc(label)}</button>`
const icon = (a, ic, label, value = "") =>
  `<button type="button" data-act="${a}" data-value="${esc(value)}" aria-label="${esc(label)}" title="${esc(label)}">${I(ic)}</button>`
const submit = (s, ic = "arrow-right") => `<button class="primary">${s} ${I(ic)}</button>`
const logo = '<div class="brand"><img alt="" src="icon.webp?v=362">BHSHAI</div>'
const empty = (s, ic = "message-circle") => `<div class="empty">${I(ic)}<p>${esc(s)}</p></div>`
const base = "https://vnbewutmzvillddbehyf.supabase.co/functions/v1/bhshai/v1/"
const store = localStorage,
  key = "bhshai.connect.session",
  actions = {},
  tabs = {
    home: ["house", "Home"],
    ai: ["sparkles", "AI Chat"],
    translate: ["languages", "Translate"],
    friends: ["messages-square", "Friends"],
    profile: ["user-round", "Profile"],
  }
const languages = (await (await fetch("./languages.tsv")).text())
  .trim()
  .split("\n")
  .map((l) => l.split("|"))
const opts = (tag, first = "") =>
  (first ? `<option value="">${first}</option>` : "") +
  languages
    .map(
      ([t, n, v]) =>
        `<option value="${t}" ${t === tag ? "selected" : ""}>${esc(n)}${v === n ? "" : " · " + esc(v)}</option>`,
    )
    .join("")
let token = store.getItem(key),
  user,
  view,
  epoch = 0,
  clean = () => {},
  toastTimer,
  history = [],
  chat = null,
  privateMode = false
const pref = (k, v) => {
  const path = "bhshai." + user.id + "." + k
  if (v !== undefined) store.setItem(path, v)
  return store.getItem(path) || ""
}
function toast(s) {
  $("#toast").textContent = s
  clearTimeout(toastTimer)
  toastTimer = setTimeout(() => ($("#toast").textContent = ""), 4500)
}
function pop(title, html) {
  sheet.innerHTML = `<div class="stack"><div class="between"><h2>${esc(title)}</h2>${icon("close", "x", "Close")}</div>${html}</div>`
  sheet.showModal()
}
actions.close = () => sheet.close()
actions.install = () =>
  pop(
    "Install BHSHAI",
    `<p>On iPhone, open this page in Safari. Tap ${I("share")} <b>Share</b>, then <b>Add to Home Screen</b>. Turn on <b>Open as Web App</b> if shown and tap <b>Add</b>.</p><p>Open the new icon and sign in. You can use your Android account.</p><a class="action" href="https://vnbewutmzvillddbehyf.supabase.co/functions/v1/download/BHSHAI-Connect.apk?v=3.6.2">Android APK ${I("download")}</a>`,
  )
document.addEventListener("click", async (e) => {
  const el = e.target.closest("[data-act]")
  if (!el || el.disabled) return
  el.disabled = true
  try {
    await actions[el.dataset.act](el.dataset.value, el)
  } catch (err) {
    toast(err.message)
  } finally {
    el.disabled = false
  }
})
function form(sel, fn) {
  const el = $(sel)
  el.onsubmit = async (e) => {
    e.preventDefault()
    if (el.dataset.busy) return
    const btn = el.querySelector("button:not([type=button])"),
      error = el.querySelector(".error")
    el.dataset.busy = "1"
    if (btn) btn.disabled = true
    if (error) error.textContent = ""
    try {
      await fn(Object.fromEntries(new FormData(el)), el)
    } catch (e) {
      if (error) error.textContent = e.message
      else toast(e.message)
    } finally {
      delete el.dataset.busy
      if (btn) btn.disabled = false
    }
  }
}
async function api(path, body, method = body ? "POST" : "GET", publicRoute = false) {
  const auth = token
  if (!publicRoute && !auth) throw Error("Sign in again.")
  const headers = {}
  if (!publicRoute) headers.Authorization = "Bearer " + auth
  if (body) headers["Content-Type"] = "application/json"
  const ctrl = new AbortController(),
    timer = setTimeout(() => ctrl.abort(), path === "browser/ask" ? 100000 : path.startsWith("calls/") ? 12000 : 53000)
  try {
    const r = await fetch(base + path, {
      method,
      headers,
      body: body ? JSON.stringify(body) : undefined,
      signal: ctrl.signal,
      redirect: "error",
      cache: "no-store",
      credentials: "omit",
    })
    if (auth !== token) throw Error("Session changed.")
    if (r.ok && (path === "photo" || path.startsWith("friends/photo?")) && method === "GET") return r.blob()
    const j = await r.json().catch(() => ({}))
    if (!r.ok) {
      if (!publicRoute && r.status === 401) reset()
      throw Error(j.detail || "Service unavailable. Try again.")
    }
    return j
  } catch (e) {
    if (e.name === "AbortError" || e instanceof TypeError) throw Error("Connection unavailable. Please retry.")
    throw e
  } finally {
    clearTimeout(timer)
  }
}
const avatars = new Map()
function paintAvatar(el, person) {
  const peer = person.peer || person.id, tag = person.photo
  const key = peer + "/" + tag
  if (el.dataset.version === key) return
  el.dataset.version = key
  el.textContent = person.username[0].toUpperCase()
  if (![peer, tag].every(x => /^[a-f0-9-]{36}$/.test(x))) return
  if (!avatars.has(key)) {
    if (avatars.size >= 40) avatars.delete(avatars.keys().next().value)
    avatars.set(key, api("friends/photo?peer=" + peer + "&v=" + tag))
  }
  const request = avatars.get(key)
  request.then(blob => {
    if (!el.isConnected || el.dataset.version !== key) return
    const img = new Image(), url = URL.createObjectURL(blob)
    img.alt = "Profile photo of @" + person.username
    img.onload = () => {
      if (el.isConnected && el.dataset.version === key) el.replaceChildren(img)
      URL.revokeObjectURL(url)
    }
    img.onerror = () => URL.revokeObjectURL(url)
    img.src = url
  }).catch(() => {
    if (avatars.get(key) === request) avatars.delete(key)
    if (el.dataset.version === key) delete el.dataset.version
  })
}
const calls = voiceCalls(api, toast, I, paintAvatar)
function reset() {
  avatars.clear()
  calls.stop()
  user = null
  token = null
  store.removeItem(key)
  history = []
  chat = null
  privateMode = false
  translations.clear()
  auth()
}
function change(page) {
  clean()
  clean = () => {}
  view = page
  epoch++
  sheet.close()
  window.scrollTo(0, 0)
  window.speechSynthesis?.cancel()
  return epoch
}
const field = (n, l, t = "text", ic = "user-round", props = "") =>
  `<label>${l}<span class="input">${I(ic)}<input name="${n}" type="${t}" required ${props}></span></label>`
function auth(mode = "login", state = {}) {
  change("auth")
  const login = mode === "login",
    verify = !!state.challenge && !state.ticket,
    finish = !!state.ticket,
    reg = mode === "register"
  const title = login
    ? "Welcome back"
    : verify
      ? "Check your inbox"
      : finish
        ? "One last step"
        : reg
          ? "Create account"
          : "Reset password"
  const info = login
    ? "Sign in to your BHSHAI account."
    : verify
      ? "Enter the six-digit code sent to " + state.email
      : finish
        ? "Choose your " + (reg ? "username and " : "") + "password."
        : "Verify your email to continue."
  app.innerHTML = `<section class="login"><div class="splash"><div class="between">${logo} ${B("install", "Install", "download", "glass install")}</div><h1 class="pitch">Speak freely.<br>Stay close.</h1></div><div class="formpage"><form id="access" class="stack"><div><h1>${title}</h1><p>${esc(info)}</p></div>
 ${login || (finish && reg) ? field("username", login ? "Username or email" : "Username", "text", "user-round", 'autocomplete="username" autocapitalize="none" spellcheck="false" placeholder="Your username" maxlength="254"') : ""}
 ${login || finish ? `<label>Password<span class="input">${I("lock-keyhole")}<input name="password" type="password" required minlength="8" maxlength="128" placeholder="At least 8 characters" autocomplete="${login ? "current" : "new"}-password">${icon("showpass", "eye", "Show password")}</span></label>` : verify ? field("code", "Verification code", "text", "mail", 'autocomplete="one-time-code" inputmode="numeric" pattern="[0-9]{6}" maxlength="6"') : field("email", "Email address", "email", "mail", 'autocomplete="email" placeholder="you@example.com"')}
 ${login ? '<div class="between"><span></span>' + B("auth", "Forgot password?", "", "", "recover") + "</div>" : ""}<div class="error" role="alert"></div>
 ${submit(login ? "Sign in" : verify ? "Verify code" : finish ? (reg ? "Create account" : "Update password") : "Send verification code")}
 <div class="inline">${login ? "New here? " + B("auth", "Create account", "", "", "register") : B("auth", "Back to sign in", "arrow-left", "", "login")}${verify ? B("auth", "Start over", "", "", mode) : ""}</div></form></div></section>`
  form("#access", async (data, el) => {
    const args = { ...state, ...data, purpose: mode }
    if (!login && !verify && !finish) {
      const sent = await api("send-code", args, "POST", true)
      if (el.isConnected) auth(mode, { email: data.email, ...sent })
      return
    }
    if (verify) {
      const verified = await api("verify-code", args, "POST", true)
      if (el.isConnected) auth(mode, { email: state.email, ...verified })
      return
    }
    const r = await api(mode, args, "POST", true)
    if (!el.isConnected) return
    token = r.token
    store.setItem(key, token)
    await resume()
  })
}
actions.auth = (m) => auth(m)
actions.showpass = (_, el) => {
  const i = el.previousElementSibling
  i.type = i.type === "text" ? "password" : "text"
  el.innerHTML = I(i.type === "text" ? "eye-off" : "eye")
  el.setAttribute("aria-label", i.type === "text" ? "Hide password" : "Show password")
}
async function resume() {
  if (!token) return auth()
  try {
    user = await api("profile")
    calls.start()
    home()
  } catch (e) {
    if (token)
      app.innerHTML = `<div class="loading">${logo}<p>${esc(e.message)}</p>${B("resume", "Reconnect", "refresh-cw", "primary")}${B("reset", "Sign out on this device")}</div>`
  }
}
actions.resume = resume
actions.reset = reset
function shell(page, title, html, right = "", thread = false) {
  const stamp = change(page)
  const nav = Object.entries(tabs)
    .map(([k, [i, n]]) => B("go", n, i, k === ({voice:"translate",history:"home",notifications:"home"}[page] || page) ? "active" : "", k))
    .join("")
  app.innerHTML = `<section class="screen ${page} ${thread ? "thread" : ""}"><header class="bar">${title ? "<h1>" + esc(title) + "</h1>" : logo}<div class="row">${right}</div></header>${html}</section><nav class="nav" aria-label="Main">${nav}</nav>`
  return stamp
}
function home() {
  const stamp = shell(
    "home",
    "",
    `<div class="stack"><div class="feature"><h1>What’s on<br>your mind?</h1>${B("go", "Ask AI", "arrow-right", "primary", "ai")}</div>
    <div class="tools">${[
      ["go","friends","messages-square","Messages"],
      ["people","search","user-plus","Add friends"],
      ["go","voice","mic","Voice"],
      ["go","history","history","History"],
    ].map(([action,value,i,n]) => `<button data-act="${action}" data-value="${value}"><span class="badge">${I(i)}</span>${n}</button>`).join("")}</div>
    <div class="between"><h3>Recent activity</h3>${B("go", "See all", "", "", "history")}</div><div id="history" class="list"></div>
    <h3>Explore</h3><div class="list explore">${[
      ["study","book-open","Study help"],["career","briefcase-business","Career planning"],["personal","heart","Personal guide"],
    ].map(([a,i,n])=>`<button class="item" data-act="go" data-value="${a}"><span class="badge">${I(i)}</span><span class="grow">${n}</span>${I("chevron-right")}</button>`).join("")}</div></div>`,
    icon("alerts", "bell", "Notifications") + `<button class="avatar" data-act="go" data-value="profile" aria-label="Profile">${esc((user.profile.name || user.username)[0].toUpperCase())}</button>`,
  )
  if (user.photo) {
    const avatar = $(".bar .avatar")
    api("photo").then(blob => {
      if (stamp !== epoch) return
      const img = new Image(), url = URL.createObjectURL(blob)
      img.onload = () => { avatar.replaceChildren(img); URL.revokeObjectURL(url) }
      img.onerror = () => URL.revokeObjectURL(url)
      img.alt = ""
      img.src = url
    }).catch(() => {})
  }
  loadHistory(stamp, 3)
  const bell = $("[data-act=alerts]")
  const refresh = async () => {
    if (document.hidden) return
    try {
      const { unread } = await api("notifications?count=1")
      bell.dataset.badge = unread > 99 ? "99+" : unread || ""
      bell.setAttribute("aria-label", "Notifications, " + unread + " unread")
    } catch {}
  }
  refresh()
  const t = setInterval(refresh, 15000)
  clean = () => clearInterval(t)
}
async function save(kind, title, data, request_id = id(), target = "en") {
  if (privateMode) return
  try {
    await api("entries", { kind, title: title.slice(0, 180), target, request_id, data })
  } catch (e) {
    toast("Could not save to history. " + e.message)
  }
}
async function loadHistory(stamp, limit = 30, more = false) {
  const el = $("#history")
  el.textContent = "Loading activity…"
  try {
    const r = await api("history?limit=" + limit + "&offset=" + (more ? history.length : 0))
    if (epoch !== stamp) return
    history = more ? [...history, ...r.items] : r.items
    el.innerHTML =
      history
        .map(
          (h, i) =>
            `<div class="item"><button class="grow row" style="text-align:left;padding:0" data-act="entry" data-value="${i}"><span class="badge">${I({ chat: "sparkles", voice: "mic", text: "languages" }[h.kind] || "book-open")}</span><span class="grow">${esc(h.title.slice(0, 70))}<small>${esc(h.kind)} · ${new Date(h.updated).toLocaleDateString()}</small></span></button>${limit === 3 ? I("chevron-right") : icon("fav", "star", h.favorite ? "Unstar" : "Star", i) + icon("remove", "trash-2", "Delete", i)}</div>`,
        )
        .join("") || `<div class="item"><span class="badge">${I("history")}</span><span class="grow"><b>No activity yet</b><small>Your AI chats and translations will appear here.</small></span></div>`
    history.forEach((h, i) => {
      if (h.favorite) el.querySelectorAll("[data-act=fav]")[i]?.classList.add("active")
    })
    if (limit > 3 && r.items.length === limit) el.insertAdjacentHTML("beforeend", B("more", "Load more"))
  } catch (e) {
    el.textContent = e.message
  }
}
function library() {
  loadHistory(
    shell("history", "History", '<div id="history" class="list"></div>', icon("go", "house", "Home", "home")),
  )
}
actions.more = () => loadHistory(epoch, 30, true)
actions.fav = async (i, el) => {
  let h = history[i]
  await api("favorites/" + h.id + "?value=" + !h.favorite, {}, "PUT")
  h.favorite = !h.favorite
  el.classList.toggle("active", h.favorite)
}
actions.remove = async (i) => {
  if (confirm("Delete this activity from your account?")) {
    await api("history/" + history[i].id, null, "DELETE")
    library()
  }
}
actions.entry = (i) => {
  const h = history[i],
    d = h.data
  if (h.kind === "chat") {
    chat = { ...d, request: h.request_id }
    return ai()
  }
  if (["voice", "text"].includes(h.kind)) return translator(h.kind === "voice", d)
  pop(
    h.title,
    `<div class="prose">${esc(d.tasks?.map((t) => (t.done ? "✓ " : "• ") + t.task).join("\n") || d.pages?.map((p) => p.output || p.text).join("\n") || d.schools?.map((s) => s.name + " · " + s.course).join("\n"))}</div>`,
  )
}
function profile() {
  const p = user.profile
  const stamp = shell(
    "profile",
    "My profile",
    `<div class="stack"><div class="box row"><div id="avatar" class="avatar">${esc(user.username[0].toUpperCase())}</div><div class="grow break"><h3>${esc(user.profile.name || user.username)}</h3><small>@${esc(user.username)}</small><br><small>${esc(user.email)}</small></div>${icon("picture", "camera", "Change photo")}<input type="file" accept="image/*" hidden id="picture"></div>
 <small>Your photo is visible to signed-in people, including those who don’t follow you. Blocked accounts cannot see it.</small>
 ${user.photo ? '<button class="secondary" id="removePhoto">Remove photo</button>' : ""}
 <div class="tabs">${B("people", "Followers", "users", "", "followers")}${B("people", "Following", "users", "", "following")}</div>
 <details class="box"><summary>Edit profile</summary><form class="stack" id="update">${["name", "location", "education", "institution", "interests", "goals"].map((k) => `<label>${k[0].toUpperCase() + k.slice(1)}<input name="${k}" maxlength="240" value="${esc(p[k])}"></label>`).join("")}${submit("Save profile", "check")}</form></details>
 ${B("go", "Activity history", "history", "box", "history")}${B("people", "Blocked accounts", "shield-check", "box", "blocked")}${B("install", "Install BHSHAI", "download", "box install")}${B("export", "Export account", "download", "box")}${B("logout", "Sign out", "log-out", "danger")}</div>`,
  )
  if (user.photo)
    api("photo")
      .then((blob) => {
        if (epoch === stamp) {
          let url = URL.createObjectURL(blob)
          $("#avatar").innerHTML = `<img class="avatar" src="${url}" alt="">`
          clean = () => URL.revokeObjectURL(url)
        }
      })
      .catch(() => {})
  if ($("#removePhoto")) $("#removePhoto").onclick = async () => {
    try {
      await api("photo", null, "DELETE")
      if (stamp === epoch) {
        user.photo = false
        profile()
      }
    } catch (e) { toast(e.message) }
  }
  $("#picture").onchange = async (e) => {
    try {
      if (e.target.files.length) {
        await api("photo", { photo: await photo(e.target.files[0], 500, 350000) }, "PUT")
        if (stamp === epoch) {
          user.photo = true
          profile()
        }
      }
    } catch (e) {
      toast(e.message)
    }
  }
  form("#update", async (data) => {
    const profile = { ...p, ...data }
    await api("profile", profile, "PUT")
    user.profile = profile
    toast("Profile saved")
  })
}
actions.picture = () => $("#picture").click()
actions.export = async () => {
  const a = document.createElement("a")
  a.href = URL.createObjectURL(new Blob([JSON.stringify(await api("export"))], { type: "application/json" }))
  a.download = "BHSHAI.json"
  a.click()
  setTimeout(() => URL.revokeObjectURL(a.href), 30000)
}
actions.logout = async () => {
  calls.stop()
  try {
    await api("logout", {})
  } finally {
    reset()
  }
}
function privateBox() {
  return `<label class="switch"><input type="checkbox" id="private" ${privateMode ? "checked" : ""}>Private</label>`
}
function bindPrivate() {
  $("#private").onchange = (e) => {
    privateMode = e.target.checked
    toast(privateMode ? "History paused. Online tools still process requests." : "New activity will be saved.")
    if (view === "ai") {
      chat = null
      ai()
    }
  }
}
function ai(seed = "") {
  const c = (chat ??= { turns: [], request: id(), files: [] })
  const stamp = shell(
    "ai",
    "AI Chat",
    `<div id="stream" class="scroll"></div><div class="between"><label class="switch"><input id="search" type="checkbox">Web search</label><small>Kilo AI · Avoid sensitive info</small></div><div id="attach" class="attachment"></div>
 <form id="ask" class="row composer"><input type="file" hidden id="file" accept="image/*,.txt,.pdf,.docx,.md,.csv">${icon("attach", "paperclip", "Attach photo or document")}<textarea rows="1" name="question" maxlength="8000" placeholder="Ask BHSHAI…" aria-label="Question" required>${esc(seed)}</textarea><button class="round" aria-label="Ask">${I("arrow-up")}</button></form>`,
    privateBox() + icon("go", "history", "History", "history") + icon("newChat", "square-pen", "New chat"),
    true,
  )
  bindPrivate()
  const area = $("#stream"),
    file = $("#file"),
    ask = $("#ask"),
    box = ask.elements.question
  let pending
  const draw = () => {
    if (stamp !== epoch) return
    area.innerHTML =
      c.turns
        .map(
          (t, i) =>
            `<div class="bubble ${t.role === "user" ? "mine" : "answer"}"><div dir="auto">${esc(t.content)}</div>${t.role === "assistant" ? `<div class="actions">${icon("copy", "copy", "Copy reply", i)}${icon("play", "volume-2", "Read aloud", i)}</div>` : ""}</div>`,
        )
        .join("") ||
      `<section class="chatintro stack"><img src="icon.webp?v=362" alt=""><h2>What’s on your mind?</h2><p>Ask a question or attach a photo, PDF, DOCX or text file.</p>${["Help me practise a new language", "Make a study plan for my exam", "Explore career paths with me"].map((x) => B("prompt", x, "sparkles", "box", x)).join("")}</section>`
    if (c.busy) area.insertAdjacentHTML("beforeend", "<p>Thinking…</p>")
    area.scrollTop = area.scrollHeight
    ask.querySelector("button.round").disabled = !!c.busy
    $("#attach").innerHTML = pending ? esc(pending.name) + icon("detach", "x", "Remove file") : ""
  }
  actions.prompt = (v) => {
    box.value = v
    box.focus()
  }
  actions.attach = () => file.click()
  actions.detach = () => {
    pending = null
    file.value = ""
    draw()
  }
  file.onchange = () => {
    pending = file.files[0]
    draw()
  }
  box.oninput = () => {
    box.style.height = "auto"
    box.style.height = box.scrollHeight + "px"
  }
  draw()
  form("#ask", async (data) => {
    if (c.busy || !data.question.trim()) return
    const q = data.question.trim(),
      doc = pending,
      search = $("#search").checked || /\b(latest|news|weather|current|live score|today.?s price)\b/i.test(q)
    const before = c.turns.slice(-14).map((t) => ({ role: t.role, content: t.content.slice(-15000) }))
    const item = { role: "user", content: (doc ? "📎 " + doc.name + "\n" : "") + q }
    c.busy = true
    c.turns.push(item)
    box.value = ""
    box.style.height = ""
    draw()
    try {
      const attach = doc ? await attachment(doc) : {}
      if (!token || c !== chat) throw Error("Chat changed")
      let text,
        refs = []
      if (
        !doc &&
        /^(what( is|'s)? (the |today.?s )?(date|time)( today| now)?|today.?s date|date today)[?.! ]*$/i.test(q)
      )
        text = new Date().toLocaleString(undefined, { dateStyle: "full", timeStyle: "short" })
      else {
        if (search) refs = (await api("web-search", { query: q.slice(0, 400) })).items || []
        const context = [
          attach.text || c.files?.join("\n") || "",
          ...refs.map((r, i) => `[${i + 1}] ${r.title} ${r.excerpt}`),
        ].join("\n")
        if (search && !refs.length) throw Error("No live sources available. Try again shortly.")
        if (c !== chat) return
        text = (
          await api("browser/ask", {
            question: q,
            context,
            turns: before,
            photo: attach.photo,
            zone: Intl.DateTimeFormat().resolvedOptions().timeZone,
          })
        ).text
        if (refs.length) text += "\n\n" + refs.map((r, i) => `[${i + 1}] ${r.title}\n${r.url}`).join("\n")
      }
      if (c !== chat) return
      if (attach.text) c.files = [attach.text]
      c.turns.push({ role: "assistant", content: text })
      pending = null
      file.value = ""
      await save("chat", c.turns[0].content, { turns: c.turns, files: c.files }, c.request)
    } catch (e) {
      c.turns.pop()
      box.value = q
      throw e
    } finally {
      c.busy = false
      draw()
    }
  })
}
actions.newChat = () => {
  chat = null
  ai()
}
actions.copy = (i) => copy(chat.turns[i].content)
actions.play = (i) => speak(chat.turns[i].content)
async function copy(text) {
  await navigator.clipboard.writeText(text)
  toast("Copied")
}
function speak(text, tag) {
  if (!window.speechSynthesis) return toast("Read aloud is unavailable on this device.")
  speechSynthesis.cancel()
  const s = new SpeechSynthesisUtterance(text)
  if (tag) s.lang = tag
  s.onerror = () => toast("A voice for this language may be unavailable.")
  speechSynthesis.speak(s)
}
const translations = new Map()
async function languageStep(text, from, to) {
  if (from === to) return { text, src: from }
  if ([from, to].some((t) => t === "brx" || t.startsWith("ks-")))
    return api("browser/translate", { text, from, to })
  const tag = (t) =>
    ({ "zh-Hans": "zh-CN", kok: "gom", "mni-Beng": "mni-Mtei", "sd-Arab": "sd", "sd-Deva": "sd" })[t] || t
  const query = new URLSearchParams({ client: "gtx", dt: "t", sl: tag(from), tl: tag(to) })
  const controller = new AbortController(),
    timeout = setTimeout(() => controller.abort(), 15000)
  try {
    const r = await fetch("https://translate.googleapis.com/translate_a/single?" + query, {
      method: "POST",
      body: new URLSearchParams({ q: text }),
      redirect: "error",
      credentials: "omit",
      signal: controller.signal,
    })
    if (!r.ok) throw Error()
    const a = await r.json(),
      output = a[0].map((x) => (typeof x?.[0] === "string" ? x[0] : "")).join("")
    if (!output.trim()) throw Error()
    return { text: output, src: a[2] || from }
  } catch {
    return api("browser/translate", { text, from, to })
  } finally {
    clearTimeout(timeout)
  }
}
async function translate(text, from, to) {
  if (from === to) return { text, src: from }
  const k = JSON.stringify([text, from, to])
  if (translations.has(k)) return translations.get(k)
  const owner = user.id
  const input = convert(text, from, true)
  const special = [from, to].some((t) => t === "brx" || t.startsWith("ks-"))
  const first = await languageStep(input, from, special ? "en" : to)
  const r = special ? { ...(await languageStep(first.text, "en", to)), src: first.src } : first
  if (owner !== user?.id) throw Error("Session changed.")
  r.text = convert(r.text, to, false)
  if (translations.size >= 100) translations.delete(translations.keys().next().value)
  translations.set(k, r)
  return r
}
function translator(voice = false, d = {}) {
  const stamp = shell(
    voice ? "voice" : "translate",
    "Translate",
    `<div class="stack"><div class="tabs">${B("go", "Text", "languages", !voice ? "active" : "", "translate")}${B("go", "Voice", "mic", voice ? "active" : "", "voice")}</div>
 <form id="tr" class="stack"><div class="row"><select id="from" aria-label="From">${opts(d.source, "Auto-detect")}</select>${icon("swap", "arrow-right-left", "Swap languages")}<select id="to" aria-label="To">${opts(d.target || pref("to") || "hi")}</select></div>
 ${voice ? `<section class="record stack">${B("record", "", "mic", "speech")}<p id="recordStatus">Tap to record up to 12 seconds</p></section>` : ""}
 <textarea required maxlength="3800" dir="auto" id="input" aria-label="Text to translate" rows="${voice ? 3 : 6}" placeholder="${voice ? "Transcript" : "Type or paste text…"}">${esc(d.text)}</textarea>${submit("Translate", "languages")}<div class="error"></div></form>
 <div id="result" class="box stack" hidden><div class="prose" dir="auto"></div><div class="actions">${B("copyResult", "Copy", "copy")}${B("speak", "Listen", "volume-2")}${B("share", "Share", "share")}</div></div>
 <small>Text goes to Google Translate. Bodo and Kashmiri also use Wikimedia MinT. Voice recordings go to Kilo for transcription.</small></div>`,
    privateBox() + icon("go", "history", "History", "history"),
  )
  bindPrivate()
  const input = $("#input"),
    from = $("#from"),
    to = $("#to"),
    out = $("#result"),
    result = $("#result .prose")
  let r = d.output ? { text: d.output, src: d.source } : null,
    rec
  function show() {
    out.hidden = !r
    result.textContent = r?.text || ""
  }
  show()
  input.oninput =
    from.onchange =
    to.onchange =
      () => {
        r = null
        show()
      }
  actions.swap = () => {
    const src = from.value || r?.src
    if (!src || !languages.some((l) => l[0] === src)) return toast("Choose a source language first.")
    from.value = to.value
    to.value = src
    if (r) input.value = r.text
    r = null
    show()
  }
  actions.copyResult = () => copy(result.textContent)
  actions.speak = () => speak(result.textContent, to.value)
  actions.share = () =>
    navigator.share ? navigator.share({ text: result.textContent }) : copy(result.textContent)
  form("#tr", async () => {
    const text = input.value.trim(),
      source = from.value || "auto",
      target = to.value
    if (!text) return
    pref("to", target)
    const reply = await translate(text, source, target)
    if (stamp !== epoch || text !== input.value.trim() || target !== to.value || source !== (from.value || "auto"))
      return
    r = reply
    show()
    out.scrollIntoView({ block: "nearest" })
    await save(
      voice ? "voice" : "text",
      text,
      { source: r.src, target, text, output: r.text, provider: "Online" },
      id(),
      target,
    )
  })
  if (voice) {
    clean = () => rec?.cancel()
    actions.record = async (_, el) => {
      if (rec) return rec.stop()
      if (calls.busy()) return toast("End the call before recording.")
      const status = $("#recordStatus")
      const done = async (promise) => {
        el.classList.remove("active")
        el.innerHTML = I("mic")
        status.textContent = "Transcribing…"
        el.disabled = true
        try {
          const audio = await promise
          if (stamp !== epoch) return
          const j = await api("browser/voice", { audio })
          if (stamp === epoch) {
            input.value = j.text
            $("#tr").requestSubmit()
          }
        } catch (e) {
          toast(e.message)
        } finally {
          rec = null
          el.disabled = false
          status.textContent = "Tap to record up to 12 seconds"
        }
      }
      rec = await recorder(done)
      if (stamp !== epoch) return rec.cancel()
      status.textContent = "Listening… Tap to stop"
      el.classList.add("active")
      el.innerHTML = I("circle-stop")
    }
  }
}
function reading(peer = "") {
  const choice = pref("read")
  return `<div class="row"><button class="grow glass" data-act="read" data-value="${esc(peer)}">${I("languages")} Read messages in · ${esc(languages.find((l) => l[0] === choice)?.[1] || "Original")} ${I("chevron-down")}</button></div>`
}
actions.read = (peer) => {
  pop(
    "Message language",
    `<form id="lang" class="stack"><p>Translate incoming messages and inbox previews on this device. You can always show the original.</p><label>Read messages in<select name="read">${opts(pref("read"), "Original messages")}</select></label>${peer ? `<label>Friend writes in<select name="source">${opts(pref("src." + peer), "Auto-detect")}</select></label>` : ""}
 <small>Choosing a language sends incoming text to Google Translate. Selecting Bodo or Kashmiri can also send it to Wikimedia MinT. Script conversions are approximate.</small>${submit("Save", "check")}</form>`,
  )
  form("#lang", (d) => {
    pref("read", d.read)
    if (peer) pref("src." + peer, d.source)
    translations.clear()
    sheet.close()
    if (peer) thread(peer)
    else friends()
  })
}
const snippet = (p) =>
  `<span class="avatar" data-peer-avatar></span><span class="grow">@${esc(p.username)}<small>${p.follower && p.following ? "Friends" : p.follower ? "Follows you" : p.following ? "Following" : "BHSHAI"}</small></span>`
const human = (text) => /\p{L}/u.test(text) && !/^https?:\/\/\S+$/i.test(text)
let waiting = [],
  active = 0
async function translated(node, p, preview = false) {
  const target = pref("read"),
    original = p.body,
    from = pref("src." + p.sender) || "auto"
  if (p.sender === user.id || !target || !human(original)) return
  const stamp = epoch
  if (active >= 3) await new Promise((resolve) => waiting.push(resolve))
  active++
  try {
    if (!node.isConnected || epoch !== stamp) return
    const r = await translate(original, from, target)
    if (!node.isConnected || epoch !== stamp || r.text === original) return
    node.textContent = r.text
    if (!preview) {
      const toggle = document.createElement("button")
      toggle.textContent = "Show original"
      toggle.onclick = () => {
        node.textContent = node.textContent === original ? r.text : original
        toggle.textContent = node.textContent === original ? "Show translation" : "Show original"
      }
      node.after(toggle)
    }
  } catch {
    if (!preview && node.isConnected) {
      const retry = document.createElement("button")
      retry.textContent = "Original · Retry translation"
      retry.onclick = () => {
        retry.remove()
        translated(node, p)
      }
      node.after(retry)
    }
  } finally {
    active--
    waiting.shift()?.()
  }
}
function friends(kind = "inbox", query = "") {
  const stamp = shell(
    "friends",
    "Friends",
    `<div class="stack"><div class="tabs">${[
      ["inbox", "Messages"],
      ["followers", "Followers"],
      ["following", "Following"],
    ]
      .map(([k, n]) => B("people", n, "", k === kind ? "active" : "", k))
      .join("")}</div>
 ${kind === "inbox" ? reading() : ""}
 ${kind === "search" ? `<form id="find" class="row"><input class="grow" name="q" placeholder="Search by username" aria-label="Username" value="${esc(query)}" minlength="2" required>${submit("Find", "search")}</form>` : kind === "blocked" ? "<h3>Blocked accounts</h3>" : ""}<div id="people" class="list"></div></div>`,
    B("people", "Add friends", "plus", "secondary add", "search"),
  )
  const list = $("#people")
  let timer,
    offset = 0,
    previous = ""
  async function load() {
    clearTimeout(timer)
    if (epoch !== stamp) return
    if (kind === "search" && !query) {
      list.innerHTML = `<div class="empty">${I("users")}<h3>Find your friends</h3><p>Enter at least two characters of a username. Follow each other to make voice calls.</p><b>Your username is @${esc(user.username)}</b></div>`
      return
    }
    try {
      if (document.hidden) return
      const data = await api(
        kind === "inbox"
          ? "friends/inbox?offset=" + offset
          : `friends/people?kind=${kind}&offset=${offset}&q=${encodeURIComponent(query)}`,
      )
      if (epoch !== stamp || JSON.stringify(data) === previous) return
      previous = JSON.stringify(data)
      list.innerHTML =
        data.items
          .map((p) => {
            if (kind === "inbox")
              return `<button class="item" data-act="thread" data-value="${p.id}"><span class="avatar" data-peer-avatar></span><span class="grow">@${esc(p.username)}<small dir="auto">${esc(p.body)}</small></span>${p.unread ? "<b>" + Number(p.unread) + "</b>" : I("chevron-right")}</button>`
            return `<div class="item">${snippet(p)}${kind === "blocked" ? B("unblock", "Unblock", "", "", p.id) : B("follow", p.following ? "Unfollow" : "Follow", "", "active", p.id) + icon("thread", "message-circle", "Message " + p.username, p.id)}</div>`
          })
          .join("") ||
        empty(
          kind === "inbox" ? "No conversations yet. Find a friend to start chatting." : "No matches here.",
          "users",
        )
      list.querySelectorAll("[data-peer-avatar]").forEach((el, i) => paintAvatar(el, data.items[i]))
      if (kind === "inbox") data.items.forEach((p, i) => translated(list.querySelectorAll("small")[i], p, true))
      if (!data.items.length && kind === "inbox")
        list.insertAdjacentHTML("beforeend", B("people", "Add friends", "user-plus", "primary", "search"))
      list.insertAdjacentHTML(
        "beforeend",
        '<div class="between">' +
          (offset ? B("page", "Previous", "arrow-left", "", "-50") : "") +
          (data.more ? B("page", "Next", "arrow-right", "", "50") : "") +
          "</div>",
      )
      actions.follow = async (peer) => {
        const p = data.items.find((x) => x.id === peer)
        if (p.following && !confirm("Unfollow @" + p.username + "?")) return
        await api("friends/follow?peer=" + peer, {}, p.following ? "DELETE" : "PUT")
        load()
      }
    } catch (e) {
      list.textContent = e.message
      previous = ""
    } finally {
      if (kind === "inbox" && epoch === stamp) timer = setTimeout(load, 6500)
    }
  }
  actions.unblock = async (peer) => {
    await api("friends/block?peer=" + peer, {}, "DELETE")
    load()
  }
  actions.page = (v) => {
    offset += Number(v)
    previous = ""
    load()
  }
  if (kind === "search") form("#find", (d) => friends(kind, d.q.trim().replace(/^@/, "")))
  clean = () => clearTimeout(timer)
  load()
}
actions.people = (k) => friends(k)
actions.thread = (uid) => thread(uid)
function thread(uid) {
  const path = "friends/chat?peer=" + uid,
    stamp = shell(
      "friends",
      "Messages",
      `${reading(uid)}<div id="conversation" class="scroll"></div><small id="notice"></small><form class="composer row" id="send"><textarea class="grow" rows="1" required name="msg" maxlength="3000" placeholder="Write a message…" aria-label="Message"></textarea><button class="round" aria-label="Send message" disabled>${I("send")}</button></form>`,
      icon("go", "arrow-left", "Back to chats", "friends") +
        icon("call", "phone", "Voice call") +
        icon("block", "shield-check", "Block user"),
      true,
    )
  const log = $("#conversation"),
    notice = $("#notice"),
    button = $("#send button"),
    dial = $("[data-act=call]"),
    head = $(".bar h1")
  head.before($(".bar [data-value=friends]"))
  head.innerHTML = '<span class="avatar"></span><span class="who"></span>'
  let person,
    timer,
    cursor = 0,
    oldest = 0,
    more = false,
    seen = 0,
    nonce = id(),
    last = ""
  dial.disabled = true
  clean = () => clearTimeout(timer)
  function add(p, old = false) {
    if (log.querySelector('[data-seq="' + p.seq + '"]')) return
    cursor = Math.max(cursor, p.seq)
    oldest = oldest ? Math.min(oldest, p.seq) : p.seq
    const div = document.createElement("div"),
      mine = p.sender === user.id
    div.dataset.seq = p.seq
    div.className = "bubble" + (mine ? " mine" : "")
    div.innerHTML = `<div dir="auto">${esc(p.body)}</div><time>${new Date(p.sent).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" })}</time>`
    old ? log.prepend(div) : log.append(div)
    if (!mine) translated(div.firstChild, p)
  }
  async function load(old = false) {
    try {
      if (document.hidden) return
      const initial = !cursor,
        r = await api(path + (old ? "&before=" + oldest : "&after=" + cursor))
      if (epoch !== stamp) return
      const atEnd = log.scrollHeight - log.scrollTop - log.clientHeight < 100
      person = r.person
      head.querySelector(".who").textContent = "@" + person.username
      paintAvatar(head.querySelector(".avatar"), person)
      button.disabled = !r.canSend
      dial.disabled = !(person.following && person.follower)
      notice.textContent = !r.canSend
        ? "Ask them to follow you to start a chat."
        : dial.disabled
          ? "Follow each other to call."
          : ""
      const height = log.scrollHeight
      if (old || initial) {
        more = r.more
        log.querySelector(".older")?.remove()
      }
      for (const p of old ? r.items.reverse() : r.items) add(p, old)
      if ((old || initial) && more)
        log.insertAdjacentHTML("afterbegin", B("older", "Earlier messages", "", "older wide"))
      if (old) log.scrollTop += log.scrollHeight - height
      else if (r.items.length && atEnd) log.scrollTop = log.scrollHeight
      const incoming = r.items.filter((p) => p.sender === uid).at(-1)
      if (incoming && incoming.seq > seen) {
        await api("friends/read?peer=" + uid, { seq: incoming.seq })
        seen = incoming.seq
      }
    } catch (e) {
      notice.textContent = e.message
    } finally {
      if (epoch === stamp && !old) timer = setTimeout(() => load(), 2200)
    }
  }
  actions.older = () => load(true)
  actions.call = () => calls.dial(person)
  actions.block = async () => {
    if (confirm("Block this person and remove both follows?")) {
      await api("friends/block?peer=" + uid, {}, "PUT")
      friends()
    }
  }
  form("#send", async (d, f) => {
    if (!d.msg.trim()) return
    if (last !== d.msg) nonce = id()
    last = d.msg
    const sent = await api(path, { body: d.msg, nonce })
    nonce = id()
    if (epoch !== stamp) return
    if (f.elements.msg.value === d.msg) f.reset()
    // Keep polling from the previous cursor so simultaneous inbound messages aren't skipped.
    const prev = cursor
    add(sent)
    cursor = prev
    log.scrollTop = log.scrollHeight
  })
  load()
}
actions.go = (page) =>
  ({
    home,
    ai,
    translate: () => translator(),
    voice: () => translator(true),
    friends,
    profile,
    history: library,
    career: () => { chat = null; ai("Help me plan a career in ") },
    personal: () => { chat = null; ai("Help me set a goal for ") },
    study: () => {
      chat = null
      ai("Create a study plan for ")
    },
  })[page]()
if ("serviceWorker" in navigator) navigator.serviceWorker.register("./sw.js").catch(() => {})
window.addEventListener("storage", (e) => {
  if (e.key === key && e.newValue !== token) location.reload()
})
resume()

async function setupAlerts(stamp) {
  const btn = $("#ringAlerts")
  if (!("serviceWorker" in navigator && "PushManager" in window && "Notification" in window)) {
    btn.textContent = "On iPhone, open the Home Screen app to enable call alerts"
    btn.disabled = true
    return
  }
  try {
    const [registration, info] = await Promise.all([navigator.serviceWorker.ready, api("push/key")])
    const current = await registration.pushManager.getSubscription()
    if (stamp !== epoch) return
    let enabled = info.enabled && current && Notification.permission === "granted"
    const update = () => {
      btn.textContent = enabled ? "Turn off incoming call alerts" : "Enable incoming call alerts"
      btn.disabled = false
    }
    update()
    btn.onclick = async () => {
      btn.disabled = true
      try {
        if (enabled) {
          await api("push/device", { disable: true })
          enabled = false
          const sub = await registration.pushManager.getSubscription()
          if (sub) await sub.unsubscribe()
        } else {
          if (await Notification.requestPermission() !== "granted") throw Error("Allow notifications in your device settings.")
          const key = Uint8Array.from(atob(info.key.replace(/-/g, "+").replace(/_/g, "/") + "="), c => c.charCodeAt(0))
          const sub = await registration.pushManager.subscribe({userVisibleOnly:true, applicationServerKey:key})
          if (stamp !== epoch) return
          await api("push/device", { endpoint: sub.endpoint })
          enabled = true
        }
        toast(enabled ? "Incoming call alerts enabled" : "Incoming call alerts off")
      } catch (e) { toast(e.message) }
      finally { update() }
    }
  } catch { btn.textContent = "Alerts unavailable. Refresh to retry." }
}
actions.alerts = () => {
  const stamp = shell(
    "notifications",
    "Notifications",
    `<div class="stack"><button class="box" id="ringAlerts" disabled>Checking call alerts…</button><div class="between"><small id="count">Checking…</small>${B("allRead", "Mark all as read", "check")}</div><div id="alerts" class="list"></div><small>Showing the latest 100 notifications.</small></div>`,
    icon("go", "house", "Home", "home") + icon("alerts", "refresh-cw", "Refresh"),
  )
  setupAlerts(stamp)
  let items = [],
    timer
  async function refresh() {
    clearTimeout(timer)
    if (stamp !== epoch) return
    try {
      if (document.hidden) return
      const r = await api("notifications")
      if (epoch !== stamp) return
      items = r.items
      $("#count").textContent = r.unread + " unread"
      $("[data-act=allRead]").hidden = !r.unread
      $("#alerts").innerHTML =
        items
          .map((n) => {
            const [label, ic] = {
              follow: ["Started following you", "user-plus"],
              missed: ["Missed voice call", "phone-off"],
              message: ["Sent you a message", "message-circle"],
            }[n.kind]
            return `<button class="item ${n.read ? "" : "unread"}" data-act="notice" data-value="${n.seq}"><span class="badge ${n.kind}">${I(ic)}</span><span class="grow">@${esc(n.username)}<br>${label}<small>${new Date(n.sent).toLocaleString()}</small></span>${n.read ? I("chevron-right") : '<i aria-label="Unread"></i>'}</button>`
          })
          .join("") ||
        empty("You’re all caught up. Messages, missed calls and new followers will appear here.", "bell")
    } catch (e) {
      if (epoch === stamp) $("#count").textContent = e.message
    } finally {
      if (epoch === stamp) timer = setTimeout(refresh, 12000)
    }
  }
  actions.allRead = async () => {
    if (items.length) {
      await api("notifications/read", { through: items[0].seq })
      refresh()
    }
  }
  actions.notice = async (seq) => {
    const n = items.find((row) => row.seq === Number(seq))
    if (!n) return
    await api("notifications/read", { seq: n.seq })
    if (stamp === epoch) n.kind === "follow" ? friends("followers") : thread(n.peer)
  }
  clean = () => clearTimeout(timer)
  refresh()
}
