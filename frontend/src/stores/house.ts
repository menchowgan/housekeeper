import { notify } from '../composables/feedback'
import { ref, computed } from 'vue'
import { request, stockPost } from '../api/client'
import { t } from '../i18n'
export interface Room {
  id: number
  name: string
  description: string | null
  imageUrl: string | null
}
export interface Furniture {
  id: number
  name: string
  planId: number
  planName: string
  roomId: number | null
}
export interface Item extends Room {
  version?: number
  furnitureId: number | null
  furnitureName?: string | null
  roomId: number | null
  quantity: number
  expiresOn: string | null
  remainingDays: number | null
}
export const colors = ['#e2ecff', '#ffeed6', '#e0f5ed', '#efe9ff', '#fce5e7', '#e2f3fa']
export const rooms = ref<Room[]>([])
export const furniture = ref<Furniture[]>([])
interface Overview {
  records: number
  quantity: number
  soon: number
  late: number
  rooms: Record<number, number>
  furniture: Record<number, number>
  recent: Item[]
  due: Item[]
}
const empty = (): Overview => ({
  records: 0,
  quantity: 0,
  soon: 0,
  late: 0,
  rooms: {},
  furniture: {},
  recent: [],
  due: [],
})
export const overview = ref<Overview>(empty())
export const locationRevision = ref(0)
export const stockRevision = ref(0)
export const due = computed(() => overview.value.due)
export const days = (item: Item) => item.remainingDays ?? Infinity
export const roomTotal = (index: number) => overview.value.rooms[rooms.value[index]?.id] ?? 0
let version = 0
let session = 0
export function clearOverview() {
  session++
  version++
  overview.value = empty()
}
export async function refreshStock(remote = false) {
  const token = ++version
  stockRevision.value++
  try {
    const data = await request<Overview>('/items/overview')
    if (token === version) overview.value = data
  } catch (error) {
    if (remote) throw error
    if (token === version) notify(t('库存已更新，请刷新列表。'), true)
  }
}
export const roomName = (index: number) => rooms.value[index]?.name ?? ''
export const assignedName = (id: number | null) =>
  rooms.value.find((r) => r.id === id)?.name ?? t('未分区')
export async function load(invalidatePage = true) {
  const token = ++version,
    active = session
  const [list, stock, places] = await Promise.all([
    request<Room[]>('/rooms'),
    request<Overview>('/items/overview'),
    request<Furniture[]>('/floor-plans/furniture'),
  ])
  if (active !== session) return
  furniture.value = places
  rooms.value = list
  if (token === version) overview.value = stock
  if (invalidatePage) stockRevision.value++
}
async function save<T extends Room>(collection: string, record: T, body: object) {
  return record.id < 0
    ? request<T>(collection, 'POST', body)
    : request<T>(collection + '/' + record.id, 'PUT', body)
}
function fields(r: Room) {
  return { name: r.name, description: r.description || null, imageUrl: r.imageUrl || null }
}
export async function saveRoom(room: Room) {
  const saved = await save('/rooms', room, fields(room))
  const i = rooms.value.findIndex((r) => r.id === saved.id)
  if (i < 0) {
    rooms.value.unshift(saved)
  } else rooms.value[i] = saved
}
export async function deleteRoom(id: number) {
  await request('/rooms/' + id, 'DELETE')
  const i = rooms.value.findIndex((r) => r.id === id)
  if (i >= 0) {
    rooms.value.splice(i, 1)
  }
  for (const f of furniture.value) if (f.roomId === id) f.roomId = null
  await refreshStock()
}
export async function saveItem(item: Item, key?: string) {
  const body = {
    version: item.version,
    ...fields(item),
    quantity: item.quantity,
    roomId: item.roomId,
    furnitureId: item.furnitureId,
    expiresOn: item.expiresOn || null,
  }
  if (item.id < 0 && key) await stockPost('/items', body, key)
  else await save('/items', item, body)
  await refreshStock()
}
export async function deleteItem(id: number, version?: number) {
  await request('/items/' + id + (version ? '?version=' + version : ''), 'DELETE')
  await refreshStock()
}

export async function deleteBatch(kind: 'items' | 'rooms', ids: number[]) {
  await request('/' + kind + '/batch-delete', 'POST', { ids })
  const removed = new Set(ids)
  if (kind === 'rooms') {
    rooms.value = rooms.value.filter((room) => !removed.has(room.id))
    for (const row of furniture.value) {
      if (row.roomId !== null && removed.has(row.roomId)) row.roomId = null
    }
  }
  await refreshStock()
}
