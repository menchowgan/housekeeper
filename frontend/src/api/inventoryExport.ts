import { t } from '../i18n'
import type { Item, Room } from '../stores/house'
import { request } from './client'

export async function inventoryWorkbook(stock: Item[], rooms: Room[]) {
  const { default: ExcelJS } = await import('exceljs')
  const workbook = new ExcelJS.Workbook()
  const sheet = workbook.addWorksheet(t('物品清单'), {
    views: [{ state: 'frozen', ySplit: 1 }],
  })
  const headers = [
    t('物品名称'),
    t('数量'),
    t('分区'),
    t('家具'),
    t('到期日期'),
    t('剩余天数'),
    t('状态'),
    t('描述'),
  ]
  sheet.columns = [32, 14, 22, 24, 20, 18, 22, 54].map((width, i) => ({
    header: headers[i],
    width,
  }))
  const header = sheet.getRow(1)
  header.height = 26
  header.font = { bold: true, color: { argb: 'FFFFFFFF' } }
  header.fill = {
    type: 'pattern',
    pattern: 'solid',
    fgColor: { argb: 'FF254786' },
  }
  header.alignment = { vertical: 'middle' }
  sheet.autoFilter = 'A1:H' + (stock.length + 1)
  const names = new Map(rooms.map((room) => [room.id, room.name]))
  for (const item of stock) {
    const days = item.remainingDays
    const status =
      days == null
        ? null
        : days < 0
          ? t('已过期')
          : days === 0
            ? t('今天到期')
            : days <= 7
              ? t('即将到期')
              : t('未到期')
    const row = sheet.addRow([
      item.name,
      item.quantity,
      names.get(item.roomId ?? -1) ?? t('未分区'),
      item.furnitureName ?? null,
      item.expiresOn ? new Date(item.expiresOn + 'T00:00:00Z') : null,
      days,
      status,
      item.description,
    ])
    row.alignment = { vertical: 'middle', wrapText: true }
    row.getCell(5).numFmt = 'yyyy-mm-dd'
    if (row.number % 2 === 0)
      row.fill = {
        type: 'pattern',
        pattern: 'solid',
        fgColor: { argb: 'FFF1F6FC' },
      }
    if (days != null && days <= 7)
      row.getCell(7).font = {
        bold: true,
        color: { argb: days < 0 ? 'FFB32632' : 'FF985600' },
      }
  }
  return workbook.xlsx.writeBuffer()
}

export async function exportInventory() {
  const [stock, rooms] = await Promise.all([request<Item[]>('/items'), request<Room[]>('/rooms')])
  const data = await inventoryWorkbook(stock, rooms)
  const url = URL.createObjectURL(
    new Blob([data], {
      type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
    }),
  )
  const link = document.createElement('a')
  link.href = url
  link.download = t('物品清单') + '-' + new Date().toLocaleDateString('sv-SE') + '.xlsx'
  document.body.append(link)
  link.click()
  link.remove()
  window.setTimeout(() => URL.revokeObjectURL(url), 60000)
}
