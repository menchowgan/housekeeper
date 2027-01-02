<script setup lang="ts">
import { useConversation } from '../plugins/conversation'
import { activePlugins, replyCompleted, stopPlugins } from '../plugins'
import { askAboutSpace, type SpaceQuestion } from '../plugins/space'
import { provide, computed, nextTick, onMounted, onBeforeUnmount, ref, watch } from 'vue'
import ChatAuditPanel, { type ChatTrace, type DebugTurn } from '../components/ChatAuditPanel.vue'
import SpaceResults, { type LocationResult } from '../components/SpaceResults.vue'
import MarkdownReply from '../components/MarkdownReply.vue'
import PromptBinding from '../components/PromptBinding.vue'
import MemoryPanel from '../components/MemoryPanel.vue'
import SessionList, { type Session } from '../components/SessionList.vue'
import BaseDialog from '../components/BaseDialog.vue'
import SettingsTabs, { type SettingsTab } from '../components/SettingsTabs.vue'
import { account, settings, activeProvider, providerName } from '../stores/session'
import { request } from '../api/client'
import { useDictation } from '../composables/useDictation'
import { useSubmit } from '../composables/useSubmit'
import PageHeader from '../components/PageHeader.vue'
import { inventory, memory, debug, summarize } from '../stores/assistantPreferences'
import AppIcon from '../components/AppIcon.vue'
import StockConfirmation from '../components/StockConfirmation.vue'
import { confirmStock, review, type Entry, type Proposal } from './inventoryProposal'
import { locale, t } from '../i18n'

const { busy, error, run } = useSubmit()
interface Usage {
  input: number | null
  output: number | null
  total: number | null
}
interface Digest {
  text: string
  covered: number
  inventory: boolean
  partial: boolean
}
interface Turn {
  digest?: Digest
  summaryFailed?: boolean
  diagnostic?: DebugTurn
  recall?: {
    hits: { sessionId: string; text: string; score: number }[]
    unavailable: boolean
    indexing: boolean
  }
  usage?: Usage
  question: string
  answer: string
  inventory: boolean
  scopeLabel?: string
  locations?: LocationResult[]
  proposal?: Proposal
}
const turns = ref<Turn[]>([])
const inspected = ref<DebugTurn>()
const failedStage = ref('')
const away = ref(false)
const topFade = ref(0)
const generating = ref(false)
const interrupted = ref<{ question: string; text: string; replace: boolean; stopped: boolean }>()
const copied = ref<Turn>()
const manualCopy = ref('')
let copyTimer: number | undefined
onBeforeUnmount(() => window.clearTimeout(copyTimer))
async function copyReply(turn: Turn) {
  try {
    await navigator.clipboard.writeText(turn.answer)
    copied.value = turn
    window.clearTimeout(copyTimer)
    copyTimer = window.setTimeout(() => (copied.value = undefined), 1800)
  } catch {
    manualCopy.value = turn.answer
  }
}
function fill(text: string) {
  if (inCall.value || busy.value || dictating.value || draft.value.trim()) return
  draft.value = text
  editor.value?.focus()
}
function trackScroll() {
  const el = history.value
  if (!el) return
  away.value = el.scrollHeight - el.scrollTop - el.clientHeight > 80
  topFade.value = Math.min(1, Math.max(0, el.scrollTop / 32))
}
function dismissInterruption() {
  interrupted.value = undefined
  error.value = ''
}
function stopGeneration() {
  controller?.abort()
}
function resetInteraction(keepConversation = false) {
  stopPlugins(keepConversation)
  interrupted.value = undefined
  copied.value = undefined
  manualCopy.value = ''
  away.value = false
}
function clearDiagnostics() {
  inspected.value = undefined
  failedStage.value = ''
  for (const turn of turns.value) turn.diagnostic = undefined
}
watch(debug, clearDiagnostics)
watch([inventory, memory, summarize], clearDiagnostics)

function resolveProposal(turn: Turn, confirm: boolean, stock?: Entry[]) {
  return run(async () => {
    if (!turn.proposal || !inventory.value) return
    stopPlugins(true)
    if (confirm && turn.proposal.change.action === 'add') {
      if (!stock) return
      turn.answer = (await confirmStock(stock, turn.proposal.operationId!)) + '\n' + t('已入库')
    } else {
      if (confirm) await review(turn.proposal, turn.answer)
      turn.answer +=
        '\n' +
        (confirm
          ? turn.proposal.change.action === 'remind'
            ? t('已添加提醒')
            : t('已执行')
          : t('已取消'))
    }
    const feedback = turn.answer.split('\n').at(-1)
    turn.proposal = undefined
    if (feedback) replyCompleted(feedback, turns.value.indexOf(turn), inCall.value)
    savedCount = Math.min(savedCount, turns.value.indexOf(turn))
    await saveSession()
  })
}
const settingsTab = ref<SettingsTab>('assistant')
function openSettings(tab: SettingsTab) {
  settingsTab.value = tab
  configuring.value = true
}
const managing = ref(false)
function clearPreviews() {
  clearDiagnostics()
  for (const turn of turns.value) turn.recall = undefined
}
const pending = ref('')
const partial = ref('')
const fadeMs = 220

function createReveal(signal: AbortSignal) {
  const reduced = window.matchMedia('(prefers-reduced-motion: reduce)')
  const queue: string[] = []
  let timer: number | undefined
  let finish: (() => void) | undefined
  let lastPaint = 0
  let tailSteps = 12

  function paint() {
    const log = history.value
    const follow = log && log.scrollHeight - log.scrollTop - log.clientHeight < 80
    const instant = reduced.matches || document.hidden
    // Accelerate large bursts and bound the tail once the server finishes.
    const count = instant
      ? queue.length
      : Math.ceil(queue.length / (finish ? Math.max(1, tailSteps--) : 12))
    const text = queue.splice(0, count).join('')
    partial.value += text
    lastPaint = instant ? 0 : performance.now()
    if (follow) void scrollChat()
    timer = window.setTimeout(tick, 32)
  }

  function tick() {
    timer = undefined
    if (queue.length) paint()
    else if (finish) {
      const remaining = lastPaint ? fadeMs - (performance.now() - lastPaint) : 0
      if (remaining > 0 && !document.hidden) timer = window.setTimeout(finish, remaining)
      else finish()
    }
  }

  function stop() {
    window.clearTimeout(timer)
    finish?.()
  }
  signal.addEventListener('abort', stop, { once: true })
  return {
    append(text: string) {
      if (!text || signal.aborted) return
      for (const char of text) queue.push(char)
      if (timer === undefined) paint()
    },
    drain() {
      return new Promise<void>((resolve) => {
        finish = resolve
        if (signal.aborted) resolve()
        else if (timer === undefined) tick()
      })
    },
    stop,
  }
}
let controller: AbortController | undefined
onBeforeUnmount(() => controller?.abort())
const configuring = ref(false)
const draft = ref('')
const scope = ref<SpaceQuestion>()
function applyScope(place: SpaceQuestion) {
  scope.value = place
  draft.value = place.question
  void nextTick(() => editor.value?.focus({ preventScroll: true }))
}
provide(askAboutSpace, place => {
  if (!inventory.value || busy.value || dictating.value || inCall.value || unsaved.value) return false
  applyScope({ ...place, question: draft.value || place.question })
  return true
})
watch(inventory, allowed => { if (!allowed) scope.value = undefined })
const {
  active: dictating,
  state: voiceState,
  notice: voiceNotice,
  bars: voiceBars,
  press: pressVoice,
  release: releaseVoice,
  interrupt: interruptVoice,
  cancel: cancelVoice,
} = useDictation(draft)
watch(
  dictating,
  (active) => {
    if (active) stopPlugins()
  },
  { flush: 'sync' },
)
onBeforeUnmount(() => stopPlugins())

