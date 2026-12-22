<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import BaseDialog from '../BaseDialog.vue'
import ItemList from '../ItemList.vue'
import ItemDialog from '../ItemDialog.vue'
import AppIcon from '../AppIcon.vue'
import { items, total, type Item, type Room } from '../../stores/house'
import { request } from '../../api/client'
import { t, quantity } from '../../i18n'
import { useSubmit } from '../../composables/useSubmit'
const props = defineProps<{ room: Room }>()
defineEmits<{ close: [] }>()
const q = ref(''),
  selected = ref<Item>()
const { busy, error, run } = useSubmit()
const stock = computed(() => items.value.filter((x) => x.roomId === props.room.id))
const list = computed(() =>
  stock.value.filter((x) => x.name.toLowerCase().includes(q.value.toLowerCase())),
)
function refresh() {
  run(async () => {
    const rows = await request<Item[]>('/items?roomId=' + props.room.id)
    const ids = new Set(rows.map((x) => x.id))
    items.value = [
      ...items.value.filter((x) => x.roomId !== props.room.id && !ids.has(x.id)),
      ...rows,
    ].sort((a, b) => b.id - a.id)
  })
}
onMounted(refresh)
function add() {
  q.value = ''
  selected.value = {
    id: -1,
    name: '',
    roomId: props.room.id,
    quantity: 1,
    description: null,
    imageUrl: null,
    expiresOn: null,
    remainingDays: null,
  }
}
</script>
<template>
  <BaseDialog drawer :title="room.name" @close="$emit('close')">
    <p class="muted">{{ quantity(total(stock)) }}</p>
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
    <p v-if="busy">{{ t('加载中') }}</p>
    <p v-else-if="error">
      {{ error }}
      <button @click="refresh">{{ t('重试') }}</button>
    </p>
    <ItemList v-else :list="list" @edit="selected = $event" />
    <ItemDialog v-if="selected" :item="selected" @close="selected = undefined" />
  </BaseDialog>
</template>
