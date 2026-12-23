import { ref } from 'vue'

export type Role = 'USER' | 'MEMBER' | 'ADMIN'
export interface Account {
  id: number
  username: string
  role: Role
  status: 'ACTIVE' | 'DISABLED'
  createdAt: string
}
export const account = ref<Account>()
