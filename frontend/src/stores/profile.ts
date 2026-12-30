import { computed, ref, watch } from 'vue'
import { account } from './account'
import { request } from '../api/client'

export interface Profile {
  nickname: string
  interests: string[]
  avatar: string | null
  version: number
}
export const profile = ref<Profile>()
export const displayName = computed(() => profile.value?.nickname || account.value?.username || '')
export const profileError = ref('')
export async function loadProfile() {
  const user = account.value
  if (!user) return
  profileError.value = ''
  try {
    const result = await request<Profile>('/profile')
    if (user === account.value) profile.value = result
  } catch (e) {
    if (user === account.value) profileError.value = (e as Error).message
  }
}
watch(
  account,
  () => {
    profile.value = undefined
    profileError.value = ''
    void loadProfile()
  },
  { immediate: true, flush: 'sync' },
)
