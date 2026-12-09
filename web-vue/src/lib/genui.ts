export type UiActionKind = 'submit' | 'confirm' | 'cancel'

export interface UiAction {
  actionId: string
  label: string
  kind: UiActionKind
  dangerous: boolean
}

export interface UiComponent {
  componentId: string
  type: string
  version: number
  props: Record<string, unknown>
  actions: UiAction[]
}

export interface AgentEvent {
  eventId: string
  seq: number
  runId: string
  type: string
  ts: number
  data: Record<string, unknown>
}

export interface CreatedRun {
  runId: string
  streamUrl: string
}

export interface ActionEvent {
  action: UiAction
  payload: Record<string, unknown>
}

export async function createRun(message: string): Promise<CreatedRun> {
  const response = await fetch('/api/agent/runs', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ message }),
  })
  const body = await response.json().catch(() => ({ message: '请求失败' }))
  if (!response.ok) {
    throw new Error(body.message || `HTTP ${response.status}`)
  }
  return body as CreatedRun
}

export async function submitAction(
  runId: string,
  componentId: string,
  actionId: string,
  payload: Record<string, unknown>,
): Promise<void> {
  const response = await fetch(`/api/agent/runs/${runId}/actions`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      'Idempotency-Key': uuid(),
    },
    body: JSON.stringify({ componentId, actionId, payload }),
  })
  if (!response.ok) {
    const body = await response.json().catch(() => ({ message: '动作提交失败' }))
    throw new Error(body.message || `HTTP ${response.status}`)
  }
}

export function connectRun(
  runId: string,
  onEvent: (event: AgentEvent) => void,
  onError: () => void,
): EventSource {
  const source = new EventSource(`/api/agent/runs/${runId}/events`)
  source.onmessage = (message) => {
    try {
      onEvent(JSON.parse(message.data) as AgentEvent)
    } catch {
      // A malformed frame is ignored; the server only emits JSON.
    }
  }
  source.onerror = onError
  return source
}

export function uuid(): string {
  if (typeof crypto !== 'undefined' && 'randomUUID' in crypto) {
    return crypto.randomUUID()
  }
  return `idem-${Date.now()}-${Math.random().toString(16).slice(2)}`
}

export function uid(prefix: string): string {
  return `${prefix}-${Date.now()}-${Math.random().toString(16).slice(2, 8)}`
}
