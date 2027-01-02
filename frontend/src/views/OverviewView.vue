<script setup lang="ts">
import { t, locale } from '../i18n'

import { plans, type Plan } from '../api/floorPlan'
import { notify } from '../composables/feedback'
import { computed, ref, watch } from 'vue'
import { locationRevision, overview, due, rooms, colors } from '../stores/house'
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
const art = import.meta.glob('../assets/stat*.svg', {
  eager: true,
  import: 'default',
}) as Record<string, string>
const stats = computed(() => [
  {
    title: t('物品总数'),
    value: overview.value.quantity,
    path: '/items',
    bg: colors[0],
    ink: '#2857bf',
  },
  {
    title: t('房屋分区'),
    value: rooms.value.length,
    path: '/rooms',
    bg: colors[1],
    ink: '#a76216',
  },
  {
    title: t('即将到期'),
    value: overview.value.soon,
    path: '/expiry?status=soon',
    bg: colors[2],
    ink: '#197d69',
  },
  {
    title: t('已过期'),
    value: overview.value.late,
    path: '/expiry?status=late',
    bg: colors[4],
    ink: '#c64c4c',
  },
])
</script>
<template>
  <InventoryPage exportable :subtitle="date" v-slot="{ edit }">
    <div class="stats">
      <button
        v-for="(s, i) in stats"
        :key="s.path"
        :style="{ '--bg': s.bg, '--ink': s.ink }"
        @click="$router.push(s.path)"
      >
        {{ s.title }}
        <b>{{ s.value }}</b>
        <img :src="art['../assets/stat' + i + '.svg']" alt="" />
      </button>
    </div>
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
