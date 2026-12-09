<script setup lang="ts">
import { computed, ref } from 'vue'
import type { ActionEvent, UiAction, UiComponent } from '../../lib/genui'

interface ConfirmRow {
  label: string
  value: string
}

const props = defineProps<{ component: UiComponent; disabled: boolean }>()
const emit = defineEmits<{ action: [event: ActionEvent] }>()

const note = ref('')
const rows = computed(() => (props.component.props.rows as ConfirmRow[]) ?? [])
const confirmAction = computed<UiAction | undefined>(() =>
  props.component.actions.find((action) => action.kind === 'confirm'),
)
const cancelAction = computed<UiAction | undefined>(() =>
  props.component.actions.find((action) => action.kind === 'cancel'),
)

function act(action?: UiAction) {
  if (!action || props.disabled) {
    return
  }
  const payload: Record<string, unknown> = {}
  if (note.value.trim()) {
    payload.note = note.value.trim()
  }
  emit('action', { action, payload })
}
</script>

<template>
  <section class="genui-card confirm-card" :class="`tone-${component.props.tone || 'default'}`">
    <header class="card-head">
      <div>
        <h3>{{ component.props.title }}</h3>
        <p v-if="component.props.description">{{ component.props.description }}</p>
      </div>
      <span class="card-kind">confirm</span>
    </header>

    <dl class="confirm-rows">
      <div v-for="row in rows" :key="row.label">
        <dt>{{ row.label }}</dt>
        <dd>{{ row.value }}</dd>
      </div>
    </dl>

    <label class="note-field">
      <span>备注（可选）</span>
      <input v-model="note" :disabled="disabled" maxlength="300" placeholder="补充说明，最多 300 字" />
    </label>

    <footer class="card-actions">
      <button type="button" class="ghost" :disabled="disabled" @click="act(cancelAction)">
        {{ cancelAction?.label || '取消' }}
      </button>
      <button
        type="button"
        :class="confirmAction?.dangerous ? 'danger' : 'primary'"
        :disabled="disabled"
        @click="act(confirmAction)"
      >
        {{ confirmAction?.label || '确认' }}
      </button>
    </footer>
  </section>
</template>
