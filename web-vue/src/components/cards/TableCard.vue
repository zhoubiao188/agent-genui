<script setup lang="ts">
import { computed } from 'vue'
import type { UiComponent } from '../../lib/genui'

interface Column {
  key: string
  label: string
  align?: 'left' | 'right' | 'center'
}

const props = defineProps<{ component: UiComponent }>()
const columns = computed(() => (props.component.props.columns as Column[]) ?? [])
const rows = computed(() => (props.component.props.rows as Record<string, unknown>[]) ?? [])
</script>

<template>
  <section class="genui-card table-card">
    <header class="card-head">
      <div>
        <h3>{{ component.props.title || '数据表' }}</h3>
      </div>
      <span class="card-kind">table</span>
    </header>

    <div class="table-wrap">
      <table>
        <thead>
          <tr>
            <th
              v-for="column in columns"
              :key="column.key"
              :style="{ textAlign: column.align || 'left' }"
            >
              {{ column.label }}
            </th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="(row, index) in rows" :key="index">
            <td
              v-for="column in columns"
              :key="column.key"
              :style="{ textAlign: column.align || 'left' }"
            >
              {{ row[column.key] }}
            </td>
          </tr>
          <tr v-if="rows.length === 0">
            <td :colspan="columns.length" class="empty-cell">
              {{ component.props.emptyText || '暂无数据' }}
            </td>
          </tr>
        </tbody>
      </table>
    </div>
  </section>
</template>
