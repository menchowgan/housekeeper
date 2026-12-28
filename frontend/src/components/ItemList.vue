<script setup lang="ts">
import { quantity, expiryLabel, expiryDate, t } from '../i18n'

import { assignedName, days, type Item } from '../stores/house'
import AppIcon from './AppIcon.vue'
defineProps<{ list: Item[]; mini?: boolean; roomGrid?: boolean }>()
defineEmits<{ edit: [item: Item] }>()
</script>
<template>
  <p v-if="!list.length" class="muted section">{{ t('暂无符合条件的物品') }}</p>
  <div v-else class="item-list" :class="{ 'room-grid': roomGrid }">
    <button v-for="item in list" :key="item.id" class="item" @click="$emit('edit', item)">
      <span class="thumb" style="background: #5195ee1c">
        <img
          v-if="item.imageUrl"
          :src="item.imageUrl"
          width="42"
          height="42"
          referrerpolicy="no-referrer"
          alt=""
        />
        <AppIcon v-else name="inventory" />
      </span>
      <span>
        <b>{{ item.name }}</b>
        <small>
          {{ [assignedName(item.roomId), item.furnitureName].filter(Boolean).join(' · ')
          }}{{ item.expiresOn ? ' · ' + expiryDate(item.expiresOn) : '' }}
        </small>
      </span>
      <span class="push"></span>
      <span v-if="!mini" class="count">{{ quantity(item.quantity) }}</span>
      <span class="tag" :class="{ red: days(item) <= 0, green: days(item) > 7 }">
        {{ expiryLabel(days(item)) }}
      </span>
      <AppIcon v-if="!mini" name="right" :size="16" />
    </button>
  </div>
</template>
<style scoped>
.item-list {
  display: contents;
}
@media (max-width: 820px) {
  .room-grid {
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 10px;
    margin-top: 12px;
  }
  .room-grid .item {
    display: flex;
    flex-direction: column;
    align-items: flex-start;
    justify-content: flex-start;
    min-width: 0;
    padding: 10px;
    border: 1px solid var(--outline);
    border-radius: 14px;
    gap: 8px;
  }
  .room-grid .item > span {
    max-width: 100%;
  }
  .room-grid .item .count {
    display: block;
    width: auto;
    margin-top: auto;
    font-size: 13px;
    font-weight: 600;
    color: var(--blue);
  }
  .room-grid .item .push,
  .room-grid .item > svg {
    display: none;
  }
  .room-grid .item .tag {
    max-width: 100%;
    white-space: normal;
  }
}
</style>
