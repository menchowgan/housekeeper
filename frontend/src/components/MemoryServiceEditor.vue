<script setup lang="ts">
import { computed, ref, watch, useId } from 'vue'
import { settings, activeProvider, type MemoryDraft } from '../stores/session'
import { request } from '../api/client'
import { useSubmit } from '../composables/useSubmit'
import { t } from '../i18n'
const props = defineProps<{ kind: 'fact' | 'embed'; preset: string; useProvider: boolean }>()
const draft = defineModel<MemoryDraft>({ required: true })
const id = useId()
const { busy, error, run } = useSubmit()
const bases = computed(() => settings.value?.memoryBases?.[props.kind] ?? [])
const stored = computed(() => activeProvider.value?.services?.[props.kind])
const saved = computed(
  () =>
    stored.value?.hasKey &&
    stored.value.type === draft.value.type &&
    stored.value.url === draft.value.url,
)
const validBase = computed(() => bases.value.includes(draft.value.url.replace(/\/+$/, '')))
const custom = computed(() => draft.value.type !== 'default')
const models = ref<string[]>([])
const status = ref('')
const endpoint = computed(() => {
  const base = draft.value.url.replace(/\/+$/, '')
  return (
    base +
    (draft.value.type === 'ollama'
      ? props.kind === 'fact'
        ? '/api/chat'
        : '/api/embed'
      : props.kind === 'fact'
        ? '/chat/completions'
        : '/embeddings')
  )
})
function changeAddress(url: string) {
  draft.value = { ...draft.value, url, key: '', clearKey: false }
}
function changed() {
  const type = draft.value.type
  const url =
    type === 'openai'
      ? 'https://api.openai.com/v1'
      : (bases.value.find((x) => !x.includes('api.openai.com')) ?? '')
  draft.value = {
    type,
    url: type === 'default' ? '' : url,
    model: type === 'ollama' ? props.preset : '',
    key: '',
    clearKey: false,
  }
}
watch(
  [
    () => draft.value.type,
    () => draft.value.url,
    () => draft.value.key,
    () => draft.value.clearKey,
  ],
  () => {
    models.value = []
  },
)
watch(
  () => [draft.value, props.preset, props.useProvider],
  () => {
    status.value = ''
    error.value = ''
  },
  { deep: true },
)
async function probe(action: 'test' | 'models') {
  const snapshot = JSON.stringify(draft.value)
  const provider = activeProvider.value!.id
  status.value = ''
  await run(async () => {
    const data = await request<{ models: string[]; ms: number; dimensions: number }>(
      '/assistant/settings/memory/' +
        props.kind +
        '/' +
        action +
        '?provider=' +
        encodeURIComponent(provider),
      'POST',
      {
        ...draft.value,
        url: draft.value.url.trim(),
        model: custom.value ? draft.value.model.trim() : props.preset,
      },
    )
    if (snapshot !== JSON.stringify(draft.value) || provider !== activeProvider.value?.id) return
    if (action === 'models') models.value = data.models
    status.value = [
      action === 'models' ? t('可选模型') + ' ' + data.models.length : t('连接成功'),
      data.ms + ' ms',
      data.dimensions ? t('向量维度') + ' ' + data.dimensions : '',
    ]
      .filter(Boolean)
      .join(' · ')
  })
}
</script>
<template>
  <fieldset class="service" :disabled="busy">
    <legend>{{ kind === 'fact' ? t('记忆提取') : t('记忆向量化') }}</legend>
    <label>
      {{ t('服务类型') }}
      <select v-model="draft.type" @change="changed">
        <option value="default">{{ t('使用现有配置') }}</option>
        <option value="ollama">Ollama</option>
        <option value="openai">{{ t('OpenAI 兼容接口') }}</option>
      </select>
    </label>
    <slot v-if="!custom" />
    <template v-else>
      <label>
        {{ t('服务地址') }}
        <input
          type="url"
          :value="draft.url"
          :list="id + '-urls'"
          maxlength="512"
          required
          @input="changeAddress(($event.target as HTMLInputElement).value.trim())"
        />
      </label>
      <datalist :id="id + '-urls'">
        <option v-for="url in bases" :key="url" :value="url" />
      </datalist>
      <small v-if="!validBase">
        {{ t('请使用允许列表中的地址，新增地址需配置 HK_MEMORY_BASES。') }}
      </small>
      <small v-else>{{ endpoint }}</small>
      <details>
        <summary>{{ t('允许的服务地址') }}</summary>
        <button
          v-for="url in bases"
          :key="url"
          class="base"
          type="button"
          @click="changeAddress(url)"
        >
          {{ url }}
        </button>
      </details>
      <label>
        {{ t('模型名称') }}
        <input :list="id + '-models'" v-model.trim="draft.model" maxlength="128" required />
      </label>
      <datalist :id="id + '-models'"><option v-for="m in models" :key="m" :value="m" /></datalist>
      <select
        v-if="models.length"
        :aria-label="t('可选模型')"
        @change="draft.model = ($event.target as HTMLSelectElement).value"
        :value="models.includes(draft.model) ? draft.model : ''"
      >
        <option value="" disabled>{{ t('可选模型') }}</option>
        <option v-for="m in models" :key="m" :value="m">{{ m }}</option>
      </select>
      <label v-if="validBase && draft.url.startsWith('https://')">
        {{ t('独立密钥') }} · API Key
        <input
          type="password"
          autocomplete="off"
          maxlength="1024"
          v-model="draft.key"
          :disabled="draft.clearKey"
          :placeholder="saved ? t('已配置，留空保留原密钥') : t('选填')"
        />
      </label>
      <label v-if="saved" class="row">
        <input type="checkbox" v-model="draft.clearKey" />
        {{ t('移除已保存的密钥') }}
      </label>
      <p>
        {{
          kind === 'fact'
            ? t('提取记忆时，用户原文会发送给所选服务商，可能额外计费。')
            : t('向量化会发送问题和记忆文本，切换服务后按需重建索引。')
        }}
      </p>
    </template>
    <div class="buttons" v-if="custom || !useProvider">
      <button type="button" v-if="custom" @click="probe('models')" :disabled="!validBase">
        {{ t('获取模型') }}
      </button>
      <button
        type="button"
        :disabled="custom && (!validBase || !draft.model)"
        @click="probe('test')"
      >
        {{ busy ? t('加载中') : t('测试连接') }}
      </button>
    </div>
    <small v-if="status" role="status">{{ status }}</small>
    <small v-if="error" role="alert">{{ error }}</small>
  </fieldset>
</template>
<style scoped>
.service {
  min-width: 0;
  margin: 0;
  display: grid;
  gap: 10px;
  background: var(--surface);
  border: 1px solid var(--line);
  border-radius: 12px;
  padding: 12px;
}
legend {
  font-weight: 600;
  padding: 0 4px;
}
label {
  display: grid;
  min-width: 0;
  gap: 5px;
}
select,
input:not([type='checkbox']) {
  width: 100%;
  min-width: 0;
  box-sizing: border-box;
  padding: 10px;
  color: inherit;
  font: inherit;
  background: var(--control-bg);
  border: 1px solid var(--outline);
  border-radius: 10px;
}
small,
summary,
p {
  font-size: 13px;
  overflow-wrap: anywhere;
  color: var(--muted);
  line-height: 1.5;
  margin: 0;
}
.buttons,
.row {
  display: flex;
  gap: 8px;
  align-items: center;
  flex-wrap: wrap;
}
.base {
  display: block;
  max-width: 100%;
  overflow-wrap: anywhere;
  white-space: normal;
  font-size: 12px;
  margin-top: 5px;
}
summary {
  cursor: pointer;
}
[role='status'] {
  color: var(--blue);
}
</style>
