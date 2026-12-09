<script setup lang="ts">
import { computed } from 'vue'
import type { UiComponent } from '../../lib/genui'

const props = defineProps<{ component: UiComponent }>()
const level = computed(() => String(props.component.props.level || 'info'))
const icons: Record<string, string> = {
  info: 'i',
  success: '✓',
  warning: '!',
  error: '×',
}
</script>

<template>
  <section class="genui-card notice-card" :class="`notice-${level}`">
    <div class="notice-icon">{{ icons[level] || 'i' }}</div>
    <div class="notice-body">
      <h3 v-if="component.props.title">{{ component.props.title }}</h3>
      <p>{{ component.props.message }}</p>
    </div>
    <span class="card-kind">notice</span>
  </section>
</template>
