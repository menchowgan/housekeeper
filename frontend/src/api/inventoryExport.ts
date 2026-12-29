import { downloadJson, readJson } from './jsonFile'
import { t } from '../i18n'
import { request } from './client'

export type Scope = 'all' | 'items' | 'rooms'
export interface Snapshot {
  format: 'housekeeper.inventory'
  version: 1
  rooms: unknown[]
  items: unknown[]
}
export interface ImportResult {
  addedRooms: number
  reusedRooms: number
  addedItems: number
  skippedItems: number
  unmatchedFurniture: number
}

export async function exportInventory(scope: Scope) {
  const data = await request<Snapshot>('/inventory/export?scope=' + scope)
  return downloadJson(data, scope)
}

export async function readInventory(file: File): Promise<Snapshot> {
  const data = await readJson(file)
  if (
    data?.format !== 'housekeeper.inventory' ||
    data.version !== 1 ||
    !Array.isArray(data.rooms) ||
    !Array.isArray(data.items)
  )
    throw new Error(t('请选择拾居导出的物品或分区 JSON 文件。'))
  return data
}
