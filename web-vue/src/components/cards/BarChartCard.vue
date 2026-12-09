<script setup lang="ts">
import { computed } from 'vue'
import type { UiComponent } from '../../lib/genui'

interface Point {
  label: string
  value: number
}

const props = defineProps<{ component: UiComponent }>()
const series = computed(() => (props.component.props.series as Point[]) ?? [])
const maxValue = computed(() => Math.max(1, ...series.value.map((point) => Number(point.value) || 0)))

function height(value: number): string {
  return `${Math.max(4, (Number(value) / maxValue.value) * 100)}%`
}

function format(value: number): string {
  return Number(value).toLocaleString('zh-CN', { maximumFractionDigits: 2 })
}
</script>

<template>
  <section class="genui-card chart-card">
    <header class="card-head">
      <div>
        <h3>{{ component.props.title }}</h3>
      </div>
      <span class="card-kind">chart.bar</span>
    </header>

    <div class="bar-chart">
      <div v-for="point in series" :key="point.label" class="bar-column">
        <span class="bar-value">{{ format(point.value) }}{{ component.props.unit || '' }}</span>
        <div class="bar-track">
          <div class="bar-fill" :style="{ height: height(point.value) }"></div>
        </div>
        <span class="bar-label">{{ point.label }}</span>
      </div>
    </div>
  </section>
</template>
