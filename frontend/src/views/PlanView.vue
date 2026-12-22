<script setup lang="ts">
import { t } from '../i18n'

import { ref, toRaw, computed } from 'vue'
import { roomName, rooms, layout, type Layout, type Box } from '../stores/house'
import PageHeader from '../components/PageHeader.vue'
import AppIcon from '../components/AppIcon.vue'
import FloorPlan from '../components/FloorPlan.vue'
const draft = ref<Layout>(),
  selected = ref(0)
const canRemove = computed(
  () => draft.value && [...draft.value.rooms, ...draft.value.halls][selected.value],
)
function toggle() {
  if (!draft.value) {
    draft.value = structuredClone(toRaw(layout.value))
    selected.value = Math.max(
      0,
      draft.value.rooms.findIndex((box) => !box),
    )
  } else {
    layout.value = draft.value
    draft.value = undefined
  }
}
function place(index: number, box: Box, moving: boolean) {
  if (!draft.value) return
  const plan = draft.value
  if (index === -1) plan.halls.push(box)
  else if (index >= rooms.value.length) plan.halls[index - rooms.value.length] = box
  else {
    const old = plan.rooms[index]
    if (!old || box.some((v, i) => v !== old[i])) plan.custom = true
    plan.rooms[index] = box
    if (!moving) selected.value = plan.rooms.findIndex((b) => !b)
  }
}
function remove() {
  if (!draft.value || !canRemove.value) return
  if (selected.value < rooms.value.length) {
    draft.value.rooms[selected.value] = null
    draft.value.custom = true
  } else {
    draft.value.halls.splice(selected.value - rooms.value.length, 1)
    selected.value = -1
  }
}
function clear() {
  if (!confirm(t('清空当前布局？分区和物品会保留。'))) return
  draft.value = { rooms: rooms.value.map(() => null), halls: [], custom: true }
  selected.value = 0
}
</script>
<template>
  <PageHeader
    :subtitle="
      draft ? t('拖动已有模块调整位置，在空白处拖出新模块') : t('点击房间查看物品，或编辑布局')
    "
  >
    <button class="primary" @click="toggle">
      <AppIcon name="edit" :size="16" />
      {{ draft ? t('完成绘制') : t('编辑布局') }}
    </button>
  </PageHeader>
  <section class="card section">
    <div v-if="draft" class="filters">
      <select v-model="selected" :aria-label="t('绘制模块')">
        <option v-for="(room, i) in rooms" :key="i" :value="i">
          {{ roomName(i) }}
        </option>
        <option :value="-1">{{ t('新走廊') }}</option>
        <option v-for="(_, j) in draft.halls" :key="'hall' + j" :value="rooms.length + j">
          {{ t('走廊') }} {{ j + 1 }}
        </option>
      </select>
      <button :class="selected === -1 ? 'active' : 'link'" @click="selected = -1">
        <AppIcon name="plus" :size="16" />
        {{ t('绘制走廊') }}
      </button>
      <button :disabled="!canRemove" @click="remove">{{ t('移除所选') }}</button>
      <button class="danger" @click="clear">{{ t('清空画布') }}</button>
      <button class="push" @click="draft = undefined">{{ t('取消编辑') }}</button>
    </div>
    <FloorPlan
      :layout="draft ?? layout"
      :selected="draft ? selected : undefined"
      @select="selected = $event"
      @place="place"
    />
  </section>
</template>
