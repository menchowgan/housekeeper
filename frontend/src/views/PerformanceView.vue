<script setup lang="ts">
import { computed, ref, onMounted, onUnmounted } from 'vue'
import PageHeader from '../components/PageHeader.vue'
import AppIcon from '../components/AppIcon.vue'
import { request } from '../api/client'
import { t, locale } from '../i18n'

type Pool = { active: number; idle: number; waiting: number; max: number }
type Sample = {
  time: number
  cpu: number | null
  heap: number
  rps: number
  latency: number | null
}
type Snapshot = {
  uptime: number
  heapUsed: number
  heapMax: number
  threads: number
  gcMs: number
  mysql: Pool | null
  vector: Pool | null
  requests: number
  errors: number
  averageMs: number | null
  history: Sample[]
  slowest: { route: string; count: number; errors: number; averageMs: number }[]
}
const data = ref<Snapshot>()
const busy = ref(false),
  paused = ref(false),
  error = ref('')
let timer: number | undefined
async function refresh() {
  if (busy.value) return
  busy.value = true
  try {
    data.value = await request<Snapshot>('/admin/performance')
    error.value = ''
  } catch (e) {
    error.value = (e as Error).message
  } finally {
    busy.value = false
  }
}
function togglePolling() {
  paused.value = !paused.value
  poll()
}
function selectMetric(m: (typeof metrics)[number]) {
  metric.value = m
  hover.value = undefined
}
function selectRange(n: number) {
  range.value = n
  hover.value = undefined
}
function poll() {
  if (!paused.value && !document.hidden) void refresh()
}
onMounted(() => {
  poll()
  timer = window.setInterval(poll, 10000)
  document.addEventListener('visibilitychange', poll)
})
onUnmounted(() => {
  clearInterval(timer)
  document.removeEventListener('visibilitychange', poll)
})
const metrics = [
  { key: 'cpu', label: '进程 CPU', icon: 'processor', unit: '%', color: 'var(--blue)' },
  { key: 'heap', label: '堆内存', icon: 'memory', unit: '%', color: '#169c83' },
  { key: 'rps', label: '每秒请求', icon: 'performance', unit: 'req/s', color: '#8964df' },
  { key: 'latency', label: '平均响应耗时', icon: 'timer', unit: 'ms', color: '#d88625' },
] as const
const metric = ref<(typeof metrics)[number]>(metrics[0])
const range = ref(5)
const latest = computed(() => data.value?.history.at(-1))
const hover = ref<number>()
function format(value: number | null | undefined, digits = 1) {
  return value == null ? '—' : value.toLocaleString(locale.value, { maximumFractionDigits: digits })
}
function time(ms: number) {
  return new Date(ms).toLocaleTimeString(locale.value, { hour12: false })
}
function duration(ms: number) {
  const sec = Math.floor(ms / 1000)
  return [Math.floor(sec / 3600), Math.floor((sec % 3600) / 60), sec % 60]
    .map((v) => String(v).padStart(2, '0'))
    .join(':')
}
const points = computed(() => {
  const end = latest.value?.time ?? 0
  return (data.value?.history ?? [])
    .filter((p) => end - p.time <= range.value * 60000)
    .map((p) => ({ value: p[metric.value.key], time: p.time }))
})
const max = computed(() =>
  metric.value.unit === '%'
    ? 100
    : Math.max(1, Math.ceil(Math.max(...points.value.map((p) => p.value ?? 0)) * 1.15)),
)
const plot = computed(() => {
  const series = points.value
  const first = series[0]?.time ?? 0
  const span = Math.max(1, (series.at(-1)?.time ?? 0) - first)
  return series.map((p) => ({
    ...p,
    x: series.length === 1 ? 500 : ((p.time - first) / span) * 1000,
    y: 180 - ((p.value ?? 0) / max.value) * 180,
  }))
})
const path = computed(() =>
  plot.value
    .map((p, i) =>
      p.value == null ? '' : (plot.value[i - 1]?.value == null ? 'M' : 'L') + p.x + ' ' + p.y,
    )
    .join(' ')
    .trim(),
)
const focus = computed(() => plot.value[hover.value ?? -1] ?? plot.value.at(-1))
function inspect(e: PointerEvent) {
  const rect = (e.currentTarget as HTMLElement).getBoundingClientRect()
  const x = ((e.clientX - rect.left) * 1000) / rect.width
  hover.value = plot.value.reduce(
    (best, p, i, a) => (Math.abs(p.x - x) < Math.abs(a[best]!.x - x) ? i : best),
    0,
  )
}
const pools = computed(() => [
  { name: 'MySQL', pool: data.value?.mysql },
  { name: 'PostgreSQL · pgvector', pool: data.value?.vector },
])
</script>
<template>
  <PageHeader :subtitle="t('当前后端实例 · 每 10 秒采样')">
    <div class="row actions">
      <span v-if="latest" class="muted">
        <i :class="{ off: paused || error }"></i>
        {{ paused ? t('已暂停') : time(latest.time) }}
      </span>
      <button class="outline" @click="togglePolling">
        {{ paused ? t('继续刷新') : t('暂停') }}
      </button>
      <button class="primary" :disabled="busy" @click="refresh">
        <AppIcon name="reload" :size="15" />
        {{ t('刷新') }}
      </button>
    </div>
  </PageHeader>
  <p v-if="error" role="alert">{{ error }} {{ data ? t('当前显示上次成功采样的数据') : '' }}</p>
  <p v-if="!data && busy">{{ t('加载中') }}</p>
  <div v-if="data && latest" class="monitor section">
    <div class="tiles">
      <button
        v-for="m in metrics"
        :key="m.key"
        class="card tile"
        :style="{ '--accent': m.color }"
        :aria-pressed="metric.key === m.key"
        @click="selectMetric(m)"
      >
        <span class="between">
          {{ t(m.label) }}
          <AppIcon :name="m.icon" :size="19" />
        </span>
        <strong>
          {{ format(latest[m.key], m.key === 'rps' ? 2 : 1) }}
          <small>{{ m.unit }}</small>
        </strong>
        <span class="muted" v-if="m.key === 'heap'">
          {{ format(data.heapUsed / 1048576, 0) }} / {{ format(data.heapMax / 1048576, 0) }} MiB
        </span>
        <span class="muted" v-else-if="m.key === 'cpu'">
          {{ t('线程数') }} · {{ data.threads }}
        </span>
        <span class="muted" v-else-if="m.key === 'rps'">
          {{ t('累计请求') }} · {{ format(data.requests) }}
        </span>
        <span v-else class="muted">{{ t('累计均值') }} · {{ format(data.averageMs) }} ms</span>
      </button>
    </div>
    <div class="middle">
      <section class="card chart" :style="{ '--accent': metric.color }">
        <div class="between">
          <h2>{{ t(metric.label) }} · {{ t('趋势') }}</h2>
          <div class="switcher">
            <button
              v-for="n in [5, 15]"
              :key="n"
              :aria-pressed="range === n"
              @click="selectRange(n)"
            >
              {{ n }} min
            </button>
          </div>
        </div>
        <p v-if="focus" class="muted readout">
          {{ time(focus.time) }}　
          <b>{{ format(focus.value, 2) }} {{ metric.unit }}</b>
        </p>
        <div class="graph" @pointermove="inspect" @pointerleave="hover = undefined">
          <div
            v-for="n in [0, 1, 2, 3, 4]"
            :key="n"
            class="gridline"
            :style="{ top: n * 25 + '%' }"
          >
            <span>{{ format((max * (4 - n)) / 4, 2) }}</span>
          </div>
          <svg viewBox="0 0 1000 180" preserveAspectRatio="none" aria-hidden="true">
            <path
              :d="path"
              vector-effect="non-scaling-stroke"
              stroke="var(--accent)"
              fill="none"
              stroke-width="2.4"
              stroke-linecap="round"
              stroke-linejoin="round"
            />
          </svg>
          <template v-for="(p, i) in plot" :key="p.time">
            <span
              v-if="
                p.value != null &&
                (p === focus || (plot[i - 1]?.value == null && plot[i + 1]?.value == null))
              "
              class="dot"
              :style="{ left: p.x / 10 + '%', top: p.y / 1.8 + '%' }"
            ></span>
          </template>
          <div
            v-if="hover != null && focus"
            class="cursor"
            :style="{ left: focus.x / 10 + '%' }"
          ></div>
          <p v-if="!path" class="muted empty">{{ t('该时段没有请求') }}</p>
          <div class="times between">
            <span>{{ time(points[0]!.time) }}</span>
            <span v-if="points.length > 1">{{ time(latest.time) }}</span>
          </div>
        </div>
      </section>
      <section class="card runtime">
        <h2>{{ t('运行概况') }}</h2>
        <p class="between">
          <span class="muted">{{ t('运行时间') }}</span>
          <b>{{ duration(data.uptime) }}</b>
        </p>
        <p class="between">
          <span class="muted">{{ t('累计 GC 耗时') }}</span>
          <b>{{ format(data.gcMs) }} ms</b>
        </p>
        <p class="between">
          <span class="muted">{{ t('累计 5xx 错误') }}</span>
          <b :class="{ danger: data.errors }">
            {{ format(data.errors) }} ·
            {{ data.requests ? format((100 * data.errors) / data.requests, 2) + '%' : '—' }}
          </b>
        </p>
        <div v-for="{ name, pool } in pools" :key="name" class="pool">
          <div class="between">
            <b>{{ name }}</b>
            <span v-if="pool">{{ pool.active }} / {{ pool.max }}</span>
            <span v-else class="muted">{{ t('连接池未启动') }}</span>
          </div>
          <template v-if="pool">
            <div class="track">
              <div :style="{ width: (pool.active / pool.max) * 100 + '%' }"></div>
            </div>
            <small class="muted">
              {{ t('活跃连接') }} {{ pool.active }}　{{ t('空闲连接') }} {{ pool.idle }}　
              <span :class="{ danger: pool.waiting }">{{ t('等待连接') }} {{ pool.waiting }}</span>
            </small>
          </template>
        </div>
      </section>
    </div>
    <section class="card">
      <h2>{{ t('接口耗时排行') }}</h2>
      <p class="muted">{{ t('启动以来按平均耗时排序，含 AI 流式响应全程') }}</p>
      <div class="scroll">
        <table>
          <thead>
            <tr>
              <th>{{ t('接口路径') }}</th>
              <th>{{ t('请求次数') }}</th>
              <th>5xx</th>
              <th>{{ t('平均响应耗时') }}</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="r in data.slowest" :key="r.route">
              <td>
                <code>{{ r.route }}</code>
              </td>
              <td>{{ format(r.count) }}</td>
              <td :class="{ danger: r.errors }">{{ r.errors }}</td>
              <td>
                <b>{{ format(r.averageMs) }} ms</b>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
      <p v-if="!data.slowest.length" class="muted">{{ t('暂无接口采样') }}</p>
    </section>
  </div>