watch(
  draft,
  () => {
    if (editor.value) resize()
  },
  { flush: 'post' },
)

const toolsOpen = ref(false)
const editor = ref<HTMLTextAreaElement>()
const history = ref<HTMLElement>()

function resize() {
  const input = editor.value!
  input.style.height = 'auto'
  input.style.height = input.scrollHeight + 'px'
}

onMounted(() => window.addEventListener('resize', resize))
onBeforeUnmount(() => window.removeEventListener('resize', resize))

const narrow = window.matchMedia('(max-width: 900px)')
const mobile = ref(narrow.matches)
const collapsed = ref(false)
const sessionLabel = computed(() => t(collapsed.value ? '展开会话列表' : '收起会话列表'))
const sessionPreference = computed(() => 'hk.sessions.collapsed.' + account.value?.id)
watch(
  sessionPreference,
  (key) => {
    try {
      collapsed.value = localStorage.getItem(key) === 'true'
    } catch {
      collapsed.value = false
    }
  },
  { immediate: true },
)
function toggleSessions() {
  collapsed.value = !collapsed.value
  try {
    localStorage.setItem(sessionPreference.value, String(collapsed.value))
  } catch {
    /* Collapsing also works when storage is disabled. */
  }
}
const drawer = ref(false)
function layoutChanged() {
  mobile.value = narrow.matches
  drawer.value = false
}
onMounted(() => narrow.addEventListener('change', layoutChanged))
onBeforeUnmount(() => narrow.removeEventListener('change', layoutChanged))
const sessions = ref<Session[]>([])
const current = ref('')
const emit = defineEmits<{ sessionTitle: [title: string] }>()
watch(
  () => sessions.value.find(s => s.id === current.value)?.title || t('新建会话'),
  title => emit('sessionTitle', title),
  { immediate: true },
)
const deleting = ref<Session>()
const forgetMemories = ref(false)
const memoryCount = ref<number>()
async function confirmRemoval(session: Session) {
  forgetMemories.value = false
  memoryCount.value = undefined
  deleting.value = session
  try {
    const count = await request<number>(sessionPath + '/' + session.id + '/memory-count')
    if (deleting.value?.id === session.id) memoryCount.value = count
  } catch {
    // The deletion choice is available even when the count cannot be loaded.
  }
}
const unsaved = ref('')
const sessionPath = '/assistant/sessions'
let revision = 0
let savedCount = 0
watch(
  [current, locale, busy, configuring, managing, drawer, deleting, () => settings.value?.provider],
  cancelVoice,
)

function remember() {
  try {
    localStorage.setItem(
      'hk.chat.' + account.value?.id + '.' + settings.value?.provider,
      current.value,
    )
  } catch {
    /* Storage may be disabled. */
  }
}

function showSession(id = '', messages: Turn[] = [], version = 0, keepConversation = false) {
  resetInteraction(keepConversation)
  clearDiagnostics()
  current.value = id
  revision = version
  savedCount = messages.length
  turns.value = messages
  draft.value = ''
  unsaved.value = ''
  remember()
  void scrollChat()
  void nextTick(() => {
    if (editor.value) resize()
  })
}

async function openSession(id: string) {
  scope.value = undefined
  if (!id) return showSession()
  const result = await request<{ revision: number; turns: Turn[] }>(sessionPath + '/' + id)
  showSession(id, result.turns, result.revision)
}

async function createSession(keepConversation = false) {
  const session = await request<Session>(sessionPath, 'POST', {
    provider: settings.value!.provider,
  })
  sessions.value.unshift(session)
  showSession(session.id, [], 0, keepConversation)
}

async function ensurePromptSession() {
  const original = draft.value
  if (!current.value) await createSession()
  draft.value = original
  return current.value
}

function questionWithPlace(turn: Turn) {
  const title = turn.scopeLabel ? '[' + turn.scopeLabel + '] ' + turn.question : turn.question
  return title.length <= 16000 ? title : turn.question
}

async function saveSession(extract = memory.value) {
  try {
    // Unconfirmed inventory actions must never become executable after reopening.
    const from = Math.min(savedCount, Math.max(0, turns.value.length - 1))
    savedCount = from
    const messages = turns.value
      .slice(from)
      .map(turn => ({
        digest: turn.digest,
        question: questionWithPlace(turn),
        answer: turn.proposal ? turn.answer + '\n' + t('已取消') : turn.answer,
        inventory: turn.inventory,
        usage: turn.usage,
      }))
    await request(sessionPath + '/' + current.value, 'PUT', {
      revision,
      from,
      turns: messages,
      extract,
    })
    revision++
    savedCount = from + messages.length
    const title = Array.from(turns.value[0] ? questionWithPlace(turns.value[0]) : '')
      .slice(0, 60)
      .join('')
    sessions.value = [
      { id: current.value, title, updatedAt: Date.now() },
      ...sessions.value.filter((s) => s.id !== current.value),
    ]
    unsaved.value = ''
  } catch (e) {
    unsaved.value = t('会话未保存') + ' · ' + (e instanceof Error ? e.message : '')
  }
}

function changeSession(id: string) {
  drawer.value = false
  if (id !== current.value) void run(() => openSession(id))
}

function newChat() {
  drawer.value = false
  scope.value = undefined
  void run(createSession)
}

