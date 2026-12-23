import { ref } from 'vue'
import { request } from '../api/client'

import { account, type Account } from './account'
export { account }
const changes =
  typeof BroadcastChannel !== 'undefined' ? new BroadcastChannel('housekeeper-session') : null
if (changes) changes.onmessage = () => location.reload()

interface Settings {
  context: number
  temperature: number
  rounds: number
  hasKey: boolean
  model: string
  host: string
}

export const settings = ref<Settings>()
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

export async function configure(data?: object) {
  const user = account.value
  const result = await request<Settings>(
    '/assistant/settings',
    data ? 'PUT' : 'GET',
    data,
    user?.id,
  )
  if (user === account.value) settings.value = result
}

export function resetSession(logout = false) {
  if (logout) changes?.postMessage('logout')
  account.value = undefined
  settings.value = undefined
}
