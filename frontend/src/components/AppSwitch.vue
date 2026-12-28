<script setup lang="ts">
defineProps<{ label: string; disabled?: boolean }>()
const checked = defineModel<boolean>({ required: true })
</script>

<template>
  <button
    type="button"
    class="app-switch"
    role="switch"
    :aria-checked="checked"
    :disabled="disabled"
    @click="checked = !checked"
  >
    <span class="track" aria-hidden="true"></span>
    {{ label }}
  </button>
</template>

<style scoped>
.app-switch {
  min-height: 44px;
  padding: 6px 10px;
  border: 1px solid var(--outline);
  background: var(--surface);
  font-weight: 600;
  white-space: normal;
  text-align: left;
}
.track {
  flex: none;
  width: 44px;
  height: 24px;
  padding: 3px;
  border-radius: 99px;
  background: #78869e;
}
.track::before {
  content: '';
  display: block;
  width: 18px;
  height: 18px;
  border-radius: 50%;
  background: white;
  box-shadow: 0 1px 3px #0003;
}
.app-switch[aria-checked='true'] {
  background: var(--tint);
  border-color: var(--blue);
  color: var(--blue);
}
.app-switch[aria-checked='true'] .track {
  background: #295ace;
}
.app-switch[aria-checked='true'] .track::before {
  transform: translateX(20px);
}
@media (prefers-reduced-motion: no-preference) {
  .track::before {
    transition: transform 160ms ease;
  }
}
@media (max-width: 540px) {
  .app-switch {
    padding-inline: 6px;
    gap: 5px;
  }
}
</style>
