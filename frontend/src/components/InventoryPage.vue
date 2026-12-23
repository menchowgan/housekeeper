<script setup lang="ts">
import { t } from '../i18n'

import { ref } from 'vue'
import type { Item } from '../stores/house'
import PageHeader from './PageHeader.vue'
import AppIcon from './AppIcon.vue'
import ItemDialog from './ItemDialog.vue'
defineProps<{ subtitle: string; room?: number }>()
const selected = ref<Item>()
function edit(item: Item) {
  selected.value = item
}
</script>
<template>
  <PageHeader :subtitle="subtitle">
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
  </PageHeader>
  <slot :edit="edit" />
  <ItemDialog v-if="selected" :item="selected" @close="selected = undefined" />
</template>
