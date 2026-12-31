<script setup lang="ts">
import { computed, ref, watch, onMounted, onBeforeUnmount } from 'vue'
import AppSelect from './AppSelect.vue'
import { settings, providerName } from '../stores/session'
import { request } from '../api/client'
import { useSubmit } from '../composables/useSubmit'
import { t } from '../i18n'
type Mode = 'FOLLOW' | 'PROFILE' | 'OPENAI' | 'OLLAMA'
interface View {
  mode: Mode
  destination: string
  model: string
  hasKey: boolean
  revision: number
  bases: string[]
}
const path = '/assistant/settings/vision'
const { busy, error, run } = useSubmit()
const saved = ref<View>()
const mode = ref<Mode>('FOLLOW'),
  destination = ref(''),
  model = ref(''),
  key = ref(''),
  clearKey = ref(false),
  message = ref('')
const custom = computed(() => mode.value === 'OPENAI' || mode.value === 'OLLAMA')
const profile = computed(() => settings.value?.providers.find((p) => p.id === destination.value))
const options = computed(
  () => settings.value?.providers.map((p) => ({ value: p.id, label: providerName(p.id) })) ?? [],
)
const reuse = computed(
  () =>
    saved.value?.hasKey &&
    saved.value.mode === mode.value &&
    saved.value.destination === destination.value,
)
const current = computed(() => (mode.value === 'FOLLOW' ? settings.value?.model : model.value))
const host = computed(() =>
  custom.value
    ? destination.value
    : mode.value === 'FOLLOW'
      ? settings.value?.host
      : profile.value?.host,
)
const unsupported = computed(
  () => current.value === 'deepseek-v4-pro' && host.value?.includes('api.deepseek.com'),
)
const missing = computed(
  () =>
    (mode.value === 'PROFILE' && !profile.value?.hasKey) ||
    (mode.value === 'FOLLOW' && !settings.value?.hasKey),
)
const valid = computed(
  () =>
    !!saved.value &&
    (mode.value === 'FOLLOW' ||
      (model.value.trim() && destination.value && !unsupported.value && !missing.value)),
)
const names = ref<string[] | null>(null)
const listing = ref(false),
  listError = ref(''),
  manual = ref(false)
