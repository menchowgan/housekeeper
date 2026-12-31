import { ref, computed } from 'vue'
import { furnitureStyles } from '../components/floor-plan/furniture'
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
function minimum(s: Shape): Point {
  if (s.elementType === 'ROOM') return [90, 60]
  if (s.elementType === 'CORRIDOR') return [24, 24]
  return [6, 6]
}

function axis(start: number, end: number, min: number, limit: number): Point {
  const size = Math.max(min, Math.abs(end - start))
  const origin = end < start ? start - size : start
  return [Math.max(0, Math.min(limit - size, origin)), size]
}

export function geometryError(plan: Plan, s: Shape, index: number) {
  const { x, y, width: w, height: h } = s
  const [minW, minH] = minimum(s)
  if (w < minW || h < minH) return t('尺寸太小')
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
    lastValid?: Shape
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
    if (index < 0 && shape.furnitureStyle) move(e)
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
    const { canvasWidth, canvasHeight } = props.plan
    const [minW, minH] = minimum(shape)
    if (!old) {
      // Preserve click-to-place presets while giving thin drags a visible footprint.
      if (shape.furnitureStyle && Math.max(Math.abs(x - sx), Math.abs(y - sy)) <= 10) {
        const { width, height } = furnitureStyles[shape.furnitureStyle]
        shape.x = Math.max(0, Math.min(canvasWidth - width, Math.round(sx - width / 2)))
        shape.y = Math.max(0, Math.min(canvasHeight - height, Math.round(sy - height / 2)))
        shape.width = width
        shape.height = height
        return
      }
      if (x === sx && y === sy) {
        shape.width = shape.height = 0
        drag.value.lastValid = undefined
        return
      }
      const [left, width] = axis(sx, x, minW, canvasWidth)
      const [top, height] = axis(sy, y, minH, canvasHeight)
      Object.assign(shape, { x: left, y: top, width, height })
    } else if (resize) {
      // Use the delta so grabbing the side of a handle doesn't resize on click.
      shape.width = Math.min(canvasWidth - old.x, Math.max(minW, old.width + x - sx))
      shape.height = Math.min(canvasHeight - old.y, Math.max(minH, old.height + y - sy))
    } else {
      shape.x = Math.min(canvasWidth - old.width, Math.max(0, old.x + x - sx))
      shape.y = Math.min(canvasHeight - old.height, Math.max(0, old.y + y - sy))
    }
    if (!isSpace(shape) || shape.points) return
    // A slight overshoot should land flush against the neighbouring room.
    if (error.value) {
      const right = shape.x + shape.width,
        bottom = shape.y + shape.height
      const candidates: { distance: number; patch: Partial<Shape> }[] = []
      function offer(distance: number, patch: Partial<Shape>) {
        if (distance > 0 && distance <= 10) candidates.push({ distance, patch })
      }
      const moving = old && !resize
      for (const [i, other] of props.plan.elements.entries()) {
        if (i === index || !isSpace(other) || other.points) continue
        const dx = other.x + other.width - shape.x,
          dy = other.y + other.height - shape.y
        if (dx <= 0 || dy <= 0 || right <= other.x || bottom <= other.y) continue
        offer(right - other.x, moving ? { x: other.x - shape.width } : { width: other.x - shape.x })
        offer(
          bottom - other.y,
          moving ? { y: other.y - shape.height } : { height: other.y - shape.y },
        )
        if (!resize) {
          offer(dx, { x: shape.x + dx, width: moving ? shape.width : shape.width - dx })
          offer(dy, { y: shape.y + dy, height: moving ? shape.height : shape.height - dy })
        }
      }
      for (const { patch } of candidates.sort((a, b) => a.distance - b.distance)) {
        const next = { ...shape, ...patch }
        if (
          next.x < 0 ||
          next.y < 0 ||
          next.x + next.width > canvasWidth ||
          next.y + next.height > canvasHeight
        )
          continue
        if (!geometryError(props.plan, next, index)) {
          Object.assign(shape, patch)
          break
        }
      }
    }
    if (!error.value) drag.value.lastValid = { ...shape }
  }
  function cancel(e: PointerEvent) {
    if (drag.value?.pointer === e.pointerId) drag.value = undefined
  }
  return { drag, error, point, start, move, cancel }
}
