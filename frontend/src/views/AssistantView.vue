<script setup lang="ts">
import { nextTick, onMounted, onBeforeUnmount, ref, watch } from 'vue'
import BaseDialog from '../components/BaseDialog.vue'
import ModelSettingsForm from '../components/ModelSettingsForm.vue'
import { account, settings, activeProvider, providerName } from '../stores/session'
import { request } from '../api/client'
import { useSubmit } from '../composables/useSubmit'
import PageHeader from '../components/PageHeader.vue'
import AppIcon from '../components/AppIcon.vue'
import { t } from '../i18n'

const { busy, error, run } = useSubmit()
const turns = ref<{ question: string; answer: string }[]>([])
const inventory = ref(false)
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

watch(
  () => settings.value?.provider,
  () => {
    clearChat()
    inventory.value = false
  },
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

async function send() {
  const question = draft.value.trim()
  if (!question || busy.value) return
  if (!settings.value?.hasKey) {
    configuring.value = true
    return
  }
  pending.value = question
  draft.value = ''
  await nextTick()
  if (!editor.value) return
  resize()
  await scrollChat()
  await run(async () => {
    const result = await request<{ answer: string }>(
      '/assistant/chat',
      'POST',
      {
        question,
        provider: settings.value!.provider,
        model: settings.value!.model,
        inventory: inventory.value,
        history: turns.value.slice(-Math.min(50, settings.value!.rounds)),
      },
      account.value?.id,
    )
    turns.value.push({ question, answer: result.answer })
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
        <AppIcon name="assistant" :size="36" />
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
          </strong>
          <p class="answer">{{ turn.answer }}</p>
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
        <label class="share">
          <input type="checkbox" v-model="inventory" :disabled="busy" />
          {{ t('附带库存') }}
        </label>
        <span class="muted">
          {{ settings?.context }} tokens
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
        {{ t('将向模型发送物品名称、数量、分区、家具名称和到期信息') }}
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
.intro button,
.intro svg {
  color: var(--blue);
}
.share {
  display: flex;
  align-items: center;
  margin: 0;
  cursor: pointer;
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
  .toolbar span {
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
strong {
  display: flex;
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
