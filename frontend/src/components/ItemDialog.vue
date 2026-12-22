<script setup lang="ts">
import { ask, notify, validate } from '../composables/feedback'
import NumberField from '../components/NumberField.vue'
import DatePicker from '../components/DatePicker.vue'
import AppSelect from '../components/AppSelect.vue'
import { t } from '../i18n'

import { reactive } from 'vue'
import { rooms, deleteItem, saveItem, type Item } from '../stores/house'
import BaseDialog from './BaseDialog.vue'
const props = defineProps<{ item: Item }>()
const emit = defineEmits<{ close: [] }>()
import DetailsFields from './DetailsFields.vue'
import { useSubmit } from '../composables/useSubmit'
const draft = reactive({ ...props.item })
const { busy, error, run } = useSubmit()
function submit() {
  run(async () => {
    await saveItem(draft)
    notify(t('物品已保存'))
    emit('close')
  })
}
async function remove() {
  if (await ask(t('删除物品'), props.item.name + ' · ' + t('确认删除该物品？')))
    run(async () => {
      await deleteItem(draft.id)
      notify(t('物品已删除'))
      emit('close')
    })
}
</script>
<template>
  <BaseDialog :title="draft.id < 0 ? t('添加物品') : t('编辑物品')" @close="emit('close')">
    <form novalidate @submit.prevent="validate($event) && submit()">
      <label>
        {{ t('物品名称') }}
        <input v-model.trim="draft.name" required maxlength="100" />
      </label>
      <div class="field">
        {{ t('房屋分区') }}
        <AppSelect
          v-model="draft.roomId"
          :label="t('房屋分区')"
          :options="[
            { value: null, label: t('未分区') },
            ...rooms.map((r) => ({ value: r.id, label: r.name })),
          ]"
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
      <button :disabled="busy" v-if="draft.id >= 0" type="button" class="danger" @click="remove">
        {{ t('删除物品') }}
      </button>
      <button class="primary" :disabled="!draft.name || busy">{{ t('保存') }}</button>
    </form>
  </BaseDialog>
</template>
