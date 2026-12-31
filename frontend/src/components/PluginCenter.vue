<script setup lang="ts">
import FamilyAudit from './FamilyAudit.vue'
import { manageHome } from '../stores/account'
import { computed, onMounted, ref } from 'vue'
import { plugins } from '../plugins'
import { request } from '../api/client'
import { ask } from '../composables/feedback'
import { useSubmit } from '../composables/useSubmit'
import { locale, t, type Message } from '../i18n'
import BaseDialog from './BaseDialog.vue'
import PluginOptions from './PluginOptions.vue'
import AppSwitch from './AppSwitch.vue'

interface ServerPlugin {
  id: string
  name: string
  description: string
  version: string
  enabled: boolean
  supported: string[]
  topics: string[]
  totals: Record<string, number>
  permissions: string[]
  grants: string[]
  revision: number
  options: Record<string, number>
  fields: Record<string, { min: number; max: number; initial: number }>
}
interface Run {
  id: number
  kind: string
  count: number
  succeeded: boolean
  timestamp: number
}
const labels: Record<string, Message> = {
  INVENTORY_READ: '读取库存和到期日期',
  PLAN_READ: '读取分区和家具位置',
  EVENT_COUNTS: '接收已订阅事件的类型和数量',
  STOCK: '物品清单',
  ROOMS: '房屋分区',
  REMINDERS: '自定义提醒',
  ASSISTANT: 'AI助手',
  ITEM_ADDED: '物品入库',
  ITEM_UPDATED: '物品更新',
  ITEM_REMOVED: '物品移除',
  ITEM_MOVED: '物品移动',
  ROOM_ADDED: '新增分区',
  ROOM_UPDATED: '分区更新',
  ROOM_REMOVED: '删除分区',
  REPLY_COMPLETED: 'AI 回复完成',
  REMINDER_CREATED: '添加提醒',
  REMINDER_COMPLETED: '提醒完成',
}
function label(key: string) {
  return labels[key] ? t(labels[key]) : key
}
const filters = ['全部插件', '浏览器', '服务端'] as const
const filter = ref<(typeof filters)[number]>('全部插件')
const server = ref<ServerPlugin[]>([])
const runs = ref<Run[]>([])
const expanded = ref('')
const { busy, error, run } = useSubmit()
const enabled = computed(
  () =>
    plugins.filter((p) => p.enabled.value).length + server.value.filter((p) => p.enabled).length,
)
const historyPath = (id: string) => '/plugins/' + id + '/runs'
function refresh() {
  return run(async () => {
    server.value = await request<ServerPlugin[]>('/plugins')
    if (expanded.value) runs.value = await request<Run[]>(historyPath(expanded.value))
  })
}
onMounted(refresh)
function title(p: ServerPlugin) {
  return p.id === 'activity' ? t('家庭动态') : p.id === 'space' ? t('空间工具集') : p.name
}
const consent = ref<{ name: string; permissions: string[]; allow: () => void }>()
function accept() {
  const action = consent.value?.allow
  consent.value = undefined
  action?.()
}
function toggleBrowser(p: (typeof plugins)[number], on: boolean) {
  if (!on) return p.setEnabled(false)
  consent.value = {
    name: t(p.name),
    permissions: p.permissions.map((key) => t(key)),
    allow: () => p.setEnabled(true),
  }
}
function setEnabled(p: ServerPlugin, on: boolean) {
  if (on && p.permissions.some((key) => !p.grants.includes(key))) {
    consent.value = {
      name: title(p),
      permissions: p.permissions.map(label),
      allow: () => save(p, true, p.topics, p.permissions),
    }
  } else save(p, on)
}
async function revoke(p: ServerPlugin) {
  if (await ask(t('撤销授权'), title(p) + ' · ' + t('撤销后将停用此插件，保留配置。')))
    save(p, false, p.topics, [])
}
function save(
  plugin: ServerPlugin,
  on: boolean,
  topics = plugin.topics,
  grants = plugin.grants,
  options = plugin.options,
) {
  void run(async () => {
    await request('/plugins/' + plugin.id, 'PUT', {
      enabled: on,
      topics,
      grants,
      options,
      revision: plugin.revision,
    })
    server.value = await request<ServerPlugin[]>('/plugins')
  })
}
function toggle(plugin: ServerPlugin, topic: string) {
  const topics = plugin.topics.includes(topic)
    ? plugin.topics.filter((t) => t !== topic)
    : [...plugin.topics, topic]
  if (topics.length) save(plugin, plugin.enabled, topics)
}
function history(id: string) {
  if (expanded.value === id) {
    expanded.value = ''
    return
  }
  void run(async () => {
    runs.value = await request<Run[]>(historyPath(id))
    expanded.value = id
  })
}
function clear(id: string) {
  void run(async () => {
    if (!(await ask(t('清空运行记录'), t('仅清空此插件的运行记录，保留累计统计。')))) return
    await request(historyPath(id), 'DELETE')
    runs.value = []
  })
}
</script>
<template>
  <div class="plugin-center">
    <BaseDialog v-if="consent" :title="consent.name" @close="consent = undefined">
      <strong>{{ t('所需权限') }}</strong>
      <ul>
        <li v-for="permission in consent.permissions" :key="permission">{{ permission }}</li>
      </ul>
      <div class="actions">
        <button type="button" data-initial @click="consent = undefined">{{ t('取消') }}</button>
        <button type="button" class="primary" @click="accept">{{ t('授权并启用') }}</button>
      </div>
    </BaseDialog>
    <div class="heading">
      <div>
        <h2>{{ t('插件管理中心') }}</h2>
        <small class="muted">
          {{ t('个人插件') }} · {{ t('已启用') }} {{ enabled }} / {{ plugins.length + server.length }}
        </small>
      </div>
      <button type="button" class="link" :disabled="busy" @click="refresh">{{ t('刷新') }}</button>
    </div>
    <div class="filters-row">
      <button
        v-for="key in filters"
        :key="key"
        type="button"
        :aria-pressed="filter === key"
        @click="filter = key"
      >
        {{ t(key) }}
      </button>
    </div>
    <p v-if="error" role="alert">{{ error }}</p>
    <template v-if="filter !== '服务端'">
      <p class="muted">{{ t('插件偏好仅保存在此浏览器的当前账号下。') }}</p>
      <div class="browser-plugins">
        <section v-for="plugin in plugins" :key="plugin.id" class="extension">
          <AppSwitch
            :label="t(plugin.name)"
            :disabled="!plugin.available"
            :model-value="plugin.enabled.value"
            @update:model-value="toggleBrowser(plugin, $event)"
          />
          <p>{{ t(plugin.description) }}</p>
          <small>
            {{ t('所需权限') }} · {{ plugin.permissions.map((key) => t(key)).join(' / ') }}
          </small>
          <p v-if="!plugin.available" role="status">{{ t('当前浏览器不支持此插件。') }}</p>
          <component v-if="plugin.enabled.value && plugin.settings" :is="plugin.settings" />
        </section>
      </div>
    </template>
    <template v-if="filter !== '浏览器'">
      <FamilyAudit v-if="manageHome" />
      <p class="muted">{{ t('服务端设置随账号同步。工具按需调用，事件插件按订阅运行。') }}</p>
      <section v-for="p in server" :key="p.id" class="extension">
        <AppSwitch
          :label="title(p)"
          :disabled="busy"
          :model-value="p.enabled"
          @update:model-value="setEnabled(p, $event)"
        />
        <small class="muted">{{ t('服务端') }} · v{{ p.version }}</small>
        <p>
          {{
            p.id === 'activity'
              ? t('按分类累计变动记录数和 AI 回复次数，不保存物品名称、提醒内容或对话正文。')
              : p.id === 'space'
                ? t(
                    '允许访问库存时，AI 可查询物品位置、分区、家具和临期分布，并在平面图上定位。只读，不修改布局。',
                  )
                : p.description
          }}
        </p>
        <small v-if="p.id === 'space'" class="muted">{{ t('试试问 AI「牛奶在哪里？」') }}</small>
        <div v-if="p.permissions?.length" class="permissions">
          <div>
            <b>
              {{ t('所需权限') }} ·
              {{ t(p.permissions.every((k) => p.grants.includes(k)) ? '已授权' : '未授权') }}
            </b>
            <small>{{ p.permissions.map(label).join(' / ') }}</small>
          </div>
          <button
            v-if="p.grants.length"
            type="button"
            class="link"
            :disabled="busy"
            @click="revoke(p)"
          >
            {{ t('撤销授权') }}
          </button>
        </div>
        <PluginOptions
          v-if="p.fields && Object.keys(p.fields).length"
          :key="p.id + p.revision"
          :fields="p.fields"
          :options="p.options"
          :busy="busy"
          @save="save(p, p.enabled, p.topics, p.grants, $event)"
        />
        <template v-if="p.supported.length">
          <div class="topics-title">
            <strong>{{ t('事件订阅') }}</strong>
            <small>{{ t('至少选择一类，修改后自动保存') }}</small>
          </div>
          <div class="topics">
            <button
              type="button"
              v-for="topic in p.supported"
              :key="topic"
              :disabled="busy || (p.topics.length === 1 && p.topics.includes(topic))"
              :aria-pressed="p.topics.includes(topic)"
              @click="toggle(p, topic)"
            >
              <span>{{ p.topics.includes(topic) ? '✓' : '+' }} {{ label(topic) }}</span>
              <b v-if="p.id === 'activity'">{{ p.totals[topic] ?? 0 }}</b>
            </button>
          </div>
          <div class="log-actions">
            <button
              class="link"
              type="button"
              :disabled="busy"
              :aria-expanded="expanded === p.id"
              @click="history(p.id)"
            >
              {{ t('运行记录') }} {{ expanded === p.id ? '▴' : '▾' }}
            </button>
            <button
              class="danger"
              v-if="expanded === p.id && runs.length"
              type="button"
              :disabled="busy"
              @click="clear(p.id)"
            >
              {{ t('清空运行记录') }}
            </button>
          </div>
          <div v-if="expanded === p.id" class="log">
            <p v-if="!runs.length">
              {{ t('暂无运行记录。开启插件后，完成一次订阅的操作并刷新。') }}
            </p>
            <template v-else>
              <small>{{ t('仅保留最近 100 次运行') }}</small>
              <div class="run" v-for="r in runs" :key="r.id">
                <span :class="r.succeeded ? 'ok' : 'danger'">
                  {{ t(r.succeeded ? '成功' : '失败') }}
                </span>
                <span>{{ label(r.kind) }} × {{ r.count }}</span>
                <time>{{ new Date(r.timestamp).toLocaleString(locale) }}</time>
              </div>
            </template>
          </div>
        </template>
      </section>
    </template>
  </div>
