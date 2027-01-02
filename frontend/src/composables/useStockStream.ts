import { watch } from 'vue'
import { account, reloadHousehold } from '../stores/account'
import { load, refreshStock, locationRevision } from '../stores/house'
import { request } from '../api/client'

// One stream per visible window. Each subscription starts with a full resync.
export function useStockStream() {
  watch(() => account.value?.id, (user, _, cleanup) => {
    if (!user || typeof EventSource === 'undefined') return
    let source: EventSource | undefined
    let retry: number | undefined
    let delay = 1500
    let busy = false
    let pending = 0
    let stopped = false

    async function sync(level: number) {
      pending = Math.max(pending, level)
      if (busy || stopped) return
      busy = true
      try {
        while (pending && !stopped) {
          const full = pending === 2
          pending = 0
          if (full) {
            await load()
            if (!stopped) locationRevision.value++
          } else await refreshStock(true)
        }
      } catch {
        if (!stopped) reconnect()
      } finally {
        busy = false
      }
    }
    function close() {
      window.clearTimeout(retry)
      source?.close()
      source = undefined
    }
    function reconnect() {
      close()
      if (stopped || document.hidden) return
      retry = window.setTimeout(async () => {
        try {
          await request('/auth/me')
          open()
        } catch {
          if (!stopped) reconnect()
        }
      }, delay)
      delay = Math.min(delay * 2, 30000)
    }
    function open() {
      if (stopped || document.hidden || source) return
      const stream = new EventSource('/api/items/events')
      source = stream
      stream.addEventListener('locations', () => {
        if (source === stream) void sync(2)
      })
      stream.addEventListener('stock', () => {
        if (source === stream) void sync(1)
      })
      stream.addEventListener('heartbeat', () => { delay = 1500 })
      stream.addEventListener('reset', () => {
        if (source !== stream) return
        close()
        reloadHousehold()
      })
      stream.onerror = () => { if (source === stream) reconnect() }
    }
    function visibility() {
      if (document.hidden) close()
      else open()
    }
    document.addEventListener('visibilitychange', visibility)
    window.addEventListener('pagehide', close)
    window.addEventListener('pageshow', open)
    open()
    cleanup(() => {
      stopped = true
      close()
      document.removeEventListener('visibilitychange', visibility)
      window.removeEventListener('pagehide', close)
      window.removeEventListener('pageshow', open)
    })
  }, { immediate: true })
}
