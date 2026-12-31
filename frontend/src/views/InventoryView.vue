<script setup lang="ts">
import AppSelect from '../components/AppSelect.vue'
import { t, summary, perPage } from '../i18n'

import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { rooms } from '../stores/house'
import { useStockPage } from '../composables/useStockPage'
import StockPager from '../components/StockPager.vue'
import InventoryPage from '../components/InventoryPage.vue'
import BatchDelete from '../components/BatchDelete.vue'
import { canUseAI } from '../stores/account'
import ReminderList from '../components/ReminderList.vue'
import ItemList from '../components/ItemList.vue'
const route = useRoute(),
  router = useRouter()
function queryFilter(key: string) {
  return computed({
    get: () => String(route.query[key] ?? ''),
    set: (value: string) =>
      router.replace({ query: { ...route.query, [key]: value || undefined } }),
  })
}
const room = queryFilter('room'),
  status = queryFilter('status')
const pageSize = ref(5)
const sizes = computed(() => [5, 15, 20].map((value) => ({ value, label: perPage(value) })))
const expiry = computed(() => route.name === 'expiry')
const {
  rows: filtered,
  records,
  quantity,
  page,
  pages,
  busy,
  error,
  refresh,
} = useStockPage(() => {
  const params = new URLSearchParams()
  if (room.value === 'none') params.set('unassigned', 'true')
  else if (room.value) params.set('roomId', room.value)
  params.set('q', String(route.query.q ?? '').trim())
  params.set('status', status.value || (expiry.value ? 'due' : 'all'))
  params.set('expiry', String(expiry.value))
  return params.toString()
}, pageSize)
</script>
<template>
  <InventoryPage
    :exportable="!expiry"
    :subtitle="expiry ? t('已过期及未来 7 天内到期的物品') : summary(records, quantity)"
    :room="rooms.find((r) => r.id === Number(room))?.id"
  >
    <template #actions><BatchDelete kind="items" :rows="filtered" /></template>
    <template #default="{ edit }">
      <ReminderList v-if="expiry && canUseAI" />
      <section class="card section">
        <div class="filters">
          <AppSelect
            v-model="room"
            :label="t('分区')"
            :options="[
              { value: '', label: t('全部分区') },
              { value: 'none', label: t('未分区') },
              ...rooms.map((r) => ({ value: String(r.id), label: r.name })),
            ]"
          />
          <AppSelect
            v-model="status"
            :label="t('状态')"
            :options="[
              { value: '', label: t('全部状态') },
              { value: 'soon', label: t('即将到期') },
              { value: 'late', label: t('已过期') },
            ]"
          />
          <AppSelect v-model="pageSize" :label="t('每页条数')" :options="sizes" />
          <button class="link" @click="router.replace(route.path)">{{ t('重置') }}</button>
        </div>
        <p v-if="busy" class="muted">{{ t('加载中') }}</p>
        <p v-else-if="error" role="alert">
          {{ error }}
          <button @click="refresh">{{ t('重试') }}</button>
        </p>
        <ItemList v-else :room-grid="!!room && !expiry" :list="filtered" @edit="edit" />
        <StockPager v-model="page" :pages="pages" :busy="busy" />
      </section>
    </template>
  </InventoryPage>
</template>
