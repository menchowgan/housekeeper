import { computed, ref, shallowRef, watch } from 'vue'
import type { EditorProps, Point } from './usePlanDrag'
import { notify } from './feedback'
import { t } from '../i18n'

const distance = (a: Point, b: Point) => Math.hypot(a[0] - b[0], a[1] - b[1])
function deviation(p: Point, a: Point, b: Point) {
  const dx = b[0] - a[0],
    dy = b[1] - a[1]
  const ratio = ((p[0] - a[0]) * dx + (p[1] - a[1]) * dy) / (dx * dx + dy * dy || 1)
  const k = Math.min(1, Math.max(0, ratio))
  return distance(p, [a[0] + dx * k, a[1] + dy * k])
}

// Keep corners, discard pointer jitter. Use a stack so long strokes cannot overflow recursion.
function simplify(points: Point[], tolerance: number) {
  if (points.length < 3) return points.slice()
  const last = points.length - 1
  const keep = new Set([0, last])
  const stack = [[0, last]]
  while (stack.length && keep.size <= 102) {
    const [a, b] = stack.pop()!
    let best = tolerance,
      corner = -1
    for (let i = a + 1; i < b; i++) {
      const d = deviation(points[i], points[a], points[b])
      if (d > best) {
        best = d
        corner = i
      }
    }
    if (corner >= 0) {
      keep.add(corner)
      stack.push([a, corner], [corner, b])
    }
  }
  return [...keep].sort((a, b) => a - b).map((i) => points[i])
}

function wallCorners(path: Point[], tolerance: number) {
  const points = path.map((p) => [...p] as Point)
  if (points.length > 2 && distance(points[0], points.at(-1)!) <= tolerance * 2) points.pop()
  // Square up near-horizontal and near-vertical runs, including the closing edge.
  for (let i = 0; i < points.length; i++) {
    const a = points[i],
      b = points[(i + 1) % points.length]
    for (const axis of [0, 1]) {
      const delta = Math.abs(a[axis] - b[axis])
      if (delta <= tolerance * 1.6 && delta < distance(a, b) * 0.13) {
        if (i === points.length - 1) a[axis] = b[axis]
        else b[axis] = a[axis]
      }
    }
  }
  for (let i = points.length - 1; i >= 0 && points.length >= 3; i--) {
    const n = points.length
    if (deviation(points[i], points[(i + n - 1) % n], points[(i + 1) % n]) < 1) points.splice(i, 1)
  }
  return points
}

export function validWall(points: Point[]) {
  if (points.length < 3 || points.length > 100) return false
  const cross = (a: Point, b: Point, c: Point) =>
    (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0])
  const n = points.length
  for (let i = 0; i < n; i++) {
    const a = points[i],
      b = points[(i + 1) % n]
    if (distance(a, b) < 6 || cross(a, b, points[(i + 2) % n]) === 0) return false
    for (let j = i + 2; j < n; j++) {
      if (i === 0 && j === n - 1) continue
      const c = points[j],
        d = points[(j + 1) % n]
      if (
        [0, 1].some(
          (k) =>
            Math.max(a[k], b[k]) < Math.min(c[k], d[k]) ||
            Math.max(c[k], d[k]) < Math.min(a[k], b[k]),
        )
      )
        continue
      if (cross(a, b, c) * cross(a, b, d) <= 0 && cross(c, d, a) * cross(c, d, b) <= 0) return false
    }
  }
  return true
}

