<script setup lang="ts">
import { validate, notify } from '../composables/feedback'
import NumberField from '../components/NumberField.vue'
import { t } from '../i18n'

import { ref, reactive, watch } from 'vue'
import { settings } from '../stores/house'
import PageHeader from '../components/PageHeader.vue'
const fields = [
  { key: 'context', label: '最大上下文（tokens）', min: 1, max: 2147483647, step: 1 },
  { key: 'temperature', label: 'Temperature（0–2）', min: 0, max: 2, step: 0.1 },
  { key: 'rounds', label: '对话压缩轮数', min: 1, max: 2147483647, step: 1 },
] as const
const draft = reactive({ ...settings.value }),
  saved = ref(false)
watch(draft, () => {
  saved.value = false
})
function save() {
  settings.value = { ...draft }
  saved.value = true
  notify(t('已保存到本次预览'))
}
</script>
<template>
  <PageHeader :subtitle="t('仅作界面演示，请勿填写真实密钥')" />
  <section class="card section" style="max-width: 650px">
    <form novalidate @submit.prevent="validate($event) && save()">
      <label>
        {{ t('API Key') }}
        <input
          type="password"
          autocomplete="off"
          :placeholder="t('仅输入模拟值')"
          v-model="draft.key"
        />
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
      <button class="primary">
        {{ saved ? t('已保存到本次预览') : t('保存设置') }}
      </button>
    </form>
  </section>
</template>
