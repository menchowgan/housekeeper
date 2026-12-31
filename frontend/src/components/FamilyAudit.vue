<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { request } from '../api/client'
import { useSubmit } from '../composables/useSubmit'
import { locale, t } from '../i18n'
import AppSelect from './AppSelect.vue'
import AppSwitch from './AppSwitch.vue'

const actions = {
  ITEM_ADDED: '新增物品',
  ITEM_UPDATED: '更新库存',
  ITEM_MOVED: '移动库存',
  ITEM_REMOVED: '移除库存',
  ROOM_ADDED: '创建分区',
  ROOM_UPDATED: '更新分区',
  ROOM_REMOVED: '删除分区',
} as const
interface State {
  id: number
  name: string
  quantity?: number
  expiry?: string
  room?: string
  furniture?: string
  furnitureId?: number
}
interface Entry {
  id: number
  username: string
  actorId: number
  time: number
  kind: keyof typeof actions
  previous?: State
  current?: State
}
interface Page {
  enabled: boolean
  canConfigure: boolean
  entries: Entry[]
  next?: number
}
const { run, error, busy } = useSubmit()
const page = ref<Page>(),
  actor = ref(''),
  appliedActor = ref(''),
  topic = ref(''),
  cursors = ref<number[]>([])
const expanded = ref(false)
const log = ref<HTMLElement>()
onMounted(() => load())
const path = '/family/audit'
function load(stack: number[] = [], enabled?: boolean) {
  return run(async () => {
    try {
      if (enabled !== undefined) await request(path, 'PUT', { enabled })
      const params = new URLSearchParams()
      if (topic.value) params.set('topic', topic.value)
      const username = stack.length ? appliedActor.value : actor.value.trim()
      if (username) params.set('actor', username)
      if (stack.length) params.set('before', String(stack[stack.length - 1]))
      page.value = await request<Page>(path + '?' + params)
      appliedActor.value = username
      cursors.value = stack
      log.value?.scrollTo(0, 0)
    } catch (e) {
      page.value = undefined
      throw e
    }
  })
}
function changeTopic(value: string) {
  topic.value = value
  load()
}
function describe(s: State) {
  const parts = [s.name + ' #' + s.id]
  if (s.quantity != null) {
    parts.push('× ' + s.quantity, s.room || t('未分区'))
    if (s.furnitureId) parts.push((s.furniture || '') + ' #' + s.furnitureId)
    if (s.expiry) parts.push(t('到期日期') + ' ' + s.expiry)
  }
  return parts.join(' · ')
}
</script>
<template>
  <div class="audit">
    <section class="extension panel-wash" :aria-busy="busy">
      <AppSwitch
        :model-value="page?.enabled ?? false"
        :disabled="busy || !page?.canConfigure"
        :label="t('家庭操作审计')"
        @update:model-value="load([], $event)"
      />
      <small>{{ t('服务端') }} · {{ t('家庭插件') }}</small>
      <p>{{ t('仅家庭所有者可开关。开启后记录全家库存和分区变更，关闭后保留历史。') }}</p>
      <p v-if="error" role="alert" class="danger">
        {{ error }}
        <button type="button" class="link" @click="load()">{{ t('刷新') }}</button>
      </p>
      <template v-if="page">
        <div class="log-actions">
          <button
            type="button"
            class="link"
            :aria-expanded="expanded"
            @click="expanded = !expanded"
          >
            {{ t('审计记录') }} {{ expanded ? '▴' : '▾' }}
          </button>
        </div>
        <template v-if="expanded">
          <form @submit.prevent="load()">
            <AppSelect
              :model-value="topic"
              :disabled="busy"
              :label="t('家庭操作审计')"
              :options="[
                { value: '', label: t('全部操作') },
                { value: 'STOCK', label: t('库存操作') },
                { value: 'ROOMS', label: t('分区操作') },
              ]"
              @update:model-value="changeTopic"
            />
            <input
              v-model="actor"
              :disabled="busy"
              :placeholder="t('输入完整用户名')"
              :aria-label="t('用户名')"
              maxlength="64"
            />
            <button :disabled="busy">{{ t('筛选并刷新') }}</button>
          </form>

          <div ref="log" class="log">
            <article v-for="e in page.entries" :key="e.id">
              <div class="row">
                <strong>{{ e.username }}</strong>
                <span class="kind">{{ t(actions[e.kind]) }}</span>
                <time>{{ new Date(e.time).toLocaleString(locale) }}</time>
              </div>
              <div class="change">
                <span v-if="e.previous" :class="{ old: e.current }">
                  {{ describe(e.previous) }}
                </span>
                <span v-if="e.current">
                  <b v-if="e.previous">→</b>
                  {{ describe(e.current) }}
                </span>
              </div>
            </article>
            <p v-if="!page.entries.length && !busy" class="empty">{{ t('暂无匹配的审计记录') }}</p>
          </div>
          <footer v-if="actor.trim() === appliedActor && (cursors.length || page.next)">
            <button :disabled="busy || !cursors.length" @click="load(cursors.slice(0, -1))">
              {{ t('上一页') }}
            </button>
            <button
              :disabled="busy || !page.next"
              @click="page.next && load([...cursors, page.next])"
            >
              {{ t('下一页') }}
            </button>
          </footer>
        </template>
      </template>
    </section>
  </div>
</template>
<style scoped src="./plugin-card.css"></style>
<style scoped>
.audit {
  container-type: inline-size;
  min-width: 0;
}
p:not(.danger),
small,
time,
.old {
  color: var(--muted);
}
p,
small,
time {
  font-size: 13px;
  line-height: 1.6;
}
form {
  display: grid;
  grid-template-columns: minmax(120px, 1fr) minmax(150px, 2fr) auto;
  gap: 8px;
  align-items: center;
  margin: 4px 0 10px;
}
form > * {
  min-width: 0;
}
form button {
  background: var(--tint);
  color: var(--blue);
}
article {
  padding: 12px 0;
  border-top: 1px solid var(--line);
  font-size: 14px;
  line-height: 1.6;
}
.row,
.change,
footer {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.kind {
  background: var(--tint);
  color: var(--blue);
  border-radius: 7px;
  padding: 2px 7px;
  font-size: 12px;
}
time {
  margin-left: auto;
}
.change {
  margin-top: 5px;
  gap: 2px 8px;
}
b {
  color: var(--blue);
}
.empty {
  text-align: center;
  padding: 14px 0;
}
footer {
  justify-content: flex-end;
  border-top: 1px solid var(--line);
  padding-top: 10px;
}
@container (max-width:520px) {
  form {
    grid-template-columns: minmax(0, 1fr) auto;
  }
  form > :first-child {
    grid-column: 1/-1;
  }
  time {
    width: 100%;
  }
  .row {
    row-gap: 3px;
  }
}
</style>
