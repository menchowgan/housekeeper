import { ref, watch, defineAsyncComponent } from 'vue'
import type { AssistantPlugin } from './index'
import { account } from '../stores/account'
import { locale, t } from '../i18n'
import { notify } from '../composables/feedback'
import { renderReply } from '../components/markdown'

const synth = window.speechSynthesis
const available = !!synth && typeof SpeechSynthesisUtterance !== 'undefined'
export const rates = [0.75, 1, 1.25, 1.5, 2]
export const rate = ref(1)
const key = () => 'hk.speech.rate.' + account.value?.id
watch(
  key,
  () => {
    try {
      const n = Number(localStorage.getItem(key()))
      rate.value = rates.includes(n) ? n : 1
    } catch {
      rate.value = 1
    }
  },
  { immediate: true, flush: 'sync' },
)
watch(
  rate,
  (value) => {
    try {
      localStorage.setItem(key(), String(value))
    } catch {
      /* Session only */
    }
  },
  { flush: 'sync' },
)
export const playing = ref<number>()
let current: SpeechSynthesisUtterance | undefined
export function stop() {
  if (!current) return
  current = undefined
  playing.value = undefined
  synth.cancel()
}

function chunks(source: string) {
  const root = document.createElement('template')
  root.innerHTML = renderReply(source)
  const body = root.content
  body.querySelectorAll('pre').forEach((el) => el.replaceWith(' '))
  body.querySelectorAll('br,td,th').forEach((el) => el.after(' '))
  const text = (body.textContent ?? '').replace(/https?:\/\/[^\s，。！？]+/gi, '').trim()
  const parts: string[] = []
  let part = ''
  for (const ch of text) {
    part += ch
    if (
      /[。！？!?\n]/.test(ch) ||
      part.length >= 160 ||
      (part.length >= 80 && /[，,；;.\s]/.test(ch))
    ) {
      if (part.trim()) parts.push(part.trim())
      part = ''
    }
  }
  if (part.trim()) parts.push(part.trim())
  return parts
}
export function speak(text: string, index: number, onFailure?: () => void) {
  stop()
  if (!available) return
  const parts = chunks(text)
  if (!parts.length) {
    notify(t('没有可朗读的正文'))
    return
  }
  const lang = locale.value === 'zh-CN' ? 'zh-CN' : locale.value === 'fr' ? 'fr-FR' : 'en-US'
  let cursor = 0
  function fail() {
    current = undefined
    playing.value = undefined
    onFailure?.()
    notify(t('无法播报，请检查浏览器语音权限与系统语音包。'), true)
  }
  function next() {
    if (cursor === parts.length) {
      current = undefined
      playing.value = undefined
      return
    }
    try {
      const line = new SpeechSynthesisUtterance(parts[cursor++])
      line.lang = lang
      line.rate = rate.value
      line.onend = () => {
        if (current === line) next()
      }
      line.onerror = () => {
        if (current === line) fail()
      }
      current = line
      playing.value = index
      synth.speak(line)
    } catch {
      fail()
    }
  }
  next()
}
export const speech: AssistantPlugin = {
  id: 'speech',
  permissions: ['朗读回复内容'],
  name: '语音播报',
  description:
    '回复完成后自动朗读，跳过代码块和网址。使用浏览器语音，部分系统声音可能联网处理正文。',
  available,
  settings: defineAsyncComponent(() => import('./SpeechSettings.vue')),
  onReply: speak,
  stop,
  action: (index) => (playing.value === index ? '停止朗读' : '朗读'),
  onAction: (text, index) => (playing.value === index ? stop() : speak(text, index)),
}
