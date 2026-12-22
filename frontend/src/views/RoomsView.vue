<script setup lang="ts">
import { t, quantity } from '../i18n'

import { ref, computed } from 'vue'
import { roomName, rooms, layout, roomTotal, colors } from '../stores/house'
import PageHeader from '../components/PageHeader.vue'
import AppIcon from '../components/AppIcon.vue'
import BaseDialog from '../components/BaseDialog.vue'
const selected = ref<number>(),
  name = ref('')
const duplicate = computed(() =>
  rooms.value.some((r, i) => roomName(i) === name.value && i !== selected.value),
)
function edit(i = -1) {
  selected.value = i
  name.value = roomName(i) ?? ''
}
function save() {
  if (!name.value || duplicate.value || selected.value === undefined) return
  if (selected.value === -1) {
    rooms.value.push(name.value)
    layout.value.rooms.push(null)
  } else if (name.value !== roomName(selected.value)) rooms.value[selected.value] = name.value
  selected.value = undefined
}
</script>
<template>
  <PageHeader :subtitle="t('管理家中的每个空间')">
    <button class="primary" @click="edit()">
      <AppIcon name="plus" />
      {{ t('新增分区') }}
    </button>
  </PageHeader>
  <div class="rooms">
    <section v-for="(room, i) in rooms" :key="i" class="card">
      <div class="between">
        <div class="thumb" :style="{ background: colors[i % 6] }">
          <AppIcon name="rooms" />
        </div>
        <button :aria-label="t('编辑') + roomName(i)" @click="edit(i)">
          <AppIcon name="edit" :size="17" />
        </button>
      </div>
      <h2>{{ roomName(i) }}</h2>
      <div class="between">
        <span>{{ quantity(roomTotal(i)) }}</span>
        <button class="link" @click="$router.push({ path: '/items', query: { room: i } })">
          {{ t('查看物品') }}
          <AppIcon name="right" :size="15" />
        </button>
      </div>
    </section>
  </div>
  <BaseDialog
    v-if="selected !== undefined"
    :title="selected === -1 ? t('新增分区') : t('编辑分区')"
    @close="selected = undefined"
  >
    <form @submit.prevent="save">
      <label>
        {{ t('分区名称') }}
        <input v-model.trim="name" required maxlength="20" />
      </label>
      <p v-if="duplicate" class="danger">{{ t('分区名称已存在') }}</p>
      <button class="primary" :disabled="!name || duplicate">{{ t('保存') }}</button>
    </form>
  </BaseDialog>
</template>
