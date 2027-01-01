<script setup lang="ts">
import { editStock } from '../stores/account'
import { ask, notify, validate } from '../composables/feedback'
import NumberField from '../components/NumberField.vue'
import DatePicker from '../components/DatePicker.vue'
import AppSelect from '../components/AppSelect.vue'
import { t } from '../i18n'

import { reactive, computed } from 'vue'
import { rooms, furniture, assignedName, deleteItem, saveItem, type Item } from '../stores/house'
import BaseDialog from './BaseDialog.vue'
const props = defineProps<{ item: Item }>()
const emit = defineEmits<{ close: [] }>()
import DetailsFields from './DetailsFields.vue'
import { useSubmit } from '../composables/useSubmit'
import { operationId, request } from '../api/client'
const key = operationId()
const draft = reactive({ ...props.item })
const { busy, error, run } = useSubmit()
const places = computed(() => [
  { value: null, label: t('不指定家具') },
  ...furniture.value.map((f) => ({
    value: f.id,
    label: [f.name, f.roomId ? assignedName(f.roomId) : '', f.planName, '#' + f.id]
      .filter(Boolean)
      .join(' · '),
  })),
])
function chooseFurniture(id: number | null) {
  draft.furnitureId = id
  const room = furniture.value.find((f) => f.id === id)?.roomId
  if (room != null) draft.roomId = room
}
function chooseRoom(id: number | null) {
  const parent = furniture.value.find((f) => f.id === draft.furnitureId)?.roomId
  if (parent != null && parent !== id) draft.furnitureId = null
  draft.roomId = id
}
function reloadItem() {
  run(async () => {
    const latest = await request<Item>('/items/' + draft.id)
    Object.assign(draft, latest)
  })
}
function submit() {
  run(async () => {
    await saveItem(draft, key)
    notify(t('物品已保存'))
    emit('close')
  })
}
async function remove() {
  if (await ask(t('删除物品'), props.item.name + ' · ' + t('确认删除该物品？')))
    run(async () => {
      await deleteItem(draft.id, draft.version)
      notify(t('物品已删除'))
      emit('close')
    })
}
</script>
<template>
  <BaseDialog :title="!editStock ? draft.name : draft.id < 0 ? t('添加物品') : t('编辑物品')" @close="emit('close')">
    <div v-if="!editStock" class="section">
      <p>{{ assignedName(draft.roomId) }} · {{ draft.furnitureName }} · {{ t('数量') }} {{ draft.quantity }}</p>
      <p>{{ draft.expiresOn }}</p>
      <p>{{ draft.description }}</p>
      <img v-if="draft.imageUrl" :src="draft.imageUrl" style="max-width:100%" referrerpolicy="no-referrer" alt="" />
    </div>
    <form v-else novalidate @submit.prevent="validate($event) && submit()">
      <label>
        {{ t('物品名称') }}
        <input v-model.trim="draft.name" required maxlength="100" />
      </label>
      <div class="field">
        {{ t('房屋分区') }}
        <AppSelect
          :model-value="draft.roomId"
          @update:model-value="chooseRoom"
          :label="t('房屋分区')"
          :options="[
            { value: null, label: t('未分区') },
            ...rooms.map((r) => ({ value: r.id, label: r.name })),
          ]"
        />
      </div>
      <div v-if="furniture.length" class="field">
        {{ t('家具') }}
        <AppSelect
          :model-value="draft.furnitureId"
          :label="t('家具')"
          :options="places"
          @update:model-value="chooseFurniture"
        />
      </div>
      <div class="field">
        {{ t('数量') }}
        <NumberField :label="t('数量')" v-model="draft.quantity" :min="1" />
      </div>
      <div class="field">
        {{ t('到期日期（选填）') }}
        <DatePicker v-model="draft.expiresOn" />
      </div>
      <DetailsFields v-model:description="draft.description" v-model:image-url="draft.imageUrl" />
      <p class="danger" role="alert">{{ error }}</p>
      <button
        v-if="draft.id >= 0 && error === t('库存已变化，请重新查询')"
        type="button"
        :disabled="busy"
        @click="reloadItem"
      >
        {{ t('放弃修改并加载最新数据') }}
      </button>
      <button :disabled="busy" v-if="draft.id >= 0" type="button" class="danger" @click="remove">
        {{ t('删除物品') }}
      </button>
      <button class="primary" :disabled="!draft.name || busy">{{ t('保存') }}</button>
    </form>
  </BaseDialog>
</template>
