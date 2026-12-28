<script setup lang="ts">
import { t } from '../i18n'

import { ref } from 'vue'
import type { Item } from '../stores/house'
import PageHeader from './PageHeader.vue'
import AppIcon from './AppIcon.vue'
import ItemDialog from './ItemDialog.vue'
import { exportInventory } from '../api/inventoryExport'
import { notify } from '../composables/feedback'
defineProps<{ subtitle: string; room?: number; exportable?: boolean }>()
const exporting = ref(false)
async function download() {
  if (exporting.value) return
  exporting.value = true
  try {
    await exportInventory()
  } catch {
    notify(t('导出失败，请重试'), true)
  } finally {
    exporting.value = false
  }
}
const selected = ref<Item>()
function edit(item: Item) {
  selected.value = item
}
</script>
<template>
  <PageHeader :subtitle="subtitle">
    <div class="inventory-actions">
      <button
        v-if="exportable"
        type="button"
        class="export"
        :disabled="exporting"
        @click="download"
      >
        <AppIcon name="download" :size="18" />
        {{ exporting ? t('导出中…') : t('导出全部物品') }}
      </button>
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
.export {
  color: var(--blue);
  border: 1px solid var(--outline);
  background: var(--surface);
}
.export:hover {
  background: var(--tint);
}
</style>
