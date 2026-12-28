<script setup lang="ts">
import { nextTick, onMounted, onBeforeUnmount, ref, watch } from 'vue'
import SessionList, { type Session } from '../components/SessionList.vue'
import BaseDialog from '../components/BaseDialog.vue'
import ModelSettingsForm from '../components/ModelSettingsForm.vue'
import { account, settings, activeProvider, providerName } from '../stores/session'
import { request } from '../api/client'
import { useSubmit } from '../composables/useSubmit'
import PageHeader from '../components/PageHeader.vue'
import AppSwitch from '../components/AppSwitch.vue'
import AppIcon from '../components/AppIcon.vue'
import { review, type Proposal } from './inventoryProposal'
import { locale, t } from '../i18n'

const { busy, error, run } = useSubmit()
interface Usage {
  input: number | null
  output: number | null
  total: number | null
}
interface Turn {
  usage?: Usage
  question: string
  answer: string
  inventory: boolean
  proposal?: Proposal
}
const turns = ref<Turn[]>([])
function resolveProposal(turn: Turn, confirm: boolean) {
  run(async () => {
    if (!turn.proposal || !inventory.value) return
    if (confirm) await review(turn.proposal, turn.answer)
    turn.answer += '\n' + (confirm ? t('已执行') : t('已取消'))
    turn.proposal = undefined
    await saveSession()
  })
}
const inventory = ref(true)
const pending = ref('')
const partial = ref('')
const fading = ref<{ id: number; text: string }[]>([])
const fadeMs = 220

function createReveal(signal: AbortSignal) {
  const reduced = window.matchMedia('(prefers-reduced-motion: reduce)')
  const queue: string[] = []
  let sequence = 0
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
    if (instant) {
      partial.value += fading.value.map((piece) => piece.text).join('') + text
      fading.value = []
      lastPaint = 0
    } else {
      fading.value.push({ id: sequence++, text })
      if (fading.value.length > 9) partial.value += fading.value.shift()!.text
      lastPaint = performance.now()
    }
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
const drawer = ref(false)
function layoutChanged() {
  mobile.value = narrow.matches
  drawer.value = false
}
onMounted(() => narrow.addEventListener('change', layoutChanged))
onBeforeUnmount(() => narrow.removeEventListener('change', layoutChanged))
const sessions = ref<Session[]>([])
const current = ref('')
const deleting = ref<Session>()
const unsaved = ref('')
const sessionPath = '/assistant/sessions'
let revision = 0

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

function showSession(id = '', messages: Turn[] = [], version = 0) {
  current.value = id
  revision = version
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
  if (!id) return showSession()
  const result = await request<{ revision: number; turns: Turn[] }>(sessionPath + '/' + id)
  showSession(id, result.turns, result.revision)
}

async function createSession() {
  const session = await request<Session>(sessionPath, 'POST', {
    provider: settings.value!.provider,
  })
  sessions.value.unshift(session)
  showSession(session.id)
}

async function saveSession() {
  try {
    // Unconfirmed inventory actions must never become executable after reopening.
    const messages = turns.value.map(({ question, answer, inventory, usage, proposal }) => ({
      question,
      answer: proposal ? answer + '\n' + t('已取消') : answer,
      inventory,
      usage,
    }))
    await request(sessionPath + '/' + current.value, 'PUT', { revision, turns: messages })
    revision++
    const title = Array.from(messages[0]?.question ?? '')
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
  void run(createSession)
}

function deleteSession() {
  const target = deleting.value
  if (!target) return
  deleting.value = undefined
  drawer.value = false
  void run(async () => {
    await request(sessionPath + '/' + target.id, 'DELETE')
    sessions.value = sessions.value.filter((s) => s.id !== target.id)
    if (target.id !== current.value) return
    showSession()
    if (sessions.value.length) await openSession(sessions.value[0].id)
  })
}

function clearChat() {
  void run(async () => {
    turns.value = []
    await saveSession()
  })
}

watch(
  () => settings.value?.provider,
  (provider) => {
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
      await openSession(
        sessions.value.find((s) => s.id === last)?.id ?? sessions.value[0]?.id ?? '',
      )
    })
  },
  { immediate: true },
)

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

