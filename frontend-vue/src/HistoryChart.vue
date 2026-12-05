<script setup lang="ts">
import { onMounted, onUnmounted, ref, watch } from 'vue'
import { init, use, type EChartsType } from 'echarts/core'
import { LineChart } from 'echarts/charts'
import { GridComponent, TooltipComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'
import type { DailyClose } from './api'

use([LineChart, GridComponent, TooltipComponent, CanvasRenderer])

const props = defineProps<{ closes: DailyClose[] }>()
const container = ref<HTMLElement>()
let chart: EChartsType | undefined
let observer: ResizeObserver | undefined

function render() {
  chart?.setOption({
    animation: false,
    grid: { left: 10, right: 20, top: 15, bottom: 10, outerBoundsMode: 'auto' },
    xAxis: { type: 'time' },
    yAxis: { type: 'value', scale: true },
    tooltip: { trigger: 'axis' },
    series: [{
      type: 'line',
      encode: { x: 0, y: 1 },
      showSymbol: props.closes.length === 1,
      data: props.closes.map(close => [Date.parse(close.observedAt), close.close]),
    }],
    useUTC: true,
  })
}

onMounted(() => {
  if (!container.value) return
  chart = init(container.value)
  observer = new ResizeObserver(() => chart?.resize())
  observer.observe(container.value)
  render()
})
watch(() => props.closes, render)
onUnmounted(() => {
  observer?.disconnect()
  chart?.dispose()
})
</script>

<template>
  <div ref="container" class="history-chart" aria-label="Historical index closes" role="img" />
</template>

<style scoped>
.history-chart { height: 320px; width: 100%; }
</style>
