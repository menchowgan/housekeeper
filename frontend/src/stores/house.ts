import { ref, computed } from 'vue'
import { request } from '../api/client'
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
export const items = ref<Item[]>([])
export const days = (item: Item) => item.remainingDays ?? Infinity
export const total = (list: Item[]) => list.reduce((sum, item) => sum + item.quantity, 0)
export const roomTotal = (index: number) =>
  total(items.value.filter((item) => item.roomId === rooms.value[index]?.id))
export const due = computed(() =>
  items.value.filter((item) => days(item) <= 7).sort((a, b) => days(a) - days(b)),
)
export const roomName = (index: number) => rooms.value[index]?.name ?? ''
export const assignedName = (id: number | null) =>
  rooms.value.find((r) => r.id === id)?.name ?? t('未分区')
export async function load() {
  const [list, stock, places] = await Promise.all([
    request<Room[]>('/rooms'),
    request<Item[]>('/items'),
    request<Furniture[]>('/floor-plans/furniture'),
  ])
  furniture.value = places
  rooms.value = list
  items.value = stock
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
  for (const item of items.value) if (item.roomId === id) item.roomId = null
}
export async function saveItem(item: Item) {
  const saved = await save('/items', item, {
    ...fields(item),
    quantity: item.quantity,
    roomId: item.roomId,
    furnitureId: item.furnitureId,
    expiresOn: item.expiresOn || null,
  })
  const i = items.value.findIndex((o) => o.id === saved.id)
  if (i < 0) items.value.unshift(saved)
  else items.value[i] = saved
}
export async function deleteItem(id: number) {
  await request('/items/' + id, 'DELETE')
  items.value = items.value.filter((o) => o.id !== id)
}

export async function deleteBatch(kind: 'items' | 'rooms', ids: number[]) {
  await request('/' + kind + '/batch-delete', 'POST', { ids })
  const removed = new Set(ids)
  if (kind === 'items') {
    items.value = items.value.filter((item) => !removed.has(item.id))
    return
  }
  rooms.value = rooms.value.filter((room) => !removed.has(room.id))
  for (const row of [...items.value, ...furniture.value]) {
    if (row.roomId !== null && removed.has(row.roomId)) row.roomId = null
  }
}
