<script setup lang="ts">
import { quantity, expiryLabel, expiryDate, t } from '../i18n'

import { roomName, itemName, days, type Item } from '../stores/house'
import AppIcon from './AppIcon.vue'
defineProps<{ list: Item[]; mini?: boolean }>()
defineEmits<{ edit: [item: Item] }>()
const thumbs = import.meta.glob('../assets/item*.svg', {
  eager: true,
  import: 'default',
}) as Record<string, string>
const backgrounds = ['#5195ee1c', '#38ad9e1c', '#ff902f1c', '#d994521c', '#a486d41c']
</script>
<template>
  <p v-if="!list.length" class="muted section">{{ t('暂无符合条件的物品') }}</p>
  <button v-for="item in list" :key="item.id" class="item" @click="$emit('edit', item)">
    <span class="thumb" :style="{ background: backgrounds[item.id % 5] }">
      <img v-if="item.id < 5" :src="thumbs['../assets/item' + item.id + '.svg']" alt="" />
      <AppIcon v-else name="inventory" />
    </span>
    <span>
      <b>{{ itemName(item) }}</b>
      <small>{{ roomName(item.room) }}{{ item.end ? ' · ' + expiryDate(item.end) : '' }}</small>
    </span>
    <span class="push"></span>
    <span v-if="!mini" class="count">{{ quantity(item.qty) }}</span>
    <span class="tag" :class="{ red: days(item) <= 0, green: days(item) > 7 }">
      {{ expiryLabel(days(item)) }}
    </span>
    <AppIcon v-if="!mini" name="right" :size="16" />
  </button>
</template>
