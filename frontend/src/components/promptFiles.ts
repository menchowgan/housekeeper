import { tasks, triggers, type Book, type Entry, type Group, type Preset } from './promptLibrary'
import { t } from '../i18n'

const format = 'housekeeper.prompts'
const version = 1
type Portable = Pick<Preset, 'name' | 'groups'>
type Content = { presets: Portable[]; defaultIndex: number } | { groups: Group[] }

export function newPresetId() {
  return 'p' + Date.now().toString(36) + Math.random().toString(36).slice(2, 10)
}

export function downloadPrompts(name: string, content: Content) {
  const text = JSON.stringify({ format, version, ...content }, null, 2)
  const url = URL.createObjectURL(new Blob([text], { type: 'application/json;charset=utf-8' }))
  const link = document.createElement('a')
  link.href = url
  link.download = 'housekeeper-' + name.replace(/[\\/:*?"<>|\u0000-\u001f]/g, '_') + '.json'
  document.body.appendChild(link)
  link.click()
  link.remove()
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}

export function exportPresets(presets: Preset[], defaultId: string) {
  const defaultIndex = presets.findIndex((p) => p.id === defaultId)
  downloadPrompts(presets.length === 1 ? presets[0].name : 'presets', {
    defaultIndex,
    presets: presets.map(({ name, groups }) => ({ name, groups })),
  })
}

function check(condition: unknown): asserts condition {
  if (!condition) throw new Error(t('提示词 JSON 格式或字段不正确，请检查文件。'))
}
function record(value: unknown): asserts value is Record<string, unknown> {
  check(value !== null && typeof value === 'object' && !Array.isArray(value))
}
function str(value: unknown, max: number) {
  check(typeof value === 'string' && value.length <= max && value.trim())
  return value
}
function items(value: unknown, max: number, min = 0): unknown[] {
  check(Array.isArray(value) && value.length >= min && value.length <= max)
  return value
}
function isKey<T extends object>(values: T, key: unknown): key is keyof T {
  return typeof key === 'string' && Object.hasOwn(values, key)
}
// Only copy known prompt fields. IDs and account configuration are local to the destination.
function parseEntry(value: unknown): Entry {
  record(value)
  const { title, text, enabled, task, trigger, keywords } = value
  check(typeof enabled === 'boolean' && isKey(tasks, task) && isKey(triggers, trigger))
  check(typeof keywords === 'string' && keywords.length <= 160)
  check(trigger !== 'keyword' || /[^,，\s]/.test(keywords))
  return { title: str(title, 60), text: str(text, 3000), enabled, task, trigger, keywords }
}
function parseGroups(data: unknown): Group[] {
  const groups = items(data, 20, 1).map((value) => {
    record(value)
    const { name, enabled, entries } = value
    check(typeof enabled === 'boolean')
    return { name: str(name, 60), enabled, entries: items(entries, 40).map(parseEntry) }
  })
  check(groups.reduce((n, g) => n + g.entries.length, 0) <= 80)
  return groups
}
function unique(name: string, existing: { name: string }[]) {
  let next = name
  for (let i = 2; existing.some((item) => item.name === next); i++) {
    const suffix = ' (' + i + ')'
    next = name.slice(0, 60 - suffix.length).replace(/[\uD800-\uDBFF]$/, '') + suffix
  }
  return next
}

export async function importPrompts(file: File, book: Book, current: Preset, append: boolean) {
  if (file.size > 4 * 1024 * 1024) throw new Error(t('提示词文件不能超过 4 MB。'))
  let data: unknown
  try {
    data = JSON.parse(new TextDecoder('utf-8', { fatal: true }).decode(await file.arrayBuffer()))
  } catch {
    throw new Error(t('无法读取文件，请选择 UTF-8 编码的 JSON 文件。'))
  }
  record(data)
  check(data.format === format)
  if (data.version !== version) throw new Error(t('不支持此提示词文件版本。'))
  check('presets' in data !== 'groups' in data)
  // Build a separate candidate so a failed validation never partially modifies the editor.
  let next: Book
  let selected = current.id
  if ('groups' in data || append) {
    let input = data.groups
    if ('presets' in data) {
      const presets = items(data.presets, 24, 1)
      if (presets.length !== 1) throw new Error(t('追加分组时请选择单个预设或分组文件。'))
      const first = presets[0]
      record(first)
      input = first.groups
    }
    const groups = [...current.groups]
    for (const group of parseGroups(input))
      groups.push({ ...group, name: unique(group.name, groups) })
    const merged = { ...current, groups }
    if (groups.length > 20 || groups.flatMap((g) => g.entries).length > 80)
      throw new Error(t('追加后超出每套 20 个分组或 80 个条目的上限。'))
    next = { ...book, presets: book.presets.map((p) => (p.id === current.id ? merged : p)) }
  } else {
    const presets = [...book.presets]
    const rows = items(data.presets, 24, 1)
    if (presets.length + rows.length > 24) throw new Error(t('导入后预设总数不能超过 24。'))
    const index = data.defaultIndex
    check(typeof index === 'number' && Number.isInteger(index) && index >= 0 && index < rows.length)
    rows.forEach((row, i) => {
      record(row)
      const item = {
        id: newPresetId(),
        name: unique(str(row.name, 60), presets),
        groups: parseGroups(row.groups),
      }
      if (index === i) selected = item.id
      presets.push(item)
    })
    next = { ...book, defaultId: selected, presets }
  }
  if (JSON.stringify({ ...next, revision: next.revision + 1 }).length > 500000)
    throw new Error(t('提示词库容量不足，请减少导入内容。'))
  return { next, selected }
}
