<script setup lang="ts">
import { computed, ref, watch, useId } from 'vue'
import { useSharedPlanSession } from '../stores/session'
import { t } from '../i18n'
import { rooms, colors, furniture } from '../stores/house'
import { notify } from '../composables/feedback'
import { canvasFill, type Shape } from '../api/floorPlan'
import {
  usePlanDrag,
  isSpace,
  geometryError,
  type EditorProps,
  type Point,
} from '../composables/usePlanDrag'
import { usePerimeter } from '../composables/usePerimeter'
import { furnitureStyles, type FurnitureStyle } from './floor-plan/furniture'
import PlanShape from './floor-plan/PlanShape.vue'
import RoomItemsDrawer from './floor-plan/RoomItemsDrawer.vue'
const props = defineProps<
  EditorProps & { preview?: boolean; markers?: number[]; binding?: number | null; preset?: FurnitureStyle | null }
>()
const emit = defineEmits<{ select: [index: number]; place: [index: number, s: Shape] }>()
useSharedPlanSession()
const grid = useId()
// Fit only the viewing window. Editing and saved geometry stay in canvas coordinates.
const viewBox = computed(() => {
  const { canvasWidth, canvasHeight, elements } = props.plan
  const canvas = `0 0 ${canvasWidth} ${canvasHeight}`
  if (props.tool || !elements.length) return canvas

  let left = Infinity, top = Infinity, right = -Infinity, bottom = -Infinity
  for (const s of elements) {
    // Perimeter walls use a 14-unit stroke with mitered corners.
    const edge = s.elementType === 'WALL' && s.points ? 10 : 3
    left = Math.min(left, s.x - edge)
    top = Math.min(top, s.y - edge)
    right = Math.max(right, s.x + s.width + edge)
    bottom = Math.max(bottom, s.y + s.height + edge)
  }
  for (const i of props.markers ?? []) {
    const s = elements[i]
    if (!s) continue
    const x = s.x + s.width / 2, y = s.y + s.height / 2
    left = Math.min(left, x - 19)
    top = Math.min(top, y - 19)
    right = Math.max(right, x + 19)
    bottom = Math.max(bottom, y + 19)
  }
  const width = right - left, height = bottom - top
  if (!(width > 0 && height > 0)) return canvas
  const pad = Math.min(width, height) * 0.02
  return [left - pad, top - pad, width + 2 * pad, height + 2 * pad].join(' ')
})
const { drag, error, start, move, point, cancel } = usePlanDrag(props)
const active = ref<Shape>()
const location = computed(() => {
  const shape = active.value
  if (!shape) return
  if (shape.furnitureId) {
    const f = furniture.value.find((f) => f.id === shape.furnitureId)
    return { name: shape.label, roomId: f?.roomId ?? null, furnitureId: shape.furnitureId }
  }
  const room = rooms.value.find((r) => r.id === shape.roomId)
  if (room) return { name: room.name, roomId: room.id, furnitureId: null }
})
function interactive(shape: Shape) {
  return !props.tool && !!(shape.roomId || (shape.furnitureId && shape.label?.trim()))
}
const polygon = ref<Point[]>([])
const wall = usePerimeter(props, (event) => point(event, false), placeOutline)
const { corners, drawing, preview, closing } = wall
const tracing = computed(() => props.tool === 'PERIMETER')
defineExpose({ drawing, finishWall: wall.complete, cancelWall: wall.reset, undoWall: wall.undo })
function layer(shape: Shape) {
  if (isSpace(shape)) return 0
  return shape.elementType === 'WALL' && shape.points ? 1 : 2
}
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
    .sort((a, b) => layer(a.shape) - layer(b.shape)),
)
function create(x: number, y: number): Shape {
  const tool = props.tool
  const elementType =
    tool === 'PERIMETER' ? 'WALL' : !tool || tool === 'SELECT' || tool === 'POLYGON' ? 'ROOM' : tool
  const preset = elementType === 'FURNITURE' ? props.preset : null
  const style = preset && furnitureStyles[preset]
  const fillColor =
    elementType === 'WALL'
      ? tool === 'PERIMETER'
        ? '#40546b'
        : '#617491'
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
    furnitureStyle: preset,
    label: style ? t(style.name) : '',
    points: null,
    fillColor: style?.color ?? fillColor,
    borderColor: tool === 'PERIMETER' ? '#21354b' : '#617491',
  }
}
function down(e: PointerEvent) {
  if (!props.tool || e.button !== 0 || drag.value) return
  if (tracing.value) {
    ;(e.currentTarget as SVGSVGElement).focus({ preventScroll: true })
    return wall.down(e)
  }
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
    // Changing the property panel mid-gesture can shift the SVG under the pointer.
    if (index < 0) emit('select', index)
    else start(e, index, target.hasAttribute('data-resize'), props.plan.elements[index])
  } else start(e, -1, false, create(x, y))
}
function finish(e: PointerEvent) {
  if (tracing.value) return wall.finish(e)
  if (!drag.value || drag.value.pointer !== e.pointerId) return
  move(e)
  const { shape, index, lastValid } = drag.value
  const old = props.plan.elements[index]
  if (error.value && lastValid) Object.assign(shape, lastValid)
  if (error.value) notify(error.value, true)
  else if (
    !old ||
    old.x !== shape.x ||
    old.y !== shape.y ||
    old.width !== shape.width ||
    old.height !== shape.height
  )
    emit('place', index, { ...shape })
  else emit('select', index)
  cancel(e)
}
function complete() {
  if (placeOutline(polygon.value)) polygon.value = []
}
function placeOutline(points: Point[]) {
  const xs = points.map((p) => p[0]),
    ys = points.map((p) => p[1])
  const s = create(Math.min(...xs), Math.min(...ys))
  s.width = Math.max(...xs) - s.x
  s.height = Math.max(...ys) - s.y
  if (!s.width || !s.height) {
    notify(t('尺寸太小'), true)
    return false
  }
  s.points = points
    .map(([x, y]) =>
      [Math.round(((x - s.x) * 1000) / s.width), Math.round(((y - s.y) * 1000) / s.height)].join(
        ',',
      ),
    )
    .join(' ')
  const msg = geometryError(props.plan, s, -1)
  if (msg) {
    notify(msg, true)
    return false
  }
  emit('place', -1, s)
  return true
}
function inspect(s: Shape) {
  if (interactive(s)) active.value = s
}
</script>
<template>
  <div v-if="tracing" class="filters wall-actions">
    <button class="link" :disabled="corners.length < 3" @click="wall.complete">
      {{ t('闭合围墙') }}
    </button>
    <button :disabled="!corners.length" @click="wall.undo">{{ t('撤回顶点') }}</button>
    <button :disabled="!drawing" @click="wall.reset">{{ t('取消') }}</button>
  </div>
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
        : tracing
          ? t('按住描边，松开闭合；也可逐点点击，双击或回到起点闭合')
          : tool === 'POLYGON'
            ? t('依次点击顶点，再闭合轮廓')
            : tool === 'SELECT'
              ? t('拖动图形移动，拖动蓝点缩放')
              : tool === 'FURNITURE' && preset
                ? t('点击画布放置家具，或拖动自定大小')
                : t('在画布上拖动绘制')
    }}
  </p>
  <div class="plan" :class="{ edit: tool }">
    <svg
      :style="tool ? { cursor: drag ? 'grabbing' : tool === 'SELECT' ? 'default' : 'crosshair', userSelect: 'none' } : undefined"
      :id="preview ? grid + '-map' : 'map'"
      :viewBox="viewBox"
      preserveAspectRatio="xMidYMid meet"
      @pointerdown="down"
      :class="{ tracing }"
      :tabindex="tracing ? -1 : undefined"
      @pointermove="tracing ? wall.move($event) : move($event)"
      @pointerleave="wall.leave"
      @dblclick.prevent="tracing && corners.length >= 3 && wall.complete()"
      @pointerup="finish"
      @lostpointercapture="tracing ? wall.cancel($event) : cancel($event)"
      @pointercancel="tracing ? wall.cancel($event) : cancel($event)"
    >
      <defs>
        <pattern :id="grid" width="10" height="10" patternUnits="userSpaceOnUse">
          <circle cx="1" cy="1" r="1.4" fill="#8093b6" opacity=".45" />
        </pattern>
      </defs>
      <rect :width="plan.canvasWidth" :height="plan.canvasHeight" :fill="canvasFill(plan.backgroundColor)" />
      <image
        v-if="plan.backgroundImage"
        :href="plan.backgroundImage"
        :width="plan.canvasWidth"
        :height="plan.canvasHeight"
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
        :pointer-events="!tool && !interactive(shape) ? 'none' : undefined"
        :class="{ zone: interactive(shape) }"
        :opacity="drag?.index === i ? 0.35 : 1"
        :highlight="selected === i || active === shape || markers?.includes(i)"
        :handles="selected === i && tool === 'SELECT'"
        :tabindex="interactive(shape) ? 0 : undefined"
        :role="interactive(shape) ? 'button' : undefined"
        @click="inspect(shape)"
        @keydown.enter="inspect(shape)"
        @keydown.space.prevent="inspect(shape)"
      />
      <PlanShape
        v-if="drag"
        :shape="{ ...drag.shape, borderColor: error ? '#ea4459' : '#3867eb' }"
        opacity=".78"
        pointer-events="none"
      />
      <rect
        v-if="error && drag?.lastValid"
        :x="drag.lastValid.x"
        :y="drag.lastValid.y"
        :width="drag.lastValid.width"
        :height="drag.lastValid.height"
        fill="none"
        stroke="#3867eb"
        stroke-width="3"
        stroke-dasharray="8 5"
        pointer-events="none"
      />
      <g v-if="tracing && drawing" pointer-events="none">
        <polygon
          v-if="preview.length >= 3"
          :points="preview.join(' ')"
          fill="#147eaa12"
          stroke="#1684a8"
          stroke-width="2.5"
          stroke-dasharray="8 6"
        />
        <polyline
          :points="preview.join(' ')"
          stroke="#28516b"
          stroke-width="12"
          fill="none"
          stroke-linejoin="round"
          stroke-linecap="round"
        />
        <polyline
          :points="preview.join(' ')"
          stroke="#68c9e9"
          stroke-width="3"
          fill="none"
          stroke-linejoin="round"
        />
        <circle
          v-for="([x, y], i) in corners"
          :key="i"
          :cx="x"
          :cy="y"
          r="5"
          fill="white"
          stroke="#28516b"
          stroke-width="2"
        />
        <circle
          :cx="preview[0][0]"
          :cy="preview[0][1]"
          :r="closing ? 16 : 10"
          fill="#0aa58b"
          stroke="white"
          stroke-width="3"
        />
      </g>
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
      <g pointer-events="none" v-for="i in markers" :key="'pin-' + i">
        <g v-if="plan.elements[i]" :transform="'translate(' + (plan.elements[i].x + plan.elements[i].width / 2) + ' ' + (plan.elements[i].y + plan.elements[i].height / 2) + ')'">
          <circle r="19" fill="var(--blue)" opacity=".28" />
          <circle r="10" fill="var(--blue)" stroke="white" stroke-width="3" />
        </g>
      </g>
    </svg>
  </div>
  <RoomItemsDrawer v-if="location" :location="location" @close="active = undefined" />
</template>
<style scoped>
.tracing {
  cursor: crosshair;
  user-select: none;
}
.wall-actions button {
  padding: 5px 10px;
}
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