</template>
<style scoped>
.monitor,
.tiles,
.middle {
  display: grid;
  gap: 16px;
  min-width: 0;
  grid-template-columns: minmax(0, 1fr);
  font-variant-numeric: tabular-nums;
}
.tiles {
  grid-template-columns: repeat(4, minmax(0, 1fr));
}
.middle {
  grid-template-columns: minmax(0, 1.85fr) minmax(300px, 1fr);
}
.actions {
  flex-wrap: wrap;
}
.actions i {
  display: inline-block;
  background: #15ad83;
  border-radius: 50%;
  width: 8px;
  height: 8px;
  margin-right: 7px;
}
.actions i.off {
  background: var(--muted);
}
.outline {
  border: 1px solid var(--outline);
  background: var(--surface);
}
.tile {
  display: grid;
  text-align: left;
  justify-content: stretch;
  white-space: normal;
  gap: 6px;
  background: var(--surface);
  padding: 17px 19px;
}
.tile svg,
.readout b {
  color: var(--accent);
}
.tile[aria-pressed='true'],
.tile:hover {
  border-color: var(--accent);
  box-shadow: inset 0 0 0 1px var(--accent);
  background: color-mix(in srgb, var(--accent) 5%, var(--surface));
  color: inherit;
}
.tile strong {
  font-size: 28px;
  line-height: 1.3;
}
.tile small,
.tile .muted,
.readout,
.pool small {
  font-size: 12px;
}
.tile small {
  font-weight: 500;
  color: var(--muted);
}
.switcher {
  display: flex;
  background: var(--tint);
  border-radius: 9px;
  padding: 3px;
}
.switcher button {
  font-size: 12px;
  border-radius: 7px;
  padding: 5px 9px;
}
.switcher [aria-pressed='true'] {
  color: var(--blue);
  background: var(--surface);
  box-shadow: 0 1px 4px #18295c12;
}
.chart {
  display: flex;
  flex-direction: column;
}
.chart .between {
  flex-wrap: wrap;
}
.readout {
  margin-top: 6px;
}
.graph {
  position: relative;
  margin: 22px 9px 32px 54px;
  min-height: 175px;
  flex: 1;
  cursor: crosshair;
}
.graph svg {
  position: absolute;
  width: 100%;
  height: 100%;
  overflow: visible;
}
.gridline {
  position: absolute;
  width: 100%;
  border-top: 1px dashed var(--outline);
}
.gridline span,
.times {
  color: var(--muted);
  font-size: 11px;
  position: absolute;
}
.gridline span {
  right: calc(100% + 10px);
  transform: translateY(-50%);
}
.times {
  top: calc(100% + 12px);
  width: 100%;
}
.dot {
  position: absolute;
  transform: translate(-50%, -50%);
  width: 10px;
  height: 10px;
  background: var(--accent);
  border-radius: 50%;
  border: 2px solid var(--surface);
  z-index: 1;
}
.cursor {
  position: absolute;
  height: 100%;
  border-left: 1px solid var(--accent);
  opacity: 0.5;
}
.empty {
  position: absolute;
  top: 40%;
  width: 100%;
  text-align: center;
}
.runtime p,
.pool {
  margin-top: 13px;
}
.runtime p {
  font-size: 13px;
}
.pool {
  border-top: 1px solid var(--line);
  padding-top: 12px;
  font-size: 13px;
}
.track {
  height: 6px;
  background: var(--line);
  border-radius: 6px;
  overflow: hidden;
  margin: 8px 0 4px;
}
.track div {
  height: 100%;
  background: var(--blue);
}
.scroll {
  overflow: auto;
  margin-top: 12px;
}
table {
  width: 100%;
  font-size: 13px;
  border-collapse: collapse;
  white-space: nowrap;
}
td,
th {
  padding: 11px 9px;
  text-align: right;
  border-bottom: 1px solid var(--line);
}
th {
  background: var(--tint);
  font-weight: 500;
}
td:first-child,
th:first-child {
  text-align: left;
}
tr:last-child td {
  border: 0;
}
@media (max-width: 1040px) {
  .tiles {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .middle {
    grid-template-columns: minmax(0, 1fr);
  }
}
@media (max-width: 600px) {
  .tiles,
  .middle,
  .monitor {
    gap: 10px;
  }
  .tile {
    padding: 12px;
  }
  .tile strong {
    font-size: 22px;
  }
  .chart h2 {
    font-size: 15px;
  }
  .tile .between {
    font-size: 13px;
  }
  .graph {
    margin-left: 45px;
  }
  .actions {
    gap: 8px;
  }
}
</style>
