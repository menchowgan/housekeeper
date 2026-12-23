import { createServer } from 'vite'
import assert from 'node:assert/strict'
const server = await createServer({
  server: { middlewareMode: true, hmr: false, watch: null },
  optimizeDeps: { noDiscovery: true },
})
try {
  globalThis.document = {
    documentElement: { dataset: {} },
    createElement() {
      return {}
    },
  }
  globalThis.window = { setTimeout }
  const { usePerimeter, validWall } = await server.ssrLoadModule('/src/composables/usePerimeter.ts')
  const target = { getScreenCTM: () => ({ a: 1 }), setPointerCapture() {} }
  const e = (pt) => ({ pointerId: 7, currentTarget: target, pt })
  let shapes = []
  const props = {
    tool: 'PERIMETER',
    plan: {
      canvasWidth: 1200,
      canvasHeight: 800,
      elements: [{ x: 100, y: 100, width: 400, height: 300, elementType: 'ROOM' }],
    },
    snap: true,
  }
  const wall = usePerimeter(
    props,
    (evt) => evt.pt,
    (points) => {
      shapes.push(points)
      return true
    },
  )
  function drag(pts) {
    wall.down(e(pts[0]))
    pts.slice(1).forEach((p) => wall.move(e(p)))
    wall.finish(e(pts.at(-1)))
  }
  function click(p) {
    wall.down(e(p))
    wall.finish(e(p))
  }
  const rect = [
    [100, 100],
    [500, 100],
    [500, 400],
    [100, 400],
  ]
  drag([
    [104, 99],
    [300, 103],
    [500, 104],
    [497, 230],
    [501, 400],
    [98, 401],
    [101, 106],
  ])
  assert.deepEqual(shapes.pop(), rect)
  rect.forEach(click)
  assert.equal(shapes.length, 0)
  click([100, 100])
  assert.deepEqual(shapes.pop(), rect)
  const L = [
    [100, 100],
    [500, 100],
    [500, 250],
    [250, 250],
    [250, 400],
    [100, 400],
  ]
  drag(L)
  assert.deepEqual(shapes.pop(), L)
  click(rect[0])
  click(rect[1])
  wall.undo()
  assert.equal(wall.corners.value.length, 1)
  wall.reset()
  assert(!validWall([rect[0], rect[2], rect[3], rect[1]]))
  assert(!wall.drawing.value)
  for (let i = 0; i < 4; i++) drag([rect[i], rect[(i + 1) % 4]])
  assert.deepEqual(shapes.pop(), rect)
  const diagonal = [
    [100, 100],
    [350, 200],
    [350, 400],
    [100, 400],
  ]
  drag(diagonal)
  assert.deepEqual(shapes.pop(), diagonal)
  console.log('segment drawing and diagonal OK')
  console.log('closed stroke, edge snap, click closure, L, undo, crossing OK')
} finally {
  await server.close()
}
