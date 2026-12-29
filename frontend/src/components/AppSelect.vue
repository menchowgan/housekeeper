<script setup lang="ts" generic="T extends string | number | null">
import { ref, computed, nextTick, onUnmounted, onDeactivated, watch, useId } from 'vue'
import AppIcon from './AppIcon.vue'
const props = defineProps<{
  label: string
  disabled?: boolean
  placeholder?: string
  required?: boolean
  inputType?: 'text' | 'url'
  maxlength?: number
  options: readonly { value: T; label: string }[]
}>()
const model = defineModel<T>({ required: true })
const id = useId(),
  open = ref(false),
  active = ref(0)
const trigger = ref<HTMLButtonElement | HTMLInputElement>(),
  menu = ref<HTMLElement>()
const portal = ref<HTMLElement>()
const search = ref('')
const visible = computed(() =>
  search.value
    ? props.options.filter((o) => o.label.toLowerCase().includes(search.value))
    : props.options,
)
const index = computed(() => visible.value.findIndex((o) => o.value === model.value))
const position = ref({})
function place() {
  if (!trigger.value?.getClientRects().length) return close()
  const r = trigger.value.getBoundingClientRect()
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
    !trigger.value?.parentElement?.contains(e.target) &&
    !menu.value?.contains(e.target)
  )
    close()
}
function close() {
  open.value = false
  search.value = ''
  document.removeEventListener('pointerdown', outside, true)
  document.removeEventListener('focusin', outside, true)
  window.removeEventListener('resize', place)
  window.removeEventListener('scroll', place, true)
}
onUnmounted(close)
onDeactivated(close)
watch(
  () => props.disabled,
  (disabled) => {
    if (disabled) close()
  },
)
watch(visible, (options) => {
  if (open.value && !options.length) close()
})
function highlight(i: number) {
  active.value = i
  nextTick(() => menu.value?.children[i]?.scrollIntoView({ block: 'nearest' }))
}
function show(typing = false) {
  if (!trigger.value || trigger.value.matches(':disabled')) return
  if (!typing) search.value = ''
  if (!visible.value.length) return close()
  portal.value = trigger.value.closest<HTMLElement>('.modal-layer') ?? document.body
  trigger.value.focus()
  place()
  open.value = true
  highlight(typing ? -1 : Math.max(index.value, 0))
  document.addEventListener('pointerdown', outside, true)
  document.addEventListener('focusin', outside, true)
  window.addEventListener('resize', place)
  window.addEventListener('scroll', place, true)
}
function choose(i: number) {
  const option = visible.value[i]
  close()
  if (!trigger.value || trigger.value.matches(':disabled')) return
  trigger.value.focus({ preventScroll: true })
  if (option && option.value !== model.value) model.value = option.value
}
function typeText(event: Event) {
  if ((event as InputEvent).isComposing) return
  const input = event.target as HTMLInputElement
  model.value = input.value.trim() as T
  search.value = input.value.trim().toLowerCase()
  show(true)
}
function key(e: KeyboardEvent) {
  if (e.isComposing) return
  if (
    props.inputType &&
    (['Home', 'End', ' '].includes(e.key) ||
      (e.key === 'Enter' && (!open.value || active.value < 0)))
  )
    return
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
  const n = visible.value.length
  if (active.value < 0) return highlight(e.key === 'ArrowUp' || e.key === 'End' ? n - 1 : 0)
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
  <div class="picker" :class="{ editable: inputType }">
    <template v-if="inputType">
      <input
        ref="trigger"
        class="control"
        :type="inputType"
        autocomplete="off"
        :maxlength="maxlength"
        :value="model"
        :required="required"
        :disabled="disabled"
        role="combobox"
        :aria-label="label"
        :aria-expanded="open"
        aria-autocomplete="list"
        :aria-controls="open ? id : undefined"
        :aria-activedescendant="open && active >= 0 ? id + '-' + active : undefined"
        @input="typeText"
        @compositionend="typeText"
        @keydown="key"
        @click="show()"
      />
      <span
        v-if="options.length"
        class="caret"
        aria-hidden="true"
        @mousedown.prevent
        @click.stop.prevent="open ? close() : show()"
      >
        <AppIcon name="down" :size="16" />
      </span>
    </template>
    <button
      v-else
      :disabled="disabled"
      :aria-required="required"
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
      <span>{{ options[index]?.label ?? placeholder ?? label }}</span>
      <AppIcon name="down" :size="16" />
    </button>
    <Teleport v-if="open && portal" :to="portal">
      <div
        ref="menu"
        :id="id"
        class="option-list"
        role="listbox"
        :aria-label="label"
        :style="position"
      >
        <div
          v-for="(o, i) in visible"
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
    </Teleport>
  </div>
</template>
<style scoped>
.editable {
  position: relative;
}
.editable input.control {
  padding-right: 32px;
  background: var(--control-bg);
  color: inherit;
  font: inherit;
}
.caret {
  position: absolute;
  right: 0;
  top: 0;
  bottom: 0;
  width: 34px;
  display: grid;
  place-items: center;
  cursor: pointer;
  color: var(--muted);
}
.option-list {
  text-align: left;
  font-size: 14px;
  font-weight: 400;
  white-space: normal;
}
.option-list :deep(svg) {
  flex: none;
}
</style>
