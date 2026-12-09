<script setup lang="ts">
import { computed, type Component } from 'vue'
import type { ActionEvent, UiComponent } from '../lib/genui'
import FormCard from './cards/FormCard.vue'
import TableCard from './cards/TableCard.vue'
import BarChartCard from './cards/BarChartCard.vue'
import ConfirmCard from './cards/ConfirmCard.vue'
import NoticeCard from './cards/NoticeCard.vue'
import UnknownCard from './cards/UnknownCard.vue'

const registry: Record<string, Component> = {
  form: FormCard,
  table: TableCard,
  'chart.bar': BarChartCard,
  confirm: ConfirmCard,
  notice: NoticeCard,
}

const props = defineProps<{ component: UiComponent; disabled: boolean }>()
const emit = defineEmits<{ action: [event: ActionEvent] }>()

const resolved = computed(() => registry[props.component.type])

function forward(event: ActionEvent) {
  emit('action', event)
}
</script>

<template>
  <component
    :is="resolved"
    v-if="resolved"
    :component="component"
    :disabled="disabled"
    @action="forward"
  />
  <UnknownCard v-else :component="component" />
</template>
