<script setup lang="ts">
import { validate, notify } from '../composables/feedback'
import NumberField from './NumberField.vue'
import { t } from '../i18n'

import { computed, reactive, watch } from 'vue'
import { useSubmit } from '../composables/useSubmit'
import { settings, configure, providerName } from '../stores/session'
const emit = defineEmits<{ saved: [] }>()
const fields = [
  {
    key: 'context',
    label: '最大上下文（tokens）',
    min: 1,
    max: 2147483647,
    step: 1,
  },
  {
    key: 'temperature',
    label: 'Temperature（0–2）',
    min: 0,
    max: 2,
    step: 0.1,
  },
  { key: 'rounds', label: '对话压缩轮数', min: 1, max: 2147483647, step: 1 },
] as const
const { busy, error, run } = useSubmit()
const { context, temperature, rounds, provider, model } = settings.value!
const draft = reactive({
  provider,
  model,
  context,
  temperature,
  rounds,
  key: '',
  clearKey: false,
})
const selected = computed(() => settings.value!.providers.find((p) => p.id === draft.provider)!)
const fixed = computed(() => selected.value.fixedTemperature.includes(draft.model))
const visibleFields = computed(() => fields.filter((f) => f.key !== 'temperature' || !fixed.value))
watch(
  () => draft.provider,
  () => {
    draft.key = ''
    draft.clearKey = false
    draft.model = selected.value.model
  },
  { flush: 'sync' },
)

async function save() {
  const tasks = draft.clearKey ? { ...selected.value.tasks, extraction: '' } : undefined
  await configure({ ...draft, tasks, key: draft.clearKey ? '' : draft.key.trim() })
  draft.key = ''
  draft.clearKey = false
  notify(t('已保存设置'))
  emit('saved')
}
</script>
<template>
  <form novalidate @submit.prevent="validate($event) && run(save)">
    <label>
      {{ t('模型服务商') }}
      <select v-model="draft.provider" :disabled="busy">
        <option v-for="p in settings?.providers" :key="p.id" :value="p.id">
          {{ providerName(p.id) }}{{ p.hasKey ? ' · ' + t('已配置密钥') : '' }}
        </option>
      </select>
    </label>
    <label>
      {{ t('主对话模型') }}
      <select v-model="draft.model" :disabled="busy">
        <option v-for="id in selected.models" :value="id" :key="id">{{ id }}</option>
      </select>
    </label>
    <p class="muted endpoint">{{ selected.host }}</p>
    <p v-if="settings?.provider !== draft.provider" class="muted">
      {{ t('切换服务商将开启新对话，密钥分别保存') }}
    </p>
    <label>
      {{ providerName(draft.provider) }} API Key
      <input
        type="password"
        autocomplete="off"
        maxlength="1024"
        :disabled="busy || draft.clearKey"
        :placeholder="selected.hasKey ? t('已配置，留空保留原密钥') : 'API Key'"
        :key="draft.provider"
        v-model="draft.key"
      />
    </label>
    <label v-if="selected.hasKey" class="row">
      <input type="checkbox" v-model="draft.clearKey" />
      {{ t('移除已保存的密钥') }}
    </label>
    <div class="field" v-for="f in visibleFields" :key="f.key">
      {{ t(f.label) }}
      <NumberField
        :label="t(f.label)"
        v-model="draft[f.key]"
        :min="f.min"
        :max="f.max"
        :step="f.step"
      />
    </div>
    <p v-if="fixed" class="muted">{{ t('该模型使用默认温度') }}</p>
    <p v-if="error" role="alert">{{ error }}</p>
    <button class="primary" :disabled="busy">
      {{ busy ? t('加载中') : t('保存设置') }}
    </button>
  </form>
</template>

<style scoped>
select {
  font: inherit;
  color: inherit;
  background: var(--control-bg);
  padding: 10px;
  width: 100%;
  min-width: 0;
  border: 1px solid var(--outline);
  border-radius: 10px;
}
.endpoint {
  overflow-wrap: anywhere;
}
</style>