async function send() {
  const question = draft.value.trim()
  if (!question || busy.value) return
  if (!settings.value?.hasKey) {
    configuring.value = true
    return
  }
  cancelPending()
  partial.value = ''
  pending.value = question
  draft.value = ''
  await nextTick()
  if (!editor.value) return
  resize()
  await scrollChat()
  await run(async () => {
    if (!current.value) await createSession()
    controller = new AbortController()
    const reveal = createReveal(controller.signal)
    const result = await request<Pick<Turn, 'answer' | 'proposal' | 'usage'>>(
      '/assistant/chat',
      'POST',
      {
        question,
        provider: settings.value!.provider,
        model: settings.value!.model,
        inventory: inventory.value,
        history: turns.value
          .filter((turn) => inventory.value || !turn.inventory)
          .slice(-Math.min(50, settings.value!.rounds))
          .map(({ question, answer }) => ({ question, answer })),
      },
      account.value?.id,
      {
        signal: controller.signal,
        delta: reveal.append,
      },
    ).catch((error) => {
      reveal.stop()
      throw error
    })
    if (result.proposal) reveal.stop()
    else await reveal.drain()
    const proposal = inventory.value ? result.proposal : undefined
    const answer = proposal ? await review(proposal) : result.answer
    turns.value.push({
      question,
      answer,
      proposal,
      inventory: inventory.value,
      usage: result.usage,
    })
  })
  fading.value = []
  controller = undefined
  pending.value = ''
  partial.value = ''
  if (error.value) draft.value = question
  else await run(saveSession)
  await scrollChat()
  if (editor.value) {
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
          class="toggle"
          :aria-label="t('会话列表')"
          :title="t('会话列表')"
          :aria-expanded="mobile ? drawer : !collapsed"
          @click="mobile ? (drawer = true) : (collapsed = !collapsed)"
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
          v-if="mobile || collapsed"
          :disabled="busy || !settings || !!unsaved"
          :aria-label="t('新建会话')"
          :title="t('新建会话')"
          @click="newChat"
        >
          <AppIcon name="plus" :size="18" />
        </button>
        <button v-if="turns.length" :disabled="busy" @click="clearChat">{{ t('清空对话') }}</button>
      </div>
    </PageHeader>
    <div class="workspace" :class="{ split: !mobile && !collapsed }">
      <component
        v-if="mobile ? drawer : !collapsed"
        :is="mobile ? BaseDialog : 'div'"
        v-bind="
          mobile
            ? {}
            : { class: 'session-panel', role: 'complementary', 'aria-label': t('会话列表') }
        "
        :title="mobile ? t('会话列表') : undefined"
        :drawer="mobile || undefined"
        @close="drawer = false"
      >
        <SessionList
          :sessions="sessions"
          :current="current"
          :locked="busy || !settings || !!unsaved"
          @create="newChat"
          @select="changeSession"
          @remove="deleting = $event"
        />
      </component>
      <div class="conversation">
        <section ref="history" class="chat" role="log" :aria-label="t('AI助手')">
          <div v-if="!turns.length && !pending" class="intro">
            <img src="../assets/assistant-bot.svg" width="144" height="128" alt="" />
            <h2>{{ t('今天想了解什么？') }}</h2>
            <button v-if="!settings?.hasKey" @click="configuring = true">
              {{ t('请先在模型设置中填写 API Key') }}
            </button>
          </div>
          <template v-for="(turn, index) in turns" :key="index">
            <p class="question">{{ turn.question }}</p>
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
              <p class="answer">{{ turn.answer }}</p>
              <div v-if="turn.proposal && inventory" class="actions">
                <button :disabled="busy" @click="resolveProposal(turn, false)">
                  {{ t('取消') }}
                </button>
                <button
                  :class="turn.proposal.change.action === 'delete' ? 'danger' : 'primary'"
                  :disabled="busy"
                  @click="resolveProposal(turn, true)"
                >
                  {{ turn.proposal.change.action === 'delete' ? t('确认删除') : t('确认执行') }}
                </button>
              </div>
            </div>
          </template>
          <template v-if="pending">
            <p class="question">{{ pending }}</p>
            <div v-if="partial || fading.length">
              <strong>
                <AppIcon name="assistant" />
                {{ t('AI助手') }}
              </strong>
              <p class="answer" :style="{ '--fade-time': fadeMs + 'ms' }">
                {{ partial }}
                <span v-for="piece in fading" :key="piece.id" class="reveal">{{ piece.text }}</span>
              </p>
            </div>
            <p v-else class="muted">{{ t('正在回复…') }}</p>
          </template>
          <div v-if="unsaved" role="alert">
            {{ unsaved }}
            <button :disabled="busy" @click="run(saveSession)">{{ t('重试') }}</button>
          </div>
          <p v-if="error" role="alert">{{ error }}</p>
        </section>
        <form class="composer" @submit.prevent="send">
          <textarea
            ref="editor"
            v-model="draft"
            rows="2"
            maxlength="16000"
            :readonly="busy"
            :placeholder="t('问问家里的物品…')"
            :aria-label="t('问问家里的物品…')"
            @input="resize"
            @keydown.enter.exact="handleEnter"
          />
          <div class="toolbar">
            <button
              type="button"
              aria-haspopup="dialog"
              :disabled="busy"
              @click="configuring = true"
            >
              <AppIcon name="settings" :size="18" />
              {{ t('模型设置') }}
            </button>
            <AppSwitch v-model="inventory" :label="t('允许 AI 访问库存')" :disabled="busy" />
            <span class="muted">
              {{ t('上下文上限') }} {{ settings?.context }} tokens
              <template
                v-if="settings && !activeProvider?.fixedTemperature.includes(settings.model)"
              >
                · T {{ settings.temperature }}
              </template>
            </span>
            <button
              class="primary"
              :aria-label="t('发送')"
              :title="t('发送')"
              :disabled="busy || !draft.trim()"
            >
              <AppIcon name="send" />
            </button>
          </div>
          <small v-if="inventory" class="muted">
            {{ t('按需发送物品、位置及到期信息，变更需确认。发送新消息会取消待确认操作。') }}
          </small>
        </form>
      </div>
    </div>
  </div>
  <BaseDialog v-if="deleting" alert :title="t('删除会话')" @close="deleting = undefined">
    <p>{{ t('删除此会话及全部消息？此操作无法撤销。') }}</p>
    <p class="muted" style="overflow-wrap: anywhere">
      {{ deleting.title || t('新建会话') }}
      <br />
      {{ deleting.id }}
    </p>
    <div class="actions">
      <button data-initial @click="deleting = undefined">{{ t('取消') }}</button>
      <button class="danger" @click="deleteSession">{{ t('确认删除') }}</button>
    </div>
  </BaseDialog>
  <BaseDialog v-if="configuring" :title="t('模型设置')" @close="configuring = false">
    <p class="muted">{{ t('仅当前账号可用') }}</p>
    <ModelSettingsForm @saved="configuring = false" />
  </BaseDialog>
</template>

<style scoped>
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
.session-panel {
  min-height: 0;
  min-width: 0;
  background: var(--surface);
  border: 1px solid var(--line);
  border-radius: 18px;
  padding: 14px;
}
.conversation {
  display: grid;
  min-width: 0;
  min-height: 0;
  grid-template-rows: minmax(120px, 1fr) auto;
  gap: 14px;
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
    height: calc(100dvh - 180px);
    gap: 10px;
  }
}
.composer {
  background: var(--surface);
  border: 1px solid var(--outline);
  border-radius: 18px;
  padding: 14px 14px 10px;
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
.toolbar .primary {
  margin: 0 0 0 auto;
  width: 40px;
  height: 40px;
  border-radius: 50%;
}
@media (max-width: 540px) {
  .toolbar > .muted {
    display: none;
  }
}
.chat {
  overflow: auto;
  align-content: start;
  grid-template-columns: minmax(0, 1fr);
  display: grid;
  gap: 24px;
  padding: clamp(16px, 4vw, 44px);
  background: var(--surface);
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
@media (prefers-reduced-motion: no-preference) {
  .reveal {
    animation: reveal-text var(--fade-time) ease-out both;
  }
}
@keyframes reveal-text {
  from {
    opacity: 0.08;
  }
  to {
    opacity: 1;
  }
}
</style>
