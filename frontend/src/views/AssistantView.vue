<script setup lang="ts">
import { nextTick, onMounted, onBeforeUnmount, ref, watch } from 'vue'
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
  })
}
const inventory = ref(true)
const pending = ref('')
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

function clearChat() {
  turns.value = []
  error.value = ''
}

watch(() => settings.value?.provider, clearChat)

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
  pending.value = question
  draft.value = ''
  await nextTick()
  if (!editor.value) return
  resize()
  await scrollChat()
  await run(async () => {
    const result = await request<Pick<Turn, 'answer' | 'proposal' | 'usage'>>(
      '/assistant/chat',
      'POST',
      {
        question,
        provider: settings.value!.provider,
        model: settings.value!.model,
        inventory: inventory.value,
        history: turns.value
          .filter(turn => inventory.value || !turn.inventory)
          .slice(-Math.min(50, settings.value!.rounds))
          .map(({ question, answer }) => ({ question, answer })),
      },
      account.value?.id,
    )
    const proposal = inventory.value ? result.proposal : undefined
    const answer = proposal ? await review(proposal) : result.answer
    turns.value.push({ question, answer, proposal, inventory: inventory.value, usage: result.usage })
  })
  pending.value = ''
  if (error.value) draft.value = question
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
      <button v-if="turns.length" :disabled="busy" @click="clearChat">
        {{ t('清空对话') }}
      </button>
    </PageHeader>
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
                <span v-if="turn.usage.input != null">{{ t('输入') }} {{ turn.usage.input.toLocaleString(locale) }}</span>
                <span v-if="turn.usage.output != null">{{ t('输出') }} {{ turn.usage.output.toLocaleString(locale) }}</span>
                <b>{{ t('合计') }} {{ turn.usage.total.toLocaleString(locale) }} Tokens</b>
              </template>
              <template v-else>{{ t('本轮 Token 用量未知') }}</template>
            </small>
          </strong>
          <p class="answer">{{ turn.answer }}</p>
          <div v-if="turn.proposal && inventory" class="actions">
            <button :disabled="busy" @click="resolveProposal(turn, false)">{{ t('取消') }}</button>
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
        <p class="muted">{{ t('正在回复…') }}</p>
      </template>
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
        <button type="button" aria-haspopup="dialog" :disabled="busy" @click="configuring = true">
          <AppIcon name="settings" :size="18" />
          {{ t('模型设置') }}
        </button>
        <AppSwitch v-model="inventory" :label="t('允许 AI 访问库存')" :disabled="busy" />
        <span class="muted">
          {{ t('上下文上限') }} {{ settings?.context }} tokens
          <template v-if="settings && !activeProvider?.fixedTemperature.includes(settings.model)">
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
  <BaseDialog v-if="configuring" :title="t('模型设置')" @close="configuring = false">
    <p class="muted">{{ t('仅当前账号可用') }}</p>
    <ModelSettingsForm @saved="configuring = false" />
  </BaseDialog>
</template>

<style scoped>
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
  grid-template-rows: auto minmax(120px, 1fr) auto;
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
</style>
