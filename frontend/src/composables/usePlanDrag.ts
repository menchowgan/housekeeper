import { ref, computed } from 'vue'
import { t } from '../i18n'
import type { Plan, Shape, Tool } from '../api/floorPlan'
export type Point = [number, number]
export interface EditorProps {
  plan: Plan
  tool?: Tool
  selected?: number
  snap?: boolean
}
export const isSpace = (s: Shape) => s.elementType === 'ROOM' || s.elementType === 'CORRIDOR'
export function vertices(s: Shape) {
  return s.points
    ?.split(' ')
    .map((p) => {
      const [x, y] = p.split(',').map(Number)
      return [(x * s.width) / 1000, (y * s.height) / 1000].join(',')
    })
    .join(' ')
}
export function geometryError(plan: Plan, s: Shape, index: number) {
  const { x, y, width: w, height: h } = s
  if (
    w < 6 ||
    h < 6 ||
    (s.elementType === 'ROOM' && (w < 90 || h < 60)) ||
    (s.elementType === 'CORRIDOR' && Math.min(w, h) < 24)
  )
    return t('尺寸太小')
  if (
    isSpace(s) &&
    !s.points &&
    plan.elements.some(
      (b, i) =>
        i !== index &&
        isSpace(b) &&
        !b.points &&
        x < b.x + b.width &&
        x + w > b.x &&
        y < b.y + b.height &&
        y + h > b.y,
    )
  )
    return t('模块重叠')
  return ''
}
export function usePlanDrag(props: EditorProps) {
  const drag = ref<{
    pointer: number
    start: Point
    index: number
    resize: boolean
    shape: Shape
  }>()
  const error = computed(() =>
    drag.value ? geometryError(props.plan, drag.value.shape, drag.value.index) : '',
  )
  function point(e: PointerEvent, grid = props.snap): Point {
    const p = new DOMPoint(e.clientX, e.clientY).matrixTransform(
      (e.currentTarget as SVGSVGElement).getScreenCTM()!.inverse(),
    )
    const step = grid ? 10 : 1
    const limit = (v: number, max: number) =>
      Math.min(max, Math.max(0, Math.round(v / step) * step))
    return [limit(p.x, props.plan.canvasWidth), limit(p.y, props.plan.canvasHeight)]
  }
  function start(e: PointerEvent, index: number, resize: boolean, shape: Shape) {
    drag.value = { pointer: e.pointerId, index, resize, start: point(e), shape: { ...shape } }
    ;(e.currentTarget as SVGSVGElement).setPointerCapture(e.pointerId)
  }
  function move(e: PointerEvent) {
    if (e.pointerId !== drag.value?.pointer) return
    const {
      index,
      start: [sx, sy],
      resize,
      shape,
    } = drag.value
    const [x, y] = point(e)
    const old = props.plan.elements[index]
    if (!old)
      Object.assign(shape, {
        x: Math.min(x, sx),
        y: Math.min(y, sy),
        width: Math.abs(x - sx),
        height: Math.abs(y - sy),
      })
    else if (resize) {
      shape.width = Math.max(1, x - old.x)
      shape.height = Math.max(1, y - old.y)
    } else {
      shape.x = Math.min(props.plan.canvasWidth - old.width, Math.max(0, old.x + x - sx))
      shape.y = Math.min(props.plan.canvasHeight - old.height, Math.max(0, old.y + y - sy))
    }
  }
  function cancel(e: PointerEvent) {
    if (drag.value?.pointer === e.pointerId) drag.value = undefined
  }
  return { drag, error, point, start, move, cancel }
}
