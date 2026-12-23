<script setup lang="ts">
import type { FurnitureStyle } from './furniture'
defineProps<{ kind: FurnitureStyle; color: string }>()
</script>

<template>
  <g
    stroke="#394a54"
    stroke-opacity=".68"
    stroke-width="1.6"
    stroke-linejoin="round"
    stroke-linecap="round"
    :fill="color"
  >
    <g v-if="kind === 'SOFA'">
      <rect x="3" y="6" width="174" height="78" rx="15" fill="#314855" opacity=".2" stroke="none" />
      <rect x="3" y="2" width="174" height="78" rx="14" />
      <g v-for="x in [18, 66, 114]" :key="x">
        <rect :x="x" y="19" width="48" height="59" rx="7" />
        <rect
          :x="x + 2"
          y="22"
          width="44"
          height="50"
          rx="6"
          fill="white"
          opacity=".19"
          stroke="none"
        />
        <rect :x="x" y="5" width="48" height="21" rx="6" />
        <path :d="'M' + (x + 5) + ' 9h38'" stroke="white" opacity=".6" />
      </g>
      <rect v-for="x in [2, 162]" :key="x" :x="x" y="12" width="16" height="66" rx="6" />
      <rect
        x="23"
        y="19"
        width="26"
        height="26"
        rx="5"
        fill="#fff3d9"
        transform="rotate(-14 36 32)"
      />
      <rect
        x="132"
        y="19"
        width="26"
        height="26"
        rx="5"
        fill="#d68e70"
        transform="rotate(15 145 32)"
      />
      <path d="M137 24l15 15m-17-9 10 11" stroke="white" opacity=".55" />
    </g>
    <g v-else-if="kind === 'BED'">
      <rect x="3" y="2" width="148" height="181" rx="9" fill="#b99778" />
      <rect x="7" y="11" width="140" height="168" rx="9" fill="#fffaf1" />
      <g v-for="x in [14, 82]" :key="x">
        <rect :x="x" y="17" width="58" height="35" rx="8" fill="#fff" />
        <rect :x="x + 4" y="21" width="50" height="27" rx="5" fill="none" opacity=".22" />
      </g>
      <rect x="5" y="55" width="144" height="125" rx="8" />
      <path d="M15 70v100h124V70" fill="none" stroke="white" stroke-width="3" />
      <rect x="4" y="53" width="146" height="24" rx="5" fill="#eef4f6" />
      <path d="M7 132h140v30H7z" fill="#fcf0da" />
      <path
        v-for="x in 17"
        :key="x"
        :d="'M' + (x * 8 + 3) + ' 136v22'"
        stroke="#be916d"
        stroke-width="3"
        opacity=".6"
      />
    </g>
    <g v-else-if="kind === 'DINING'">
      <g v-for="x in [30, 94]" :key="x">
        <g v-for="y in [3, 105]" :key="y">
          <rect :x="x" :y="y" width="44" height="38" rx="10" fill="#98b6aa" />
          <rect :x="x" :y="y === 3 ? y : y + 30" width="44" height="8" rx="4" fill="#64877e" />
        </g>
      </g>
      <rect x="9" y="31" width="150" height="84" rx="18" />
      <rect x="14" y="36" width="140" height="74" rx="14" fill="none" stroke="#fff" opacity=".6" />
      <g v-for="x in [52, 116]" :key="x">
        <g v-for="y in [54, 92]" :key="y">
          <circle :cx="x" :cy="y" r="13" fill="#fffaf1" />
          <circle :cx="x" :cy="y" r="8" fill="none" opacity=".35" />
          <path :d="'M' + (x - 18) + ' ' + (y - 8) + 'v16m36 0v-16'" stroke-width="2.6" />
        </g>
      </g>
      <circle cx="84" cy="73" r="10" fill="#497963" />
      <circle cx="80" cy="70" r="5" fill="#aad19e" />
    </g>
    <g v-else-if="kind === 'DESK'">
      <rect x="3" y="2" width="138" height="65" rx="6" />
      <rect x="40" y="9" width="64" height="34" rx="4" fill="#455868" />
      <path d="M46 37V14h52" fill="none" stroke="#88b5c6" stroke-width="3" />
      <rect x="46" y="47" width="52" height="13" rx="3" fill="#f7fafb" />
      <path d="M51 52h42m-39 4h36" stroke-dasharray="2 3" />
      <rect x="108" y="45" width="9" height="14" rx="4" fill="#f7fafb" />
      <rect
        x="13"
        y="21"
        width="21"
        height="31"
        rx="2"
        fill="#fff5df"
        transform="rotate(-9 23 36)"
      />
      <circle cx="125" cy="20" r="9" fill="#659a82" />
      <rect x="49" y="59" width="46" height="37" rx="11" fill="#899fad" />
      <rect x="46" y="87" width="52" height="11" rx="5" fill="#516b7a" />
    </g>
    <g v-else-if="kind === 'CABINET'">
      <rect x="2" y="2" width="146" height="56" rx="4" />
      <g v-for="x in [6, 76]" :key="x">
        <rect :x="x" y="6" width="68" height="46" rx="2" fill="white" fill-opacity=".16" />
        <path
          :d="'M' + (x + 4) + ' 10l30 37 30-37'"
          fill="none"
          stroke-dasharray="4 4"
          opacity=".5"
        />
        <rect :x="x + 22" y="48" width="24" height="4" rx="2" fill="#725847" />
      </g>
    </g>
    <g v-else-if="kind === 'COFFEE'">
      <rect x="2" y="2" width="98" height="58" rx="27" />
      <rect x="7" y="7" width="88" height="48" rx="23" fill="none" stroke="white" opacity=".75" />
      <g transform="rotate(-12 38 30)">
        <rect x="24" y="19" width="26" height="29" rx="2" fill="#fff8e9" />
        <rect x="27" y="14" width="25" height="29" rx="2" fill="#638796" />
        <path d="M32 20h14m-14 4h10" stroke="white" />
      </g>
      <circle cx="72" cy="30" r="12" fill="#fff" />
      <circle cx="72" cy="30" r="7" fill="#936546" />
      <path d="M79 29q7 4 0 5" fill="none" />
    </g>
    <g v-else-if="kind === 'PLANT'">
      <circle cx="33" cy="33" r="21" fill="#e4a779" />
      <circle cx="33" cy="33" r="17" fill="#7e5846" />
      <g v-for="i in 8" :key="i" :transform="'rotate(' + i * 45 + ' 33 33)'">
        <path d="M33 35Q15 18 33 2Q51 18 33 35Z" />
        <path v-if="i % 2" d="M33 35Q15 18 33 2Q51 18 33 35Z" fill="#15452f" opacity=".25" />
        <path d="M33 32V10" stroke="#ddedbf" />
      </g>
      <circle cx="33" cy="33" r="7" fill="#b6cf88" />
    </g>
    <g v-else-if="kind === 'LAMP'">
      <circle cx="24" cy="24" r="22" />
      <g v-for="i in 12" :key="i" :transform="'rotate(' + i * 30 + ' 24 24)'">
        <path d="M24 5v10" stroke="#fff8ce" stroke-width="2" />
      </g>
      <circle cx="24" cy="24" r="10" fill="#fff5d9" />
      <circle cx="24" cy="24" r="4" fill="#b58745" />
    </g>
  </g>
</template>
