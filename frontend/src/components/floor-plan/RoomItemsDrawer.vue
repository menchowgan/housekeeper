<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import BaseDialog from '../BaseDialog.vue'
import ItemList from '../ItemList.vue'
import ItemDialog from '../ItemDialog.vue'
import AppSelect from '../AppSelect.vue'
import AppIcon from '../AppIcon.vue'
import { items, total, type Item, assignedName } from '../../stores/house'
import { request } from '../../api/client'
import { t, quantity } from '../../i18n'
import { useSubmit } from '../../composables/useSubmit'
const props = defineProps<{
  location: { name: string; roomId: number | null; furnitureId: number | null }
}>()
defineEmits<{ close: [] }>()
const q = ref(''),
  selected = ref<Item>()
const { busy, error, run } = useSubmit()
const matches = (x: Item) =>
  props.location.furnitureId != null
    ? x.furnitureId === props.location.furnitureId
    : x.roomId === props.location.roomId
const stock = computed(() => items.value.filter(matches))
const list = computed(() =>
  stock.value.filter((x) => x.name.toLowerCase().includes(q.value.toLowerCase())),
)
function refresh() {
  run(async () => {
    const { roomId, furnitureId } = props.location
    const rows = await request<Item[]>(
      '/items?' + (furnitureId != null ? 'furnitureId=' + furnitureId : 'roomId=' + roomId),
    )
    const ids = new Set(rows.map((x) => x.id))
    items.value = [...items.value.filter((x) => !matches(x) && !ids.has(x.id)), ...rows].sort(
      (a, b) => b.id - a.id,
    )
  })
}
onMounted(refresh)
const available = computed(() =>
  items.value
    .filter((item) => !matches(item))
    .map((item) => ({
      value: item.id,
      label: [item.name, assignedName(item.roomId), item.furnitureName, quantity(item.quantity)]
        .filter(Boolean)
        .join(' · '),
    })),
)
function moveExisting(id: number | null) {
  const item = items.value.find((row) => row.id === id)
  if (!item) return
  q.value = ''
  selected.value = {
    ...item,
    roomId: props.location.roomId ?? item.roomId,
    furnitureId: props.location.furnitureId,
  }
}
function add() {
  q.value = ''
  selected.value = {
    id: -1,
    name: '',
    roomId: props.location.roomId,
    furnitureId: props.location.furnitureId,
    quantity: 1,
    description: null,
    imageUrl: null,
    expiresOn: null,
    remainingDays: null,
  }
}
</script>
<template>
  <BaseDialog drawer :title="location.name" @close="$emit('close')">
    <p class="muted">
      <template v-if="location.furnitureId && location.roomId">
        {{ assignedName(location.roomId) }} ·
      </template>
      {{ quantity(total(stock)) }}
    </p>
    <div class="row section">
      <input
        class="full"
        v-model.trim="q"
        :placeholder="t('搜索物品…')"
        :aria-label="t('搜索物品')"
      />
      <button class="primary" :disabled="busy" @click="add">
        <AppIcon name="plus" :size="16" />
        {{ t('添加物品') }}
      </button>
    </div>
    <div class="field" v-if="location.furnitureId && !busy && available.length">
      <AppSelect
        :model-value="null"
        :options="available"
        :label="t('移入已有物品')"
        @update:model-value="moveExisting"
      />
    </div>
    <p v-if="busy">{{ t('加载中') }}</p>
    <p v-else-if="error">
      {{ error }}
      <button @click="refresh">{{ t('重试') }}</button>
    </p>
    <ItemList
      v-else
      :room-grid="!location.furnitureId"
      :list="list"
      @edit="selected = $event"
    />
    <ItemDialog v-if="selected" :item="selected" @close="selected = undefined" />
  </BaseDialog>
</template>
