<script setup lang="ts">
import { quantity, expiryLabel, expiryDate, t } from '../i18n'

import { assignedName, days, type Item } from '../stores/house'
import AppIcon from './AppIcon.vue'
defineProps<{ list: Item[]; mini?: boolean }>()
defineEmits<{ edit: [item: Item] }>()
</script>
<template>
  <p v-if="!list.length" class="muted section">{{ t('暂无符合条件的物品') }}</p>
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
</template>
