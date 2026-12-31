<script setup lang="ts">
import PhotoStock from '../components/PhotoStock.vue'
import { manageHome } from '../stores/account'
import { ask, notify, validate } from '../composables/feedback'
import { t, quantity } from '../i18n'

import { ref } from 'vue'
import { rooms, saveRoom, deleteRoom, type Room, roomTotal, colors } from '../stores/house'
import { useSubmit } from '../composables/useSubmit'
import PageHeader from '../components/PageHeader.vue'
import BatchDelete from '../components/BatchDelete.vue'
import InventoryTransfer from '../components/InventoryTransfer.vue'
import AppIcon from '../components/AppIcon.vue'
import BaseDialog from '../components/BaseDialog.vue'
import DetailsFields from '../components/DetailsFields.vue'
const roomAccents = ['#739dff', '#ffaf58', '#33c6ab', '#a984ff', '#ff8490', '#40c5dd']
const draft = ref<Room>()
const { busy, error, run } = useSubmit()
function edit(room?: Room) {
  error.value = ''
  draft.value = room ? { ...room } : { id: -1, name: '', description: null, imageUrl: null }
}
async function save(remove = false) {
  const room = draft.value
  if (
    !room ||
    (remove &&
      !(await ask(t('删除分区'), room.name + ' · ' + t('删除分区？物品将保留并变为未分区。'))))
  )
    return
  run(async () => {
    if (remove) await deleteRoom(room.id)
    else await saveRoom(room)
    notify(remove ? t('分区已删除') : t('分区已保存'))
    draft.value = undefined
  })
}
</script>
<template>
  <PageHeader :subtitle="t('管理家中的每个空间')">
    <div v-if="manageHome" class="room-actions">
      <BatchDelete kind="rooms" :rows="rooms" />
      <InventoryTransfer />
      <button class="primary" @click="edit()">
        <AppIcon name="plus" />
        {{ t('新增分区') }}
      </button>
    </div>
  </PageHeader>
  <div class="rooms">
    <section
      v-for="(room, i) in rooms"
      :key="room.id"
      class="card"
      :style="{ '--card-color': roomAccents[i % roomAccents.length] }"
    >
      <div class="between">
        <div class="thumb" :style="{ background: colors[i % 6] }">
          <img
            v-if="room.imageUrl"
            :src="room.imageUrl"
            width="46"
            height="46"
            referrerpolicy="no-referrer"
            alt=""
          />
          <AppIcon v-else name="rooms" />
        </div>
        <button v-if="manageHome" :aria-label="t('编辑') + room.name" @click="edit(room)">
          <AppIcon name="edit" :size="17" />
        </button>
      </div>
      <h2>{{ room.name }}</h2>
      <PhotoStock :room="room.id" />
      <p class="muted description">{{ room.description }}</p>
      <div class="between">
        <span>{{ quantity(roomTotal(i)) }}</span>
        <button class="link" @click="$router.push({ path: '/items', query: { room: room.id } })">
          {{ t('查看物品') }}
          <AppIcon name="right" :size="15" />
        </button>
      </div>
    </section>
  </div>
  <p v-if="!rooms.length" class="muted">{{ t('暂无分区') }}</p>
  <BaseDialog
    v-if="draft"
    :title="draft.id < 0 ? t('新增分区') : t('编辑分区')"
    @close="draft = undefined"
  >
    <form novalidate @submit.prevent="validate($event) && save()">
      <label>
        {{ t('分区名称') }}
        <input v-model.trim="draft.name" required maxlength="100" />
      </label>
      <DetailsFields v-model:description="draft.description" v-model:image-url="draft.imageUrl" />
      <p role="alert" class="danger">{{ error }}</p>
      <button
        v-if="draft.id >= 0"
        type="button"
        class="danger"
        :disabled="busy"
        @click="save(true)"
      >
        {{ t('删除分区') }}
      </button>
      <button class="primary" :disabled="!draft.name || busy">{{ t('保存') }}</button>
    </form>
  </BaseDialog>
</template>
<style scoped>
.room-actions {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}
</style>
