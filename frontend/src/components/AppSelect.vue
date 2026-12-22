<script setup lang="ts" generic="T extends string | number | null">
import { ref, computed, nextTick, onUnmounted, useId } from 'vue'
import AppIcon from './AppIcon.vue'
const props = defineProps<{ label: string; options: { value: T; label: string }[] }>()
const model = defineModel<T>({ required: true })
const id = useId(),
  open = ref(false),
  active = ref(0)
const trigger = ref<HTMLButtonElement>(),
  menu = ref<HTMLElement>()
const index = computed(() => props.options.findIndex((o) => o.value === model.value))
const position = ref({})
function place() {
  const r = trigger.value!.getBoundingClientRect()
  const space = innerHeight - r.bottom
  const above = space < 220 && r.top > space
  const width = Math.min(innerWidth - 24, Math.max(165, r.width))
  position.value = {
    width: width + 'px',
    left: Math.max(12, Math.min(r.left, innerWidth - width - 12)) + 'px',
    maxHeight: Math.min(270, (above ? r.top : space) - 16) + 'px',
    ...(above ? { bottom: innerHeight - r.top + 6 + 'px' } : { top: r.bottom + 6 + 'px' }),
  }
}
function outside(e: Event) {
  if (
    e.target instanceof Node &&
    !trigger.value?.contains(e.target) &&
    !menu.value?.contains(e.target)
  )
    close()
}
function close() {
  open.value = false
  document.removeEventListener('pointerdown', outside, true)
  window.removeEventListener('resize', place)
  window.removeEventListener('scroll', place, true)
}
onUnmounted(close)
function highlight(i: number) {
  active.value = i
  nextTick(() => menu.value?.children[i]?.scrollIntoView({ block: 'nearest' }))
}
function show() {
  trigger.value?.focus()
  place()
  open.value = true
  highlight(Math.max(index.value, 0))
  document.addEventListener('pointerdown', outside, true)
  window.addEventListener('resize', place)
  window.addEventListener('scroll', place, true)
}
function choose(i: number) {
  const option = props.options[i]
  if (option) model.value = option.value
  close()
  trigger.value?.focus()
}
function key(e: KeyboardEvent) {
  if (e.key === 'Tab') {
    close()
    return
  }
  if (e.key === 'Escape' && !open.value) return
  if (!['ArrowDown', 'ArrowUp', 'Home', 'End', 'Enter', ' ', 'Escape'].includes(e.key)) return
  e.preventDefault()
  e.stopPropagation()
  if (e.key === 'Escape') return close()
  if (!open.value) return show()
  const n = props.options.length
  if (e.key === 'Enter' || e.key === ' ') return choose(active.value)
  highlight(
    e.key === 'Home'
      ? 0
      : e.key === 'End'
        ? n - 1
        : (active.value + (e.key === 'ArrowUp' ? -1 : 1) + n) % n,
  )
}
</script>
<template>
  <div class="picker">
    <button
      type="button"
      ref="trigger"
      class="control"
      role="combobox"
      :aria-label="label"
      :aria-expanded="open"
      :aria-controls="open ? id : undefined"
      :aria-activedescendant="open ? id + '-' + active : undefined"
      aria-haspopup="listbox"
      @keydown="key"
      @click="open ? close() : show()"
    >
      <span>{{ options[index]?.label ?? label }}</span>
      <AppIcon name="down" :size="16" />
    </button>
    <div
      v-if="open"
      ref="menu"
      :id="id"
      class="option-list"
      role="listbox"
      :aria-label="label"
      :style="position"
    >
      <div
        v-for="(o, i) in options"
        :key="i"
        :id="id + '-' + i"
        role="option"
        :aria-selected="index === i"
        :class="{ highlight: active === i }"
        @pointermove="active = i"
        @mousedown.prevent
        @click.stop="choose(i)"
      >
        {{ o.label }}
        <AppIcon v-if="index === i" name="check" :size="16" />
      </div>
    </div>
  </div>
</template>
