<script setup lang="ts">
import { ref, watch, onUnmounted, onDeactivated, onActivated } from 'vue'
import { t } from '../i18n'
import { request } from '../api/client'
import { inventory, memory } from '../stores/assistantPreferences'
import { tasks, valid, type Preset } from './promptLibrary'
import type { BudgetReport } from './contextBudget'
import BudgetReportView from './BudgetReportView.vue'
const props = defineProps<{ preset: Preset; provider: string }>()
const reasons = {
  off: '已禁用',
  permission: '库存权限关闭',
  condition: '未触发',
  variable: '变量不可用',
  included: '已采用',
} as const
type Task = { text: string; tokens: number; model: string }
interface Report extends BudgetReport {
  messages: { role: string; content: string }[]
  parts: { title: string; task: keyof typeof tasks; reason: keyof typeof reasons; tokens: number }[]
  missing: string[]
  tools: unknown[]
  fact: Task
  summary: Task
}
const question = ref(t('未来七天有哪些物品到期？'))
const retry = ref(false)
const report = ref<Report>()
const error = ref('')
let generation = 0
let timer: number
let active = true
onDeactivated(() => {
  active = false
  generation++
  clearTimeout(timer)
})
onActivated(() => {
  if (!active) {
    active = true
    schedule()
  }
})
function schedule() {
  const ticket = ++generation
  clearTimeout(timer)
  report.value = undefined
  error.value = ''
  if (!active || !valid(props.preset) || !question.value.trim()) return
  timer = window.setTimeout(async () => {
    try {
      const data = await request<Report>(
        '/assistant/presets/preview?provider=' + encodeURIComponent(props.provider),
        'POST',
        {
          preset: props.preset,
          question: question.value,
          retry: retry.value,
          inventory: inventory.value,
          memory: memory.value,
        },
      )
      if (ticket === generation) report.value = data
    } catch (e) {
      if (ticket === generation) error.value = (e as Error).message
    }
  }, 360)
}
watch([() => props.preset, question, inventory, memory, retry], schedule, {
  deep: true,
  immediate: true,
})
onUnmounted(() => {
  generation++
  clearTimeout(timer)
})
</script>
<template>
  <section class="preview">
    <div class="row">
      <strong>{{ t('组装预览') }}</strong>
      <small aria-live="polite">
        {{
          report
            ? report.tokens.system +
              report.tokens.question +
              report.tokens.tools +
              ' / ' +
              report.limit +
              ' Tokens'
            : '—'
        }}
      </small>
    </div>
    <p>{{ t('按当前草稿模拟空白会话，不检索记忆、不调用模型。会话 ID 使用 preview。') }}</p>
    <small>
      {{ t('库存权限') }} {{ inventory ? '✓' : '–' }} · {{ t('记忆召回') }} {{ memory ? '✓' : '–' }}
    </small>
    <div class="row">
      <input :aria-label="t('测试问题')" v-model="question" maxlength="16000" />
      <label>
        <input type="checkbox" v-model="retry" />
        {{ t('重新生成') }}
      </label>
    </div>
    <p v-if="error" role="alert">{{ error }}</p>
    <template v-else-if="report">
      <p v-if="report.missing.length" role="alert">
        {{ t('变量不可用') }} · {{ report.missing.join(', ') }}
      </p>
      <p
        v-if="
          report.tokens.system +
            report.tokens.question +
            report.tokens.tools +
            report.replyReserve >
          report.limit
        "
        role="alert"
      >
        {{ t('内容过长，请缩短问题或增大上下文') }}
      </p>
      <details open>
        <summary>{{ t('触发明细') }}</summary>
        <div v-for="(part, i) in report.parts" :key="i" class="row part">
          <span>{{ t(tasks[part.task]) }} · {{ part.title }}</span>
          <small :class="{ hit: part.reason === 'included' }">
            {{ t(reasons[part.reason]) }} · {{ part.tokens }} Tokens
          </small>
        </div>
      </details>
      <details>
        <summary>{{ t('最终消息') }}</summary>
        <template v-for="m in report.messages" :key="m.role">
          <b>{{ m.role }}</b>
          <pre>{{ m.content }}</pre>
        </template>
        <template v-if="report.tools.length">
          <b>tools</b>
          <pre>{{ JSON.stringify(report.tools, null, 2) }}</pre>
        </template>
      </details>
      <details>
        <summary>{{ t('上下文总结') }} · {{ report.summary.tokens }} Tokens</summary>
        <p>{{ report.summary.model }} · {{ t('仅展示自定义部分，长度限制按实际对话追加。') }}</p>
        <pre>{{ report.summary.text }}</pre>
      </details>
      <details>
        <summary>{{ t('记忆提取') }} · {{ report.fact.tokens }} Tokens</summary>
        <p>{{ report.fact.model }}</p>
        <pre>{{ report.fact.text }}</pre>
      </details>
      <details>
        <summary>{{ t('Token 预算') }}</summary>
        <BudgetReportView :report="report" />
      </details>
    </template>
    <p v-else>{{ valid(preset) && question.trim() ? t('加载中') : t('请检查填写内容') }}</p>
  </section>
</template>
<style scoped>
.preview {
  border: 1px solid var(--outline);
  padding: 15px;
  border-radius: 16px;
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 10px;
  font-size: 14px;
  overflow-wrap: anywhere;
}
.row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
}
input:not([type]) {
  min-width: 130px;
  flex: 1;
  width: 0;
  padding: 10px;
  border-radius: 10px;
  border: 1px solid var(--outline);
  background: var(--surface);
  color: inherit;
}
label {
  display: flex;
  gap: 6px;
  align-items: center;
}
summary {
  cursor: pointer;
  font-weight: 600;
  padding: 5px 0;
}
small,
.hit,
pre,
p,
.part,
label {
  font-size: 13px;
}
small,
p {
  color: var(--muted);
  line-height: 1.6;
}
.hit,
.row > strong {
  color: var(--blue);
}
.part {
  padding: 7px 0;
  border-bottom: 1px solid var(--outline);
}
pre {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  background: var(--tint);
  padding: 10px;
  border-radius: 10px;
  max-height: 280px;
  overflow: auto;
}
</style>
