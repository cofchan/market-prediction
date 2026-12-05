import { defineStore } from 'pinia'
import { listMarkets, type Market } from './api'

export const useCatalog = defineStore('catalog', {
  state: () => ({
    markets: [] as Market[],
    symbol: '',
    horizon: 21,
    status: 'idle' as 'idle' | 'loading' | 'ready' | 'error',
  }),
  actions: {
    async load() {
      if (this.status === 'loading') return
      this.status = 'loading'
      try {
        this.markets = await listMarkets()
        if (!this.markets.some(market => market.symbol === this.symbol)) {
          this.symbol = this.markets[0]?.symbol ?? ''
        }
        this.status = 'ready'
      } catch {
        this.status = 'error'
      }
    },
  },
})