const modelOptions = computed(() => {
  const builtin =
    mode.value === 'OPENAI'
      ? settings.value?.providers.find(
          (p) => 'https://' + p.host === destination.value.split('/').slice(0, 3).join('/'),
        )?.models
      : undefined
  const values = new Set(names.value ?? builtin ?? [])
  if (model.value) values.add(model.value)
  return [...values]
    .filter(
      (value) => !(destination.value === 'https://api.deepseek.com' && value === 'deepseek-v4-pro'),
    )
    .map((value) => ({ value, label: value }))
})
let pending: AbortController | undefined
function invalidateList() {
  pending?.abort()
  pending = undefined
  listing.value = false
  names.value = null
  listError.value = ''
}
watch([mode, destination, key, clearKey], invalidateList, { flush: 'sync' })
onBeforeUnmount(invalidateList)
async function fetchModels() {
  if (!saved.value || !destination.value || !custom.value || listing.value) return
  const task = new AbortController()
  pending = task
  listing.value = true
  listError.value = ''
  try {
    const result = await request<string[]>(
      path + '/models',
      'POST',
      {
        mode: mode.value,
        destination: destination.value,
        model: '',
        key: clearKey.value ? '' : key.value,
        clearKey: clearKey.value,
        revision: saved.value.revision,
      },
      undefined,
      undefined,
      task.signal,
    )
    if (task.signal.aborted) return
    names.value = result
    manual.value = false
  } catch (e) {
    if (!task.signal.aborted) listError.value = (e as Error).message
  } finally {
    if (pending === task) {
      pending = undefined
      listing.value = false
    }
  }
}
function resetSecret() {
  key.value = ''
  clearKey.value = false
}
function apply(data: View) {
  invalidateList()
  manual.value = false
  saved.value = data
  mode.value = data.mode
  destination.value = data.destination
  model.value = data.mode === 'FOLLOW' ? '' : data.model
  resetSecret()
}
function load() {
  run(async () => apply(await request<View>(path)))
}
onMounted(load)
function selectProvider(id: string) {
  destination.value = id
  const models = profile.value?.models ?? []
  model.value =
    id === 'deepseek' && models.includes('deepseek-flash')
      ? 'deepseek-flash'
      : (profile.value?.model ?? '')
  resetSecret()
}
function changeMode(next: Mode) {
  manual.value = false
  mode.value = next
  resetSecret()
  model.value = ''
  if (next === 'PROFILE') selectProvider(settings.value!.provider)
  else
    destination.value =
      next === 'OPENAI'
        ? 'https://api.openai.com/v1'
        : next === 'OLLAMA'
          ? (saved.value?.bases.find((b) => b.includes(':11434')) ?? '')
          : ''
  if (next === 'OLLAMA') void fetchModels()
}
function changeAddress(value: string) {
  if (value !== destination.value) {
    destination.value = value
    model.value = ''
    manual.value = false
    resetSecret()
    if (mode.value === 'OLLAMA') void fetchModels()
  }
}
watch(
  [mode, destination, model, key, clearKey, settings],
  () => {
    message.value = ''
    error.value = ''
  },
  { flush: 'sync' },
)
function submit(test: boolean) {
  if (listing.value || !saved.value || (!valid.value && mode.value !== 'FOLLOW')) return
  const body = {
    mode: mode.value,
    destination: destination.value,
    model: model.value.trim(),
    key: clearKey.value ? '' : key.value,
    clearKey: clearKey.value,
    revision: saved.value.revision,
  }
  message.value = ''
  run(async () => {
    if (test) {
      const result = await request<{ ms: number }>(path + '/test', 'POST', body)
      message.value = t('图片识别测试通过') + ' · ' + result.ms + ' ms'
    } else {
      apply(await request<View>(path, 'PUT', body))
      message.value = t('已保存设置')
    }
  })
}
</script>
<template>
  <form class="vision" @submit.prevent="submit(false)">
    <fieldset :disabled="busy">
      <legend>{{ t('拍照与小票识别') }}</legend>
      <p>{{ t('两种识别共用此配置。独立设置按账号保存，不随聊天模型切换。') }}</p>
      <template v-if="saved">
        <label>
          {{ t('服务类型') }}
          <AppSelect
            :model-value="mode"
            @update:model-value="changeMode"
            :label="t('服务类型')"
            :options="
              [
                { value: 'FOLLOW', label: t('跟随主模型') },
                { value: 'PROFILE', label: t('复用服务商密钥') },
                { value: 'OPENAI', label: t('OpenAI 兼容接口') },
                { value: 'OLLAMA', label: 'Ollama' },
              ] as const
            "
          />
        </label>
        <template v-if="mode === 'PROFILE'">
          <label>
            {{ t('模型服务商') }}
            <AppSelect
              :model-value="destination"
              @update:model-value="selectProvider"
              :label="t('模型服务商')"
              :options="options"
            />
          </label>
          <label>
            {{ t('模型名称') }}
            <AppSelect
              v-model="model"
              :label="t('模型名称')"
              :options="
                (profile?.models ?? [])
                  .filter((m) => m !== 'deepseek-v4-pro')
                  .map((value) => ({ value, label: value }))
              "
            />
          </label>
        </template>
        <template v-if="custom">
          <label>
            {{ t('服务地址') }}
            <AppSelect
              :model-value="destination"
              @update:model-value="changeAddress"
              :label="t('服务地址')"
              :options="saved.bases.map((value) => ({ value, label: value }))"
            />
          </label>
          <small>{{ t('新增识别地址需在部署时配置 HK_VISION_BASES。') }}</small>
          <label v-if="destination.startsWith('https://')">
            {{ t('独立密钥') }} · API Key
            <input
              type="password"
              v-model="key"
              autocomplete="off"
              :disabled="clearKey"
              maxlength="1024"
              :placeholder="reuse ? t('已配置，留空保留原密钥') : t('选填')"
            />
          </label>
          <label class="row" v-if="reuse">
            <input type="checkbox" v-model="clearKey" />
            {{ t('移除已保存的密钥') }}
          </label>
          <div class="model-row">
            <label>
              {{ t('模型名称') }}
              <input
                v-if="manual"
                required
                maxlength="128"
                v-model.trim="model"
                autocomplete="off"
              />
              <AppSelect
                v-else
                v-model="model"
                :label="t('模型名称')"
                :options="modelOptions"
                :disabled="listing || !modelOptions.length"
                :placeholder="
                  listing ? t('加载中') : modelOptions.length ? t('请选择模型') : t('请先获取模型')
                "
              />
            </label>
            <button type="button" @click="fetchModels" :disabled="listing || !destination">
              {{ t('获取模型') }}
            </button>
          </div>
          <small v-if="listError" class="danger" role="alert">{{ listError }}</small>
          <small v-else-if="names?.length === 0" role="status">{{ t('服务未返回可选模型') }}</small>
          <small v-else>{{ t('列表可能包含纯文本模型，请测试图片识别后再保存。') }}</small>
          <button
            type="button"
            class="link entry-toggle"
            :disabled="listing"
            @click="manual = !manual"
          >
            {{ manual ? t('从列表选择') : t('手动填写模型') }}
          </button>
        </template>
        <p class="summary">
          {{ current }} · {{ host
          }}{{ custom && host ? (mode === 'OLLAMA' ? '/api/chat' : '/chat/completions') : '' }}
        </p>
        <p v-if="unsupported" class="danger">{{ t('当前模型不支持图片，请改用视觉模型') }}</p>
        <p v-else-if="missing" class="danger">{{ t('请先在模型设置中填写 API Key') }}</p>
        <p>{{ t('测试只发送自动生成的色块图，可能产生模型调用费用。') }}</p>
        <div class="actions">
          <button
            type="button"
            :disabled="busy || listing || !valid || unsupported || missing"
            @click="submit(true)"
          >
            {{ t('测试图片识别') }}
          </button>
          <button class="primary" type="submit" :disabled="busy || listing || !valid">
            {{ t('保存识别设置') }}
          </button>
        </div>
      </template>
      <p role="status" v-if="message">{{ message }}</p>
      <p role="alert" class="danger" v-if="error">
        {{ error }}
        <button type="button" @click="load">{{ t('重新加载配置') }}</button>
      </p>
    </fieldset>
  </form>
</template>
<style scoped>
.vision {
  margin-bottom: 18px;
}
fieldset {
  display: grid;
  gap: 12px;
  border: 1px solid var(--line);
  border-radius: 14px;
  min-width: 0;
  margin: 6px 0;
  padding: 14px;
  grid-template-columns: minmax(0, 1fr);
}
legend {
  color: var(--blue);
  font-weight: 600;
  padding: 0 5px;
}
label:not(.row) {
  display: grid;
  gap: 5px;
  min-width: 0;
}
p,
small {
  font-size: 13px;
  line-height: 1.6;
  overflow-wrap: anywhere;
  margin: 0;
}
p:not(.danger),
small {
  color: var(--muted);
}
.summary {
  background: var(--tint);
  border-radius: 10px;
  padding: 10px;
}
.model-row {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  align-items: end;
  gap: 8px;
}
.entry-toggle {
  justify-self: start;
  padding: 0;
}
small.danger {
  color: var(--danger);
}
.actions {
  display: flex;
  gap: 10px;
  flex-wrap: wrap;
}
</style>
