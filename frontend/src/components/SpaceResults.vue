<script setup lang="ts">
import { computed, ref } from 'vue'
import { plans, type Plan } from '../api/floorPlan'
import { t } from '../i18n'
import FloorPlan from './FloorPlan.vue'
import { useSubmit } from '../composables/useSubmit'

export interface LocationResult {
  itemId: number | null
  name: string | null
  expiresOn: string | null
  quantity: number | null
  roomId: number | null
  furnitureId: number | null
  room: string | null
  furniture: string | null
  planId: number | null
  plan: string | null
}
const props = defineProps<{ rows: LocationResult[] }>()
const plan = ref<Plan>()
const target = ref<LocationResult>()
const { busy, error, run } = useSubmit()
function preview(row: LocationResult) {
  showAll.value = false
  if (target.value === row) {
    target.value = undefined
    return
  }
  if (!row.planId) return
  const id = row.planId
  void run(async () => {
    plan.value = undefined
    plan.value = await plans.get(id)
    target.value = row
  })
}
const showAll = ref(false)
const samePlan = computed(() => props.rows.filter((r) => r.planId === plan.value?.id))
const markers = computed(() => {
  const row = target.value
  if (!row || !plan.value) return []
  return plan.value.elements.flatMap((s, i) =>
    (showAll.value ? samePlan.value : [row]).some((r) =>
      r.furnitureId ? s.furnitureId === r.furnitureId : r.roomId && s.roomId === r.roomId,
    )
      ? [i]
      : [],
  )
})
</script>
<template>
  <section class="locations">
    <strong>{{ t('空间查询结果') }} · {{ rows.length }}</strong>
    <div class="results">
      <div class="place" v-for="(row, i) in rows" :key="i">
        <div>
          <b>{{ row.name || t('未分区') }}</b>
          {{ row.quantity == null ? '' : '× ' + row.quantity }}
          <small v-if="row.expiresOn">{{ row.expiresOn }}</small>
          <small>
            {{ [row.plan, row.room, row.furniture].filter(Boolean).join(' › ') || t('未分区') }}
          </small>
        </div>
        <button
          v-if="row.planId"
          class="link"
          :disabled="busy"
          :aria-expanded="target === row"
          @click="preview(row)"
        >
          {{ t(target === row ? '关闭' : '查看位置') }}
        </button>
      </div>
    </div>
    <span v-if="busy">{{ t('加载中') }}</span>
    <span v-if="error" role="alert">{{ error }}</span>
    <template v-if="plan && target">
      <button
        class="link"
        v-if="samePlan.length > 1"
        :aria-pressed="showAll"
        @click="showAll = !showAll"
      >
        {{ t(showAll ? '仅显示所选位置' : '显示本图全部结果') }}
      </button>
      <template v-if="markers.length">
        <FloorPlan preview :key="plan.id" :plan="plan" :markers="markers" />
        <RouterLink
          v-if="!showAll"
          class="link"
          :to="{
            path: '/plan',
            query: {
              plan: plan.id,
              room: target.roomId ?? undefined,
              furniture: target.furnitureId ?? undefined,
            },
          }"
        >
          {{ t('在平面图中查看') }}
        </RouterLink>
      </template>
      <small v-else>{{ t('平面图已变更，未找到原位置。') }}</small>
    </template>
  </section>
</template>
<style scoped>
.locations {
  margin: 12px 0;
  padding: 14px;
  background: var(--surface);
  border: 1px solid var(--outline);
  border-radius: 14px;
}
.results {
  max-height: 230px;
  overflow: auto;
}
.place {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
  padding: 8px 0;
  overflow-wrap: anywhere;
}
.place + .place {
  border-top: 1px solid var(--line);
}
.place small {
  display: block;
  color: var(--muted);
}
.locations :deep(.plan) {
  min-height: 0;
  margin: 8px 0;
}
.locations :deep(.plan svg) {
  max-height: 220px;
}
</style>
