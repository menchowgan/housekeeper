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

export type FamilyRole = 'OWNER' | 'MANAGER' | 'MEMBER' | 'GUEST'
export const pendingInvites = ref(0)
export const familyId = ref<string>()
export const familyRole = ref<FamilyRole>()
export const manageHome = computed(() => familyRole.value === 'OWNER' || familyRole.value === 'MANAGER')
export const editStock = computed(() => manageHome.value || familyRole.value === 'MEMBER')

// Unmount all household views before navigation, even if the reload is slow.
export function reloadHousehold() {
  account.value = undefined
  familyId.value = undefined
  familyRole.value = undefined
  location.reload()
}
