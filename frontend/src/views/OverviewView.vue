<script setup lang="ts">
import { t, locale } from '../i18n'

import { plans, type Plan } from '../api/floorPlan'
import { notify } from '../composables/feedback'
import { computed, ref, watch } from 'vue'
import { locationRevision, overview, due } from '../stores/house'
import StockDashboard from '../components/StockDashboard.vue'
import InventoryPage from '../components/InventoryPage.vue'
import ItemList from '../components/ItemList.vue'
import FloorPlan from '../components/FloorPlan.vue'
import AppIcon from '../components/AppIcon.vue'
const layout = ref<Plan>()
watch(locationRevision, async (_, __, cleanup) => {
  let active = true
  cleanup(() => { active = false })
  try {
    const plan = await plans.current()
    if (active) layout.value = plan
  } catch (e) {
    notify((e as Error).message, true)
  }
}, { immediate: true })
const date = computed(() =>
  new Date().toLocaleDateString(locale.value, {
    year: 'numeric',
    month: 'long',
    day: 'numeric',
    weekday: 'long',
  }),
)
</script>
<template>
  <InventoryPage exportable :subtitle="date" v-slot="{ edit }">
    <StockDashboard />
    <div class="columns">
      <section class="card vertical">
        <div class="between">
          <h2>{{ t('房屋平面图') }}</h2>
          <button class="link" @click="$router.push('/plan')">
            {{ t('管理布局') }}
            <AppIcon name="right" :size="15" />
          </button>
        </div>
        <FloorPlan v-if="layout" :plan="layout" />
        <RouterLink v-else class="empty-plan" to="/plan">{{ t('新建平面图') }}</RouterLink>
      </section>
      <section class="card due-card">
        <div class="between">
          <h2>{{ t('到期提醒') }}</h2>
          <button class="link" @click="$router.push('/expiry')">
            {{ t('查看全部') }}
            <AppIcon name="right" :size="15" />
          </button>
        </div>
        <ItemList :list="due.slice(0, 5)" mini @edit="edit" />
      </section>
    </div>
    <section class="card section recent-card">
      <div class="between">
        <h2>{{ t('最近添加') }}</h2>
        <button class="link" @click="$router.push('/items')">
          {{ t('查看全部') }}
          <AppIcon name="right" :size="15" />
        </button>
      </div>
      <ItemList :list="overview.recent" @edit="edit" />
    </section>
  </InventoryPage>
</template>
<style scoped>
.due-card {
  --card-color: #ffb262;
  --card-secondary: #ff8590;
}
.recent-card {
  --card-color: #3dc7ad;
  --card-secondary: #7ca7ff;
}
</style>
