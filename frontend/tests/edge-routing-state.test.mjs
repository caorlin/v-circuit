import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'
import test from 'node:test'
import ts from 'typescript'

// 使用项目已有 TypeScript 编译器加载纯状态逻辑，无需引入浏览器或额外测试依赖。
const source = await readFile(new URL('../src/utils/edge-routing-state.ts', import.meta.url), 'utf8')
const { outputText } = ts.transpileModule(source, {
  compilerOptions: { module: ts.ModuleKind.ESNext, target: ts.ScriptTarget.ES2022 },
})
const { releasePinnedRoute, releaseNodePinnedRoutes } = await import(
  `data:text/javascript;base64,${Buffer.from(outputText).toString('base64')}`
)

function edge(router = 'normal', vertices = [{ x: 100, y: 200 }]) {
  return {
    router: { name: router },
    vertices,
    changes: [],
    getRouter() { return this.router },
    getVertices() { return this.vertices },
    getSource() { return { cell: 'A', port: '01' } },
    getTarget() { return { cell: 'B', port: 'H1' } },
    setRouter(value) { this.router = value; this.changes.push('router') },
    setVertices(value) { this.vertices = value; this.changes.push('vertices') },
  }
}

test('first position change releases fixed points before the first drag finishes', () => {
  const main = edge()
  const sub = edge()
  const node = { id: 'A' }
  const graph = { getConnectedEdges: (current) => current === node ? [main, sub] : [] }
  const router = { name: 'manhattan', args: { startDirections: ['bottom'], endDirections: ['top'] } }
  const select = (source, target) => {
    assert.deepEqual(source, { cell: 'A', port: '01' })
    assert.deepEqual(target, { cell: 'B', port: 'H1' })
    return router
  }
  releaseNodePinnedRoutes(graph, node, select)
  for (const item of [main, sub]) {
    assert.deepEqual(item.router, router)
    assert.deepEqual(item.vertices, [])
    assert.deepEqual(item.changes, ['router', 'vertices'])
  }
  releaseNodePinnedRoutes(graph, node, select)
  assert.equal(main.changes.length, 2, 'subsequent frames must not keep resetting routing')
})

test('automatic routes and their manually edited vertices remain unchanged', () => {
  for (const name of ['orth', 'manhattan']) {
    const item = edge(name)
    assert.equal(releasePinnedRoute(item, { name: 'orth' }), false)
    assert.equal(item.vertices.length, 1)
    assert.deepEqual(item.changes, [])
  }
})

test('unrelated nodes and edges without fixed points are untouched', () => {
  const item = edge('normal', [])
  releaseNodePinnedRoutes({ getConnectedEdges: () => [item] }, { id: 'B' }, () => {
    assert.fail('no router recalculation is needed for an unpinned edge')
  })
  assert.deepEqual(item.changes, [])
  const unrelated = edge()
  releaseNodePinnedRoutes({ getConnectedEdges: () => [] }, { id: 'C' }, () => ({ name: 'orth' }))
  assert.deepEqual(unrelated.changes, [])
})
