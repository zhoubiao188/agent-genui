import { useState } from 'react'
import type { UiAction } from '../../lib/genui'
import type { CardProps } from '../types'

interface ConfirmRow {
  label: string
  value: string
}

export default function ConfirmCard({ component, disabled = false, onAction }: CardProps) {
  const [note, setNote] = useState('')
  const rows = (component.props.rows as ConfirmRow[]) ?? []
  const confirmAction = component.actions.find((action) => action.kind === 'confirm')
  const cancelAction = component.actions.find((action) => action.kind === 'cancel')

  function act(action?: UiAction) {
    if (!action || disabled) return
    const payload: Record<string, unknown> = {}
    if (note.trim()) payload.note = note.trim()
    onAction({ action, payload })
  }

  return (
    <section className={`genui-card confirm-card tone-${String(component.props.tone ?? 'default')}`}>
      <header className="card-head">
        <div>
          <h3>{String(component.props.title ?? '')}</h3>
          {component.props.description ? <p>{String(component.props.description)}</p> : null}
        </div>
        <span className="card-kind">confirm</span>
      </header>

      <dl className="confirm-rows">
        {rows.map((row) => (
          <div key={row.label}>
            <dt>{row.label}</dt>
            <dd>{row.value}</dd>
          </div>
        ))}
      </dl>

      <label className="note-field">
        <span>备注（可选）</span>
        <input
          value={note}
          maxLength={300}
          placeholder="补充说明，最多 300 字"
          disabled={disabled}
          onChange={(event) => setNote(event.target.value)}
        />
      </label>

      <footer className="card-actions">
        <button type="button" className="ghost" disabled={disabled} onClick={() => act(cancelAction)}>
          {cancelAction?.label ?? '取消'}
        </button>
        <button
          type="button"
          className={confirmAction?.dangerous ? 'danger' : 'primary'}
          disabled={disabled}
          onClick={() => act(confirmAction)}
        >
          {confirmAction?.label ?? '确认'}
        </button>
      </footer>
    </section>
  )
}
