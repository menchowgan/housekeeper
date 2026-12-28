import {
  assignedName,
  rooms,
  furniture,
  items,
  load,
  deleteItem,
  saveItem,
  type Item,
} from '../stores/house'
import { request } from '../api/client'
import { inventory } from '../stores/assistantPreferences'
import { t } from '../i18n'

type Stock = Pick<Item, 'id' | 'name' | 'quantity' | 'expiresOn' | 'roomId' | 'furnitureId'>
export type Entry = Partial<Omit<Stock, 'id'>>
export interface Proposal {
  before: Stock | null
  change: Partial<Stock> & { items?: Entry[]; action: 'add' | 'update' | 'move' | 'delete' }
}

function describe(item: Stock) {
  const place = furniture.value.find((f) => f.id === item.furnitureId)
  return [
    item.id > 0 ? '#' + item.id : '',
    item.name + ' × ' + item.quantity,
    assignedName(item.roomId),
    place && place.name + ' #' + place.id,
    item.expiresOn,
  ]
    .filter(Boolean)
    .join(' · ')
}

function prepare({ before, change }: Proposal) {
  const current = items.value.find((i) => i.id === before?.id)
  const keys: (keyof Stock)[] = ['id', 'name', 'quantity', 'expiresOn', 'roomId', 'furnitureId']
  const stale = () => new Error(t('库存已变化，请重新查询'))
  if (before && (!current || keys.some((k) => (current[k] ?? null) !== (before[k] ?? null))))
    throw stale()
  if (change.action === 'delete' && current)
    return { text: t('删除物品') + ' · ' + describe(current), apply: () => deleteItem(current.id) }

  const next: Item = current
    ? { ...current }
    : {
        id: -1,
        name: '',
        quantity: 1,
        expiresOn: null,
        roomId: null,
        furnitureId: null,
        remainingDays: null,
        imageUrl: null,
        description: null,
      }
  if (change.action !== 'move') {
    next.name = change.name ?? next.name
    next.quantity = change.quantity ?? next.quantity
    next.expiresOn = change.expiresOn ?? next.expiresOn
  }
  if (change.roomId != null) {
    if (!rooms.value.some((r) => r.id === change.roomId)) throw stale()
    next.roomId = change.roomId
    next.furnitureId = null
  }
  if (change.furnitureId != null) {
    const target = furniture.value.find((f) => f.id === change.furnitureId)
    if (
      !target ||
      (target.roomId != null && change.roomId != null && target.roomId !== change.roomId)
    )
      throw stale()
    next.furnitureId = target.id
    next.roomId = target.roomId ?? change.roomId ?? null
  }
  const text = current
    ? t('编辑物品') + ' · ' + describe(current) + '\n→ ' + describe(next)
    : t('添加物品') + ' · ' + describe(next)
  return { text, apply: () => saveItem(next) }
}

export function additions(proposal: Proposal): Entry[] {
  return proposal.change.items ?? [proposal.change]
}

export async function confirmStock(entries: Entry[]) {
  if (
    !entries.length ||
    entries.length > 30 ||
    entries.some(
      (c) =>
        !c.roomId ||
        !c.name?.trim() ||
        !c.quantity ||
        !Number.isInteger(c.quantity) ||
        c.quantity < 1,
    )
  )
    throw new Error(t('请确认入库信息'))
  const preview = () =>
    entries.map((c) => prepare({ before: null, change: { ...c, action: 'add' } }).text)
  const expected = preview()
  await load()
  if (!inventory.value || preview().some((text, i) => text !== expected[i]))
    throw new Error(t('库存已变化，请重新查询'))
  const saved = await request<Item[]>('/items/batch', 'POST', { items: entries })
  items.value.unshift(...saved)
  return saved.map((item) => '- ' + describe(item)).join('\n')
}

export async function review(proposal: Proposal, confirmedText?: string) {
  await load()
  if (proposal.change.action === 'add') {
    return additions(proposal)
      .map((c) =>
        [
          t('添加物品'),
          c.name,
          c.quantity,
          assignedName(c.roomId ?? null),
          furniture.value.find((f) => f.id === c.furnitureId)?.name,
          c.expiresOn,
        ]
          .filter((v) => v != null)
          .join(' · '),
      )
      .join('\n')
  }
  const plan = prepare(proposal)
  if (confirmedText !== undefined) {
    if (!inventory.value || plan.text !== confirmedText)
      throw new Error(t('库存已变化，请重新查询'))
    await plan.apply()
  }
  return plan.text
}
