import { useState } from 'react'
import type { CardProps } from '../types'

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

export default function FormCard({ component, disabled = false, onAction }: CardProps) {
  const fields = (component.props.fields as FormField[]) ?? []
  const submitAction = component.actions.find((action) => action.kind === 'submit')
  const [values, setValues] = useState<Record<string, string>>(() => {
    const initial: Record<string, string> = {}
    for (const field of fields) {
      initial[field.name] = field.defaultValue === undefined ? '' : String(field.defaultValue)
    }
    return initial
  })
  const [errors, setErrors] = useState<Record<string, string>>({})

  function validate(): boolean {
    const next: Record<string, string> = {}
    for (const field of fields) {
      const raw = values[field.name] ?? ''
      const empty = raw.trim() === ''
      if (field.required && empty) {
        next[field.name] = '此项必填'
        continue
      }
      if (empty) continue
      if (field.type === 'number') {
        const number = Number(raw)
        if (!Number.isFinite(number)) {
          next[field.name] = '请输入数字'
        } else if (field.min !== undefined && number < field.min) {
          next[field.name] = `不能小于 ${field.min}`
        } else if (field.max !== undefined && number > field.max) {
          next[field.name] = `不能大于 ${field.max}`
        }
      }
      if (field.type === 'date' && !/^\d{4}-\d{2}-\d{2}$/.test(raw)) {
        next[field.name] = '日期格式应为 yyyy-MM-dd'
      }
      if (field.format === 'email' && !/^[^@\s]+@[^@\s]+\.[A-Za-z]{2,10}$/.test(raw)) {
        next[field.name] = '邮箱格式不正确'
      }
      if (field.format === 'phone' && !/^1[3-9]\d{9}$/.test(raw)) {
        next[field.name] = '手机号格式不正确'
      }
    }
    setErrors(next)
    return Object.keys(next).length === 0
  }

  function submit() {
    if (disabled || !submitAction) return
    if (!validate()) return
    const payload: Record<string, unknown> = {}
    for (const field of fields) {
      const raw = values[field.name] ?? ''
      if (raw.trim() === '') continue
      payload[field.name] = field.type === 'number' ? Number(raw) : raw
    }
    onAction({ action: submitAction, payload })
  }

  function update(name: string, value: string) {
    setValues((current) => ({ ...current, [name]: value }))
  }

  return (
    <section className="genui-card form-card">
      <header className="card-head">
        <div>
          <h3>{String(component.props.title ?? '')}</h3>
          {component.props.description ? <p>{String(component.props.description)}</p> : null}
        </div>
        <span className="card-kind">form</span>
      </header>

      <div className="form-grid">
        {fields.map((field) => (
          <label key={field.name} className="field">
            <span className="field-label">
              {field.label}
              {field.required ? <em>*</em> : null}
            </span>
            {field.type === 'select' ? (
              <select
                value={values[field.name] ?? ''}
                disabled={disabled}
                onChange={(event) => update(field.name, event.target.value)}
              >
                <option value="" disabled>
                  请选择
                </option>
                {(field.options ?? []).map((option) => (
                  <option key={option.value} value={option.value}>
                    {option.label}
                  </option>
                ))}
              </select>
            ) : (
              <input
                type={field.type === 'date' ? 'date' : field.type === 'number' ? 'number' : 'text'}
                value={values[field.name] ?? ''}
                placeholder={field.placeholder}
                disabled={disabled}
                onChange={(event) => update(field.name, event.target.value)}
              />
            )}
            {errors[field.name] ? <span className="field-error">{errors[field.name]}</span> : null}
          </label>
        ))}
      </div>

      <footer className="card-actions">
        {disabled ? <span className="action-hint">已提交</span> : null}
        <button type="button" className="primary" disabled={disabled} onClick={submit}>
          {String(component.props.submitLabel ?? submitAction?.label ?? '提交')}
        </button>
      </footer>
    </section>
  )
}
