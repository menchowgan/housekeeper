<script setup lang="ts">
import { computed, ref } from 'vue'
import { t, type Message } from '../i18n'
const props = defineProps<{
  fields: Record<string, { min: number; max: number; initial: number }>
  options: Record<string, number>
  busy: boolean
}>()
defineEmits<{ save: [values: Record<string, number>] }>()
const draft = ref({ ...props.options })
const labels: Record<string, Message> = {
  minAffected: '单次事件最少变动数',
  expiryDays: '默认临期天数',
  mapResults: '每次查询的地图结果上限',
}
const dirty = computed(() =>
  Object.keys(props.fields).some((k) => draft.value[k] !== props.options[k]),
)
const valid = computed(() =>
  Object.entries(props.fields).every(([key, f]) => {
    const value = draft.value[key]
    return Number.isInteger(value) && value >= f.min && value <= f.max
  }),
)
function reset() {
  for (const [key, f] of Object.entries(props.fields)) draft.value[key] = f.initial
}
</script>
<template>
  <details class="options">
    <summary>{{ t('插件配置') }}</summary>
    <label v-for="(field, key) in fields" :key="key">
      <span>
        {{ labels[key] ? t(labels[key]) : key }}
        <small>{{ field.min }}–{{ field.max }}</small>
      </span>
      <input
        v-model.number="draft[key]"
        :disabled="busy"
        required
        type="number"
        :min="field.min"
        :max="field.max"
        step="1"
      />
    </label>
    <div class="actions">
      <button type="button" :disabled="busy" @click="reset">{{ t('恢复默认参数') }}</button>
      <button
        type="button"
        class="primary"
        :disabled="busy || !dirty || !valid"
        @click="$emit('save', { ...draft })"
      >
        {{ t('保存设置') }}
      </button>
    </div>
  </details>
</template>
<style scoped>
.options {
  border-top: 1px solid var(--line);
  padding-top: 12px;
  margin-top: 12px;
}
summary {
  cursor: pointer;
  color: var(--blue);
  font-weight: 600;
}
label {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin: 12px 0;
}
input {
  width: 88px;
  border: 1px solid var(--outline);
  padding: 8px;
}
small {
  color: var(--muted);
}
.actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 8px;
}
</style>
