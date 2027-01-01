import {
  assignedName,
  rooms,
  furniture,
  refreshStock,
  load,
  deleteItem,
  saveItem,
  type Item,
} from '../stores/house'
import { request, stockPost, operationId } from '../api/client'
import { refreshReminders } from '../stores/reminders'
import { notify } from '../composables/feedback'
import { inventory } from '../stores/assistantPreferences'
import { t } from '../i18n'

type Stock = Pick<Item, 'version' | 'id' | 'name' | 'quantity' | 'expiresOn' | 'roomId' | 'furnitureId'>
export type Entry = Partial<Omit<Stock, 'id'>>
export interface Proposal {
  operationId?: string
  before: Stock | null
  change: Partial<Stock> & {
    items?: Entry[]
    delta?: number
    remindAt?: string
    action: 'add' | 'update' | 'move' | 'delete' | 'remind'
  }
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

function prepare({ before, change, operationId: key }: Proposal, current?: Item) {
  const keys: (keyof Stock)[] = ['id', 'name', 'quantity', 'expiresOn', 'roomId', 'furnitureId']
  const stale = () => new Error(t('库存已变化，请重新查询'))
  if (before && (!current || (before.version != null && before.version !== current.version) || keys.some((k) => (current[k] ?? null) !== (before[k] ?? null))))
    throw stale()
  if (
    current &&
    (change.delta != null ||
      (change.action === 'update' &&
        change.name == null &&
        change.roomId == null &&
        change.furnitureId == null))
  ) {
    const quantity = change.quantity ?? current.quantity
    const expiresOn = change.expiresOn ?? current.expiresOn
    const lines = [
      current.name +
        ' · ' +
        [assignedName(current.roomId), current.furnitureName].filter(Boolean).join(' · ') +
        ' · #' +
        current.id,
    ]
    if (quantity !== current.quantity)
      lines.push(
        t('库存数量') +
          '：' +
          current.quantity +
          ' → ' +
          quantity +
          ' (' +
          (quantity > current.quantity ? '+' : '') +
          (quantity - current.quantity) +
          ')',
      )
    if (expiresOn !== current.expiresOn || current.expiresOn)
      lines.push(
        t('到期日期') +
          '：' +
          (current.expiresOn ?? '—') +
          (expiresOn !== current.expiresOn ? ' → ' + expiresOn : ''),
      )
    if (quantity === 0) lines.push(t('数量将归零，确认删除这条库存记录吗？'))
    return {
      text: lines.join('\n'),
      apply: async () => {
        await stockPost('/items/' + current.id + '/adjust', {
          version: current.version,
          name: current.name,
          previousQuantity: current.quantity,
          previousExpiry: current.expiresOn,
          roomId: current.roomId,
          furnitureId: current.furnitureId,
          quantity,
          expiresOn,
        }, key!)
        await load().catch(() => notify(t('库存已更新，请刷新列表。'), true))
      },
    }
  }
  if (change.action === 'delete' && current)
    return { text: t('删除物品') + ' · ' + describe(current), apply: () => deleteItem(current.id, current.version) }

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
  return { text, apply: () => saveItem(next, key) }
}

export function additions(proposal: Proposal): Entry[] {
  return proposal.change.items ?? [proposal.change]
}

export async function confirmStock(entries: Entry[], key: string) {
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
  const saved = await stockPost<Item[]>('/items/batch', { items: entries }, key)
  await refreshStock()
  return saved.map((item) => '- ' + describe(item)).join('\n')
}

export async function review(proposal: Proposal, confirmedText?: string) {
  proposal.operationId ??= operationId()
  const change = proposal.change
  if (change.action === 'remind') {
    const text =
      t('添加提醒') +
      ' · ' +
      change.name +
      '\n' +
      (change.remindAt
        ? change.remindAt.replace('T', ' ').slice(0, 16) + ' ' + t('北京时间')
        : t('未设时间'))
    if (confirmedText !== undefined) {
      if (!inventory.value || text !== confirmedText) throw new Error(t('请检查填写内容'))
      await request('/reminders', 'POST', {
        content: change.name,
        remindAt: change.remindAt ?? null,
      })
      await refreshReminders()
    }
    return text
  }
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
  const current = proposal.before ? await request<Item>('/items/' + proposal.before.id) : undefined
  const plan = prepare(proposal, current)
  if (confirmedText !== undefined) {
    if (!inventory.value || plan.text !== confirmedText)
      throw new Error(t('库存已变化，请重新查询'))
    await plan.apply()
  }
  return plan.text
}
