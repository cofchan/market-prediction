import { describe, expect, it, vi } from 'vitest'
import { listMarkets } from '../src/api'

describe('market API client', () => {
  it('accepts typed index metadata', async () => {
    const payload = [{ symbol: '^GSPC', name: 'S&P 500', exchangeTimezone: 'America/New_York' }]
    const request = vi.fn().mockResolvedValue(Response.json(payload))
    await expect(listMarkets(request)).resolves.toEqual(payload)
    expect(request).toHaveBeenCalledWith('/api/v1/markets', expect.anything())
  })

  it('rejects malformed or unavailable responses', async () => {
    await expect(listMarkets(vi.fn().mockResolvedValue(Response.json([{}])))).rejects.toThrow('Unexpected')
    await expect(listMarkets(vi.fn().mockResolvedValue(new Response(null, { status: 503 })))).rejects.toThrow('failed')
  })
})
