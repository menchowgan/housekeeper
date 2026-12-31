<script setup lang="ts">
import FurnitureSymbol from './FurnitureSymbol.vue'
import { furnitureStyles } from './furniture'
import { computed, useId } from 'vue'
import FloorPattern from './FloorPattern.vue'
import { finishes } from '../../api/floorPlan'
import { types, type Shape } from '../../api/floorPlan'
import { vertices } from '../../composables/usePlanDrag'
import { rooms, roomTotal, overview } from '../../stores/house'
import { t, quantity } from '../../i18n'
const props = defineProps<{ shape: Shape; highlight?: boolean; handles?: boolean }>()
const patternId = useId()
const finish = computed(() => {
  const m = props.shape.floorMaterial
  return props.shape.elementType === 'ROOM' && m && Object.hasOwn(finishes, m) ? m : null
})
const room = computed(() => rooms.value.findIndex((r) => r.id === props.shape.roomId))
const count = computed(() => {
  const s = props.shape
  if (room.value >= 0) return roomTotal(room.value)
  if (
    s.furnitureId &&
    s.label?.trim() &&
    Math.min(s.width, s.height) >= 56 &&
    Math.max(s.width, s.height) >= 72
  )
    return overview.value.furniture[s.furnitureId] ?? 0
  return null
})
const name = computed(
  () => rooms.value[room.value]?.name || props.shape.label || t(types[props.shape.elementType]),
)
const preset = computed(
  () => props.shape.furnitureStyle && furnitureStyles[props.shape.furnitureStyle],
)
const symbolTransform = computed(() => {
  const p = preset.value
  if (!p) return ''
  const { width, height, quarterTurns } = props.shape
  const turns = quarterTurns ?? 0
  const sx = (turns % 2 ? height : width) / p.width
  const sy = (turns % 2 ? width : height) / p.height
  return (
    'translate(' +
    width / 2 +
    ' ' +
    height / 2 +
    ') rotate(' +
    turns * 90 +
    ') scale(' +
    sx +
    ' ' +
    sy +
    ') translate(' +
    -p.width / 2 +
    ' ' +
    -p.height / 2 +
    ')'
  )
})
const caption = computed(() => {
  if (!preset.value || props.shape.width < 46 || props.shape.height < 34) return ''
  const label = name.value === t(preset.value.name) ? '' : name.value
  return [label, count.value ? quantity(count.value) : ''].filter(Boolean).join(' · ')
})
const badgeWidth = computed(() => Math.min(props.shape.width - 4, caption.value.length * 14 + 16))
const vertical = computed(
  () => props.shape.height > props.shape.width && props.shape.elementType !== 'ROOM',
)
const length = computed(() => (vertical.value ? props.shape.height : props.shape.width))
</script>
<template>
  <g :transform="`translate(${shape.x} ${shape.y})`">
    <g
      v-if="shape.elementType === 'WALL' && shape.points"
      fill="none"
      stroke-linejoin="miter"
      stroke-miterlimit="3"
      pointer-events="stroke"
    >
      <polygon
        v-if="highlight"
        :points="vertices(shape)"
        stroke="#3867eb"
        stroke-width="20"
        opacity=".48"
      />
      <polygon :points="vertices(shape)" :stroke="shape.borderColor" stroke-width="14" />
      <polygon :points="vertices(shape)" :stroke="shape.fillColor" stroke-width="10" />
      <polygon :points="vertices(shape)" stroke="white" stroke-width="2" opacity=".22" />
    </g>
    <g v-else-if="shape.furnitureStyle && preset">
      <title>{{ name }}{{ count != null ? ' · ' + quantity(count) : '' }}</title>
      <rect :width="shape.width" :height="shape.height" fill="transparent" />
      <g :transform="symbolTransform">
        <FurnitureSymbol :kind="shape.furnitureStyle" :color="shape.fillColor" />
      </g>
      <g
        v-if="caption"
        :transform="'translate(' + shape.width / 2 + ' ' + (shape.height - 12) + ')'"
        pointer-events="none"
      >
        <rect
          :x="-badgeWidth / 2"
          y="-10"
          :width="badgeWidth"
          height="20"
          rx="8"
          fill="#ffffffed"
        />
        <text
          y="5"
          text-anchor="middle"
          fill="#243755"
          font-weight="600"
          font-size="14"
          :textLength="caption.length * 14 > badgeWidth - 8 ? badgeWidth - 8 : undefined"
          lengthAdjust="spacingAndGlyphs"
        >
          {{ caption }}
        </text>
      </g>
      <rect
        v-if="highlight"
        :width="shape.width"
        :height="shape.height"
        rx="6"
        stroke="#3867eb"
        stroke-width="3"
        fill="none"
        stroke-dasharray="8 4"
      />
    </g>
    <g
      v-else
      :stroke="highlight ? '#3867eb' : shape.borderColor"
      :stroke-width="highlight ? 5 : 2.5"
      :fill="finish ? 'url(#' + patternId + ')' : shape.fillColor"
    >
      <defs v-if="finish">
        <FloorPattern :id="patternId" :material="finish" :tint="shape.fillColor" />
      </defs>
      <polygon v-if="shape.points" :points="vertices(shape)" fill-rule="evenodd" />
      <rect
        v-else
        :width="shape.width"
        :height="shape.height"
        :rx="shape.elementType === 'FURNITURE' ? 12 : 2"
      />
      <path
        v-if="shape.elementType === 'DOOR'"
        :d="`M0 0 V${shape.height} A${shape.width} ${shape.height} 0 0 0 ${shape.width} 0 Z`"
        fill="white"
      />
      <path
        v-if="shape.elementType === 'WINDOW'"
        :d="
          vertical
            ? `M${shape.width / 2} 0v${shape.height}`
            : `M0 ${shape.height / 2}h${shape.width}`
        "
      />
      <rect
        v-if="shape.elementType === 'FURNITURE'"
        x="5"
        y="5"
        :width="Math.max(1, shape.width - 10)"
        :height="Math.max(1, shape.height - 10)"
        rx="8"
      />
    </g>
    <g
      v-if="!preset && !['DOOR', 'WINDOW', 'WALL'].includes(shape.elementType)"
      pointer-events="none"
      :transform="`translate(${shape.width / 2} ${shape.height / 2}) rotate(${vertical ? -90 : 0})`"
      text-anchor="middle"
      fill="#243755"
    >
      <rect
        v-if="shape.elementType === 'ROOM'"
        :x="-Math.min(80, shape.width / 2 - 3)"
        y="-28"
        :width="Math.min(160, shape.width - 6)"
        height="56"
        rx="12"
        fill="#ffffffea"
      />
      <text
        :y="count != null ? -3 : 6"
        :font-size="Math.min(18, shape.height * 0.65)"
        font-weight="600"
        :textLength="
          name.length * 18 > Math.min(150, length - 12)
            ? Math.max(5, Math.min(150, length - 12))
            : undefined
        "
        lengthAdjust="spacingAndGlyphs"
      >
        {{ name }}
      </text>
      <text v-if="count != null" y="18" font-size="15" fill="#567198">
        {{ quantity(count) }}
      </text>
    </g>
    <circle
      v-if="handles"
      :cx="shape.width"
      :cy="shape.height"
      r="11"
      stroke="white"
      stroke-width="3"
      fill="#3867eb"
      data-resize
      style="cursor: nwse-resize"
    />
  </g>
</template>