function deleteSession() {
  const target = deleting.value
  if (!target) return
  deleting.value = undefined
  drawer.value = false
  void run(async () => {
    const suffix = forgetMemories.value ? '?forgetMemories=true' : ''
    await request(sessionPath + '/' + target.id + suffix, 'DELETE')
    sessions.value = sessions.value.filter((s) => s.id !== target.id)
    clearDiagnostics()
    if (target.id !== current.value) {
      if (!suffix) return
      for (const turn of turns.value) {
        if (turn.recall)
          turn.recall.hits = turn.recall.hits.filter((hit) => hit.sessionId !== target.id)
      }
      return
    }
    scope.value = undefined
    showSession()
    if (sessions.value.length) await openSession(sessions.value[0].id)
  })
}

function clearChat() {
  void run(async () => {
    resetInteraction()
    turns.value = []
    await saveSession()
  })
}

watch(
  () => settings.value?.provider,
  (provider) => {
    resetInteraction()
    scope.value = undefined
    sessions.value = []
    turns.value = []
    current.value = ''
    unsaved.value = ''
    draft.value = ''
    if (!provider) return
    void run(async () => {
      sessions.value = await request<Session[]>(
        sessionPath + '?provider=' + encodeURIComponent(provider),
      )
      let last = ''
      try {
        last = localStorage.getItem('hk.chat.' + account.value?.id + '.' + provider) ?? ''
      } catch {
        /* Use the most recent session. */
      }
      const state = window.history.state
      const place = state?.spacePlace as SpaceQuestion | undefined
      if (place) window.history.replaceState({ ...state, spacePlace: null, spaceOwner: null }, '')
      if (state?.spaceOwner === account.value?.id && inventory.value && place &&
          ['room', 'furniture'].includes(place.kind) && Number.isSafeInteger(place.id) &&
          typeof place.label === 'string' && typeof place.question === 'string') {
        showSession()
        applyScope(place)
      } else {
        await openSession(sessions.value.find(s => s.id === last)?.id ?? sessions.value[0]?.id ?? '')
      }
    })
  },
  { immediate: true },
)

const conversationEnabled = computed(() => activePlugins.value.some((p) => p.id === 'conversation'))
const cardOnly = () => {
  const action = turns.value.at(-1)?.proposal?.change.action
  return !!action && !['update', 'remind'].includes(action)
}
const {
  active: inCall,
  transcript,
  status: callStatus,
  speaking,
  start: startCall,
  end: endCall,
  skip: skipSpeech,
} = useConversation(conversationEnabled, busy, cardOnly, async (text) => {
  draft.value = text
  await send()
  if (error.value || interrupted.value || unsaved.value || draft.value) endCall()
})
watch(
  inCall,
  (active) => {
    if (!active && generating.value) stopGeneration()
  },
  { flush: 'sync' },
)
watch(
  [locale, configuring, managing, drawer, deleting, inventory, () => account.value?.id],
  () => endCall(),
  { flush: 'sync' },
)
function beginConversation() {
  if (!settings.value?.hasKey) return openSettings('model')
  voiceNotice.value = ''
  startCall()
}

function handleEnter(event: KeyboardEvent) {
  if (event.isComposing) return
  event.preventDefault()
  send()
}

async function scrollChat() {
  await nextTick()
  if (history.value) history.value.scrollTop = history.value.scrollHeight
}

function cancelPending() {
  for (const turn of turns.value) {
    if (turn.proposal) {
      turn.answer += '\n' + t('已取消')
      turn.proposal = undefined
    }
  }
}
watch(inventory, cancelPending)

const recipesEnabled = ref(false)
watch([inventory, configuring], async ([allowed, editing], _, cleanup) => {
  recipesEnabled.value = false
  if (!allowed || editing) return
  let active = true
  cleanup(() => { active = false })
  try {
    const plugins = await request<{ id: string; enabled: boolean }[]>('/plugins')
    if (active) recipesEnabled.value = plugins.some(p => p.id === 'recipes' && p.enabled)
  } catch {
    // Optional suggestions must not block normal chat.
  }
}, { immediate: true })

function suggestMeal() {
  if (!inventory.value || !recipesEnabled.value || draft.value.trim() || busy.value || dictating.value || inCall.value) return
  draft.value = t('帮我推荐菜谱')
  void send()
}

