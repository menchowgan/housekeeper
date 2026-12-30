import { computed, ref, watch } from 'vue'
import { t } from '../i18n'
import { request } from '../api/client'

import { account, canUseAI, type Account } from './account'
export { account }
const changes =
  typeof BroadcastChannel !== 'undefined' ? new BroadcastChannel('housekeeper-session') : null
if (changes) changes.onmessage = () => location.reload()

export interface MemoryDraft {
  type: 'default' | 'ollama' | 'openai'
  url: string
  model: string
  key: string
  clearKey: boolean
}
interface Provider {
  services: Partial<
    Record<'fact' | 'embed', Pick<MemoryDraft, 'type' | 'url' | 'model'> & { hasKey: boolean }>
  >
  id: string
  host: string
  models: string[]
  model: string
  hasKey: boolean
  fixedTemperature: string[]
  tasks: { summary: string; inventory: string; extraction: string; embedding: string }
}

export function providerName(id: string) {
  switch (id) {
    case 'openai':
      return 'OpenAI · ChatGPT'
    case 'deepseek':
      return 'DeepSeek'
    case 'gemini':
      return 'Google · Gemini'
    case 'qwen':
      return t('千问 · 百炼北京')
    default:
      return t('部署自定义服务')
  }
}

export interface ContextPolicy {
  threshold: number
  topK: number
  memoryPct: number
  summaryPct: number
  replyPct: number
}
interface Settings {
  policy: ContextPolicy
  providers: Provider[]
  memoryBases: Record<'fact' | 'embed', string[]>
  localFact: string
  defaultEmbedding: string
  embeddings: string[]
  provider: string
  context: number
  temperature: number
  rounds: number
  hasKey: boolean
  model: string
  host: string
}

export const settings = ref<Settings>()
export const activeProvider = computed(() =>
  settings.value?.providers.find((p) => p.id === settings.value?.provider),
)
export const restored = request<Account>('/auth/me')
  .then((user) => {
    account.value = user
  })
  .catch(() => {
    account.value = undefined
  })

// Recheck a role changed by another administrator when returning to this tab.
window.addEventListener('focus', async () => {
  const current = account.value
  if (!current) return
  try {
    const fresh = await request<Account>('/auth/me')
    if (current !== account.value) return
    if (fresh.id !== current.id) location.reload()
    else current.role = fresh.role
  } catch {
    // A temporary outage must not discard unsaved edits.
  }
})

export async function authenticate(register: boolean, username: string, password: string) {
  account.value = await request<Account>(register ? '/auth/register' : '/auth/login', 'POST', {
    username,
    password,
  })
  settings.value = undefined
  changes?.postMessage('changed')
}

watch(canUseAI, (allowed) => {
  if (!allowed) settings.value = undefined
}, { flush: 'sync' })

export async function configure(data?: object) {
  if (!canUseAI.value) return
  const user = account.value
  const result = await request<Settings>(
    '/assistant/settings',
    data ? 'PUT' : 'GET',
    data,
    user?.id,
  )
  if (user === account.value && canUseAI.value) settings.value = result
}

export function resetSession(logout = false) {
  if (logout) changes?.postMessage('logout')
  account.value = undefined
  settings.value = undefined
}
