import { computed, onBeforeUnmount, ref, type Ref } from 'vue'
import { locale, t } from '../i18n'

interface Recognition {
  lang: string
  continuous: boolean
  interimResults: boolean
  onresult: (event: { results: SpeechRecognitionResultList }) => void
  onerror: (event: { error: string }) => void
  onend: () => void
  start(): void
  stop(): void
  abort(): void
}
type Engine = new () => Recognition

const browser = window as Window & {
  SpeechRecognition?: Engine
  webkitSpeechRecognition?: Engine
}
export const recognitionEngine = browser.SpeechRecognition ?? browser.webkitSpeechRecognition

export function useDictation(draft: Ref<string>) {
  const Engine = recognitionEngine
  const state = ref<'idle' | 'starting' | 'listening' | 'ended' | 'stopping'>('idle')
  const active = computed(() => state.value !== 'idle')
  const notice = ref('')
  const bars = ref<number[]>([])
  let held: number | string | undefined
  let engine: Recognition | undefined
  let stream: MediaStream | undefined
  let context: AudioContext | undefined
  let frame = 0
  let timeout: number | undefined
  let transcript = ''

  function stopMeter() {
    cancelAnimationFrame(frame)
    stream?.getTracks().forEach((track) => track.stop())
    stream = undefined
    void context?.close().catch(() => {})
    context = undefined
  }
  function reset() {
    window.clearTimeout(timeout)
    held = undefined
    engine = undefined
    state.value = 'idle'
    stopMeter()
    window.removeEventListener('blur', cancel)
    document.removeEventListener('visibilitychange', hidden)
  }
  function hidden() {
    if (document.hidden) cancel()
  }
  function cancel() {
    const previous = engine
    reset()
    notice.value = ''
    previous?.abort()
  }
  onBeforeUnmount(cancel)

  function meter(audio: AudioContext, input: MediaStream) {
    const analyser = audio.createAnalyser()
    analyser.fftSize = 1024
    audio.createMediaStreamSource(input).connect(analyser)
    const samples = new Float32Array(analyser.fftSize)
    let last = 0
    function draw(now: number) {
      if (context !== audio) return
      if (now - last >= 32) {
        analyser.getFloatTimeDomainData(samples)
        let power = 0
        for (const sample of samples) power += sample * sample
        const rms = Math.sqrt(power / samples.length)
        const level = Math.min(1, Math.sqrt(Math.max(0, rms - 0.002) * 7))
        bars.value = [...bars.value.slice(1), 4 + level * 58]
        last = now
      }
      frame = requestAnimationFrame(draw)
    }
    frame = requestAnimationFrame(draw)
  }

  function finish() {
    reset()
    if (!transcript) {
      notice.value = t('没有听清，请重试')
      return
    }
    const separator = draft.value && !/\s$/.test(draft.value) ? ' ' : ''
    const text = draft.value + separator + transcript
    draft.value = text.slice(0, 16000).replace(/[\uD800-\uDBFF]$/, '')
    notice.value = text.length > 16000 ? t('已达到输入长度上限') : ''
  }

  function release(event: PointerEvent | KeyboardEvent) {
    if (held !== ('pointerId' in event ? event.pointerId : event.key)) return
    held = undefined
    if (state.value === 'starting') {
      cancel()
      return
    }
    if (state.value === 'ended') {
      finish()
      return
    }
    const previous = engine
    if (!previous) return
    state.value = 'stopping'
    stopMeter()
    timeout = window.setTimeout(() => {
      finish()
      previous.abort()
    }, 4000)
    try {
      previous.stop()
    } catch {
      finish()
      previous.abort()
    }
  }

  async function press(event: PointerEvent | KeyboardEvent) {
    if (active.value) return
    if ('pointerId' in event) {
      if (event.button !== 0 || !event.isPrimary) return
      ;(event.currentTarget as HTMLElement).setPointerCapture(event.pointerId)
      held = event.pointerId
    } else {
      if (event.repeat) return
      held = event.key
    }
    notice.value = ''
    if (!window.isSecureContext) notice.value = t('语音输入需要 HTTPS 或本机访问')
    else if (!Engine || !navigator.mediaDevices?.getUserMedia || !window.AudioContext)
      notice.value = t('此浏览器不支持语音输入，请使用键盘输入')
    else if (draft.value.length >= 16000) notice.value = t('已达到输入长度上限')
    if (notice.value || !Engine) {
      held = undefined
      return
    }

    state.value = 'starting'
    transcript = ''
    bars.value = Array(39).fill(4)
    window.addEventListener('blur', cancel)
    document.addEventListener('visibilitychange', hidden)
    const recognizer = new Engine()
    engine = recognizer
    try {
      const audio = new AudioContext()
      context = audio
      void audio.resume().catch(() => {})
      const input = await navigator.mediaDevices.getUserMedia({ audio: true })
      if (engine !== recognizer) {
        input.getTracks().forEach((track) => track.stop())
        return
      }
      stream = input
      meter(audio, input)
      recognizer.lang = { 'zh-CN': 'zh-CN', en: 'en-US', fr: 'fr-FR' }[locale.value]
      recognizer.continuous = true
      recognizer.interimResults = true
      recognizer.onresult = ({ results }) => {
        if (engine === recognizer)
          transcript = Array.from(results, (result) => result[0].transcript)
            .join('')
            .trim()
      }
      recognizer.onend = () => {
        if (engine !== recognizer) return
        if (state.value === 'stopping') finish()
        else {
          stopMeter()
          state.value = 'ended'
        }
      }
      recognizer.onerror = ({ error }) => {
        if (engine !== recognizer) return
        reset()
        if (error === 'not-allowed' || error === 'service-not-allowed')
          notice.value = t('请允许浏览器使用麦克风和语音识别')
        else if (error === 'audio-capture') notice.value = t('麦克风不可用，请检查设备')
        else if (error === 'no-speech') notice.value = t('没有听清，请重试')
        else notice.value = t('语音识别不可用，请检查网络或改用键盘')
      }
      recognizer.start()
      state.value = 'listening'
    } catch (error) {
      if (engine !== recognizer) return
      reset()
      notice.value =
        error instanceof DOMException && error.name === 'NotAllowedError'
          ? t('请允许浏览器使用麦克风和语音识别')
          : t('麦克风不可用，请检查设备')
    }
  }
  function interrupt(event: PointerEvent) {
    if (event.pointerId === held) cancel()
  }
  return { active, state, notice, bars, press, release, interrupt, cancel }
}
