<script setup lang="ts">
import { computed, onMounted, watch, ref } from 'vue'
import { renderReply } from './markdown'

const props = defineProps<{ source: string; fadeMs?: number }>()
const html = computed(() => renderReply(props.source))
const body = ref<HTMLElement>()

// Formatting may change across chunks. Track visible characters instead of raw Markdown offsets.
let length = 0
let segments: { start: number; end: number; time: number }[] = []
function fadeNewText() {
  const root = body.value
  const duration = props.fadeMs
  if (
    !root ||
    !duration ||
    document.hidden ||
    matchMedia('(prefers-reduced-motion: reduce)').matches
  )
    return
  const now = performance.now()
  const size = root.textContent?.length ?? 0
  segments = segments.filter((s) => now - s.time < duration && s.start < size)
  if (size > length) segments.push({ start: length, end: size, time: now })
  length = size
  if (!segments.length) return
  const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT)
  let end = size
  // Only visit the newly painted tail, leaving earlier paragraphs alone.
  let node: Node | null = root
  while (node?.lastChild) node = node.lastChild
  if (!node) return
  walker.currentNode = node
  while (node && end > segments[0].start) {
    const previous = walker.previousNode()
    if (node.nodeType === Node.TEXT_NODE) {
      const text = node as Text
      const start = end - text.length
      for (const segment of segments.slice().reverse()) {
        if (segment.end <= start) break
        const from = Math.max(start, segment.start)
        const to = Math.min(end, segment.end)
        if (from >= to) continue
        const span = document.createElement('span')
        const piece = text.splitText(from - start)
        if (piece.length > to - from) piece.splitText(to - from)
        piece.replaceWith(span)
        span.append(piece)
        span.animate([{ opacity: 0.08 }, { opacity: 1 }], {
          duration,
          delay: segment.time - now,
          easing: 'ease-out',
        })
      }
      end = start
    }
    node = previous
  }
}
onMounted(fadeNewText)
watch(html, fadeNewText, { flush: 'post' })
</script>
<template>
  <div ref="body" class="markdown-reply" v-html="html"></div>
</template>
<style scoped>
.markdown-reply {
  max-width: min(100%, 48rem);
  width: fit-content;
  background: var(--tint);
  color: inherit;
  padding: 14px 18px;
  border-radius: 4px 16px 16px;
  line-height: 1.75;
  overflow-wrap: anywhere;
}
.markdown-reply :deep(:is(h1, h2, h3, h4, h5, h6)) {
  color: inherit;
  font-size: 1.05em;
  line-height: 1.45;
  margin: 1.1em 0 0.45em;
  font-weight: 700;
}
.markdown-reply :deep(h1) {
  font-size: 1.32em;
}
.markdown-reply :deep(h2) {
  font-size: 1.18em;
}
.markdown-reply :deep(:is(p, ul, ol, pre, blockquote, .table-scroll)) {
  margin: 0.7em 0;
}
.markdown-reply :deep(:is(ul, ol)) {
  padding-inline-start: 1.6em;
}
.markdown-reply :deep(li + li) {
  margin-top: 0.25em;
}
.markdown-reply :deep(li :is(ul, ol, p)) {
  margin: 0.2em 0;
}
.markdown-reply :deep(li::marker),
.markdown-reply :deep(a) {
  color: var(--blue);
}
.markdown-reply :deep(blockquote) {
  border-left: 3px solid var(--blue);
  padding: 4px 14px;
}
.markdown-reply :deep(hr) {
  border: 0;
  border-top: 1px solid var(--outline);
  margin: 1em 0;
}
.markdown-reply :deep(code) {
  font:
    0.92em/1.6 ui-monospace,
    monospace;
  background: var(--surface);
  padding: 2px 5px;
  border-radius: 5px;
}
.markdown-reply :deep(pre) {
  overflow: auto;
  padding: 14px;
  border-radius: 10px;
  color: #edf3ff;
  background: #162238;
  white-space: pre;
}
.markdown-reply :deep(pre code) {
  background: none;
  padding: 0;
}
.markdown-reply :deep(.table-scroll) {
  max-width: 100%;
  overflow-x: auto;
  border: 1px solid var(--outline);
  border-radius: 10px;
}
.markdown-reply :deep(table) {
  border-collapse: collapse;
  background: var(--surface);
  width: 100%;
  font-size: 0.95em;
}
.markdown-reply :deep(:is(th, td)) {
  padding: 8px 12px;
  text-align: left;
  border-bottom: 1px solid var(--line);
  min-width: 6em;
}
.markdown-reply :deep(th) {
  background: color-mix(in srgb, var(--blue) 9%, var(--surface));
}
.markdown-reply :deep(tbody tr:last-child td) {
  border-bottom: 0;
}
.markdown-reply :deep(> :first-child),
.markdown-reply :deep(blockquote > :first-child) {
  margin-top: 0;
}
.markdown-reply :deep(> :last-child),
.markdown-reply :deep(blockquote > :last-child) {
  margin-bottom: 0;
}
</style>
