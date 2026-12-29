<script setup lang="ts">
import { computed, ref } from 'vue'
import BaseDialog from './BaseDialog.vue'
import { t, locale } from '../i18n'
type Usage = { input: number | null; output: number | null; total: number | null }
import BudgetReportView from './BudgetReportView.vue'
import { parts, reasons, type BudgetReport } from './contextBudget'
const stages = {
  chat: '模型调用',
  tool: '工具调用',
  context: '上下文组装',
  embedding: '向量化',
  vector: '向量检索',
  sources: '读取记忆',
} as const
export interface ChatTrace extends BudgetReport {
  preset?: string
  provider: string
  model: string
  temperature?: number
  inventory: boolean
  memory: boolean
  totalMs: number
  firstMs?: number
  assemblyMs: number
  memoryMs?: number
  searchMs?: number
  embedMs?: number
  usage: Usage
  historySent: number
  historyUsed: number
  bytes: Record<keyof typeof parts, number>
  eligible?: number
  cached?: number
  embedded?: number
  queued?: number
  embeddingModel?: string
  memoryError?: keyof typeof stages
  candidates: { session: string; turn: number; score: number; reason: keyof typeof reasons }[]
  calls: {
    model?: string
    kind: 'chat' | 'inventory' | 'propose'
    round: number
    ms: number
    usage?: Usage
    args?: string
    output: string
    requestBytes?: number
  }[]
  messages: { role: string; content: string; toolCalls?: string; toolId?: string }[]
  tools?: unknown
  omitted: number
}
export interface DebugTurn {
  trace: ChatTrace
  clientMs: number
  clientFirst?: number
  excluded: number
  trimmed: number
}
const props = defineProps<{ run: DebugTurn }>()
defineEmits<{ close: [] }>()
const a = props.run.trace
const tabs = ['性能', '上下文', '调用记录', '请求消息'] as const
const tab = ref<(typeof tabs)[number]>('性能')
const bytes = computed(() => Object.values(a.bytes).reduce((sum, n) => sum + n, 0))
const models = a.calls.filter((c) => c.kind === 'chat').length
const times: { label: '上下文组装' | '模型调用' | '工具调用'; ms: number }[] = [
  { label: '上下文组装', ms: a.assemblyMs },
  ...a.calls.map((c) => ({
    label: c.kind === 'chat' ? ('模型调用' as const) : ('工具调用' as const),
    ms: c.ms,
  })),
]
function num(n?: number | null) {
  return n == null ? '—' : n.toLocaleString(locale.value)
}
function ms(n?: number) {
  return n == null ? '—' : num(n) + ' ms'
}
function pretty(text: string) {
  try {
    return JSON.stringify(JSON.parse(text), null, 2)
  } catch {
    return text
  }
}
const copied = ref(false)
const manual = ref(false)
async function copy() {
  try {
    await navigator.clipboard.writeText(JSON.stringify(props.run, null, 2))
    copied.value = true
  } catch {
    manual.value = true
  }
}
</script>
<template>
  <BaseDialog wide :title="t('运行详情')" @close="$emit('close')">
    <div class="audit">
      <div class="meta">
        <b>{{ a.provider }} · {{ a.model }}</b>
        <span v-if="a.preset">{{ t('提示词预设') }} · {{ a.preset }}</span>
        <span v-if="a.temperature != null">T {{ a.temperature }}</span>
        <span>{{ t('库存权限') }} {{ a.inventory ? '✓' : '–' }}</span>
        <span>{{ t('记忆召回') }} {{ a.memory ? '✓' : '–' }}</span>
      </div>
      <div class="stats">
        <div>
          <span>{{ t('服务端耗时') }}</span>
          <b>{{ ms(a.totalMs) }}</b>
        </div>
        <div>
          <span>{{ t('首字耗时') }}</span>
          <b>{{ ms(a.firstMs) }}</b>
        </div>
        <div>
          <span>Tokens</span>
          <b>{{ num(a.usage.total) }}</b>
        </div>
        <div>
          <span>{{ t('模型调用') }} / {{ t('工具调用') }}</span>
          <b>{{ models }} / {{ a.calls.length - models }}</b>
        </div>
      </div>
      <div class="tabs">
        <button v-for="name in tabs" :key="name" :aria-pressed="tab === name" @click="tab = name">
          {{ t(name) }}
        </button>
      </div>
      <div class="content" :key="tab">
        <template v-if="tab === '性能'">
          <h3>{{ t('请求时间线') }}</h3>
          <div v-for="(row, i) in times" :key="i" class="meter">
            <span>
              {{
                i
                  ? a.calls[i - 1].round === 0
                    ? t('上下文总结')
                    : '#' + a.calls[i - 1].round + ' ' + a.calls[i - 1].kind
                  : t('上下文组装')
              }}
            </span>
            <div>
              <i
                :style="{ width: Math.min(100, (100 * row.ms) / Math.max(1, a.totalMs)) + '%' }"
              ></i>
            </div>
            <b>{{ ms(row.ms) }}</b>
          </div>
          <div class="line">
            <span>{{ t('浏览器首字') }} / {{ t('接收完成') }}</span>
            <b>{{ ms(run.clientFirst) }} / {{ ms(run.clientMs) }}</b>
          </div>
          <div class="line">
            <span>{{ t('输入') }} / {{ t('输出') }} Tokens</span>
            <b>{{ num(a.usage.input) }} / {{ num(a.usage.output) }}</b>
          </div>
          <p class="note">
            {{ t('首字按收到首段正文计时。用量来自聊天服务商，缺失值显示为横线。') }}
          </p>
        </template>
        <template v-else-if="tab === '上下文'">
          <BudgetReportView v-if="a.tokens" :report="a" />
          <h3>{{ t('首轮输入组成') }} · {{ num(bytes) }} B</h3>
          <div v-for="(label, key) in parts" :key="key" class="meter">
            <span>{{ t(label) }}</span>
            <div><i :style="{ width: (100 * a.bytes[key]) / Math.max(1, bytes) + '%' }"></i></div>
            <b>{{ num(a.bytes[key]) }} B</b>
          </div>
          <p class="note">{{ t('按 UTF-8 字节统计正文和工具定义，不含请求封装。') }}</p>
          <div class="line">
            <span>{{ t('上下文上限') }}</span>
            <b>{{ num(a.limit) }} tokens</b>
          </div>
          <div class="line">
            <span>{{ t('历史采用') }} / {{ t('已提交') }}</span>
            <b>{{ a.historyUsed }} / {{ a.historySent }}</b>
          </div>
          <p class="note">
            {{ t('权限排除') }} {{ run.excluded }} · {{ t('前端截断') }} {{ run.trimmed }} ·
            {{ t('后端裁剪') }} {{ a.historySent - a.historyUsed }}
          </p>
          <h3>{{ t('记忆召回') }} · {{ ms(a.memoryMs) }}</h3>
          <p v-if="!a.memory">{{ t('未开启') }}</p>
          <template v-else>
            <p>
              {{ a.embeddingModel }} · {{ t('向量化') }} {{ ms(a.embedMs) }} · {{ t('向量检索') }}
              {{ ms(a.searchMs) }}
            </p>
            <p v-if="a.memoryError" role="alert">
              {{ t('失败阶段') }} · {{ t(stages[a.memoryError]) }}
            </p>
            <p class="note">
              {{ t('候选') }} {{ num(a.eligible) }} · {{ t('已有向量') }} {{ num(a.cached) }} ·
              {{ t('本轮补建') }} {{ num(a.embedded) }} · {{ t('待补建') }} {{ num(a.queued) }}
            </p>
            <p v-if="a.candidates.length" class="note">
              {{ t('相似度阈值') }} {{ a.policy?.threshold ?? 0.6 }} · Top K
              {{ a.policy?.topK ?? 3 }}
            </p>
            <div
              v-for="(item, i) in [...a.candidates].sort((x, y) => y.score - x.score)"
              :key="i"
              class="line"
            >
              <code :title="item.session">
                {{ item.session.slice(0, 8) }} #{{ item.turn }} · {{ item.score.toFixed(3) }}
              </code>
              <b :class="{ accent: item.reason === 'included' }">{{ t(reasons[item.reason]) }}</b>
            </div>
          </template>
        </template>
        <template v-else-if="tab === '调用记录'">
          <details v-for="(call, i) in a.calls" :key="i" :open="i === 0">
            <summary>
              {{ call.round === 0 ? t('上下文总结') : '#' + call.round + ' · ' + call.kind }} ·
              {{ ms(call.ms) }}
              <span v-if="call.model">· {{ call.model }}</span>
            </summary>
            <p v-if="call.usage">
              {{ t('输入') }} {{ num(call.usage.input) }} · {{ t('输出') }}
              {{ num(call.usage.output) }} Tokens · {{ t('请求体') }} {{ num(call.requestBytes) }} B
            </p>
            <p v-if="call.kind === 'propose'" class="note">
              {{ t('仅生成提案，不代表已经执行。') }}
            </p>
            <template v-if="call.args">
              <b>{{ t('工具参数') }}</b>
              <pre>{{ pretty(call.args) }}</pre>
            </template>
            <template v-if="call.output">
              <b>{{ t('输出') }}</b>
              <pre>{{ call.kind === 'chat' ? call.output : pretty(call.output) }}</pre>
            </template>
          </details>
        </template>
        <template v-else>
          <h3>{{ t('最后一次模型请求') }} · {{ a.messages.length }}</h3>
          <p v-if="a.omitted">{{ t('省略消息') }} {{ a.omitted }}</p>
          <details v-for="(m, i) in a.messages" :key="i" :open="i === 0">
            <summary>{{ i + 1 + a.omitted }} · {{ m.role }} {{ m.toolId }}</summary>
            <pre v-if="m.content">{{ m.role === 'tool' ? pretty(m.content) : m.content }}</pre>
            <pre v-if="m.toolCalls">{{ pretty(m.toolCalls) }}</pre>
          </details>
          <details v-if="a.tools">
            <summary>{{ t('工具定义') }}</summary>
            <pre>{{ JSON.stringify(a.tools, null, 2) }}</pre>
          </details>
        </template>
      </div>
      <div class="footer">
        <small>{{ t('预览可能截断，含个人信息，分享前请检查。') }}</small>
        <button @click="copy">{{ copied ? t('已复制') : t('复制详情') }}</button>
      </div>
      <textarea
        v-if="manual"
        readonly
        :value="JSON.stringify(run, null, 2)"
        @focus="($event.target as HTMLTextAreaElement).select()"
        aria-label="JSON"
      />
    </div>
  </BaseDialog>
