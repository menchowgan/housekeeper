<script setup lang="ts">
import { t } from '../i18n'

import { reactive } from 'vue'
import { roomName, itemName, rooms, items, saveItem, type Item } from '../stores/house'
import BaseDialog from './BaseDialog.vue'
const props = defineProps<{ item: Item }>()
const emit = defineEmits<{ close: [] }>()
const draft = reactive({ ...props.item, name: itemName(props.item) })
function submit() {
  if (draft.name) {
    saveItem({ ...draft, name: draft.name === itemName(props.item) ? props.item.name : draft.name })
    emit('close')
  }
}
function remove() {
  if (confirm(t('确认删除该物品？'))) {
    items.value = items.value.filter((i) => i.id !== draft.id)
    emit('close')
  }
}
</script>
<template>
  <BaseDialog :title="draft.id < 0 ? t('添加物品') : t('编辑物品')" @close="emit('close')">
    <form @submit.prevent="submit">
      <label>
        {{ t('物品名称') }}
        <input v-model.trim="draft.name" required maxlength="30" />
      </label>
      <label>
        {{ t('房屋分区') }}
        <select v-model="draft.room">
          <option v-for="(room, i) in rooms" :key="i" :value="i">
            {{ roomName(i) }}
          </option>
        </select>
      </label>
      <label>
        {{ t('数量') }}
        <input type="number" required min="1" v-model.number="draft.qty" />
      </label>
      <label>
        {{ t('到期日期（选填）') }}
        <input type="date" v-model="draft.end" />
      </label>
      <button v-if="draft.id >= 0" type="button" class="danger" @click="remove">
        {{ t('删除物品') }}
      </button>
      <button class="primary" :disabled="!draft.name">{{ t('保存') }}</button>
    </form>
  </BaseDialog>
</template>
