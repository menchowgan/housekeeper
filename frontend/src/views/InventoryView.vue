<script setup lang="ts">
import AppSelect from '../components/AppSelect.vue'
import { t, summary } from '../i18n'

import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { items, rooms, due, days, total } from '../stores/house'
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
const expiry = computed(() => route.name === 'expiry')
const filtered = computed(() => {
  const q = String(route.query.q ?? '')
    .trim()
    .toLowerCase()
  return (expiry.value ? due.value : items.value).filter((item) => {
    if (room.value && item.roomId !== (room.value === 'none' ? null : Number(room.value)))
      return false
    if (!item.name.toLowerCase().includes(q) && !item.furnitureName?.toLowerCase().includes(q))
      return false
    const d = days(item)
    return status.value === 'soon' ? d >= 0 && d <= 7 : status.value === 'late' ? d < 0 : true
  })
})
</script>
<template>
  <InventoryPage
    :exportable="!expiry"
    :subtitle="expiry ? t('已过期及未来 7 天内到期的物品') : summary(items.length, total(items))"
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
          <button class="link" @click="router.replace(route.path)">{{ t('重置') }}</button>
        </div>
        <ItemList :room-grid="!!room && !expiry" :list="filtered" @edit="edit" />
      </section>
    </template>
  </InventoryPage>
</template>