</template>
<style scoped>
.audit {
  display: grid;
  min-width: 0;
  grid-template-columns: minmax(0, 1fr);
  gap: 14px;
  font-size: 14px;
  overflow-wrap: anywhere;
  font-variant-numeric: tabular-nums;
}
.meta,
.footer,
.line,
.tabs {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
.meta {
  margin-top: 10px;
  font-size: 12px;
}
.meta b,
.accent {
  color: var(--blue);
}
.stats {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 8px;
}
.stats > div {
  padding: 12px;
  background: var(--tint);
  border-radius: 12px;
  display: grid;
  gap: 4px;
}
.stats span,
.note,
.footer small {
  font-size: 12px;
  color: var(--muted);
}
.stats b {
  font-size: 18px;
}
.tabs {
  gap: 4px;
  border-bottom: 1px solid var(--outline);
}
.tabs button {
  flex: 1;
  font-size: 13px;
  padding: 9px 5px;
  white-space: normal;
}
.tabs [aria-pressed='true'],
.footer button {
  color: var(--blue);
  background: var(--tint);
  font-weight: 600;
}
.content {
  min-height: 180px;
  max-height: 46dvh;
  overflow: auto;
  padding-right: 6px;
}
h3 {
  margin: 12px 0;
  font-size: 14px;
}
h3:first-child {
  margin-top: 0;
}
p,
.line,
.meter {
  margin: 9px 0;
}
.meter {
  display: grid;
  grid-template-columns: minmax(90px, 25%) 1fr auto;
  align-items: center;
  gap: 12px;
  font-size: 13px;
}
.meter div,
.meter i {
  height: 7px;
  border-radius: 10px;
  background: var(--tint);
}
.meter i {
  display: block;
  background: var(--blue);
}
.line,
.footer {
  justify-content: space-between;
}
.footer,
.line,
details {
  border-top: 1px solid var(--outline);
  padding-top: 10px;
}
details {
  padding: 10px 0;
}
summary {
  cursor: pointer;
  font-weight: 600;
}
pre,
textarea {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  word-break: break-word;
  padding: 12px;
  border-radius: 12px;
  background: var(--tint);
  font:
    13px/1.6 ui-monospace,
    monospace;
  color: inherit;
  max-height: 270px;
  overflow: auto;
}
@media (max-width: 580px) {
  .stats {
    grid-template-columns: 1fr 1fr;
  }
  .stats > div {
    padding: 8px;
  }
  .stats b {
    font-size: 15px;
  }
  .tabs {
    gap: 0;
  }
  .content {
    max-height: 42dvh;
  }
}
</style>