async function send(replace = false) {
  const last = turns.value[turns.value.length - 1]
  if (replace && (!last || last.proposal || draft.value.trim())) return
  const question = replace ? last.question : draft.value.trim()
  if (!question || busy.value || dictating.value) return
  if (
    !replace &&
    last?.proposal &&
    inventory.value &&
    ['update', 'remind'].includes(last.proposal.change.action)
  ) {
    const command = question.replace(/[。！!,.，\s]+$/u, '').toLowerCase()
    const confirm = [
      '确认',
      '确认执行',
      '确认添加提醒',
      '确认修改',
      'confirm',
      'confirmer',
    ].includes(command)
    if (confirm || ['取消', '取消操作', 'cancel', 'annuler'].includes(command)) {
      draft.value = ''
      await resolveProposal(last, confirm)
      return
    }
  }
  if (!settings.value?.hasKey) {
    openSettings('model')
    return
  }
  const voiceTurn = inCall.value
  stopPlugins(true)
  interrupted.value = undefined
  failedStage.value = ''
  cancelPending()
  partial.value = ''
  const memoryAtSend = memory.value
  pending.value = question
  draft.value = ''
  await nextTick()
  if (!editor.value) return
  resize()
  await scrollChat()
  if (voiceTurn && !inCall.value) {
    pending.value = ''
    draft.value = question
    return
  }
  await run(async () => {
    controller = new AbortController()
    const signal = controller.signal
    generating.value = true
    if (!current.value) await createSession(inCall.value)
    if (signal.aborted) return
    const reveal = createReveal(controller.signal)
    const inventoryAtSend = inventory.value
    const place = inventoryAtSend ? scope.value : undefined
    const context = replace ? turns.value.slice(0, -1) : turns.value
    const eligible = context.filter((turn) => inventoryAtSend || !turn.inventory)
    const useSummary = summarize.value
    // Offsets count only history allowed under the same inventory permission.
    const prior = useSummary
      ? [...eligible]
          .reverse()
          .find(
            (turn) =>
              turn.digest?.inventory === inventoryAtSend && turn.digest.covered <= eligible.length,
          )?.digest
      : undefined
    const offset = useSummary
      ? Math.max(prior?.covered ?? 0, eligible.length - 60)
      : Math.max(0, eligible.length - Math.min(50, settings.value!.rounds))
    const sent = eligible.slice(offset)
    const started = performance.now()
    let clientFirst: number | undefined
    const elapsed = () => Math.round(performance.now() - started)
    failedStage.value = ''
    const result = await request<
      Pick<Turn, 'answer' | 'proposal' | 'usage' | 'recall' | 'locations'> & {
        audit?: ChatTrace
        digest?: { text: string; added: number; partial: boolean; unavailable: boolean }
      }
    >(
      '/assistant/chat',
      'POST',
      {
        question,
        sessionId: current.value,
        regenerate: !!replace,
        provider: settings.value!.provider,
        model: settings.value!.model,
        inventory: inventoryAtSend,
        scope: place ? { kind: place.kind, id: place.id } : undefined,
        memory: memoryAtSend && memory.value,
        debug: debug.value,
        summarize: useSummary,
        priorSummary: prior?.text,
        history: sent.map(turn => ({ question: questionWithPlace(turn), answer: turn.answer })),
      },
      account.value?.id,
      {
        signal: controller.signal,
        delta(text) {
          clientFirst ??= elapsed()
          reveal.append(text)
        },
        failure(stage, ms, status) {
          if (debug.value)
            failedStage.value = [stage, ms + ' ms', status ? 'HTTP ' + status : '']
              .filter(Boolean)
              .join(' · ')
        },
      },
    ).catch((error) => {
      reveal.stop()
      throw error
    })
    const diagnostic =
      debug.value && result.audit
        ? {
            trace: result.audit,
            clientMs: elapsed(),
            clientFirst,
            excluded: context.length - eligible.length,
            trimmed: eligible.length - sent.length,
          }
        : undefined
    if (result.proposal) reveal.stop()
    else await reveal.drain()
    if (signal.aborted) return
    const proposal = inventory.value ? result.proposal : undefined
    const answer = proposal ? await review(proposal) : result.answer
    if (signal.aborted) return
    const note = result.digest
    const digest: Digest | undefined =
      note?.text && !note.unavailable
        ? {
            text: note.text,
            covered: offset + note.added,
            inventory: inventoryAtSend,
            partial: note.partial || !!prior?.partial || offset > (prior?.covered ?? 0),
          }
        : undefined
    if (replace) turns.value.pop()
    turns.value.push({
      question,
      answer,
      proposal,
      inventory: inventoryAtSend,
      scopeLabel: place?.label,
      locations: inventory.value ? result.locations : undefined,
      usage: result.usage,
      recall: result.recall,
      digest,
      summaryFailed: note?.unavailable,
      diagnostic,
    })
    replyCompleted(
      proposal && proposal.change.action !== 'delete'
        ? answer.replace(/ · #\d+$/gm, '').replaceAll(' → ', ' ' + t('改为') + ' ') +
            '。' +
            t('请确认以上信息。')
        : answer,
      turns.value.length - 1,
      inCall.value,
    )
  })
  if (turns.value.length > 20) turns.value[turns.value.length - 21].diagnostic = undefined
  const stopped = controller?.signal.aborted ?? false
  generating.value = false
  controller = undefined
  if (stopped) error.value = ''
  if (stopped || error.value) {
    interrupted.value = { question, text: partial.value, replace, stopped }
    if (!replace) draft.value = question
  }
  pending.value = ''
  partial.value = ''
  if (!interrupted.value) await run(() => saveSession(memoryAtSend && memory.value))
  if (!away.value) await scrollChat()
  else await nextTick(trackScroll)
  if (editor.value && !inCall.value) {
    resize()
    editor.value.focus({ preventScroll: true })
  }
}
</script>

<template>
  <div class="assistant-page">
    <PageHeader
      :subtitle="settings ? providerName(settings.provider) + ' · ' + settings.model : ''"
    >
      <div class="actions">
        <button
          v-if="mobile"
          class="toggle"
          :aria-label="t('会话列表')"
          :title="t('会话列表')"
          :aria-expanded="drawer"
          @click="drawer = true"
        >
          <svg
            width="19"
            height="19"
            viewBox="0 0 24 24"
            fill="none"
            stroke="currentColor"
            stroke-width="1.8"
            aria-hidden="true"
          >
            <rect x="3" y="4" width="18" height="16" rx="3" />
            <path d="M10 4v16M6 8h1M6 12h1" />
          </svg>
          <span>{{ t('会话列表') }}</span>
        </button>
        <button
          v-if="mobile"
          :disabled="busy || !settings || !!unsaved"
          :aria-label="t('新建会话')"
          :title="t('新建会话')"
          @click="newChat"
        >
          <AppIcon name="plus" :size="18" />
        </button>
        <button :disabled="busy" @click="managing = true">{{ t('记忆管理') }}</button>
        <button v-if="turns.length" :disabled="busy" @click="clearChat">{{ t('清空对话') }}</button>
      </div>
    </PageHeader>
    <div class="workspace" :class="{ split: !mobile, compact: !mobile && collapsed }">
      <component
        v-if="!mobile || drawer"
        :is="mobile ? BaseDialog : 'div'"
        v-bind="
          mobile
            ? {}
            : { class: 'session-panel panel-wash', role: 'complementary', 'aria-label': t('会话列表') }
        "
        :title="mobile ? t('会话列表') : undefined"
        :drawer="mobile || undefined"
        @close="drawer = false"
      >
        <button
          v-if="!mobile"
          type="button"
          class="nav-toggle"
          aria-controls="chat-sessions"
          :aria-expanded="!collapsed"
          :aria-label="sessionLabel"
          :title="sessionLabel"
          @click="toggleSessions"
        >
          <AppIcon name="right" :size="16" />
        </button>
        <SessionList
          id="chat-sessions"
          :compact="!mobile && collapsed"
          :sessions="sessions"
          :current="current"
          :locked="busy || !settings || !!unsaved"
          @create="newChat"
          @select="changeSession"
          @remove="confirmRemoval"
        />
      </component>
      <div class="conversation" :style="{ '--top-fade': topFade }">
        <section
          ref="history"
          @scroll="trackScroll"
          class="chat panel-wash"
          role="log"
          :aria-label="t('AI助手')"
        >
          <div v-if="!turns.length && !pending" class="intro">
            <img src="../assets/assistant-bot.svg" width="144" height="128" alt="" />
            <h2>{{ t('今天想了解什么？') }}</h2>
            <button v-if="!settings?.hasKey" @click="openSettings('model')">
              {{ t('请先在模型设置中填写 API Key') }}
            </button>
            <div v-else class="quick">
              <button
                v-if="recipesEnabled && inventory && !scope"
                :disabled="inCall || busy || dictating || !!draft.trim()"
                @click="suggestMeal"
              >{{ t('帮我推荐菜谱') }}</button>
              <button
                v-for="label in scope && inventory ? [t('这里有哪些物品？'), t('未来七天有哪些物品到期？'), t('帮我检查需要补货的物品')] : inventory
                  ? [t('未来七天有哪些物品到期？'), t('帮我检查需要补货的物品')]
                  : [t('帮我制定一周清洁计划'), t('厨房收纳有哪些技巧？')]"
                :key="label"
                :disabled="inCall || busy || dictating || !!draft.trim()"
                @click="fill(label)"
              >
                {{ label }}
              </button>
            </div>
          </div>
          <template v-for="(turn, index) in turns" :key="index">
            <p class="question">{{ questionWithPlace(turn) }}</p>
            <div>
              <strong>
                <AppIcon name="assistant" />
                {{ t('AI助手') }}
                <small class="usage muted">
                  <template v-if="turn.usage?.total != null">
                    <span v-if="turn.usage.input != null">
                      {{ t('输入') }} {{ turn.usage.input.toLocaleString(locale) }}
                    </span>
                    <span v-if="turn.usage.output != null">
                      {{ t('输出') }} {{ turn.usage.output.toLocaleString(locale) }}
                    </span>
                    <b>{{ t('合计') }} {{ turn.usage.total.toLocaleString(locale) }} Tokens</b>
                  </template>
                  <template v-else>{{ t('本轮 Token 用量未知') }}</template>
                </small>
              </strong>
              <StockConfirmation
                v-if="inventory && turn.proposal?.change.action === 'add'"
                :proposal="turn.proposal"
                :busy="busy"
                @confirm="resolveProposal(turn, true, $event)"
                @cancel="resolveProposal(turn, false)"
              />
              <div v-else-if="turn.proposal" class="proposal-preview">
                <strong>{{ t('待确认') }}</strong>
                <p class="answer">{{ turn.answer }}</p>
                <small
                  v-if="['update', 'remind'].includes(turn.proposal.change.action)"
                  class="muted"
                >
                  {{ t('也可以语音输入「确认」或「取消」后发送。') }}
                </small>
              </div>
              <MarkdownReply v-else :source="turn.answer" />
              <SpaceResults v-if="inventory && turn.locations?.length" :rows="turn.locations" />
              <div class="reply-actions">
                <template v-for="plugin in activePlugins" :key="plugin.id">
                  <button
                    v-if="plugin.action && plugin.onAction"
                    :class="{ 'reply-icon': plugin.id === 'speech' }"
                    :aria-label="t(plugin.action(index))"
                    :disabled="inCall || generating || dictating"
                    @click="plugin.onAction(turn.answer, index)"
                  >
                    <AppIcon v-if="plugin.id === 'speech'" :name="plugin.action(index) === '停止朗读' ? 'stop' : 'speaker'" :size="18" />
                    <template v-else>{{ t(plugin.action(index)) }}</template>
                  </button>
                </template>
                <template v-if="turn.proposal?.change.action !== 'add'">
                  <button
                    class="reply-icon"
                    :aria-label="copied === turn ? t('已复制') : t('复制回复')"
                    @click="copyReply(turn)"
                  >
                    <AppIcon :name="copied === turn ? 'check' : 'copy'" :size="18" />
                  </button>
                  <template v-if="index === turns.length - 1 && !turn.proposal">
                    <button
                      :disabled="inCall || busy || dictating || !!draft.trim()"
                      class="reply-icon"
                      :aria-label="t('编辑后追问')"
                      @click="fill(turn.question)"
                    >
                      <AppIcon name="edit" :size="18" />
                    </button>
                    <button
                      :disabled="inCall || busy || dictating || !!draft.trim()"
                      class="reply-icon"
                      :aria-label="t('重新生成')"
                      @click="send(true)"
                    >
                      <AppIcon name="reload" :size="18" />
                    </button>
                  </template>
                </template>
              </div>
              <div v-if="summarize && (turn.digest || turn.summaryFailed)" class="recall muted">
                <span v-if="turn.summaryFailed">{{ t('本轮总结未更新，已继续对话') }}</span>
                <details v-else-if="turn.digest && turn.digest.inventory === inventory">
                  <summary>
                    {{ t('上下文总结') }} · {{ t('截至第') }} {{ turn.digest.covered }}
                    {{ t('轮') }}
                  </summary>
                  <blockquote>{{ turn.digest.text }}</blockquote>
                  <small v-if="turn.digest.partial">{{ t('部分内容因长度限制被省略') }}</small>
                </details>
              </div>
              <div v-if="turn.recall" class="recall muted">
                <span v-if="turn.recall.unavailable">
                  {{ t('记忆检索暂不可用，本轮未使用记忆') }}
                </span>
                <template v-else>
                  <details v-if="turn.recall.hits.length">
                    <summary>{{ t('召回记忆') }} · {{ turn.recall.hits.length }}</summary>
                    <blockquote v-for="(hit, n) in turn.recall.hits" :key="n">
                      {{ hit.text }}
                      <small :title="hit.sessionId">
                        ID: {{ hit.sessionId.slice(0, 8) }} · {{ t('相似度') }}
                        {{ hit.score.toFixed(2) }}
                      </small>
                    </blockquote>
                  </details>
                  <span v-else>{{ t('本轮未引用记忆') }}</span>
                  <span v-if="turn.recall.indexing">· {{ t('历史索引分批建立中') }}</span>
                </template>
              </div>
              <button
                v-if="debug && turn.diagnostic"
                type="button"
                class="inspect"
                aria-haspopup="dialog"
                @click="inspected = turn.diagnostic"
              >
                <svg
                  viewBox="0 0 24 24"
                  fill="none"
                  stroke="currentColor"
                  stroke-width="2"
                  width="16"
                  height="16"
                  aria-hidden="true"
                >
                  <path d="M2 12h5l3-8 4 16 3-8h5" />
                </svg>
                {{ t('运行详情') }} · {{ turn.diagnostic.trace.totalMs }} ms
              </button>
              <div
                v-if="turn.proposal && inventory && turn.proposal.change.action !== 'add'"
                class="actions"
              >
                <button :disabled="busy" @click="resolveProposal(turn, false)">
                  {{ t('取消') }}
                </button>
                <button
                  :class="turn.proposal.change.action === 'delete' ? 'danger' : 'primary'"
                  :disabled="busy"
                  @click="resolveProposal(turn, true)"
                >
                  {{
                    turn.proposal.change.action === 'delete'
                      ? t('确认删除')
                      : turn.proposal.change.action === 'remind'
                        ? t('确认添加提醒')
                        : t('确认执行')
                  }}
                </button>
              </div>
            </div>
          </template>
          <template v-if="pending">
            <p class="question">{{ pending }}</p>
            <div v-if="partial">
              <strong>
                <AppIcon name="assistant" />
                {{ t('AI助手') }}
              </strong>
              <MarkdownReply :source="partial" :fade-ms="fadeMs" />
            </div>
            <p v-else class="muted">{{ t('正在回复…') }}</p>
          </template>
          <div v-if="interrupted" role="status">
            <strong>{{ interrupted.stopped ? t('已停止生成') : t('回复中断') }}</strong>
            <MarkdownReply v-if="interrupted.text" :source="interrupted.text" />
            <div class="reply-actions">
              <button
                :disabled="
                  busy ||
                  dictating ||
                  (interrupted.replace ? !!draft.trim() : draft.trim() !== interrupted.question)
                "
                @click="send(interrupted.replace)"
              >
                {{ t('重试') }}
              </button>
              <button @click="dismissInterruption">
                {{ t('关闭') }}
              </button>
            </div>
          </div>
          <div v-if="unsaved" role="alert">
            {{ unsaved }}
            <button :disabled="busy" @click="run(saveSession)">{{ t('重试') }}</button>
          </div>
          <p v-if="error" role="alert">
            {{ error }}
            <small v-if="debug && failedStage">{{ t('失败阶段') }} · {{ failedStage }}</small>
          </p>
        </section>
        <div class="input-area">
        <div v-if="scope && inventory" class="space-scope">
          <AppIcon name="plan" :size="16" />
          <span :title="scope.label">{{ t('当前范围') }} · {{ scope.label }}</span>
          <button :disabled="busy || dictating" :aria-label="t('解除范围')" :title="t('解除范围')" @click="scope = undefined">
            <AppIcon name="close" :size="16" />
          </button>
        </div>
        <form class="composer panel-wash" @submit.prevent="send()">
          <button v-if="away" type="button" class="jump" @click="scrollChat">
            ↓ {{ t('回到底部') }}
          </button>
          <div v-if="inCall" class="call-strip">
            <div role="status">
              <b>{{ callStatus }}</b>
              <small>{{ transcript || t('说完自动发送，可说“结束对话”退出') }}</small>
            </div>
            <button v-if="speaking" type="button" class="link" @click="skipSpeech">
              {{ t('跳过播报') }}
            </button>
            <button type="button" class="hangup" @click="endCall">{{ t('结束对话') }}</button>
          </div>
          <button
            v-show="!inCall"
            class="tools-toggle"
            type="button"
            :aria-label="t('输入工具')"
            :aria-expanded="toolsOpen"
            aria-controls="composer-tools"
            @click="toolsOpen = !toolsOpen"
          >
            <AppIcon :name="toolsOpen ? 'close' : 'plus'" :size="21" />
          </button>
          <textarea
            v-show="!inCall"
            @focus="toolsOpen = false"
            ref="editor"
            v-model="draft"
            rows="1"
            maxlength="16000"
            :readonly="busy || dictating"
            :placeholder="t('问问家里的物品…')"
            :aria-label="t('问问家里的物品…')"
            @input="voiceNotice = ''"
            @keydown.enter.exact="handleEnter"
          />
          <Teleport to="body">
            <div v-if="dictating && voiceState !== 'stopping'" class="voice-overlay">
              <div class="voice-card" role="status">
                <div class="wave" aria-hidden="true">
                  <i
                    v-for="(height, index) in voiceBars"
                    :key="index"
                    :style="{ height: height + 'px' }"
                  ></i>
                </div>
                <b v-if="voiceState !== 'ended'">
                  {{ voiceState === 'starting' ? t('正在准备麦克风…') : t('正在听，请说话…') }}
                </b>
                <span>{{ t('松开填入文字') }}</span>
              </div>
            </div>
          </Teleport>
          <small v-if="voiceNotice || voiceState === 'stopping'" role="status" class="voice-status">
            {{ voiceNotice || t('正在完成识别…') }}
          </small>
          <div v-show="!inCall" class="toolbar">
            <div id="composer-tools" :class="{ expanded: toolsOpen }" @keydown.esc="toolsOpen = false">
              <button
                type="button"
                aria-haspopup="dialog"
                :disabled="busy"
                @click="openSettings('assistant')"
              >
                <AppIcon name="settings" :size="18" />
                {{ t('设置') }}
              </button>
              <PromptBinding
                v-if="settings"
                :provider="settings.provider"
                :session="current"
                :ensure="ensurePromptSession"
                :run="run"
                :locked="busy || !!unsaved"
              />
              <span class="muted">
                {{ t('上下文上限') }} {{ settings?.context }} tokens
                <template
                  v-if="settings && !activeProvider?.fixedTemperature.includes(settings.model)"
                >
                  · T {{ settings.temperature }}
                </template>
              </span>
              <button
                type="button"
                v-if="conversationEnabled"
                class="call-start"
                :disabled="busy || dictating || !!draft.trim() || !!unsaved"
                @click="toolsOpen = false; beginConversation()"
              >
                <AppIcon name="microphone" :size="17" />
                {{ t('开始对话') }}
              </button>
            </div>
            <button
              type="button"
              class="voice"
              :class="{ recording: dictating }"
              :disabled="busy || voiceState === 'stopping'"
              :aria-label="t('按住说话')"
              :title="t('按住说话')"
              @pointerdown="pressVoice"
              @pointerup="releaseVoice"
              @pointercancel="interruptVoice"
              @lostpointercapture="interruptVoice"
              @contextmenu.prevent
              @keydown.space.enter.prevent="pressVoice"
              @keyup.space.enter.prevent="releaseVoice"
              @keydown.esc="cancelVoice"
              @blur="dictating && voiceState !== 'stopping' && cancelVoice()"
            >
              <AppIcon name="microphone" />
              <span>{{ t('按住说话') }}</span>
            </button>
            <button
              v-if="generating"
              type="button"
              class="primary"
              :aria-label="t('停止生成')"
              :title="t('停止生成')"
              @click="stopGeneration"
            >
              <span class="stop-square"></span>
            </button>
            <button
              v-else
              class="primary"
              :aria-label="t('发送')"
              :title="t('发送')"
              :disabled="busy || dictating || !draft.trim()"
            >
              <AppIcon name="send" />
            </button>
          </div>
        </form>
        </div>
      </div>
    </div>
  </div>
  <BaseDialog v-if="manualCopy" :title="t('手动复制')" @close="manualCopy = ''">
    <textarea
      readonly
      :value="manualCopy"
      rows="8"
      @focus="($event.target as HTMLTextAreaElement).select()"
    />
  </BaseDialog>
  <ChatAuditPanel v-if="debug && inspected" :run="inspected" @close="inspected = undefined" />
  <MemoryPanel
    v-if="managing && settings"
    :key="settings.provider"
    :provider="settings.provider"
    @close="managing = false"
    @changed="clearPreviews"
  />
  <BaseDialog v-if="deleting" alert :title="t('删除会话')" @close="deleting = undefined">
    <p>{{ t('删除此会话及全部消息？此操作无法撤销。') }}</p>
    <p class="muted" style="overflow-wrap: anywhere">
      {{ deleting.title || t('新建会话') }}
      <br />
      {{ deleting.id }}
    </p>
    <p class="muted">
      <strong v-if="memoryCount != null">{{ t('关联长期记忆') }} · {{ memoryCount }}</strong>
      {{ t('默认保留已提取的记忆，之后仍可在记忆管理中编辑或删除。') }}
    </p>
    <label style="display: flex; align-items: center; gap: 8px; margin: 16px 0">
      <input type="checkbox" style="width: auto" v-model="forgetMemories" />
      {{ t('同时删除此会话产生的长期记忆') }}
    </label>
    <div class="actions">
      <button data-initial @click="deleting = undefined">{{ t('取消') }}</button>
      <button class="danger" @click="deleteSession">{{ t('确认删除') }}</button>
    </div>
  </BaseDialog>
  <BaseDialog full-width v-if="configuring" :title="t('设置')" @close="configuring = false">
    <SettingsTabs v-model="settingsTab" @saved="configuring = false" />
  </BaseDialog>
</template>

<style scoped>
.proposal-preview {
  padding: 14px 16px;
  background: var(--tint);
  border: 1px solid var(--outline);
  border-radius: 14px;
  overflow-wrap: anywhere;
}
.proposal-preview strong {
  color: var(--blue);
}
.proposal-preview .answer {
  white-space: pre-wrap;
  margin: 8px 0;
}

.inspect {
  margin-top: 8px;
  color: var(--blue);
  font-size: 12px;
  gap: 6px;
  padding: 6px 8px;
  border: 1px solid var(--outline);
}
.inspect:hover {
  background: var(--tint);
}

.recall {
  font-size: 12px;
  margin-top: 8px;
  overflow-wrap: anywhere;
}
.recall summary {
  color: var(--blue);
  cursor: pointer;
}
.recall blockquote {
  max-width: 34rem;
  margin: 8px 0;
  border-left: 2px solid var(--outline);
  padding: 4px 12px;
}
.recall small {
  display: block;
  margin-top: 4px;
}

.workspace {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  grid-template-rows: minmax(0, 1fr);
  min-height: 0;
  gap: 16px;
}
.workspace.split {
  grid-template-columns: clamp(205px, 20vw, 270px) minmax(0, 1fr);
}
.workspace.compact {
  grid-template-columns: 78px minmax(0, 1fr);
}
.compact .session-panel {
  padding-inline: 12px;
}
.session-panel > .nav-toggle {
  z-index: 2;
  border: 2px solid var(--blue);
  color: var(--blue);
  top: 50%;
  transform: translateY(-50%);
}
@media (prefers-reduced-motion: no-preference) {
  .workspace.split {
    transition: grid-template-columns 180ms ease;
  }
  .session-panel {
    transition: padding 180ms ease;
  }
}
.session-panel {
  position: relative;
  min-height: 0;
  min-width: 0;
  --card-color: #9983ff;
  border: 1px solid var(--line);
  border-radius: 18px;
  padding: 14px;
}
.input-area { min-width: 0; }
.space-scope {
  display: flex;
  align-items: center;
  gap: 7px;
  width: fit-content;
  max-width: 100%;
  background: var(--tint);
  color: var(--blue);
  border-radius: 18px;
  padding-left: 12px;
  margin-bottom: 6px;
  font-size: 13px;
}
.space-scope span { overflow: hidden; white-space: nowrap; text-overflow: ellipsis; }
.space-scope button { padding: 8px; border-radius: 50%; }
.conversation {
  position: relative;
  display: grid;
  min-width: 0;
  min-height: 0;
  grid-template-rows: minmax(120px, 1fr) auto;
  gap: 14px;
}
.conversation::after {
  content: '';
  position: absolute;
  inset: 1px 1px auto;
  height: clamp(36px, 6vh, 60px);
  border-radius: 17px 17px 0 0;
  pointer-events: none;
  opacity: var(--top-fade, 0);
  background: color-mix(in srgb, var(--surface) 58%, transparent);
  -webkit-backdrop-filter: blur(7px);
  backdrop-filter: blur(7px);
  -webkit-mask-image: linear-gradient(to bottom, black, transparent);
  mask-image: linear-gradient(to bottom, black, transparent);
}
.toggle {
  gap: 6px;
}
@media (max-width: 600px) {
  .actions button {
    padding: 8px;
  }
  .toggle span {
    display: none;
  }
  .conversation {
    gap: 10px;
  }
}
.intro {
  display: grid;
  justify-items: center;
  gap: 12px;
  padding: 3vh 0;
  text-align: center;
}
.intro button {
  white-space: normal;
}
.intro button {
  color: var(--blue);
}
.toolbar {
  flex-wrap: wrap;
}
@media (max-width: 540px) {
  .toolbar {
    gap: 5px;
    font-size: 12px;
  }
  .toolbar button:first-child {
    padding: 7px;
    gap: 4px;
  }
}
.assistant-page {
  display: grid;
  grid-template-rows: auto minmax(0, 1fr);
  grid-template-columns: minmax(0, 1fr);
  gap: 16px;
  height: calc(100dvh - 148px);
  min-height: min-content;
}
@media (max-width: 820px) {
  .assistant-page {
    height: calc(100dvh - 214px);
    gap: 10px;
  }
}
.reply-actions,
.quick {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 10px;
}
.quick {
  justify-content: center;
}
.reply-actions button,
.jump {
  font-size: 12px;
  padding: 5px 10px;
  color: var(--muted);
  background: transparent;
  border: 1px solid transparent;
}
.reply-actions button:hover,
.quick button,
.jump {
  background: var(--tint);
  color: var(--blue);
  border-radius: 16px;
}
.reply-actions button.reply-icon {
  position: relative;
  display: inline-grid;
  place-items: center;
  width: 34px;
  height: 34px;
  padding: 0;
  border-radius: 10px;
  overflow: visible;
}
.reply-icon:focus-visible {
  outline: 2px solid var(--blue);
  outline-offset: 1px;
}
.reply-icon::after {
  content: attr(aria-label);
  position: absolute;
  bottom: calc(100% + 6px);
  left: 50%;
  transform: translateX(-50%);
  padding: 5px 9px;
  border-radius: 7px;
  color: white;
  background: #25334b;
  font-size: 12px;
  line-height: 1.5;
  white-space: nowrap;
  pointer-events: none;
  z-index: 3;
  opacity: 0;
  transition: opacity .14s;
}
.reply-icon:first-child::after {
  left: 0;
  transform: none;
}
.reply-icon:focus-visible::after {
  opacity: 1;
}
@media (hover: hover) {
  .reply-icon:hover::after { opacity: 1; }
}
@media (pointer: coarse) {
  .reply-actions button.reply-icon { width: 44px; height: 44px; }
}
.jump {
  position: absolute;
  bottom: calc(100% + 24px);
  left: 50%;
  transform: translateX(-50%);
  border-color: var(--outline);
  z-index: 1;
  white-space: nowrap;
}
.stop-square {
  width: 13px;
  height: 13px;
  border-radius: 3px;
  background: currentColor;
}
.composer {
  position: relative;
  --card-color: #67c9c8;
  border: 1px solid var(--outline);
  border-radius: 18px;
  padding: 14px 14px 10px;
}
.call-strip {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  padding: 6px;
}
.call-strip div {
  flex: 1 1 150px;
  min-width: 0;
  color: var(--blue);
}
.call-strip b::before {
  content: '';
  display: inline-block;
  width: 9px;
  height: 9px;
  border-radius: 50%;
  background: currentColor;
  margin-right: 8px;
}
.call-strip small {
  display: block;
  color: var(--muted);
  margin-top: 5px;
  overflow-wrap: anywhere;
  max-height: 72px;
  overflow: auto;
}
.call-strip .hangup {
  color: white;
  background: #bf3548;
  border-radius: 20px;
}
.toolbar .call-start {
  background: var(--blue);
  color: white;
  border-radius: 20px;
  margin-left: auto;
}
.toolbar:has(.call-start) .voice {
  margin-left: 0;
}
.composer:focus-within {
  border-color: var(--blue);
}
textarea {
  display: block;
  width: 100%;
  border: none;
  outline: none;
  resize: none;
  background: transparent;
  color: inherit;
  font: inherit;
  font-size: 16px;
  line-height: 24px;
  padding: 0 4px;
  min-height: 48px;
  max-height: clamp(48px, 25dvh, 192px);
}
textarea::placeholder {
  color: var(--muted);
}
.toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-top: 10px;
}
.toolbar button:first-child {
  background: var(--tint);
  color: var(--blue);
}
.voice-status {
  display: block;
  color: var(--blue);
  margin: 4px;
}
.toolbar .voice {
  margin-left: auto;
  background: var(--tint);
  color: var(--blue);
}
.toolbar .voice:hover {
  box-shadow: 0 0 0 2px var(--outline);
}
.toolbar .voice.recording {
  background: #c73246;
  color: white;
}
.voice-overlay {
  position: fixed;
  inset: 0;
  z-index: 160;
  pointer-events: none;
  display: grid;
  place-items: center;
  background: rgb(15 26 50 / 14%);
}
.voice-card {
  display: grid;
  justify-items: center;
  gap: 6px;
  padding: 22px 26px;
  border-radius: 24px;
  background: rgb(20 33 60 / 94%);
  box-shadow: 0 16px 55px #101e4240;
  color: white;
  backdrop-filter: blur(14px);
}
.voice-card span {
  font-size: 13px;
  color: #c9d8f7;
}
.wave {
  display: flex;
  align-items: center;
  gap: 3px;
  height: 68px;
  margin-bottom: 8px;
}
.wave i {
  width: 3px;
  border-radius: 4px;
  background: #97dfff;
  transition: height 55ms linear;
}
.toolbar .voice {
  touch-action: none;
  user-select: none;
  -webkit-user-select: none;
  -webkit-touch-callout: none;
  height: 40px;
  border-radius: 20px;
  gap: 6px;
}
.toolbar .primary {
  flex: none;
  padding: 0;
  width: 40px;
  height: 40px;
  border-radius: 50%;
}
@media (max-width: 540px) {
  .toolbar .voice {
    padding-inline: 10px;
  }
}
@media (max-width: 540px) {
  .toolbar > .muted {
    display: none;
  }
}
.tools-toggle { display: none; }
#composer-tools { display: contents; }
@media (max-width: 820px) {
  .composer {
    display: grid;
    grid-template-columns: 40px minmax(0, 1fr) 40px 40px;
    gap: 0 4px;
    align-items: end;
    padding: 6px;
    border-radius: 24px;
  }
  .composer .toolbar { display: contents; }
  .composer textarea {
    min-width: 0;
    min-height: 40px;
    max-height: min(112px, 24dvh);
    padding: 8px 2px;
    grid-area: 1 / 2;
    overflow-y: auto;
  }
  .composer .tools-toggle, .toolbar .voice {
    display: inline-flex;
    justify-content: center;
    align-items: center;
    width: 40px;
    height: 40px;
    padding: 0;
    border-radius: 50%;
  }
  .tools-toggle {
    grid-area: 1 / 1;
    color: var(--blue);
    background: var(--tint);
  }
  .toolbar .voice { grid-area: 1 / 3; }
  .toolbar .primary { grid-area: 1 / 4; margin: 0; }
  .toolbar .voice span, #composer-tools, #composer-tools .muted { display: none; }
  #composer-tools.expanded {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    grid-column: 1 / -1;
    gap: 6px;
    padding: 8px 4px 4px;
  }
  #composer-tools .binding { flex: 1; width: auto; }
  #composer-tools button { font-size: 13px; padding: 8px; gap: 4px; }
  .call-strip, .voice-status { grid-column: 1 / -1; }
  .voice-status { grid-row: 2; }
}
.chat {
  overflow: auto;
  align-content: start;
  grid-template-columns: minmax(0, 1fr);
  display: grid;
  gap: 24px;
  padding: clamp(16px, 4vw, 44px);
  --card-color: #9983ff;
  border: 1px solid var(--line);
  border-radius: 18px;
}
.usage {
  display: inline-flex;
  flex-wrap: wrap;
  gap: 4px 12px;
  font-size: 12px;
  font-weight: 400;
  font-variant-numeric: tabular-nums;
}
.usage b {
  color: var(--blue);
}
strong {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
  color: var(--blue);
}
.chat p {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  width: fit-content;
  max-width: min(90%, 34rem);
  margin: 0;
  padding: 12px 18px;
  line-height: 1.75;
}
.question {
  justify-self: end;
  background: #295ace;
  color: white;
  border-radius: 16px 16px 4px;
}
.answer {
  background: var(--tint);
  border-radius: 4px 16px 16px;
}
.chat > div {
  min-width: 0;
}
</style>
