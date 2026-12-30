import { computed, ref, watch, onBeforeUnmount, type Ref } from 'vue'
import { locale, t } from '../i18n'
import { notify } from '../composables/feedback'
import { recognitionEngine } from '../composables/useDictation'
import type { AssistantPlugin } from './index'
import { playing, speech, stop as stopSpeech } from './speech'

const active = ref(false)
export const conversation: AssistantPlugin = {
  id: 'conversation',
  permissions: ['使用麦克风与语音识别', '朗读回复内容'],
  name: '连续语音对话',
  description: '在聊天框点击开始对话，说完自动发送，播报后继续听。浏览器可能联网处理语音和回复。',
  available: window.isSecureContext && !!recognitionEngine && speech.available,
  stop() {
    active.value = false
  },
}

export function useConversation(
  enabled: Ref<boolean>,
  busy: Ref<boolean>,
  blocked: () => boolean,
  submit: (text: string) => Promise<void>,
) {
  const transcript = ref('')
  const listening = ref(false)
  const speaking = computed(() => playing.value !== undefined)
  const status = computed(() =>
    speaking.value
      ? t('正在播报…')
      : busy.value
        ? t('正在处理…')
        : blocked()
          ? t('请在卡片上确认或取消')
          : listening.value
            ? t('正在听，请说话…')
            : t('正在准备麦克风…'),
  )
  let engine: InstanceType<NonNullable<typeof recognitionEngine>> | undefined
  let timer = 0
  let idle = 0
  let sending = false
  function silence() {
    clearTimeout(timer)
    const old = engine
    engine = undefined
    listening.value = false
    transcript.value = ''
    old?.abort()
  }
  function end() {
    active.value = false
  }
  function fail(message: string) {
    end()
    notify(message, true)
  }
  function ready() {
    return (
      active.value && !document.hidden && !busy.value && !speaking.value && !blocked() && !sending
    )
  }
  function schedule() {
    silence()
    if (ready()) timer = window.setTimeout(listen, 420)
  }
  async function deliver(text: string) {
    if (!ready()) return
    if (
      /^(结束对话|退出语音对话|停止对话|end conversation|fin de conversation)[。！.!]?$/i.test(text)
    ) {
      end()
      return
    }
    if (text.length > 16000) return fail(t('已达到输入长度上限'))
    sending = true
    try {
      await submit(text)
    } catch {
      fail(t('无法连接服务，请重试'))
    } finally {
      sending = false
      schedule()
    }
  }
  function listen() {
    if (!recognitionEngine || !ready()) return
    try {
      const rec = new recognitionEngine()
      engine = rec
      rec.lang = { 'zh-CN': 'zh-CN', en: 'en-US', fr: 'fr-FR' }[locale.value]
      rec.continuous = false
      rec.interimResults = true
      let finalText = ''
      rec.onresult = ({ results }) => {
        if (engine !== rec) return
        const rows = Array.from(results)
        transcript.value = rows
          .map((r) => r[0].transcript)
          .join('')
          .trim()
        finalText = rows
          .filter((r) => r.isFinal)
          .map((r) => r[0].transcript)
          .join('')
          .trim()
      }
      rec.onerror = ({ error }) => {
        if (engine !== rec) return
        if (error === 'no-speech') {
          finalText = ''
          return
        }
        fail(
          error === 'not-allowed' || error === 'service-not-allowed'
            ? t('请允许浏览器使用麦克风和语音识别')
            : t('语音识别不可用，请检查网络或改用键盘'),
        )
      }
      rec.onend = () => {
        if (engine !== rec) return
        engine = undefined
        clearTimeout(timer)
        listening.value = false
        transcript.value = ''
        if (!finalText) {
          if (++idle >= 3) return fail(t('长时间未听到说话，已结束对话'))
          schedule()
          return
        }
        idle = 0
        void deliver(finalText)
      }
      rec.start()
      listening.value = true
      timer = window.setTimeout(() => fail(t('长时间未听到说话，已结束对话')), 60000)
    } catch {
      fail(t('语音识别不可用，请检查网络或改用键盘'))
    }
  }
  function start() {
    if (!enabled.value || active.value || busy.value || document.hidden) return
    stopSpeech()
    idle = 0
    active.value = true
    listen()
  }
  function hidden() {
    if (document.hidden) end()
  }
  function escape(e: KeyboardEvent) {
    if (e.key === 'Escape') end()
  }
  watch(
    active,
    (value) => {
      if (value) {
        document.addEventListener('visibilitychange', hidden)
        window.addEventListener('keydown', escape)
      } else {
        document.removeEventListener('visibilitychange', hidden)
        window.removeEventListener('keydown', escape)
        silence()
        stopSpeech()
      }
    },
    { flush: 'sync' },
  )
  watch(
    [busy, speaking, blocked],
    () => {
      if (active.value) schedule()
    },
    { flush: 'sync' },
  )
  onBeforeUnmount(end)
  return { active, transcript, status, speaking, start, end, skip: stopSpeech }
}
