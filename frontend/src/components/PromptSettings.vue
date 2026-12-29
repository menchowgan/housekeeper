<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { request } from '../api/client'
import { useSubmit } from '../composables/useSubmit'
import { notify } from '../composables/feedback'
import { providerName } from '../stores/session'
import { t } from '../i18n'

const props = defineProps<{ provider: string }>()
const path = '/assistant/prompts?provider=' + encodeURIComponent(props.provider)
const tasks = [
  { key: 'chat', name: '日常对话', help: '设定助手角色、回答语言、语气和排版。' },
  {
    key: 'stock',
    name: '库存操作',
    help: '仅在允许访问库存时追加。可指定查询结果的排序和展示方式。',
  },
  {
    key: 'summary',
    name: '上下文总结',
    help: '指定长对话中需要保留的内容，例如数量、位置和待办事项。',
  },
  {
    key: 'fact',
    name: '记忆提取',
    help: '指定从用户原话中提取哪些长期偏好。不会重新处理已完成的记忆。',
  },
] as const
type Key = (typeof tasks)[number]['key']
type Texts = Record<Key, string>
interface Profile {
  revision: number
  current: Texts
  defaults: Texts
}
const profile = ref<Profile>()
const draft = ref<Texts>({ chat: '', stock: '', summary: '', fact: '' })
const selected = ref<Key>('chat')
const active = computed(() => tasks.find((x) => x.key === selected.value)!)
const { busy, error, run } = useSubmit()
const changed = (k: Key) => draft.value[k] !== profile.value?.current[k]
const invalid = (k: Key) => !draft.value[k].trim() || draft.value[k].length > max(k)
const max = (k: Key) => (k === 'chat' ? 3000 : 1500)
const dirty = computed(() => tasks.some((x) => changed(x.key)))
function apply(data: Profile) {
  profile.value = data
  draft.value = { ...data.current }
}
function load() {
  void run(async () => apply(await request<Profile>(path)))
}
onMounted(load)
function save() {
  if (!profile.value || !dirty.value || tasks.some((x) => invalid(x.key))) return
  const revision = profile.value.revision
  void run(async () => {
    apply(await request<Profile>(path, 'PUT', { revision, current: draft.value }))
    notify(t('已保存设置'))
  })
}
</script>
<template>
  <section class="prompts">
    <div class="line">
      <strong>{{ t('提示词管理') }}</strong>
      <small>{{ providerName(provider) }}</small>
    </div>
    <div v-if="error" role="alert">
      {{ error }}
      <button v-if="!profile" @click="load">{{ t('重试') }}</button>
    </div>
    <p v-if="!profile && busy">{{ t('加载中') }}</p>
    <form v-if="profile" @submit.prevent="save">
      <div class="choices">
        <button
          v-for="item in tasks"
          :key="item.key"
          type="button"
          :aria-pressed="selected === item.key"
          @click="selected = item.key"
        >
          <strong>{{ t(item.name) }}</strong>
          <small :class="{ warn: changed(item.key) }">
            {{
              invalid(item.key)
                ? t('请填写内容')
                : changed(item.key)
                  ? t('待保存')
                  : draft[item.key] === profile.defaults[item.key]
                    ? t('系统默认')
                    : t('已自定义')
            }}
          </small>
        </button>
      </div>
      <p class="muted">{{ t(active.help) }}</p>
      <div class="line">
        <label for="prompt-editor">{{ t(active.name) }}</label>
        <small>{{ draft[selected].length }} / {{ max(selected) }}</small>
      </div>
      <textarea
        id="prompt-editor"
        :key="selected"
        v-model="draft[selected]"
        :maxlength="max(selected)"
        :disabled="busy"
        rows="7"
        required
      />
      <details :key="selected + '-default'">
        <summary>{{ t('查看默认提示词') }}</summary>
        <p>{{ profile.defaults[selected] }}</p>
      </details>
      <p class="muted">
        {{ t('权限、入库确认和输出格式规则由系统附加。提示词会发送给对应模型，请勿填写密钥。') }}
      </p>
      <div class="actions">
        <button
          type="button"
          :disabled="busy || draft[selected] === profile.defaults[selected]"
          @click="draft[selected] = profile.defaults[selected]"
        >
          {{ t('恢复本项默认') }}
        </button>
        <button
          type="button"
          :disabled="busy || !changed(selected)"
          @click="draft[selected] = profile.current[selected]"
        >
          {{ t('撤销') }}
        </button>
        <button class="primary" :disabled="busy || !dirty || tasks.some((x) => invalid(x.key))">
          {{ t('保存全部修改') }}
        </button>
      </div>
    </form>
  </section>
</template>
<style scoped>
.prompts,
form {
  display: grid;
  gap: 12px;
  min-width: 0;
}
.line,
.choices button {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}
.choices {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
}
.choices button {
  background: var(--surface);
  border: 1px solid var(--outline);
  border-radius: 12px;
  padding: 12px;
  text-align: left;
  font-size: 14px;
  white-space: normal;
}
.choices button[aria-pressed='true'] {
  border-color: var(--blue);
  color: var(--blue);
  background: var(--tint);
}
small,
p,
details {
  font-size: 13px;
  line-height: 1.6;
}
.warn,
summary {
  color: var(--blue);
}
summary {
  cursor: pointer;
}
details p {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  padding: 12px;
  background: var(--tint);
  border-radius: 10px;
  margin-top: 8px;
}
textarea {
  width: 100%;
  min-width: 0;
  resize: vertical;
  line-height: 1.65;
  padding: 12px;
  border-radius: 12px;
  background: var(--surface);
  border: 1px solid var(--outline);
  color: inherit;
  font-family: inherit;
  font-size: 15px;
}
.actions {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin: 0;
}
.actions button {
  font-size: 13px;
  padding: 9px 12px;
}
.primary {
  margin-left: auto;
}
</style>
