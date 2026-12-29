<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { settings, type ContextPolicy, providerName } from '../stores/session'
import { inventory, memory } from '../stores/assistantPreferences'
import { request } from '../api/client'
import { notify } from '../composables/feedback'
import { useSubmit } from '../composables/useSubmit'
import { t, locale } from '../i18n'
import { reasons, type BudgetReport } from './contextBudget'
import BudgetReportView from './BudgetReportView.vue'

interface Result extends BudgetReport {
  embeddingModel?: string
  eligible?: number
  cached?: number
  embedded?: number
  queued?: number
  totalMs: number
  embedMs?: number
  searchMs?: number
  memoryError?: string
  candidates: {
    session: string
    turn: number
    text: string
    score: number
    reason: keyof typeof reasons
  }[]
}
const { busy, error, run } = useSubmit()
const defaults: ContextPolicy = {
  threshold: 0.6,
  topK: 3,
  memoryPct: 15,
  summaryPct: 15,
  replyPct: 20,
}
const draft = ref({ ...defaults })
const query = ref('')
const result = ref<Result>()
const testing = ref(false)
const limit = computed(() => settings.value!.context)
const buckets = [
  { key: 'memoryPct', title: '记忆上限', min: 0, max: 40, color: '#3476dc' },
  { key: 'summaryPct', title: '摘要上限', min: 0, max: 30, color: '#148879' },
  { key: 'replyPct', title: '回复预留', min: 5, max: 50, color: '#be7722' },
] as const
const remaining = computed(() => 100 - buckets.reduce((n, b) => n + Number(draft.value[b.key]), 0))
const changed = computed(() =>
  Object.keys(defaults).some(
    (k) =>
      draft.value[k as keyof ContextPolicy] !== settings.value?.policy?.[k as keyof ContextPolicy],
  ),
)
const signature = computed(() =>
  JSON.stringify([
    settings.value?.provider,
    settings.value?.model,
    limit.value,
    inventory.value,
    query.value,
    draft.value,
    settings.value?.providers,
  ]),
)
watch(
  () => settings.value?.provider,
  () => {
    draft.value = { ...defaults, ...settings.value?.policy }
    query.value = ''
  },
  { immediate: true },
)
watch(signature, () => {
  result.value = undefined
  error.value = ''
})
const adopted = computed(
  () => result.value?.candidates.filter((c) => c.reason === 'included').length ?? 0,
)
function submit(event: SubmitEvent) {
  if (remaining.value < 20 || busy.value) return
  const trial = (event.submitter as HTMLButtonElement | null)?.value === 'test'
  const provider = settings.value!.provider
  const key = signature.value
  const policy = { ...draft.value }
  const path =
    '/assistant/context' + (trial ? '/test' : '') + '?provider=' + encodeURIComponent(provider)
  testing.value = trial
  void run(async () => {
    if (trial) {
      if (!query.value.trim()) return
      result.value = undefined
      const data = await request<Result>(path, 'POST', {
        question: query.value.trim(),
        inventory: inventory.value,
        policy,
      })
      if (signature.value === key) result.value = data
    } else {
      const saved = await request<ContextPolicy>(path, 'PUT', policy)
      if (settings.value?.provider === provider) settings.value.policy = saved
      notify(t('已保存设置'))
    }
  })
}
</script>
<template>
  <form class="context-form" @submit.prevent="submit">
    <div class="line">
      <strong>{{ t('检索参数') }}</strong>
      <small>{{ providerName(settings!.provider) }} · {{ settings!.model }}</small>
    </div>
    <fieldset :disabled="busy">
      <div class="pair">
        <label>
          {{ t('相似度阈值') }}
          <input
            type="number"
            step="0.01"
            min="0"
            max="1"
            required
            v-model.number="draft.threshold"
          />
        </label>
        <label>
          Top K
          <input type="number" min="1" max="20" step="1" required v-model.number="draft.topK" />
        </label>
      </div>
      <p>{{ t('阈值越高筛选越严格。Top K 限制进入预算筛选的记忆条数。') }}</p>
      <div class="line">
        <strong>{{ t('Token 预算') }}</strong>
        <b>{{ limit.toLocaleString(locale) }} Tokens</b>
      </div>
      <div class="bar" aria-hidden="true">
        <i
          v-for="b in buckets"
          :key="b.key"
          :style="{ width: draft[b.key] + '%', background: b.color }"
        />
      </div>
      <label v-for="b in buckets" :key="b.key" class="slider">
        <span>
          <i :style="{ background: b.color }" />
          {{ t(b.title) }}
        </span>
        <input
          type="range"
          :min="b.min"
          :max="b.max"
          step="1"
          :style="{ accentColor: b.color }"
          v-model.number="draft[b.key]"
        />
        <output>
          {{ draft[b.key] }}% ·
          {{ Math.floor((limit * draft[b.key]) / 100).toLocaleString(locale) }}
        </output>
      </label>
      <p>{{ t('系统指令、问题、工具和历史共用剩余空间。未用完的记忆和摘要额度可用于历史。') }}</p>
      <div v-if="remaining < 20" role="alert">{{ t('三项合计不能超过 80%') }}</div>
      <div class="line">
        <button type="button" @click="draft = { ...defaults }">{{ t('恢复默认参数') }}</button>
        <button class="primary" type="submit" value="save" :disabled="!changed || remaining < 20">
          {{ busy && !testing ? t('加载中') : t('保存设置') }}
        </button>
      </div>
      <hr />
      <div class="line">
        <strong>{{ t('记忆召回测试') }}</strong>
        <small>{{ t('库存权限') }} {{ inventory ? '✓' : '–' }}</small>
      </div>
      <p>{{ t('按当前参数模拟空白会话。仅调用向量服务，可能补建索引，不保存对话。') }}</p>
      <p v-if="!memory">{{ t('聊天记忆召回已关闭，手动测试仍会检索当前账号记忆。') }}</p>
      <textarea
        v-model="query"
        :placeholder="t('例如，我平时喜欢哪种牛奶？')"
        :aria-label="t('测试问题')"
        rows="2"
        maxlength="16000"
      />
      <button
        class="primary"
        type="submit"
        value="test"
        :disabled="remaining < 20 || !query.trim()"
      >
        {{ busy && testing ? t('加载中') : t('开始测试') }}
      </button>
    </fieldset>
    <div v-if="error" role="alert">{{ error }}</div>
    <section v-if="result" aria-live="polite">
      <div class="line">
        <strong>{{ t('已采用') }} {{ adopted }} / {{ result.candidates.length }}</strong>
        <small>{{ result.totalMs }} ms</small>
      </div>
      <p v-if="result.memoryError" role="alert">
        {{ t('失败阶段') }} · {{ result.memoryError }} · {{ t('请检查向量服务和数据库') }}
      </p>
      <template v-else>
        <p>
          {{ result.embeddingModel }} · {{ t('候选') }} {{ result.eligible }} · {{ t('本轮补建') }}
          {{ result.embedded ?? 0 }} · {{ t('待补建') }} {{ result.queued ?? 0 }}
        </p>
        <p v-if="result.embedMs != null">
          {{ t('向量化') }} {{ result.embedMs }} ms · {{ t('向量检索') }} {{ result.searchMs }} ms
        </p>
        <p v-if="!result.candidates.length">{{ t('没有可检索的记忆') }}</p>
        <article v-for="(c, i) in result.candidates" :key="i">
          <div class="line">
            <b>#{{ i + 1 }} · {{ c.score.toFixed(3) }}</b>
            <b :class="{ hit: c.reason === 'included' }">{{ t(reasons[c.reason]) }}</b>
          </div>
          <div class="bar">
            <i
              :style="{
                width: Math.max(0, c.score * 100) + '%',
                background: c.reason === 'included' ? '#148879' : 'var(--muted)',
              }"
            />
          </div>
          <div>{{ c.text }}</div>
          <small :title="c.session">ID {{ c.session.slice(0, 8) }} · #{{ c.turn }}</small>
        </article>
      </template>
      <BudgetReportView :report="result" />
    </section>
  </form>
