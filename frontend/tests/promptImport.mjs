import assert from 'node:assert/strict'
import { createServer } from 'vite'

const server = await createServer({
  server: { middlewareMode: true, hmr: false, watch: null },
  optimizeDeps: { noDiscovery: true },
})
try {
  globalThis.document = { documentElement: { dataset: {} }, createElement: () => ({}) }
  const { importPrompts } = await server.ssrLoadModule('/src/components/promptFiles.ts')
  const group = {
    name: '行为',
    enabled: true,
    entries: [
      { title: '对话', text: '你好', enabled: true, task: 'chat', trigger: 'always', keywords: '' },
    ],
  }
  const preset = { name: '家庭管家', groups: [group] }
  const current = { ...preset, id: 'editing' }
  const book = { revision: 5, defaultId: 'base', presets: [{ ...preset, id: 'base' }, current] }
  const file = (data) =>
    new File([JSON.stringify({ format: 'housekeeper.prompts', version: 1, ...data })], 'test.json')
  const single = { presets: [preset], defaultIndex: 0 }
  for (const data of [
    single,
    { presets: [preset, { ...preset, name: '小拾' }], defaultIndex: 1 },
  ]) {
    const { next, selected } = await importPrompts(file(data), book, current, false)
    const reloaded = JSON.parse(JSON.stringify(next))
    assert.equal(reloaded.defaultId, selected)
    assert.equal(reloaded.presets[book.presets.length + data.defaultIndex].id, selected)
    assert.equal(reloaded.presets[2].groups[0].entries[0].text, '你好')
    assert.equal(reloaded.revision, book.revision)
  }
  for (const [data, append] of [
    [{ groups: [group] }, false],
    [single, true],
  ]) {
    const { next, selected } = await importPrompts(file(data), book, current, append)
    assert.equal(next.defaultId, 'base')
    assert.equal(selected, current.id)
    assert.equal(next.presets[1].groups.length, 2)
  }
  assert.equal(book.defaultId, 'base')
  assert.equal(book.presets.length, 2)
  assert.equal(current.groups.length, 1)
} finally {
  await server.close()
}
