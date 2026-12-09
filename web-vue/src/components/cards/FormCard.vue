<script setup lang="ts">
import { computed, reactive } from 'vue'
import type { ActionEvent, UiAction, UiComponent } from '../../lib/genui'

interface FormField {
  name: string
  label: string
  type: 'text' | 'number' | 'date' | 'select'
  required?: boolean
  placeholder?: string
  defaultValue?: string | number
  options?: { label: string; value: string }[]
  min?: number
  max?: number
  format?: string
}

const props = defineProps<{ component: UiComponent; disabled: boolean }>()
const emit = defineEmits<{ action: [event: ActionEvent] }>()

const fields = computed(() => (props.component.props.fields as FormField[]) ?? [])
const submitAction = computed<UiAction | undefined>(() =>
  props.component.actions.find((action) => action.kind === 'submit'),
)
const values = reactive<Record<string, string | number>>({})
for (const field of fields.value) {
  values[field.name] = field.defaultValue ?? ''
}
const errors = reactive<Record<string, string>>({})

function resetErrors() {
  for (const key of Object.keys(errors)) {
    delete errors[key]
  }
}

function validate(): boolean {
  resetErrors()
  for (const field of fields.value) {
    const raw = values[field.name]
    const empty = raw === '' || raw === null || raw === undefined
    if (field.required && empty) {
      errors[field.name] = '此项必填'
      continue
    }
    if (empty) {
      continue
    }
    if (field.type === 'number') {
      const number = Number(raw)
      if (!Number.isFinite(number)) {
        errors[field.name] = '请输入数字'
      } else if (field.min !== undefined && number < field.min) {
        errors[field.name] = `不能小于 ${field.min}`
      } else if (field.max !== undefined && number > field.max) {
        errors[field.name] = `不能大于 ${field.max}`
      }
    }
    if (field.type === 'date' && !/^\d{4}-\d{2}-\d{2}$/.test(String(raw))) {
      errors[field.name] = '日期格式应为 yyyy-MM-dd'
    }
    if (field.format === 'email' && !/^[^@\s]+@[^@\s]+\.[A-Za-z]{2,10}$/.test(String(raw))) {
      errors[field.name] = '邮箱格式不正确'
    }
    if (field.format === 'phone' && !/^1[3-9]\d{9}$/.test(String(raw))) {
      errors[field.name] = '手机号格式不正确'
    }
  }
  return Object.keys(errors).length === 0
}

function submit() {
  if (props.disabled || !submitAction.value) {
    return
  }
  if (!validate()) {
    return
  }
  const payload: Record<string, unknown> = {}
  for (const field of fields.value) {
    const raw = values[field.name]
    if (raw === '' || raw === null || raw === undefined) {
      continue
    }
    payload[field.name] = field.type === 'number' ? Number(raw) : raw
  }
  emit('action', { action: submitAction.value, payload })
}
</script>

<template>
  <section class="genui-card form-card">
    <header class="card-head">
      <div>
        <h3>{{ component.props.title }}</h3>
        <p v-if="component.props.description">{{ component.props.description }}</p>
      </div>
      <span class="card-kind">form</span>
    </header>

    <div class="form-grid">
      <label v-for="field in fields" :key="field.name" class="field">
        <span class="field-label">
          {{ field.label }}<em v-if="field.required">*</em>
        </span>
        <select v-if="field.type === 'select'" v-model="values[field.name]" :disabled="disabled">
          <option value="" disabled>请选择</option>
          <option v-for="option in field.options" :key="option.value" :value="option.value">
            {{ option.label }}
          </option>
        </select>
        <input
          v-else
          v-model="values[field.name]"
          :type="field.type === 'date' ? 'date' : field.type === 'number' ? 'number' : 'text'"
          :placeholder="field.placeholder"
          :disabled="disabled"
        />
        <span v-if="errors[field.name]" class="field-error">{{ errors[field.name] }}</span>
      </label>
    </div>

    <footer class="card-actions">
      <span v-if="disabled" class="action-hint">已提交</span>
      <button type="button" class="primary" :disabled="disabled" @click="submit">
        {{ component.props.submitLabel || submitAction?.label || '提交' }}
      </button>
    </footer>
  </section>
</template>
