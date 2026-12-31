<script setup lang="ts">
import PhotoStock from './PhotoStock.vue'
import { manageHome, editStock } from '../stores/account'
import { t } from '../i18n'

import { ref } from 'vue'
import type { Item } from '../stores/house'
import PageHeader from './PageHeader.vue'
import AppIcon from './AppIcon.vue'
import ItemDialog from './ItemDialog.vue'
import InventoryTransfer from './InventoryTransfer.vue'
defineProps<{ subtitle: string; room?: number; exportable?: boolean }>()
const selected = ref<Item>()
function edit(item: Item) {
  selected.value = item
}
</script>
<template>
  <PageHeader :subtitle="subtitle">
    <div v-if="editStock" class="inventory-actions">
      <slot name="actions" />
      <InventoryTransfer v-if="exportable && manageHome" />
      <PhotoStock :room="room" />
      <button
        class="primary"
        @click="
          edit({
            id: -1,
            name: '',
            roomId: room ?? null,
            furnitureId: null,
            quantity: 1,
            expiresOn: null,
            remainingDays: null,
            description: null,
            imageUrl: null,
          })
        "
      >
        <AppIcon name="plus" :size="18" />
        {{ t('添加物品') }}
      </button>
    </div>
  </PageHeader>
  <slot :edit="edit" />
  <ItemDialog v-if="selected" :item="selected" @close="selected = undefined" />
</template>
<style scoped>
.inventory-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
}
</style>
