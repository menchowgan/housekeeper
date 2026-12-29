<script setup lang="ts">
import AppSelect from './AppSelect.vue'
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import BaseDialog from './BaseDialog.vue'
import { request } from '../api/client'
import { useSubmit } from '../composables/useSubmit'
import { locale, t } from '../i18n'
const props = defineProps<{ provider: string }>()
const emit = defineEmits<{ close: []; changed: [] }>()
const labels = {
  active: '使用中',
  paused: '已暂停',
  replaced: '已替代',
  failed: '提取失败',
  pending: '正在提取',
} as const
const kinds = {
  preference: '个人偏好',
  storage: '收纳习惯',
  rule: '家庭规则',
  size: '规格偏好',
  brand: '品牌偏好',
} as const
interface Fact {
  id: number
  sessionId: string | null
  manual: boolean
  turnNo: number
  inventory: boolean
  timestamp: number
  version: number
  subject: string
  text: string
  category: keyof typeof kinds
  state: keyof typeof labels
}
const path = '/assistant/memories'
const suffix = '?provider=' + encodeURIComponent(props.provider)
const { busy, error, run } = useSubmit()
const list = ref<Fact[]>([])
const editing = ref<number>()
const removing = ref<number>()
const draft = ref('')
const importing = ref(false)
const adding = ref(false)
const blank = () => ({ category: 'preference', subject: '', text: '', inventory: false })
const entry = ref(blank())
function toggleForm(show: boolean) {
  adding.value = show
  importing.value = false
  entry.value = blank()
}
function addMemory() {
  void run(async () => {
    await request(path + suffix, 'POST', entry.value)
    entry.value = blank()
    adding.value = false
    search.value = ''
    emit('changed')
    await load()
  })
}
const imported = ref<number>()
const search = ref('')
const filtered = computed(() =>
  list.value.filter((item) =>
    (item.subject + ' ' + item.text + ' ' + (item.sessionId ?? ''))
      .toLowerCase()
      .includes(search.value.trim().toLowerCase()),
  ),
)
const active = computed(() => list.value.filter((f) => f.state === 'active').length)
let timer: number
async function load() {
  list.value = await request<Fact[]>(path + suffix)
}
onMounted(() => {
  void run(load)
  timer = window.setInterval(() => {
    if (
      list.value.some((f) => f.state === 'pending') &&
      !editing.value &&
      !removing.value &&
      !error.value
    )
      void run(load)
  }, 3000)
})
onBeforeUnmount(() => clearInterval(timer))
function update(item: Fact, action: string) {
  void run(async () => {
    await request(path + '/' + item.id + suffix, 'PUT', {
      action,
      version: item.version,
      text: action === 'edit' ? draft.value : undefined,
    })
    editing.value = undefined
    removing.value = undefined
    emit('changed')
    await load()
  })
}
function beginForget(item: Fact) {
  editing.value = undefined
  removing.value = item.id
}
function beginEdit(item: Fact) {
  removing.value = undefined
  editing.value = item.id
  draft.value = item.text
}
function importHistory() {
  void run(async () => {
    imported.value = await request<number>(path + '/import' + suffix, 'POST', {})
    importing.value = false
    await load()
  })
}
</script>
<template>
  <BaseDialog drawer :title="t('记忆管理')" @close="emit('close')">
    <div class="facts">
      <div class="between">
        <strong>{{ provider }} · {{ t('使用中') }} {{ active }}</strong>
        <button class="primary" :disabled="busy || adding" @click="toggleForm(true)">
          {{ t('新增记忆') }}
        </button>
      </div>
      <div class="between" v-if="!adding">
        <small class="muted">{{ t('同主题、同类别只启用最新一条。') }}</small>
        <button :disabled="busy" @click="importing = !importing">{{ t('整理旧会话') }}</button>
      </div>
      <form v-if="adding" class="confirm" @submit.prevent="addMemory">
        <AppSelect
          v-model="entry.category"
          :label="t('记忆分类')"
          :options="Object.entries(kinds).map(([value, name]) => ({ value, label: t(name) }))"
        />
        <input
          v-model.trim="entry.subject"
          required
          maxlength="80"
          :placeholder="t('记忆主题')"
          :aria-label="t('记忆主题')"
        />
        <textarea
          v-model.trim="entry.text"
          required
          maxlength="320"
          rows="3"
          :placeholder="t('记忆内容')"
          :aria-label="t('记忆内容')"
        />
        <label>
          <input type="checkbox" v-model="entry.inventory" />
          {{ t('仅允许访问库存时召回') }}
        </label>
        <small class="muted">{{ t('同主题、同类别只启用最新一条。') }}</small>
        <div class="buttons">
          <button type="button" :disabled="busy" @click="toggleForm(false)">
            {{ t('取消') }}
          </button>
          <button class="primary" :disabled="busy || !entry.subject.trim() || !entry.text.trim()">
            {{ t('保存') }}
          </button>
        </div>
      </form>
      <div v-if="importing" class="confirm">
        <p>{{ t('用本地模型整理最近 60 个会话中未处理的旧消息，每次最多 100 条。') }}</p>
        <div class="buttons">
          <button @click="importing = false">{{ t('取消') }}</button>
          <button class="primary" :disabled="busy" @click="importHistory">
            {{ t('开始整理') }}
          </button>
        </div>
      </div>
      <small v-else-if="imported != null" role="status">
        {{ t('已加入队列') }} · {{ imported }}
      </small>
      <input
        type="search"
        v-model="search"
        :placeholder="t('搜索记忆或会话 ID')"
        :aria-label="t('搜索记忆或会话 ID')"
      />
      <div role="alert" v-if="error">
        {{ error }}
        <button @click="run(load)">{{ t('重试') }}</button>
      </div>
      <p v-if="!filtered.length" class="empty muted">
        {{ busy ? t('加载中') : t('暂无匹配的记忆') }}
      </p>
      <article v-for="item in filtered" :key="item.id">
        <div class="between">
          <strong>{{ item.subject || t('记忆提取') }}</strong>
          <span :class="{ live: item.state === 'active' }">{{ t(labels[item.state]) }}</span>
        </div>
        <small>
          {{ item.category ? t(kinds[item.category]) + ' · ' : ''
          }}{{ new Date(item.timestamp).toLocaleDateString(locale) }} ·
          <template v-if="item.sessionId">
            ID {{ item.sessionId.slice(0, 8) }} #{{ item.turnNo + 1 }}
          </template>
          <template v-else>{{ item.manual ? t('手动添加') : t('来源会话已删除或清空') }}</template>
        </small>
        <textarea
          v-if="editing === item.id"
          v-model="draft"
          :aria-label="t('编辑')"
          maxlength="320"
          rows="3"
        />
        <p v-else-if="item.text">{{ item.text }}</p>
        <small v-if="item.inventory">{{ t('仅允许访问库存时召回') }}</small>
        <p v-if="removing === item.id">
          {{
            item.sessionId ? t('忘记这条长期记忆？原会话仍会保留。') : t('确认忘记这条长期记忆？')
          }}
        </p>
        <div class="buttons">
          <template v-if="removing === item.id">
            <button @click="removing = undefined">{{ t('取消') }}</button>
            <button class="danger" :disabled="busy" @click="update(item, 'forget')">
              {{ t('确认删除') }}
            </button>
          </template>
          <template v-else-if="editing === item.id">
            <button @click="editing = undefined">{{ t('取消') }}</button>
            <button class="primary" :disabled="busy || !draft.trim()" @click="update(item, 'edit')">
              {{ t('保存') }}
            </button>
          </template>
          <template v-else>
            <button v-if="item.state === 'failed'" :disabled="busy" @click="update(item, 'retry')">
              {{ t('重试') }}
            </button>
            <template v-if="item.state === 'active' || item.state === 'paused'">
              <button :disabled="busy" @click="beginEdit(item)">{{ t('编辑') }}</button>
              <button
                :disabled="busy"
                @click="update(item, item.state === 'active' ? 'pause' : 'resume')"
              >
                {{ item.state === 'active' ? t('暂停') : t('恢复使用') }}
              </button>
            </template>
            <button class="danger" :disabled="busy" @click="beginForget(item)">
              {{ t('忘记') }}
            </button>
          </template>
        </div>
      </article>
    </div>
  </BaseDialog>
</template>
<style scoped>
.facts,
article {
  display: grid;
  gap: 10px;
  min-width: 0;
}
.facts {
  margin-top: 16px;
  font-size: 14px;
  overflow-wrap: anywhere;
}
.facts button {
  font-size: 13px;
  padding: 7px 10px;
}
article,
.confirm {
  border: 1px solid var(--outline);
  border-radius: 16px;
  padding: 14px;
}
article span {
  background: var(--tint);
  padding: 3px 9px;
  border-radius: 20px;
  font-size: 12px;
  white-space: nowrap;
}
.live {
  color: var(--blue);
}
.buttons {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 4px;
}
form {
  display: grid;
  gap: 10px;
}
form label {
  display: flex;
  gap: 8px;
  align-items: center;
}
input[type='checkbox'] {
  width: auto;
}
input,
textarea {
  width: 100%;
  min-width: 0;
  padding: 10px;
  border: 1px solid var(--outline);
  background: var(--surface);
  color: inherit;
  font: inherit;
  border-radius: 10px;
}
.empty {
  padding: 48px 0;
  text-align: center;
}
</style>
