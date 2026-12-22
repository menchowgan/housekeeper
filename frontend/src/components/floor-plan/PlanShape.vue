<script setup lang="ts">
import { computed } from 'vue'
import { types, type Shape } from '../../api/floorPlan'
import { vertices } from '../../composables/usePlanDrag'
import { rooms, roomTotal } from '../../stores/house'
import { t, quantity } from '../../i18n'
const props = defineProps<{ shape: Shape; highlight?: boolean; handles?: boolean }>()
const room = computed(() => rooms.value.findIndex((r) => r.id === props.shape.roomId))
const name = computed(
  () => rooms.value[room.value]?.name || props.shape.label || t(types[props.shape.elementType]),
)
const vertical = computed(
  () => props.shape.height > props.shape.width && props.shape.elementType !== 'ROOM',
)
const length = computed(() => (vertical.value ? props.shape.height : props.shape.width))
</script>
<template>
  <g :transform="`translate(${shape.x} ${shape.y})`">
    <g
      :stroke="highlight ? '#3867eb' : shape.borderColor"
      :stroke-width="highlight ? 5 : 2.5"
      :fill="shape.fillColor"
    >
      <polygon v-if="shape.points" :points="vertices(shape)" fill-rule="evenodd" />
      <rect
        v-else
        :width="shape.width"
        :height="shape.height"
        :rx="shape.elementType === 'FURNITURE' ? 12 : 2"
        :fill="shape.fillColor"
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
      v-if="!['DOOR', 'WINDOW', 'WALL'].includes(shape.elementType)"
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
        :y="room >= 0 ? -3 : 6"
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
      <text v-if="room >= 0" y="18" font-size="15" fill="#567198">
        {{ quantity(roomTotal(room)) }}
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
