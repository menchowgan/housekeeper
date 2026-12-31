import { ref, watchEffect } from 'vue'
import { messages } from './messages'
type Locale = 'zh-CN' | 'en' | 'fr'
export type Message = keyof typeof messages
function readPreference(key: string) {
  try {
    return localStorage.getItem(key)
  } catch {
    return null
  }
}
const stored = readPreference('housekeeper.locale')
export const locale = ref<Locale>(stored === 'en' || stored === 'fr' ? stored : 'zh-CN')
export const dark = ref(readPreference('housekeeper.theme') === 'dark')
watchEffect(() => {
  document.documentElement.lang = locale.value
  document.documentElement.dataset.theme = dark.value ? 'dark' : 'light'
  try {
    localStorage.setItem('housekeeper.locale', locale.value)
    localStorage.setItem('housekeeper.theme', document.documentElement.dataset.theme)
  } catch {
    /* 浏览器禁用存储时，仅在当前标签页生效。 */
  }
})
export function t(key: Message) {
  return locale.value === 'zh-CN' ? key : messages[key][locale.value]
}
function pick(zh: string, en: string, fr: string) {
  return { 'zh-CN': zh, en, fr }[locale.value]
}
export function perPage(n: number) {
  return pick('每页 ' + n + ' 条', n + ' per page', n + ' par page')
}
export function quantity(n: number) {
  return pick(n + ' 件', n + (n === 1 ? ' item' : ' items'), n + (n > 1 ? ' objets' : ' objet'))
}
export function summary(n: number, count: number) {
  return pick(
    '共 ' + n + ' 种物品，合计 ' + count + ' 件',
    n + (n === 1 ? ' type' : ' types') + ' · ' + quantity(count),
    n + (n > 1 ? ' types' : ' type') + ' · ' + quantity(count),
  )
}
export function expiryDate(end: string) {
  const date = new Date(end + 'T00:00:00').toLocaleDateString(locale.value)
  return pick(end + ' 到期', 'Expires ' + date, 'Échéance le ' + date)
}
export function expiryLabel(d: number) {
  if (!d) return t('今天到期')
  if (!Number.isFinite(d)) return t('长期有效')
  const n = Math.abs(d),
    days = n + (n === 1 ? ' day' : ' days'),
    jours = n + (n === 1 ? ' jour' : ' jours')
  return d < 0
    ? pick('已过期 ' + n + ' 天', 'Expired ' + days + ' ago', 'Expiré depuis ' + jours)
    : pick('剩 ' + n + ' 天', days + ' left', 'Dans ' + jours)
}
