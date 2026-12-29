<script setup lang="ts">
import { computed } from 'vue'
import { parts, type BudgetReport } from './contextBudget'
import { t, locale } from '../i18n'
const props = defineProps<{ report: BudgetReport }>()
const used = computed(() => Object.values(props.report.tokens).reduce((sum, n) => sum + n, 0))
</script>
<template>
  <div class="budget">
    <strong>
      {{ t('首轮 Token 估算') }} · {{ used.toLocaleString(locale) }} /
      {{ report.limit.toLocaleString(locale) }}
    </strong>
    <div class="line" v-for="(label, key) in parts" :key="key">
      <span>{{ t(label) }}</span>
      <div><i :style="{ width: (100 * report.tokens[key]) / report.limit + '%' }" /></div>
      <b>{{ report.tokens[key].toLocaleString(locale) }}</b>
    </div>
    <p>
      {{ t('回复预留') }} {{ report.replyReserve }} · {{ t('可用余额') }}
      {{ report.limit - report.replyReserve - used }}
    </p>
    <p>{{ report.encoding }} · {{ t('按分词器估算，实际用量以服务商为准。') }}</p>
    <p v-if="report.toolHistoryDropped">
      {{ t('工具返回后额外裁剪轮数') }} {{ report.toolHistoryDropped }}
    </p>
  </div>
</template>
<style scoped>
.budget {
  padding: 14px;
  border: 1px solid var(--line);
  border-radius: 12px;
  display: grid;
  gap: 9px;
  font-size: 13px;
  margin: 12px 0;
  overflow-wrap: anywhere;
}
.line {
  display: grid;
  grid-template-columns: minmax(75px, 1fr) 1.5fr 54px;
  align-items: center;
  gap: 6px;
}
.line div {
  background: var(--line);
  height: 6px;
  border-radius: 4px;
  overflow: hidden;
}
i {
  display: block;
  height: 100%;
  background: var(--blue);
}
b {
  text-align: right;
  font-variant-numeric: tabular-nums;
}
p {
  margin: 0;
  color: var(--muted);
  line-height: 1.5;
}
</style>
