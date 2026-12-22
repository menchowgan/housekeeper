<script setup lang="ts">
defineProps<{ index: number }>()
</script>
<template>
  <g stroke="#576986" fill="#a3b6ce" stroke-opacity=".32" stroke-width="1.6">
    <g v-if="index === 0">
      <rect x="37" y="48" width="165" height="137" rx="12" fill="#ffffff68" />
      <rect x="14" y="30" width="44" height="165" rx="9" fill="#fff" />
      <rect x="23" y="40" width="35" height="46" rx="6" fill="currentColor" />
      <rect x="23" y="88" width="35" height="46" rx="6" fill="currentColor" />
      <rect x="23" y="136" width="35" height="46" rx="6" fill="currentColor" />
      <rect x="14" y="177" width="90" height="36" rx="6" fill="#fff" />
      <rect x="211" y="48" width="20" height="123" rx="4" fill="#fff" />
      <rect x="208" y="64" width="6" height="90" rx="4" fill="#fff" />
      <rect x="90" y="15" width="65" height="28" rx="14" fill="#fff" />
      <g transform="translate(212 216)" stroke="none">
        <circle r="18" fill="white" />
        <ellipse cy="-10" rx="6" ry="12" transform="rotate(0)" fill="#56ad88" />
        <ellipse cy="-10" rx="6" ry="12" transform="rotate(60)" fill="#83c6a0" />
        <ellipse cy="-10" rx="6" ry="12" transform="rotate(120)" fill="#56ad88" />
        <ellipse cy="-10" rx="6" ry="12" transform="rotate(180)" fill="#83c6a0" />
        <ellipse cy="-10" rx="6" ry="12" transform="rotate(240)" fill="#56ad88" />
        <ellipse cy="-10" rx="6" ry="12" transform="rotate(300)" fill="#83c6a0" />
      </g>
    </g>
    <g v-if="index === 1">
      <rect x="9" y="10" width="185" height="32" rx="4" fill="#fff" />
      <rect x="9" y="40" width="32" height="110" rx="4" fill="#fff" />
      <rect x="74" y="14" width="48" height="24" rx="4" fill="#fff" />
      <rect x="79" y="18" width="20" height="16" rx="4" fill="#fff" />
      <rect x="103" y="18" width="14" height="16" rx="4" fill="#fff" />
      <rect x="145" y="12" width="43" height="27" rx="4" fill="#fff" />
      <circle cx="156" cy="25" r="8" />
      <circle cx="177" cy="25" r="7" />
    </g>
    <g v-if="index === 2">
      <rect x="13" y="14" width="113" height="72" rx="4" fill="#fff" />
      <rect x="19" y="19" width="22" height="28" rx="4" fill="#fff" />
      <rect x="19" y="52" width="22" height="28" rx="4" fill="#fff" />
      <rect x="47" y="14" width="79" height="72" rx="4" fill="currentColor" />
      <rect x="47" y="14" width="10" height="72" rx="4" fill="#fff" />
      <rect x="161" y="10" width="35" height="142" rx="4" fill="#fff" />
      <rect x="165" y="14" width="27" height="61" rx="4" fill="#fff" />
      <rect x="165" y="80" width="27" height="68" rx="4" fill="#fff" />
      <g transform="translate(27 183)" stroke="none">
        <circle r="18" fill="white" />
        <ellipse cy="-10" rx="6" ry="12" transform="rotate(0)" fill="#56ad88" />
        <ellipse cy="-10" rx="6" ry="12" transform="rotate(60)" fill="#83c6a0" />
        <ellipse cy="-10" rx="6" ry="12" transform="rotate(120)" fill="#56ad88" />
        <ellipse cy="-10" rx="6" ry="12" transform="rotate(180)" fill="#83c6a0" />
        <ellipse cy="-10" rx="6" ry="12" transform="rotate(240)" fill="#56ad88" />
        <ellipse cy="-10" rx="6" ry="12" transform="rotate(300)" fill="#83c6a0" />
      </g>
    </g>
    <g v-if="index === 3">
      <rect x="13" y="14" width="113" height="72" rx="4" fill="#fff" />
      <rect x="19" y="19" width="22" height="28" rx="4" fill="#fff" />
      <rect x="19" y="52" width="22" height="28" rx="4" fill="#fff" />
      <rect x="47" y="14" width="79" height="72" rx="4" fill="currentColor" />
      <rect x="47" y="14" width="10" height="72" rx="4" fill="#fff" />
      <rect x="155" y="15" width="39" height="103" rx="4" fill="#fff" />
      <rect x="11" y="147" width="36" height="47" rx="4" fill="#fff" />
      <rect x="47" y="156" width="20" height="30" rx="4" fill="#fff" />
    </g>
    <g v-if="index === 4">
      <rect x="11" y="10" width="182" height="43" rx="20" fill="#fff" />
      <rect x="18" y="15" width="166" height="32" rx="15" fill="#fff" />
      <rect x="159" y="90" width="34" height="50" rx="4" fill="#fff" />
      <rect x="164" y="95" width="24" height="32" rx="12" fill="#fff" />
      <rect x="12" y="83" width="32" height="55" rx="16" fill="#fff" />
      <rect x="12" y="123" width="32" height="15" rx="4" fill="#fff" />
    </g>
    <g v-if="index === 5">
      <g transform="translate(35 34)" stroke="none">
        <circle r="18" fill="white" />
        <ellipse cy="-10" rx="6" ry="12" transform="rotate(0)" fill="#56ad88" />
        <ellipse cy="-10" rx="6" ry="12" transform="rotate(60)" fill="#83c6a0" />
        <ellipse cy="-10" rx="6" ry="12" transform="rotate(120)" fill="#56ad88" />
        <ellipse cy="-10" rx="6" ry="12" transform="rotate(180)" fill="#83c6a0" />
        <ellipse cy="-10" rx="6" ry="12" transform="rotate(240)" fill="#56ad88" />
        <ellipse cy="-10" rx="6" ry="12" transform="rotate(300)" fill="#83c6a0" />
      </g>
      <g transform="translate(54 85)" stroke="none">
        <circle r="18" fill="white" />
        <ellipse cy="-10" rx="6" ry="12" transform="rotate(0)" fill="#56ad88" />
        <ellipse cy="-10" rx="6" ry="12" transform="rotate(60)" fill="#83c6a0" />
        <ellipse cy="-10" rx="6" ry="12" transform="rotate(120)" fill="#56ad88" />
        <ellipse cy="-10" rx="6" ry="12" transform="rotate(180)" fill="#83c6a0" />
        <ellipse cy="-10" rx="6" ry="12" transform="rotate(240)" fill="#56ad88" />
        <ellipse cy="-10" rx="6" ry="12" transform="rotate(300)" fill="#83c6a0" />
      </g>
      <g transform="translate(205 75)" stroke="none">
        <circle r="18" fill="white" />
        <ellipse cy="-10" rx="6" ry="12" transform="rotate(0)" fill="#56ad88" />
        <ellipse cy="-10" rx="6" ry="12" transform="rotate(60)" fill="#83c6a0" />
        <ellipse cy="-10" rx="6" ry="12" transform="rotate(120)" fill="#56ad88" />
        <ellipse cy="-10" rx="6" ry="12" transform="rotate(180)" fill="#83c6a0" />
        <ellipse cy="-10" rx="6" ry="12" transform="rotate(240)" fill="#56ad88" />
        <ellipse cy="-10" rx="6" ry="12" transform="rotate(300)" fill="#83c6a0" />
      </g>
      <rect x="184" y="12" width="47" height="47" rx="4" fill="#fff" />
      <circle cx="207" cy="35" r="17" />
    </g>
  </g>
</template>
