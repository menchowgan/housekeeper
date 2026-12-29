import { ref, watch } from 'vue'
import { account, settings } from './session'

export function preference(key: () => string, fallback: boolean) {
  const value = ref(fallback)
  function read() {
    try {
      const saved = localStorage.getItem(key())
      value.value = saved === null ? fallback : saved === 'true'
    } catch {
      value.value = fallback
    }
  }
  watch(key, read, { immediate: true, flush: 'sync' })
  window.addEventListener('storage', (event) => {
    if (event.key === key() || event.key === null) read()
  })
  function set(enabled: boolean) {
    value.value = enabled
    try {
      localStorage.setItem(key(), String(enabled))
    } catch {
      // Keep this preference for the current tab.
    }
  }
  return { value, set }
}

export const { value: inventory, set: setInventory } = preference(
  () => 'hk.inventoryAccess.' + account.value?.id,
  true,
)
export const { value: memory, set: setMemory } = preference(
  () => 'hk.memory.' + account.value?.id + '.' + settings.value?.provider,
  false,
)

export const { value: debug, set: setDebug } = preference(
  () => 'hk.debug.' + account.value?.id,
  false,
)

export const { value: summarize, set: setSummarize } = preference(
  () => 'hk.summary.' + account.value?.id + '.' + settings.value?.provider,
  false,
)
