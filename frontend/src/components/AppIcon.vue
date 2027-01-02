<script setup lang="ts">
const paths = {
  speaker: 'M3 9h4l5-4v14l-5-4H3zM16 8a6 6 0 0 1 0 8M19 5a10 10 0 0 1 0 14',
  stop: 'M6 5h12q1 0 1 1v12q0 1-1 1H6q-1 0-1-1V6q0-1 1-1Z',
  copy: 'M8 10a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2h-9a2 2 0 0 1-2-2zM15 5a2 2 0 0 0-2-2H5a2 2 0 0 0-2 2v8a2 2 0 0 0 2 2',
  camera: 'M3 6h4l2-3h6l2 3h4v14H3zM16 13a4 4 0 1 1-8 0 4 4 0 1 1 8 0',
  more: 'M5 11a1 1 0 1 0 0 2 1 1 0 1 0 0-2M12 11a1 1 0 1 0 0 2 1 1 0 1 0 0-2M19 11a1 1 0 1 0 0 2 1 1 0 1 0 0-2',
  profile: 'M16 7a4 4 0 1 1-8 0 4 4 0 1 1 8 0ZM4 21v-2a6 6 0 0 1 6-6h4a6 6 0 0 1 6 6v2Z',
  logout: 'M10 4H4v16h6M9 12h12m-5-5 5 5-5 5',
  download: 'M12 3v12m-5-5 5 5 5-5M4 15v5h16v-5',
  lock: 'M5 10h14v11H5zM8 10V7a4 4 0 0 1 8 0v3M12 14v3',
  check: 'M4 12l5 5L20 6',
  warning: 'M12 8v5m0 3v.2M22 12a10 10 0 1 1-20 0 10 10 0 1 1 20 0',
  calendar: 'M3 6h18v15H3zM7 3v5M17 3v5M3 11h18M8 15h2M14 15h2',
  moon: 'M21 13A9 9 0 0 1 11 3a9 9 0 1 0 10 10Z',
  sun: 'M16 12a4 4 0 1 1-8 0 4 4 0 0 1 8 0M12 2v2m0 16v2M2 12h2m16 0h2M5 5l1.5 1.5m11 11L19 19M5 19l1.5-1.5m11-11L19 5',

  performance: 'M2 12h5l3-9 4 18 3-9h5',
  reload: 'M21 11a9 9 0 1 0-2 7M21 4v7h-7',
  processor: 'M5 5h14v14H5zM9 9h6v6H9zM9 2v3m6-3v3M9 19v3m6-3v3M2 9h3m-3 6h3M19 9h3m-3 6h3',
  memory: 'M3 5h18v12H3zM7 9v4m5-4v4m5-4v4M6 17v3m4-3v3m4-3v3m4-3v3',
  timer: 'M21 13a9 9 0 1 1-18 0 9 9 0 0 1 18 0M12 13l4-4M9 1h6',
  users:
    'M3 20v-2a5 5 0 0 1 5-5h4a5 5 0 0 1 5 5v2M14 7a4 4 0 1 1-8 0 4 4 0 1 1 8 0M17 4a4 4 0 0 1 0 7M21 20v-2a5 5 0 0 0-3-4',
  overview: 'M3 3h7v7H3zM14 3h7v7h-7zM3 14h7v7H3zM14 14h7v7h-7z',
  inventory: 'M3 7l9-5 9 5v10l-9 5-9-5zM3 7l9 5 9-5M12 12v10M7.5 4.5l9 5',
  rooms: 'M3 21V10l9-8 9 8v11H3M9 21v-8h6v8',
  expiry: 'M5 16V10a7 7 0 0 1 14 0v6l2 2H3zM10 21q2 2 4 0',
  plan: 'M3 3h18v18H3zM12 3v11M12 18v3M12 11h4M20 11h1',
  microphone: 'M9 6a3 3 0 0 1 6 0v6a3 3 0 0 1-6 0zM5 11v1a7 7 0 0 0 14 0v-1M12 19v3',
  send: 'M12 20V4m-7 7 7-7 7 7',
  assistant:
    'M7 18l-4 3V6a3 3 0 0 1 3-3h12a3 3 0 0 1 3 3v9a3 3 0 0 1-3 3H7ZM12 6l1.3 3.2L17 10.5l-3.7 1.3L12 15l-1.3-3.2L7 10.5l3.7-1.3Z',
  settings:
    'M4 6h5m4 0h7M4 17h10m4 0h2M9 6a2 2 0 1 0 4 0 2 2 0 1 0-4 0M14 17a2 2 0 1 0 4 0 2 2 0 1 0-4 0',
  search: 'M17 10A7 7 0 1 1 3 10a7 7 0 1 1 14 0M15 15l6 6',
  plus: 'M12 4v16M4 12h16',
  right: 'M9 6l6 6-6 6',
  down: 'M6 9l6 6 6-6',
  close: 'M5 5l14 14M5 19L19 5',
  edit: 'M4 16L17 3l4 4L8 20H4zM14 6l4 4',
}
withDefaults(defineProps<{ name: keyof typeof paths; size?: number }>(), {
  size: 20,
})
</script>
<template>
  <svg
    aria-hidden="true"
    :width="size"
    :height="size"
    viewBox="0 0 24 24"
    fill="none"
    stroke="currentColor"
    stroke-width="1.8"
    stroke-linecap="round"
    stroke-linejoin="round"
  >
    <path :d="paths[name]" />
  </svg>
</template>
