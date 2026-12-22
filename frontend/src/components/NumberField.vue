<script setup lang="ts">
import { t } from '../i18n'
const props = withDefaults(
  defineProps<{ label: string; min: number; max?: number; step?: number }>(),
  { step: 1, max: 2147483647 },
)
const model = defineModel<number>({ required: true })
function change(sign: number) {
  const next = Number(model.value) + sign * props.step
  model.value = Math.min(props.max, Math.max(props.min, Number(next.toFixed(6))))
}
</script>
<template>
  <div class="stepper">
    <button
      type="button"
      :aria-label="t('减少') + label"
      :disabled="model <= min"
      @click="change(-1)"
    >
      −
    </button>
    <input
      type="number"
      :aria-label="label"
      v-model.number="model"
      :min="min"
      :max="max"
      :step="step"
      required
    />
    <button
      type="button"
      :aria-label="t('增加') + label"
      :disabled="model >= max"
      @click="change(1)"
    >
      +
    </button>
  </div>
</template>
