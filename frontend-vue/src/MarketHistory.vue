<script setup lang="ts">
import { computed, defineAsyncComponent, onBeforeUnmount, ref, watch } from 'vue'
import { listHistory, listSources, type DailyClose } from './api'
const HistoryChart = defineAsyncComponent(() => import('./HistoryChart.vue'))

const props = defineProps<{ symbol: string, timezone: string }>()
const sources = ref<string[]>([])
const source = ref('')
const closes = ref<DailyClose[]>([])
const loading = ref(false)
const error = ref(false)
const lastClose = computed(() => closes.value.at(-1))
const closeDate = computed(() => lastClose.value ? new Intl.DateTimeFormat('en-US', {
  timeZone: props.timezone, dateStyle: 'medium',
}).format(new Date(lastClose.value.observedAt)) : '')
let activeRequest: AbortController | undefined

async function load(refreshSources: boolean) {
  activeRequest?.abort()
  const request = new AbortController()
  activeRequest = request
  loading.value = true
  error.value = false
  closes.value = []
  if (refreshSources) {
    sources.value = []
    source.value = ''
  }
  try {
    if (refreshSources) {
      const options = await listSources(props.symbol, request.signal)
      if (request.signal.aborted) return
      sources.value = options
      source.value = options[0] ?? ''
    }
    if (source.value) {
      const data = await listHistory(props.symbol, source.value, request.signal)
      if (!request.signal.aborted) closes.value = data
    }
  } catch {
    if (!request.signal.aborted) error.value = true
  } finally {
    if (!request.signal.aborted) loading.value = false
  }
}

watch(() => props.symbol, () => { void load(true) }, { immediate: true })
onBeforeUnmount(() => activeRequest?.abort())
</script>

<template>
  <div class="history">
    <label v-if="sources.length">
      Data source
      <select v-model="source" @change="load(false)">
        <option v-for="name in sources" :key="name" :value="name">{{ name }}</option>
      </select>
    </label>
    <p v-if="loading" role="status">Loading historical closes…</p>
    <div v-else-if="error">
      <p role="alert">Historical closes could not be loaded.</p>
      <button type="button" @click="load(!sources.length)">Retry</button>
    </div>
    <div v-else-if="lastClose">
      <p>Latest stored close <strong>{{ lastClose.close.toLocaleString() }}</strong> on {{ closeDate }}</p>
      <HistoryChart :closes="closes" />
    </div>
    <p v-else role="status">No historical closes have been imported for this index.</p>
  </div>
</template>

<style scoped>
.history { min-height: 170px; padding: 20px 24px; }
.history label { width: fit-content; }
</style>
