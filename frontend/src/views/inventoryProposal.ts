import { assignedName, rooms, furniture, items, load, deleteItem, saveItem, type Item } from '../stores/house'
import { t } from '../i18n'

type Stock = Pick<Item, 'id' | 'name' | 'quantity' | 'expiresOn' | 'roomId' | 'furnitureId'>
export interface Proposal {
  before: Stock | null
  change: Partial<Stock> & { action: 'add' | 'update' | 'move' | 'delete' }
}

function describe(item: Stock) {
  const place = furniture.value.find(f => f.id === item.furnitureId)
  return [
    item.id > 0 ? '#' + item.id : '',
    item.name + ' × ' + item.quantity,
    assignedName(item.roomId),
    place && place.name + ' #' + place.id,
    item.expiresOn,
  ].filter(Boolean).join(' · ')
}

function prepare({ before, change }: Proposal) {
  const current = items.value.find(i => i.id === before?.id)
  const keys: (keyof Stock)[] = ['id', 'name', 'quantity', 'expiresOn', 'roomId', 'furnitureId']
  const stale = () => new Error(t('库存已变化，请重新查询'))
  if (before && (!current || keys.some(k => (current[k] ?? null) !== (before[k] ?? null)))) throw stale()
  if (change.action === 'delete' && current)
    return { text: t('删除物品') + ' · ' + describe(current), apply: () => deleteItem(current.id) }

  const next: Item = current ? { ...current } : {
    id: -1, name: '', quantity: 1, expiresOn: null, roomId: null, furnitureId: null,
    remainingDays: null, imageUrl: null, description: null,
  }
  if (change.action !== 'move') {
    next.name = change.name ?? next.name
    next.quantity = change.quantity ?? next.quantity
    next.expiresOn = change.expiresOn ?? next.expiresOn
  }
  if (change.roomId != null) {
    if (!rooms.value.some(r => r.id === change.roomId)) throw stale()
    next.roomId = change.roomId
    next.furnitureId = null
  }
  if (change.furnitureId != null) {
    const target = furniture.value.find(f => f.id === change.furnitureId)
    if (!target || (target.roomId != null && change.roomId != null && target.roomId !== change.roomId)) throw stale()
    next.furnitureId = target.id
    next.roomId = target.roomId ?? change.roomId ?? null
  }
  const text = current ? t('编辑物品') + ' · ' + describe(current) + '\n→ ' + describe(next)
    : t('添加物品') + ' · ' + describe(next)
  return { text, apply: () => saveItem(next) }
}

export async function review(proposal: Proposal, confirmedText?: string) {
  await load()
  const plan = prepare(proposal)
  if (confirmedText !== undefined) {
    if (plan.text !== confirmedText) throw new Error(t('库存已变化，请重新查询'))
    await plan.apply()
  }
  return plan.text
}
