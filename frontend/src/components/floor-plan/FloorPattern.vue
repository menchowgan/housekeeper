<script setup lang="ts">
import { computed } from 'vue'
import type { FloorMaterial } from '../../api/floorPlan'
const props = defineProps<{ id: string; material: FloorMaterial; tint: string }>()
const tile = computed(
  () =>
    (
      ({
        TILE: [36, 36, '#e5e6e2'],
        OAK: [108, 36, '#e8c598'],
        WALNUT: [108, 36, '#ad7655'],
        PARQUET: [48, 48, '#d5a675'],
        TERRAZZO: [58, 48, '#eee6db'],
      }) as const
    )[props.material],
)
</script>
<template>
  <pattern :id="id" patternUnits="userSpaceOnUse" :width="tile[0]" :height="tile[1]" stroke="none">
    <rect width="120" height="60" :fill="tile[2]" />
    <g v-if="material === 'TILE'">
      <path d="M0 36V0H36" stroke="#a2a7a3" stroke-width="2" fill="none" />
      <path d="M2 35V2H35" stroke="#fff" fill="none" />
      <path d="M3 3H34L3 25Z" fill="#fff" opacity=".22" />
    </g>
    <g v-else-if="material === 'TERRAZZO'">
      <path fill="#ae8a77" d="M3 5l8 -2 -3 6Z M30 31l6 -4 3 5 -5 3Z M49 11l4 2 -4 3Z" />
      <path
        fill="#869893"
        d="M17 19l4 -4 4 7 -6 1Z M41 40l8 -4 -3 7Z M32 6l4 -3 1 5Z M5 32l3 -4 1 5Z"
      />
      <path fill="#fff" d="M11 40l6 -6 5 7Z M38 18l5 -6 3 9Z M3 17l6 2 -2 4Z M52 26l4 2 -3 4Z" />
      <path fill="#ccab78" d="M24 9l-4 -1 2 -5Z M26 41l4 4 -6 1Z M12 27l4 1 -2 3Z" />
    </g>
    <g v-else-if="material === 'PARQUET'">
      <g v-for="n in 4" :key="n" :transform="`rotate(${90 * n} 24 24)`">
        <rect width="24" height="24" :fill="n % 2 ? '#eac18e' : '#ce9965'" />
        <path d="M0 24V0H24M0 8H24M0 16H24" fill="none" stroke="#754324" opacity=".42" />
        <path d="M2 3Q8 5 22 3M6 12H21M1 20Q9 18 18 20" stroke="white" opacity=".38" fill="none" />
      </g>
    </g>
    <g v-else>
      <path d="M0 0H72V12H0ZM32 24H104V36H32Z" fill="#fff" opacity=".14" />
      <path d="M0 12H40V24H0ZM72 0H108V12H72Z" fill="#59270f" opacity=".09" />
      <path
        d="M0 0H108M0 12H108M0 24H108M72 0V12M40 12V24M32 24V36M104 24V36"
        stroke="#65391d"
        opacity=".52"
      />
      <path
        d="M0 4Q16 2 25 5T62 4M77 8Q91 5 108 6M5 20Q18 17 32 19M43 16Q61 18 72 16T107 18M37 32Q64 28 80 31T100 31"
        fill="none"
        stroke="#65391d"
        opacity=".22"
      />
      <path
        d="M0 1H108M0 13H108M0 25H108M4 8Q15 6 28 9M57 21Q72 18 90 21M1 29H25"
        fill="none"
        stroke="white"
        opacity=".28"
      />
    </g>
    <rect width="120" height="60" :fill="tint" opacity=".18" />
  </pattern>
</template>
