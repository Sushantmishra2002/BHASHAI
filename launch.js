// Start the five seconds at first paint, independently of account restoration.
(() => {
  const screen = document.getElementById("launch")
  const app = document.getElementById("app")
  const phone = document.getElementById("phone")
  const image = screen.querySelector("img")
  let timer, generation = 0
  function hide() {
    generation++
    clearTimeout(timer)
    screen.hidden = true
    app.inert = false
  }
  function show() {
    hide()
    if (phone.open) return
    const current = generation
    screen.hidden = false
    app.inert = true
    timer = setTimeout(hide, 10000)
    image.decode().then(() => requestAnimationFrame(() => {
      if (current !== generation) return
      clearTimeout(timer)
      timer = setTimeout(hide, 5000)
    }), () => { if (current === generation) hide() })
  }
  new MutationObserver(() => { if (phone.open) hide() })
    .observe(phone, { attributes: true, attributeFilter: ["open"] })
  if (location.hash === "#incoming") {
    history.replaceState(null, "", location.pathname + location.search)
    hide()
  } else show()
  if (matchMedia("(display-mode: standalone)").matches || navigator.standalone) {
    document.addEventListener("visibilitychange", () => {
      if (document.hidden) hide()
      else if (!document.querySelector("dialog[open]")) show()
    })
  }
})()
