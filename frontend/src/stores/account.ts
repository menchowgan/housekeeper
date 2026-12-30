import { computed, ref } from 'vue'

export type Role = 'USER' | 'MEMBER' | 'ADMIN'
export interface Account {
  id: number
  username: string
  role: Role
  status: 'ACTIVE' | 'DISABLED'
  createdAt: string
}
export const account = ref<Account>()

export const isAdmin = computed(() => account.value?.role === 'ADMIN')
export const canUseAI = computed(() => isAdmin.value || account.value?.role === 'MEMBER')
