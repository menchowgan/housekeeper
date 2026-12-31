<script setup lang="ts">
import { ref } from 'vue'
import { request } from '../api/client'
import { useSubmit } from '../composables/useSubmit'
import { t } from '../i18n'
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
  <details class="audit" @toggle="($event.target as HTMLDetailsElement).open && load()">
    <summary>
      {{ t('家庭操作审计') }}
      <small>{{ t('家庭插件') }}</small>
    </summary>
    <p>{{ t('仅家庭所有者可开关。开启后记录全家库存和分区变更，关闭后保留历史。') }}</p>
    <p v-if="error" role="alert" class="danger">
      {{ error }}
      <button @click="load()">{{ t('刷新') }}</button>
    </p>
    <template v-if="page">
      <AppSwitch
        v-if="page.canConfigure"
        :model-value="page.enabled"
        :disabled="busy"
        :label="t('记录家庭操作')"
        @update:model-value="load([], $event)"
      />
      <strong v-else>{{ page.enabled ? t('已启用') : t('审计未开启') }}</strong>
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
      <article v-for="e in page.entries" :key="e.id">
        <header>
          <strong>{{ e.username }} · {{ t(actions[e.kind]) }}</strong>
          <small>{{ new Date(e.time).toLocaleString() }}</small>
        </header>
        <span v-if="e.previous">{{ describe(e.previous) }}</span>
        <b v-if="e.previous && e.current">→</b>
        <span v-if="e.current">{{ describe(e.current) }}</span>
      </article>
      <p v-if="!page.entries.length && !busy">{{ t('暂无匹配的审计记录') }}</p>
      <footer v-if="actor.trim() === appliedActor && (cursors.length || page.next)">
        <button :disabled="busy || !cursors.length" @click="load(cursors.slice(0, -1))">
          {{ t('上一页') }}
        </button>
        <button :disabled="busy || !page.next" @click="page.next && load([...cursors, page.next])">
          {{ t('下一页') }}
        </button>
      </footer>
    </template>
  </details>
</template>
<style scoped>
.audit {
  border: 1px solid var(--line);
  border-radius: 16px;
  padding: 16px;
  overflow-wrap: anywhere;
  min-width: 0;
}
summary {
  cursor: pointer;
  font-weight: 650;
}
small,
p {
  color: var(--muted);
  font-weight: 400;
}
summary small {
  color: var(--blue);
  background: var(--tint);
  border-radius: 12px;
  padding: 3px 9px;
  margin-left: 6px;
}
form,
header,
footer {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin: 12px 0;
}
form > * {
  flex: 1 1 125px;
  min-width: 0;
}
article {
  padding: 12px 0;
  border-top: 1px solid var(--line);
  line-height: 1.6;
  font-size: 14px;
}
header {
  justify-content: space-between;
  margin: 0 0 4px;
}
b {
  padding: 0 6px;
  color: var(--blue);
}
footer {
  justify-content: flex-end;
}
</style>
