<script setup lang="ts">
import { t } from '../i18n'
defineProps<{ pages: number; busy: boolean }>()
const page = defineModel<number>({ required: true })
</script>
<template>
  <div v-if="pages > 1" class="stock-pager">
    <button type="button" :disabled="page <= 1 || busy" @click="page--">{{ t('上一页') }}</button>
    <span aria-live="polite">{{ page }} / {{ pages }}</span>
    <button type="button" :disabled="page >= pages || busy" @click="page++">
      {{ t('下一页') }}
    </button>
  </div>
</template>
<style scoped>
.stock-pager {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 14px;
  margin: 16px 0 4px;
  font-variant-numeric: tabular-nums;
}
</style>
