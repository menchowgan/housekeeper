import { t } from '../i18n'
import { ref, computed, type Ref } from 'vue'
import type { Box } from '../stores/house'
const width = 940,
  height = 580
const clamp = (v: number, max: number) => Math.max(0, Math.min(max, Math.round(v)))
function point(event: PointerEvent, svg: SVGSVGElement) {
  const p = new DOMPoint(event.clientX, event.clientY).matrixTransform(
    svg.getScreenCTM()!.inverse(),
  )
  return [clamp(p.x, width), clamp(p.y, height)]
}
export function usePlanDrag(boxes: Ref<(Box | null)[]>, roomCount: Ref<number>) {
  const drag = ref<{
    pointer: number
    start: number[]
    index: number
    original: Box | null
    box: Box
  }>()
  const error = computed(() => {
    if (!drag.value) return ''
    const {
      index,
      box: [x, y, w, h],
    } = drag.value
    const hall = index < 0 || index >= roomCount.value
    if (hall ? Math.min(w, h) < 24 || Math.max(w, h) < 48 : w < 96 || h < 64) return t('尺寸太小')
    const overlaps = boxes.value.some((box, i) => {
      if (!box || i === index) return false
      const [a, b, c, d] = box
      return x < a + c && a < x + w && y < b + d && b < y + h
    })
    return overlaps ? t('模块重叠') : ''
  })
  function start(event: PointerEvent, selected: number) {
    if (drag.value || event.button !== 0) return
    const svg = event.currentTarget as SVGSVGElement
    const id = (event.target as Element).closest('[data-id]')?.getAttribute('data-id')
    const index = id == null ? selected : Number(id)
    const original = id == null ? null : boxes.value[index]
    const [x, y] = point(event, svg)
    drag.value = {
      pointer: event.pointerId,
      start: [x, y],
      index,
      original,
      box: original ?? [x, y, 0, 0],
    }
    svg.setPointerCapture(event.pointerId)
  }
  function move(event: PointerEvent) {
    if (drag.value?.pointer !== event.pointerId) return
    const [x, y] = point(event, event.currentTarget as SVGSVGElement)
    const {
      start: [sx, sy],
      original,
    } = drag.value
    if (original) {
      const [a, b, w, h] = original
      drag.value.box = [clamp(a + x - sx, width - w), clamp(b + y - sy, height - h), w, h]
    } else drag.value.box = [Math.min(x, sx), Math.min(y, sy), Math.abs(x - sx), Math.abs(y - sy)]
  }
  function cancel(event: PointerEvent) {
    if (drag.value?.pointer === event.pointerId) drag.value = undefined
  }
  return {
    drag,
    error,
    start,
    move,
    cancel,
    editBounds: `-10 -10 ${width + 20} ${height + 20}`,
  }
}
