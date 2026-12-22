<script setup lang="ts">
import { t, summary } from '../i18n'

import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { roomName, itemName, items, rooms, due, days, total } from '../stores/house'
import InventoryPage from '../components/InventoryPage.vue'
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
    if (room.value && item.room !== Number(room.value)) return false
    if (!itemName(item).toLowerCase().includes(q)) return false
    const d = days(item)
    return status.value === 'soon' ? d >= 0 && d <= 7 : status.value === 'late' ? d < 0 : true
  })
})
</script>
<template>
  <InventoryPage
    :subtitle="expiry ? t('已过期及未来 7 天内到期的物品') : summary(items.length, total(items))"
    :room="rooms[Number(room)] ? Number(room) : 0"
    v-slot="{ edit }"
  >
    <section class="card section">
      <div class="filters">
        <select v-model="room" :aria-label="t('分区')">
          <option value="">{{ t('全部分区') }}</option>
          <option v-for="(name, i) in rooms" :key="i" :value="String(i)">
            {{ roomName(i) }}
          </option>
        </select>
        <select v-model="status" :aria-label="t('状态')">
          <option value="">{{ t('全部状态') }}</option>
          <option value="soon">{{ t('即将到期') }}</option>
          <option value="late">{{ t('已过期') }}</option>
        </select>
        <button class="link" @click="router.replace(route.path)">{{ t('重置') }}</button>
      </div>
      <ItemList :list="filtered" @edit="edit" />
    </section>
  </InventoryPage>
</template>
