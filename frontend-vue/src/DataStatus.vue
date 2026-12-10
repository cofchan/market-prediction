<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { listDataStatus, type ProviderStatus } from './api'

const props = defineProps<{ symbol: string }>()
const entries = ref<ProviderStatus[]>([])
const state = ref<'loading' | 'ready' | 'error'>('loading')
let request: AbortController | undefined
const shown = computed(() => entries.value.filter(entry => entry.provider !== 'fred'
  || entry.series === (props.symbol === '^GSPC' ? 'SP500' : 'NASDAQ100')))
const labels: Record<ProviderStatus['state'], string> = {
  DISABLED: 'Disabled',
  UNAVAILABLE: 'Awaiting data',
  STALE: 'Stale',
  FRESH: 'Fresh',
  ERROR: 'Refresh failed',
}
const seriesNames: Record<string, string> = {
  SP500: 'S&P 500 close',
  NASDAQ100: 'Nasdaq 100 close',
  VIXCLS: 'VIX',
  DGS10: '10-year Treasury yield',
  DGS2: '2-year Treasury yield',
  CPIAUCSL: 'Consumer price index',
  UNRATE: 'Unemployment rate',
}

async function load() {
  request?.abort()
  const active = new AbortController()
  request = active
  state.value = 'loading'
  try {
    entries.value = await listDataStatus(active.signal)
    state.value = 'ready'
  } catch {
    if (!active.signal.aborted) state.value = 'error'
  }
}
onMounted(load)
onUnmounted(() => request?.abort())
</script>

<template>
  <div class="panel-body">
    <p v-if="state === 'loading'" role="status">Loading provider status…</p>
    <div v-else-if="state === 'error'">
      <p role="alert">Provider status is temporarily unavailable.</p>
      <button type="button" @click="load">Retry</button>
    </div>
    <p v-else-if="!shown.length" role="status">No provider status is available.</p>
    <ul v-else class="provider-status" aria-label="Online data providers">
      <li v-for="entry in shown" :key="entry.provider + entry.series">
        <strong>{{ seriesNames[entry.series] ?? entry.series }}</strong>
        <span>{{ entry.provider.toUpperCase() }} · {{ labels[entry.state] }}</span>
        <span v-if="entry.latestDate">Latest observation <time :datetime="entry.latestDate">{{ entry.latestDate }}</time></span>
        <span v-if="entry.lastSuccessAt">Last successful refresh <time :datetime="entry.lastSuccessAt">{{ new Date(entry.lastSuccessAt).toLocaleString() }}</time></span>
      </li>
    </ul>
    <p>Forecast models are awaiting validation.</p>
  </div>
</template>

<style scoped>
.provider-status { list-style: none; padding: 0; }
.provider-status li { display: grid; gap: .25rem; padding-block: .65rem; }
</style>
