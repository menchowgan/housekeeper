<script setup lang="ts">
import { computed, ref, watch, useId } from 'vue'
import { t } from '../i18n'
import { rooms, colors } from '../stores/house'
import { notify } from '../composables/feedback'
import { canvasFill, type Shape } from '../api/floorPlan'
import {
  usePlanDrag,
  isSpace,
  geometryError,
  type EditorProps,
  type Point,
} from '../composables/usePlanDrag'
import PlanShape from './floor-plan/PlanShape.vue'
import RoomItemsDrawer from './floor-plan/RoomItemsDrawer.vue'
const props = defineProps<EditorProps & { binding?: number | null }>()
const emit = defineEmits<{ select: [index: number]; place: [index: number, s: Shape] }>()
const grid = useId()
const { drag, error, start, move, point, cancel } = usePlanDrag(props)
const active = ref<number | null>(null)
const room = computed(() => rooms.value.find((r) => r.id === active.value))
const polygon = ref<Point[]>([])
watch(
  () => props.tool,
  () => {
    polygon.value = []
    drag.value = undefined
  },
)
const sorted = computed(() =>
  props.plan.elements
    .map((shape, i) => ({ shape, i }))
    .sort((a, b) => Number(isSpace(b.shape)) - Number(isSpace(a.shape))),
)
function create(x: number, y: number): Shape {
  const tool = props.tool
  const elementType = !tool || tool === 'SELECT' || tool === 'POLYGON' ? 'ROOM' : tool
  const fillColor =
    elementType === 'WALL'
      ? '#617491'
      : elementType === 'CORRIDOR'
        ? '#f3eee4'
        : elementType === 'WINDOW'
          ? '#b8e8ff'
          : colors[props.plan.elements.length % colors.length]
  return {
    elementType,
    x,
    y,
    width: 0,
    height: 0,
    roomId: elementType === 'ROOM' ? (props.binding ?? null) : null,
    label: '',
    points: null,
    fillColor,
    borderColor: '#617491',
  }
}
function down(e: PointerEvent) {
  if (!props.tool || e.button !== 0 || drag.value) return
  const [x, y] = point(e)
  const target = e.target as Element
  const index = Number(target.closest('[data-id]')?.getAttribute('data-id') ?? -1)
  if (props.tool === 'POLYGON') {
    if (
      polygon.value.length >= 3 &&
      Math.hypot(x - polygon.value[0][0], y - polygon.value[0][1]) < 15
    )
      complete()
    else if (polygon.value.length < 100) polygon.value.push([x, y])
    return
  }
  if (props.tool === 'SELECT') {
    emit('select', index)
    if (index >= 0) start(e, index, target.hasAttribute('data-resize'), props.plan.elements[index])
  } else start(e, -1, false, create(x, y))
}
function finish(e: PointerEvent) {
  if (!drag.value || drag.value.pointer !== e.pointerId) return
  move(e)
  const { shape, index } = drag.value
  const old = props.plan.elements[index]
  if (error.value) notify(error.value, true)
  else if (
    !old ||
    old.x !== shape.x ||
    old.y !== shape.y ||
    old.width !== shape.width ||
    old.height !== shape.height
  )
    emit('place', index, shape)
  cancel(e)
}
function complete() {
  const xs = polygon.value.map((p) => p[0]),
    ys = polygon.value.map((p) => p[1])
  const s = create(Math.min(...xs), Math.min(...ys))
  s.width = Math.max(...xs) - s.x
  s.height = Math.max(...ys) - s.y
  if (!s.width || !s.height) return notify(t('尺寸太小'), true)
  s.points = polygon.value
    .map(([x, y]) =>
      [Math.round(((x - s.x) * 1000) / s.width), Math.round(((y - s.y) * 1000) / s.height)].join(
        ',',
      ),
    )
    .join(' ')
  const msg = geometryError(props.plan, s, -1)
  if (msg) return notify(msg, true)
  emit('place', -1, s)
  polygon.value = []
}
function inspect(s: Shape) {
  if (!props.tool && s.roomId) active.value = s.roomId
}
</script>
<template>
  <div v-if="tool === 'POLYGON'" class="filters">
    <button :disabled="polygon.length < 3" class="link" @click="complete">
      {{ t('闭合轮廓') }} ({{ polygon.length }})
    </button>
    <button :disabled="!polygon.length" @click="polygon.pop()">{{ t('撤回顶点') }}</button>
  </div>
  <p v-if="tool" id="hint">
    {{
      drag
        ? drag.shape.width + ' × ' + drag.shape.height + ' · ' + (error || t('松开确认位置'))
        : tool === 'POLYGON'
          ? t('依次点击顶点，再闭合轮廓')
          : tool === 'SELECT'
            ? t('拖动图形移动，拖动蓝点缩放')
            : t('在画布上拖动绘制')
    }}
  </p>
  <div class="plan" :class="{ edit: tool }">
    <svg
      id="map"
      :viewBox="`0 0 ${plan.canvasWidth} ${plan.canvasHeight}`"
      @pointerdown="down"
      @pointermove="move"
      @pointerup="finish"
      @lostpointercapture="cancel"
      @pointercancel="cancel"
    >
      <defs>
        <pattern :id="grid" width="10" height="10" patternUnits="userSpaceOnUse">
          <circle cx="1" cy="1" r="1.4" fill="#8093b6" opacity=".45" />
        </pattern>
      </defs>
      <rect width="100%" height="100%" :fill="canvasFill(plan.backgroundColor)" />
      <image
        v-if="plan.backgroundImage"
        :href="plan.backgroundImage"
        width="100%"
        height="100%"
        opacity=".65"
      />
      <rect v-if="tool && snap" width="100%" height="100%" :fill="`url(#${grid})`" />
      <text
        v-if="!tool && !plan.elements.length && !plan.backgroundImage"
        x="50%"
        y="50%"
        text-anchor="middle"
        fill="var(--muted)"
        font-size="26"
      >
        {{ t('请先创建分区并绘制布局') }}
      </text>
      <PlanShape
        v-for="{ shape, i } in sorted"
        :key="i"
        :shape="shape"
        :data-id="i"
        :pointer-events="!tool && !shape.roomId ? 'none' : undefined"
        :class="{ zone: !tool && shape.roomId }"
        :opacity="drag?.index === i ? 0.35 : 1"
        :highlight="selected === i || (!!active && active === shape.roomId)"
        :handles="selected === i && tool === 'SELECT'"
        :tabindex="!tool && shape.roomId ? 0 : undefined"
        :role="!tool && shape.roomId ? 'button' : undefined"
        @click="inspect(shape)"
        @keydown.enter="inspect(shape)"
      />
      <PlanShape
        v-if="drag"
        :shape="{ ...drag.shape, borderColor: error ? '#ea4459' : '#3867eb' }"
        opacity=".78"
        pointer-events="none"
      />
      <polyline
        v-if="polygon.length"
        :points="polygon.map((p) => p.join(',')).join(' ')"
        fill="#3867eb20"
        stroke="#3867eb"
        stroke-width="3"
      />
      <circle
        v-for="([x, y], i) in polygon"
        :key="'p' + i"
        :cx="x"
        :cy="y"
        :r="i ? 5 : 10"
        fill="#3867eb"
      />
    </svg>
  </div>
  <RoomItemsDrawer v-if="room" :room="room" @close="active = null" />
</template>
<style scoped>
.plan:not(.edit) svg {
  touch-action: pan-y;
}
.plan svg {
  border-radius: 12px;
}
.zone:hover {
  filter: brightness(0.94);
}
</style>