</template>
<style scoped>
.context-form,
fieldset,
section,
article {
  display: grid;
  gap: 12px;
  min-width: 0;
}
fieldset {
  margin: 0;
  border: 0;
  padding: 0;
}
.line,
.pair,
.slider {
  display: flex;
  gap: 10px;
  align-items: center;
  justify-content: space-between;
}
.line {
  flex-wrap: wrap;
}
.pair label {
  display: grid;
  gap: 5px;
  flex: 1;
  min-width: 0;
}
input,
textarea {
  min-width: 0;
  width: 100%;
  box-sizing: border-box;
  color: inherit;
}
textarea,
input[type='number'] {
  padding: 10px;
  background: var(--control-bg);
  border: 1px solid var(--outline);
  border-radius: 10px;
  font: inherit;
}
p,
small {
  font-size: 13px;
  color: var(--muted);
  line-height: 1.6;
  margin: 0;
}
.bar {
  display: flex;
  height: 9px;
  border-radius: 6px;
  background: var(--line);
  overflow: hidden;
}
.slider {
  font-size: 13px;
  display: grid;
  grid-template-columns: minmax(85px, 1fr) minmax(55px, 1fr) auto;
}
.slider i {
  display: inline-block;
  height: 8px;
  width: 8px;
  margin-right: 6px;
  border-radius: 50%;
}
.context-form label {
  margin: 0;
}
.line .primary {
  width: auto;
  margin: 0;
}
.slider input[type='range'] {
  appearance: auto;
  background: transparent;
  border: none;
  cursor: pointer;
  padding: 0;
  margin: 0;
  height: 20px;
}
output {
  font-variant-numeric: tabular-nums;
  text-align: right;
  min-width: 86px;
}
hr {
  border: 0;
  border-top: 1px solid var(--line);
  width: 100%;
}
article {
  padding: 12px;
  gap: 6px;
  border: 1px solid var(--line);
  border-radius: 12px;
  overflow-wrap: anywhere;
}
article .bar {
  height: 4px;
}
.hit {
  color: #148879;
}
</style>
