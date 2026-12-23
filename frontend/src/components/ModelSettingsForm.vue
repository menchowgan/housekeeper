<script setup lang="ts">
import { validate, notify } from '../composables/feedback'
import NumberField from './NumberField.vue'
import { t } from '../i18n'

import { reactive } from 'vue'
import { useSubmit } from '../composables/useSubmit'
import { settings, configure } from '../stores/session'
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
const { context, temperature, rounds } = settings.value!
const draft = reactive({
  context,
  temperature,
  rounds,
  key: '',
  clearKey: false,
})
async function save() {
  await configure({ ...draft, key: draft.clearKey ? '' : draft.key.trim() })
  draft.key = ''
  draft.clearKey = false
  notify(t('已保存设置'))
  emit('saved')
}
</script>
<template>
  <form novalidate @submit.prevent="validate($event) && run(save)">
    <p class="muted">{{ settings?.host }} · {{ settings?.model }}</p>
    <label>
      {{ t('API Key') }}
      <input
        type="password"
        autocomplete="off"
        maxlength="1024"
        :disabled="draft.clearKey"
        :placeholder="settings?.hasKey ? t('已配置，留空保留原密钥') : 'API Key'"
        v-model="draft.key"
      />
    </label>
    <label v-if="settings?.hasKey" class="row">
      <input type="checkbox" v-model="draft.clearKey" />
      {{ t('移除已保存的密钥') }}
    </label>
    <div class="field" v-for="f in fields" :key="f.key">
      {{ t(f.label) }}
      <NumberField
        :label="t(f.label)"
        v-model="draft[f.key]"
        :min="f.min"
        :max="f.max"
        :step="f.step"
      />
    </div>
    <p v-if="error" role="alert">{{ error }}</p>
    <button class="primary" :disabled="busy">
      {{ busy ? t('加载中') : t('保存设置') }}
    </button>
  </form>
</template>
