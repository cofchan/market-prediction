import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'

const base = 'http://127.0.0.1:8081'
const route = '/api/v1/markets'

async function get(path) {
  const response = await fetch(base + path, { signal: AbortSignal.timeout(10_000) })
  assert.ok(response.ok, `${path} returned HTTP ${response.status}`)
  return response
}

function marketResponse(spec) {
  const operation = spec.paths[route].get
  const { schema } = operation.responses['200'].content['application/json']
  assert.equal(operation.operationId, 'listMarkets')
  assert.equal(schema.type, 'array')
  const market = spec.components.schemas[schema.items.$ref.split('/').at(-1)]
  return {
    required: [...market.required].sort(),
    fields: Object.fromEntries(Object.entries(market.properties).map(([name, definition]) => [name, definition.type])),
  }
}

if (process.argv.includes('--database-down')) {
  for (const [path, expected] of [['/health', 200], ['/ready', 503], [route, 503]]) {
    const response = await fetch(base + path, { signal: AbortSignal.timeout(15_000) })
    assert.equal(response.status, expected, path)
  }
  console.log('During a database outage liveness stays up and readiness and the catalog return HTTP 503.')
  process.exit(0)
}

assert.equal((await (await get('/health')).json()).status, 'UP')
assert.equal((await (await get('/ready')).json()).status, 'UP')
const markets = await (await get(route)).json()
assert.deepEqual(markets.map(market => market.symbol).sort(), ['^GSPC', '^NDX'])
assert.ok(markets.every(market => market.exchangeTimezone === 'America/New_York'))
assert.match(await (await get('/forecast')).text(), /<title>Market Research<\/title>/)

const contract = JSON.parse(await readFile(new URL('../contracts/market-api.v1.json', import.meta.url), 'utf8'))
assert.deepEqual(marketResponse(await (await get('/v3/api-docs')).json()), marketResponse(contract))
console.log('Compose smoke passed for health, readiness, the market catalog, SPA routing and OpenAPI.')
