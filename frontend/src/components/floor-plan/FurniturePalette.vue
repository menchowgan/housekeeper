<script setup lang="ts">
import { t } from '../../i18n'
import { furnitureStyles, type FurnitureStyle } from './furniture'
import FurnitureSymbol from './FurnitureSymbol.vue'
defineProps<{ value: FurnitureStyle | null; editing: boolean }>()
defineEmits<{ choose: [value: FurnitureStyle | null] }>()
</script>
<template>
  <div class="catalog" role="group" :aria-label="t('家具样式')">
    <strong>{{ editing ? t('更换样式') : t('家具样式') }}</strong>
    <button
      v-for="(preset, key) in furnitureStyles"
      :key="key"
      :aria-pressed="value === key"
      @click="$emit('choose', key)"
    >
      <svg :viewBox="'0 0 ' + preset.width + ' ' + preset.height" aria-hidden="true">
        <FurnitureSymbol :kind="key" :color="preset.color" />
      </svg>
      {{ t(preset.name) }}
    </button>
    <button :aria-pressed="!value" @click="$emit('choose', null)">
      <svg viewBox="0 0 60 40" aria-hidden="true">
        <rect
          x="3"
          y="3"
          width="54"
          height="34"
          rx="5"
          stroke="#778ca9"
          stroke-width="2"
          stroke-dasharray="5 3"
          fill="#dae6f6"
        />
      </svg>
      {{ t('基础矩形') }}
    </button>
  </div>
</template>
<style scoped>
.catalog {
  display: flex;
  align-items: center;
  gap: 6px;
  overflow-x: auto;
  padding: 4px 2px 8px;
}
strong {
  white-space: nowrap;
  margin-right: 8px;
}
button {
  flex: 1 0 72px;
  flex-direction: column;
  gap: 5px;
  padding: 8px 10px;
  background: var(--surface);
  border: 1px solid var(--line);
  font-size: 12px;
}
button:hover,
button[aria-pressed='true'] {
  color: var(--blue);
  border-color: var(--blue);
  background: var(--tint);
}
svg {
  width: 54px;
  height: 34px;
}
</style>
