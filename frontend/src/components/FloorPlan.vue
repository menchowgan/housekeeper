<script setup lang="ts">
import { t, quantity } from '../i18n'

import { computed } from 'vue'
import { roomName, rooms, roomTotal, colors, type Layout, type Box } from '../stores/house'
import RoomFurniture from './RoomFurniture.vue'
import doors from '../assets/doors.svg'
import { usePlanDrag } from '../composables/usePlanDrag'
const props = defineProps<{ layout: Layout; selected?: number }>()
const emit = defineEmits<{
  select: [index: number]
  place: [index: number, box: Box, moving: boolean]
}>()
const editing = computed(() => props.selected !== undefined)
const boxes = computed(() => [...props.layout.rooms, ...props.layout.halls])
const { drag, error, start, move, cancel, editBounds } = usePlanDrag(
  boxes,
  computed(() => rooms.value.length),
)
const bounds = computed(() => {
  if (editing.value) return editBounds
  let w = 680,
    h = 390
  for (const box of boxes.value)
    if (box) {
      w = Math.max(w, box[0] + box[2])
      h = Math.max(h, box[1] + box[3])
    }
  return `-10 -10 ${w + 20} ${h + 20}`
})
function finish(event: PointerEvent) {
  if (drag.value?.pointer !== event.pointerId) return
  move(event)
  const { index, box, original } = drag.value
  if (original) emit('select', index)
  if (!error.value) emit('place', index, box, !!original)
  cancel(event)
}
function labelY(i: number, height: number) {
  return height / 2 + (props.layout.custom ? 0 : ([0, 16, 25, 19, 21, 0][i] ?? 0))
}
</script>
<template>
  <p v-if="editing" id="hint">
    {{
      drag
        ? drag.box[2] + ' × ' + drag.box[3] + ' · ' + (error || t('松开确认位置'))
        : selected === -1
          ? t('可连续绘制横向或纵向走廊，最小 48 × 24')
          : t('点选模块可移除，在空白处拖动可重绘所选模块')
    }}
  </p>
  <div class="plan" :class="{ edit: editing }">
    <svg
      id="map"
      :viewBox="bounds"
      @pointerdown="selected !== undefined && start($event, selected)"
      @pointermove="move"
      @pointerup="finish"
      @pointercancel="cancel"
      @lostpointercapture="cancel"
    >
      <template v-for="(box, i) in boxes" :key="i">
        <g
          v-if="box"
          :data-id="i"
          :transform="`translate(${box[0]} ${box[1]})`"
          :opacity="drag?.original && drag.index === i ? 0.25 : 1"
        >
          <g
            v-if="i < rooms.length"
            class="zone"
            @click="!editing && $router.push({ path: '/items', query: { room: i } })"
          >
            <rect
              class="floor"
              :width="box[2]"
              :height="box[3]"
              :fill="colors[i % 6]"
              stroke="#576986"
              stroke-width="5"
            />
            <RoomFurniture v-if="!layout.custom" :index="i" :color="colors[i % 6]" />
            <g
              :transform="`translate(${box[2] / 2} ${labelY(i, box[3])})`"
              text-anchor="middle"
              fill="#293955"
            >
              <rect x="-44" y="-27" width="88" height="54" rx="12" fill="#fff" opacity=".94" />
              <text
                y="-3"
                :textLength="roomName(i).length > 9 ? 80 : undefined"
                lengthAdjust="spacingAndGlyphs"
                :font-size="roomName(i).length > 5 ? 13 : 16"
                font-weight="600"
              >
                {{ roomName(i) }}
              </text>
              <text y="17" fill="#62718a" font-size="14">{{ quantity(roomTotal(i)) }}</text>
            </g>
          </g>
          <g v-else>
            <rect
              :width="box[2]"
              :height="box[3]"
              fill="#f3eee4"
              stroke="#998c77"
              stroke-width="3"
            />
            <text
              :transform="`translate(${box[2] / 2} ${box[3] / 2}) rotate(${box[2] < box[3] ? -90 : 0})`"
              text-anchor="middle"
              dominant-baseline="central"
              font-size="14"
              fill="#78684e"
            >
              {{ t('走廊') }}
            </text>
          </g>
          <rect
            v-if="selected === i"
            :width="box[2]"
            :height="box[3]"
            stroke="#3867eb"
            fill="none"
            stroke-width="4"
          />
        </g>
      </template>
      <image
        v-if="!editing && !layout.custom"
        :href="doors"
        width="680"
        height="390"
        pointer-events="none"
      />
      <rect
        v-if="drag"
        :x="drag.box[0]"
        :y="drag.box[1]"
        :width="drag.box[2]"
        :height="drag.box[3]"
        :stroke="error ? '#ef5249' : '#3867eb'"
        stroke-width="4"
        fill="#3867eb22"
        pointer-events="none"
      />
    </svg>
  </div>
</template>
<style scoped>
.edit .zone {
  cursor: grab;
}
.plan:not(.edit) svg {
  touch-action: pan-y;
}
</style>
