import { computed, ref, watch, onMounted, onUnmounted } from 'vue'
import { t } from '../i18n'
import { request } from '../api/client'

import { account, familyId, familyRole, reloadHousehold, canUseAI, type Account } from './account'
export { account }
const changes =
  typeof BroadcastChannel !== 'undefined' ? new BroadcastChannel('housekeeper-session') : null
const familySignal = 'housekeeper.family.changed'
if (changes) changes.onmessage = () => reloadHousehold()
else window.addEventListener('storage', (event) => {
  if (event.key === familySignal) reloadHousehold()
})

export function householdChanged() {
  if (changes) changes.postMessage('family')
  else {
    try {
      localStorage.setItem(familySignal, String(Date.now()))
    } catch {
      // Focus and visibility checks still work with storage disabled.
    }
  }
  reloadHousehold()
}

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

// A second device may leave the family while this tab still displays a shared plan.
let checking = false
async function revalidateSession() {
  const current = account.value
  if (!current || checking || document.hidden) return
  checking = true
  try {
    const fresh = await request<Account>('/auth/me')
    if (current !== account.value) return
    if (fresh.id !== current.id) reloadHousehold()
    else current.role = fresh.role
  } catch {
    // A temporary outage must not discard unsaved edits.
  } finally {
    checking = false
  }
}
window.addEventListener('focus', revalidateSession)
document.addEventListener('visibilitychange', revalidateSession)
window.addEventListener('pageshow', (event) => {
  if (event.persisted) void revalidateSession()
})

// Share one timer across the overview, plan editor and expanded AI map previews.
let openPlans = 0
let timer: number | undefined
export function useSharedPlanSession() {
  onMounted(() => {
    if (++openPlans === 1) {
      timer = window.setInterval(() => {
        if (familyRole.value && familyRole.value !== 'OWNER') void revalidateSession()
      }, 15000)
    }
  })
  onUnmounted(() => {
    if (--openPlans === 0) window.clearInterval(timer)
  })
}

export async function authenticate(register: boolean, username: string, password: string) {
  await request<Account>(register ? '/auth/register' : '/auth/login', 'POST', {
    username,
    password,
  })
  familyId.value = undefined
  familyRole.value = undefined
  account.value = await request<Account>('/auth/me')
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
  familyId.value = undefined
  familyRole.value = undefined
  if (logout) changes?.postMessage('logout')
  account.value = undefined
  settings.value = undefined
}