export function usePerimeter(
  props: EditorProps,
  point: (e: PointerEvent) => Point,
  place: (points: Point[]) => boolean,
) {
  const corners = ref<Point[]>([])
  const hover = ref<Point>()
  const stroke = shallowRef<Point[]>([])
  let pointer: number | undefined
  let tolerance = 8
  const samples = computed(() => simplify(stroke.value, tolerance).map(snap))
  const path = computed(() => [...corners.value, ...samples.value])
  const drawing = computed(() => path.value.length > 0)
  const preview = computed(() =>
    hover.value && !stroke.value.length ? [...corners.value, hover.value] : path.value,
  )
  const closing = computed(
    () =>
      !!hover.value &&
      corners.value.length >= 3 &&
      distance(hover.value, corners.value[0]) <= 2 * tolerance,
  )

  function cancelStroke() {
    stroke.value = []
    hover.value = undefined
    pointer = undefined
  }
  function reset() {
    cancelStroke()
    corners.value = []
  }
  watch(() => props.tool, reset)
  function snap(p: Point): Point {
    if (corners.value.length >= 3 && distance(p, corners.value[0]) <= 2 * tolerance)
      return corners.value[0]
    if (!props.snap) return p
    const grid = (v: number, limit: number) => Math.min(limit, Math.round(v / 10) * 10)
    const result: Point = [grid(p[0], props.plan.canvasWidth), grid(p[1], props.plan.canvasHeight)]
    const best = [tolerance, tolerance]
    function align(axis: number, value: number) {
      const d = Math.abs(p[axis] - value)
      if (d <= best[axis]) {
        result[axis] = value
        best[axis] = d
      }
    }
    for (const s of props.plan.elements) {
      if (!['ROOM', 'CORRIDOR', 'WALL'].includes(s.elementType)) continue
      if (
        p[0] < s.x - tolerance ||
        p[0] > s.x + s.width + tolerance ||
        p[1] < s.y - tolerance ||
        p[1] > s.y + s.height + tolerance
      )
        continue
      if (s.points) {
        for (const pair of s.points.split(' ')) {
          const [x, y] = pair.split(',').map(Number)
          align(0, s.x + Math.round((x * s.width) / 1000))
          align(1, s.y + Math.round((y * s.height) / 1000))
        }
      } else {
        align(0, s.x)
        align(0, s.x + s.width)
        align(1, s.y)
        align(1, s.y + s.height)
      }
    }
    const last = corners.value.at(-1)
    if (last) {
      align(0, last[0])
      align(1, last[1])
    }
    return result
  }
  function down(e: PointerEvent) {
    if (pointer !== undefined) return
    const svg = e.currentTarget as SVGSVGElement
    tolerance = Math.max(6, Math.min(20, 7 / (svg.getScreenCTM()?.a || 1)))
    const p = point(e)
    if (corners.value.length >= 3 && distance(snap(p), corners.value[0]) <= 2 * tolerance)
      return complete()
    pointer = e.pointerId
    stroke.value = [p]
    hover.value = undefined
    svg.setPointerCapture(e.pointerId)
  }
  function move(e: PointerEvent) {
    if (pointer === undefined) {
      hover.value = snap(point(e))
      return
    }
    if (pointer !== e.pointerId) return
    const p = point(e)
    if (distance(stroke.value.at(-1)!, p) < tolerance * 0.6) return
    stroke.value = [...stroke.value, p]
  }
  function finish(e: PointerEvent) {
    if (pointer !== e.pointerId) return
    move(e)
    const segment = samples.value
    const drag = segment.length > 2
    cancelStroke()
    for (const p of segment) {
      if (!corners.value.length || distance(p, corners.value.at(-1)!) > tolerance)
        corners.value.push(p)
    }
    const first = corners.value[0]
    if (
      corners.value.length >= 3 &&
      (drag ||
        (corners.value.length > 3 && distance(first, corners.value.at(-1)!) <= 2 * tolerance))
    )
      complete()
  }
  function complete() {
    if (pointer !== undefined) return false
    const points = wallCorners(corners.value, tolerance)
    if (!validWall(points)) {
      notify(t('围墙需至少三个拐角且不能交叉'), true)
      return false
    }
    if (!place(points)) return false
    reset()
    return true
  }
  function cancel(e: PointerEvent) {
    if (pointer === e.pointerId) cancelStroke()
  }
  function undo() {
    if (pointer !== undefined) cancelStroke()
    else corners.value.pop()
    hover.value = undefined
  }
  return {
    corners,
    drawing,
    preview,
    closing,
    down,
    move,
    finish,
    cancel,
    reset,
    complete,
    undo,
    leave: () => {
      hover.value = undefined
    },
  }
}
