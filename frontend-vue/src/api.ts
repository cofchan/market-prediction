import type { operations } from './api-schema'

export type Market = operations['listMarkets']['responses'][200]['content']['application/json'][number]

function isMarket(value: unknown): value is Market {
  if (typeof value !== 'object' || value === null) return false
  return 'symbol' in value && typeof value.symbol === 'string'
    && 'name' in value && typeof value.name === 'string'
    && 'exchangeTimezone' in value && typeof value.exchangeTimezone === 'string'
}

export async function listMarkets(request: typeof fetch = fetch): Promise<Market[]> {
  const response = await request('/api/v1/markets', {
    headers: { Accept: 'application/json' },
    signal: AbortSignal.timeout(5000),
  })
  if (!response.ok) throw new Error('Market catalog request failed')
  const markets: unknown = await response.json()
  if (!Array.isArray(markets) || !markets.every(isMarket)) {
    throw new Error('Unexpected market catalog response')
  }
  return markets
}

export type DailyClose = operations['listMarketHistory']['responses'][200]['content']['application/json'][number]

async function historyRequest(symbol: string, path: string, signal: AbortSignal): Promise<unknown> {
  const response = await fetch(`/api/v1/markets/${encodeURIComponent(symbol)}/${path}`, {
    headers: { Accept: 'application/json' },
    signal: AbortSignal.any([signal, AbortSignal.timeout(5000)]),
  })
  if (!response.ok) throw new Error('Market history request failed')
  return response.json()
}

export async function listSources(symbol: string, signal: AbortSignal): Promise<string[]> {
  const data = await historyRequest(symbol, 'sources', signal)
  if (!Array.isArray(data) || !data.every(item => typeof item === 'string')) {
    throw new Error('Unexpected market sources')
  }
  return data
}

export async function listHistory(symbol: string, source: string, signal: AbortSignal): Promise<DailyClose[]> {
  const query = new URLSearchParams({ source })
  const data = await historyRequest(symbol, `history?${query}`, signal)
  if (!Array.isArray(data) || !data.every(item =>
    item?.symbol === symbol && item?.source === source && typeof item.observedAt === 'string'
    && Number.isFinite(Date.parse(item.observedAt)) && Number.isFinite(item.close) && item.close > 0
    && typeof item.revision === 'string' && typeof item.availableAt === 'string'
  )) {
    throw new Error('Unexpected market history')
  }
  return data
}
