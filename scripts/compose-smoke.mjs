import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'

const base = process.env.MARKET_SMOKE_BASE_URL ?? 'http://127.0.0.1:8081'
const route = '/api/v1/markets'
const statusRoute = '/api/v1/data/status'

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
const providers = await (await get(statusRoute)).json()
assert.equal(providers.length, 7)
assert.ok(providers.every(provider => ['DISABLED', 'UNAVAILABLE', 'ERROR', 'STALE', 'FRESH'].includes(provider.state)))
assert.match(await (await get('/forecast')).text(), /<title>Market Research<\/title>/)

const contract = JSON.parse(await readFile(new URL('../contracts/market-api.v1.json', import.meta.url), 'utf8'))
const liveSpec = await (await get('/v3/api-docs')).json()
assert.deepEqual(marketResponse(liveSpec), marketResponse(contract))
const statusOperation = liveSpec.paths[statusRoute].get
assert.equal(statusOperation.operationId, contract.paths[statusRoute].get.operationId)
const statusItem = statusOperation.responses['200'].content['application/json'].schema.items
const liveStatus = liveSpec.components.schemas[statusItem.$ref.split('/').at(-1)]
const contractStatus = contract.components.schemas.ProviderStatus
assert.deepEqual([...liveStatus.required].sort(), [...contractStatus.required].sort())
assert.deepEqual(Object.keys(liveStatus.properties).sort(), Object.keys(contractStatus.properties).sort())
assert.deepEqual(liveStatus.properties.state.enum, contractStatus.properties.state.enum)
console.log('Compose smoke passed for health, readiness, the market catalog, data status, SPA routing and OpenAPI.')
