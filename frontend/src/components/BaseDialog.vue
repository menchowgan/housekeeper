<script setup lang="ts">
import { ref, onMounted, onBeforeUnmount, nextTick, useId } from 'vue'
import { t } from '../i18n'
import AppIcon from './AppIcon.vue'
defineProps<{
  title: string
  alert?: boolean
  drawer?: boolean
  wide?: boolean
  fullWidth?: boolean
}>()
const emit = defineEmits<{ close: [] }>()
const id = useId()
const panel = ref<HTMLElement>()
const previous = document.activeElement as HTMLElement | null
let background: HTMLElement | null
function focusable() {
  return [
    ...panel.value!.querySelectorAll<HTMLElement>('button:enabled,input:enabled,[tabindex="0"]'),
  ].filter((el) => el.getClientRects().length)
}
function trap(event: KeyboardEvent) {
  const nodes = focusable()
  const first = nodes[0],
    last = nodes[nodes.length - 1]
  if (event.shiftKey ? document.activeElement === first : document.activeElement === last) {
    event.preventDefault()
    ;(event.shiftKey ? last : first)?.focus()
  }
}
onMounted(() => {
  const layers = document.querySelectorAll<HTMLElement>('.modal-layer')
  background = layers[layers.length - 2] ?? document.querySelector('#app')
  if (background) background.inert = true
  const target =
    panel.value!.querySelector<HTMLElement>(
      '[data-initial],button[role=combobox]:enabled,input:enabled:not([type=hidden])',
    ) ?? focusable()[0]
  target?.focus({ preventScroll: true })
})
onBeforeUnmount(() => {
  if (background) background.inert = false
  nextTick(() => {
    const target = previous?.isConnected
      ? previous
      : background?.querySelector<HTMLElement>('input:enabled,button:enabled')
    target?.focus({ preventScroll: true })
  })
})
</script>
<template>
  <Teleport to="body">
    <div
      class="modal-layer"
      :class="{ drawer }"
      @click.self="emit('close')"
      @keydown.esc.stop.prevent="emit('close')"
      @keydown.tab="trap"
    >
      <section
        ref="panel"
        class="modal-panel"
        :style="fullWidth ? { width: '100%' } : wide ? { width: 'min(760px, 100%)' } : undefined"
        :role="alert ? 'alertdialog' : 'dialog'"
        aria-modal="true"
        :aria-labelledby="id"
      >
        <div class="between">
          <h2 :id="id">{{ title }}</h2>
          <button type="button" class="icon-button" :aria-label="t('关闭')" @click="emit('close')">
            <AppIcon name="close" :size="18" />
          </button>
        </div>
        <slot />
      </section>
    </div>
  </Teleport>
</template>
