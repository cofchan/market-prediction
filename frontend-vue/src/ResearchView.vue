<script setup lang="ts">
import { computed } from 'vue'
import MarketHistory from './MarketHistory.vue'
import DataStatus from './DataStatus.vue'
import { useCatalog } from './catalog'

defineProps<{ title: string, message: string }>()
const catalog = useCatalog()
const selection = computed(() => catalog.markets.find(market => market.symbol === catalog.symbol))
const horizons = [
  { sessions: 21, label: '1 month' },
  { sessions: 63, label: '3 months' },
  { sessions: 126, label: '6 months' },
  { sessions: 252, label: '12 months' },
]
</script>

<template>
  <section class="heading">
    <h1>{{ title }}</h1>
    <div class="controls">
      <label>Index
        <select v-model="catalog.symbol" :disabled="catalog.status !== 'ready' || !catalog.markets.length">
          <option v-if="!catalog.markets.length" value="">No index selected</option>
          <option v-for="market in catalog.markets" :key="market.symbol" :value="market.symbol">{{ market.name }}</option>
        </select>
      </label>
      <label>Forecast horizon
        <select v-model="catalog.horizon">
          <option v-for="horizon in horizons" :key="horizon.sessions" :value="horizon.sessions">
            {{ horizon.label }} · {{ horizon.sessions }} sessions
          </option>
        </select>
      </label>
    </div>
  </section>
  <p v-if="catalog.status === 'loading' || catalog.status === 'idle'" role="status">Loading market catalog…</p>
  <div v-else-if="catalog.status === 'error'" class="notice">
    <p role="alert">The market catalog is temporarily unavailable.</p>
    <button type="button" @click="catalog.load()">Retry</button>
  </div>
  <p v-else-if="!catalog.markets.length" role="status">No supported indices are available.</p>
  <section v-else-if="selection" class="panel" :aria-label="selection.name">
    <div class="panel-heading">
      <h2>{{ selection.name }}</h2>
      <span class="symbol">{{ selection.symbol }}</span>
    </div>
    <MarketHistory v-if="$route.path === '/'" :symbol="selection.symbol" :timezone="selection.exchangeTimezone" />
    <DataStatus v-else-if="$route.path === '/status'" :symbol="selection.symbol" />
    <div v-else class="panel-body">
      <p class="unavailable">Awaiting data</p>
      <p>{{ message }}</p>
    </div>
    <div class="panel-meta">Exchange timezone <strong>{{ selection.exchangeTimezone }}</strong></div>
  </section>
</template>
