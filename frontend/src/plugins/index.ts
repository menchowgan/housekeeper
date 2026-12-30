import { computed, watch, type Component } from 'vue'
import { account, canUseAI } from '../stores/account'
import { preference } from '../stores/assistantPreferences'
import type { Message } from '../i18n'
import { conversation } from './conversation'
import { speech, speak } from './speech'

export interface AssistantPlugin {
  id: string
  name: Message
  description: Message
  permissions: Message[]
  available: boolean
  settings?: Component
  onReply?: (text: string, index: number) => void
  stop: () => void
  action?: (index: number) => Message
  onAction?: (text: string, index: number) => void
}

// Register trusted, bundled extensions here. Only completed answers are dispatched.
const catalog: AssistantPlugin[] = [speech, conversation]
function invoke(fn: () => void) {
  try {
    fn()
  } catch (error) {
    console.warn('Assistant plugin failed', error)
  }
}
export const plugins = catalog.map((plugin) => {
  const pref = preference(() => 'hk.plugin.' + plugin.id + '.' + account.value?.id, false)
  const enabled = computed(() => plugin.available && canUseAI.value && pref.value.value)
  watch([enabled, () => account.value?.id], () => invoke(plugin.stop), { flush: 'sync' })
  return { ...plugin, enabled, setEnabled: pref.set }
})
export const activePlugins = computed(() => plugins.filter((p) => p.enabled.value))
export function replyCompleted(text: string, index: number, voice = false) {
  if (voice) invoke(() => speak(text, index, conversation.stop))
  for (const p of activePlugins.value) {
    if (voice && p.id === speech.id) continue
    invoke(() => p.onReply?.(text, index))
  }
}
export function stopPlugins(keepConversation = false) {
  for (const p of activePlugins.value)
    if (!keepConversation || p.id !== conversation.id) invoke(p.stop)
}
window.addEventListener('pagehide', () => stopPlugins())