</template>
<style scoped>
.permissions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
  margin: 12px 0;
  padding: 12px;
  border-radius: 12px;
  background: var(--tint);
}
.permissions small {
  display: block;
  margin-top: 4px;
}
.permissions button {
  font-size: 13px;
}
.plugin-center {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 14px;
  container-type: inline-size;
}
.heading,
.topics-title,
.log-actions,
.run,
.filters-row {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
.heading,
.topics-title,
.log-actions {
  justify-content: space-between;
}
.heading {
  background: transparent;
  border: 0;
  padding: 0;
  position: static;
  height: auto;
}
.heading h2 {
  font-size: 19px;
  margin-bottom: 4px;
}
.filters-row button,
.topics button {
  border: 1px solid var(--outline);
  border-radius: 12px;
  white-space: normal;
}
button[aria-pressed='true'] {
  border-color: var(--blue);
  background: var(--tint);
  color: var(--blue);
}
.browser-plugins,
.topics {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}
.extension {
  background: var(--surface);
  border: 1px solid var(--line);
  border-radius: 16px;
  min-width: 0;
  padding: 16px;
  overflow-wrap: anywhere;
}
.extension .app-switch {
  width: 100%;
  justify-content: space-between;
  flex-direction: row-reverse;
  text-align: left;
  font-weight: 650;
  border: 0;
  padding: 0;
  background: transparent;
}
.plugin-center p,
.plugin-center small,
time {
  color: var(--muted);
  font-size: 13px;
  line-height: 1.6;
}
.extension p {
  margin-top: 6px;
}
.topics-title {
  margin: 18px 0 10px;
}
.topics {
  grid-template-columns: repeat(4, minmax(0, 1fr));
}
.topics button {
  flex-direction: column;
  align-items: start;
  text-align: left;
  gap: 5px;
  padding: 12px;
}
.topics b {
  font-size: 22px;
}
.log-actions {
  margin-top: 12px;
  border-top: 1px solid var(--line);
  padding-top: 8px;
}
.log-actions button {
  padding-inline: 0;
}
.log {
  overflow: auto;
  max-height: 320px;
}
.run {
  padding: 10px 0;
  border-bottom: 1px solid var(--line);
}
.run time {
  margin-left: auto;
}
.ok {
  color: var(--blue);
}
@container (max-width:680px) {
  .browser-plugins {
    grid-template-columns: minmax(0, 1fr);
  }
  .topics {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .extension {
    padding: 12px;
  }
  .filters-row {
    gap: 5px;
  }
  .filters-row button {
    padding: 8px;
  }
}
</style>
