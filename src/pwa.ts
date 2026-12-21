// Only the tab where Reload was tapped may reload, even when several are open.
export async function registerUpdates(offer: (apply: () => void) => void, failed: () => void) {
  if (!import.meta.env.PROD || import.meta.env.MODE === 'android') return
  if (!('serviceWorker' in navigator)) return failed()
  const sw = navigator.serviceWorker
  const base = import.meta.env.BASE_URL
  let accepted = false
  sw.addEventListener('controllerchange', () => {
    if (accepted) location.reload()
  })
  try {
    const reg = await sw.register(base + 'sw.js', { scope: base, updateViaCache: 'none' })
    function check() {
      const waiting = reg.waiting
      if (waiting && reg.active)
        offer(() => {
          accepted = true
          if (waiting.state === 'activated' || waiting.state === 'redundant') location.reload()
          else waiting.postMessage({ type: 'SKIP_WAITING' })
        })
    }
    function watch() {
      reg.installing?.addEventListener('statechange', check)
      check()
    }
    reg.addEventListener('updatefound', watch)
    watch()
    let last = Date.now()
    function update() {
      if (!document.hidden && navigator.onLine && Date.now() - last > 3600000) {
        last = Date.now()
        void reg.update().catch(() => {})
      }
    }
    window.setInterval(update, 3600000)
    document.addEventListener('visibilitychange', update)
  } catch {
    failed()
  }
}
