import { useCallback, useEffect, useRef, useState } from 'react'
import GenUiRenderer from './components/GenUiRenderer'
import {
  connectRun,
  createRun,
  submitAction,
  uid,
  type ActionEvent,
  type AgentEvent,
  type UiComponent,
} from './lib/genui'

type RunStatus = 'idle' | 'running' | 'awaiting' | 'completed' | 'cancelled' | 'failed'

type TimelineItem =
  | { kind: 'message'; id: string; role: 'user' | 'assistant'; text: string }
  | { kind: 'component'; id: string; component: UiComponent }
  | {
      kind: 'trace'
      id: string
      callId: string
      name: string
      state: 'pending' | 'ok' | 'error'
      summary?: string
      durationMs?: number
    }
  | { kind: 'error'; id: string; message: string }

const statusLabels: Record<RunStatus, string> = {
  idle: '就绪',
  running: 'Agent 正在处理',
  awaiting: '等待你的操作',
  completed: '已完成',
  cancelled: '已取消',
  failed: '执行失败',
}

export default function App() {
  const [timeline, setTimeline] = useState<TimelineItem[]>([])
  const [input, setInput] = useState('')
  const [status, setStatus] = useState<RunStatus>('idle')
  const [error, setError] = useState('')
  const [consumed, setConsumed] = useState<Set<string>>(new Set())
  const runIdRef = useRef('')
  const connectionRef = useRef<EventSource | null>(null)
  const bottomRef = useRef<HTMLDivElement | null>(null)

  const closeConnection = useCallback(() => {
    connectionRef.current?.close()
    connectionRef.current = null
  }, [])

  const handleEvent = useCallback(
    (event: AgentEvent) => {
      setError('')
      switch (event.type) {
        case 'RUN_STARTED':
          setStatus('running')
          break
        case 'MESSAGE_DELTA':
          appendDelta(String(event.data.delta ?? ''))
          break
        case 'UI_RENDER':
          upsertComponent(event.data.component as UiComponent)
          break
        case 'UI_UPDATE':
          updateComponent(
            String(event.data.componentId ?? ''),
            (event.data.props as Record<string, unknown>) ?? {},
          )
          break
        case 'UI_REMOVE':
          setTimeline((current) =>
            current.filter(
              (item) =>
                !(item.kind === 'component' && item.component.componentId === event.data.componentId),
            ),
          )
          break
        case 'TOOL_CALL':
          setTimeline((current) => [
            ...current,
            {
              kind: 'trace',
              id: uid('trace'),
              callId: String(event.data.callId ?? ''),
              name: String(event.data.name ?? 'tool'),
              state: 'pending',
            },
          ])
          break
        case 'TOOL_RESULT': {
          const callId = String(event.data.callId ?? '')
          setTimeline((current) =>
            current.map((item) =>
              item.kind === 'trace' && item.callId === callId
                ? {
                    ...item,
                    state: event.data.ok ? 'ok' : 'error',
                    summary: String(event.data.summary ?? ''),
                    durationMs: Number(event.data.durationMs ?? 0),
                  }
                : item,
            ),
          )
          break
        }
        case 'ACTION_ACK':
          setStatus('running')
          break
        case 'RUN_AWAITING_ACTION':
          setStatus('awaiting')
          break
        case 'RUN_COMPLETED': {
          const finalStatus = String(event.data.status ?? 'COMPLETED').toLowerCase()
          setStatus(
            finalStatus === 'completed'
              ? 'completed'
              : finalStatus === 'cancelled'
                ? 'cancelled'
                : 'failed',
          )
          closeConnection()
          break
        }
        case 'ERROR':
          setTimeline((current) => [
            ...current,
            {
              kind: 'error',
              id: uid('error'),
              message: String(event.data.message ?? 'Agent 执行失败'),
            },
          ])
          setStatus('failed')
          break
      }
    },
    [closeConnection],
  )

  function appendDelta(delta: string) {
    if (!delta) return
    setTimeline((current) => {
      const last = current[current.length - 1]
      if (last?.kind === 'message' && last.role === 'assistant') {
        const next = [...current]
        next[next.length - 1] = { ...last, text: last.text + delta }
        return next
      }
      return [...current, { kind: 'message', id: uid('msg'), role: 'assistant', text: delta }]
    })
  }

  function upsertComponent(component: UiComponent) {
    setTimeline((current) => {
      const index = current.findIndex(
        (item) => item.kind === 'component' && item.component.componentId === component.componentId,
      )
      if (index >= 0) {
        const next = [...current]
        next[index] = { kind: 'component', id: current[index].id, component }
        return next
      }
      return [...current, { kind: 'component', id: uid('card'), component }]
    })
  }

  function updateComponent(componentId: string, props: Record<string, unknown>) {
    setTimeline((current) =>
      current.map((item) =>
        item.kind === 'component' && item.component.componentId === componentId
          ? { ...item, component: { ...item.component, props: { ...item.component.props, ...props } } }
          : item,
      ),
    )
  }

  const onSseError = useCallback(() => {
    if (connectionRef.current?.readyState === EventSource.CLOSED) {
      setError('SSE 连接已断开，正在自动重连…')
    }
  }, [])

  async function sendText(text: string) {
    if (status === 'running' || status === 'awaiting') return
    const trimmed = text.trim()
    if (!trimmed) return
    closeConnection()
    setTimeline([{ kind: 'message', id: uid('msg'), role: 'user', text: trimmed }])
    setInput('')
    setError('')
    setStatus('running')
    try {
      const created = await createRun(trimmed)
      runIdRef.current = created.runId
      connectionRef.current = connectRun(created.runId, handleEvent, onSseError)
    } catch (cause) {
      setStatus('failed')
      setError(cause instanceof Error ? cause.message : '创建运行失败')
    }
  }

  function send() {
    void sendText(input)
  }

  function useExample() {
    void sendText('帮我处理上周去上海的出差报销')
  }

  async function onAction(component: UiComponent, event: ActionEvent) {
    if (status !== 'awaiting' || !runIdRef.current) return
    setStatus('running')
    setError('')
    try {
      await submitAction(runIdRef.current, component.componentId, event.action.actionId, event.payload)
      setConsumed((current) => new Set(current).add(component.componentId))
    } catch (cause) {
      setStatus('awaiting')
      setError(cause instanceof Error ? cause.message : '动作提交失败')
    }
  }

  function reset() {
    closeConnection()
    setTimeline([])
    setInput('')
    setStatus('idle')
    runIdRef.current = ''
    setError('')
    setConsumed(new Set())
  }

  useEffect(() => {
    bottomRef.current?.scrollIntoView({ behavior: 'smooth', block: 'end' })
  }, [timeline, status])

  useEffect(() => () => closeConnection(), [closeConnection])

  const canSend = input.trim().length > 0 && status !== 'running' && status !== 'awaiting'
  const placeholder =
    status === 'running'
      ? 'Agent 正在处理…'
      : status === 'awaiting'
        ? '请先完成上方卡片中的操作'
        : '描述你的需求，例如：帮我处理上周去上海的出差报销'

  return (
    <div className="app-shell">
      <header className="app-header">
        <div className="brand">
          <div className="brand-mark">G</div>
          <div className="brand-copy">
            <strong>GenUI Agent</strong>
            <span>Spring Boot 3.5 · Spring Cloud Gateway · React 18</span>
          </div>
        </div>
        <div className="header-right">
          <span className={`status-pill status-${status}`}>
            <i />
            {statusLabels[status]}
          </span>
          <button className="reset-button" type="button" onClick={reset}>
            新对话
          </button>
        </div>
      </header>

      <main className="app-main">
        {timeline.length === 0 ? (
          <section className="welcome">
            <div className="welcome-badge">Generative UI · AI Agent</div>
            <h1>
              让 Agent 不只回文字，
              <br />
              而是直接生成可操作的界面。
            </h1>
            <p>
              后端通过 SSE 推送声明式组件，前端按注册表渲染表单、表格、图表与确认卡片。
              组件白名单 + 契约校验 + 默认转义，模型输出再野也进不了 DOM。
            </p>
            <div className="welcome-chips">
              <span>Spring Boot 3.5</span>
              <span>SSE 事件流</span>
              <span>React 18</span>
              <span>组件契约</span>
            </div>
            <button className="example" type="button" onClick={useExample}>
              试试：帮我处理上周去上海的出差报销 →
            </button>
          </section>
        ) : (
          <section className="stream">
            {timeline.map((item) => {
              if (item.kind === 'message') {
                return (
                  <div className={`message-row ${item.role}`} key={item.id}>
                    {item.role === 'assistant' ? <div className="avatar assistant">AI</div> : null}
                    <div className={`bubble ${item.role}`}>{item.text}</div>
                    {item.role === 'user' ? <div className="avatar user">你</div> : null}
                  </div>
                )
              }
              if (item.kind === 'component') {
                return (
                  <GenUiRenderer
                    key={item.id}
                    component={item.component}
                    disabled={status !== 'awaiting' || consumed.has(item.component.componentId)}
                    onAction={(event) => onAction(item.component, event)}
                  />
                )
              }
              if (item.kind === 'trace') {
                return (
                  <div className={`trace-row ${item.state}`} key={item.id}>
                    <span className="trace-icon">
                      {item.state === 'pending' ? '…' : item.state === 'ok' ? '✓' : '×'}
                    </span>
                    <span className="trace-name">{item.name}</span>
                    {item.summary ? <span className="trace-summary">{item.summary}</span> : null}
                    {item.durationMs !== undefined ? (
                      <span className="trace-time">{item.durationMs} ms</span>
                    ) : null}
                  </div>
                )
              }
              return (
                <div className="error-row" key={item.id}>
                  ⚠ {item.message}
                </div>
              )
            })}

            {status === 'awaiting' ? (
              <div className="awaiting-hint">
                <span className="pulse" />
                Agent 已暂停，请在上方卡片中完成操作
              </div>
            ) : null}
            {status === 'running' ? (
              <div className="typing">
                <span />
                <span />
                <span />
              </div>
            ) : null}
            <div ref={bottomRef} />
          </section>
        )}
      </main>

      <footer className="composer">
        {error ? <div className="composer-error">{error}</div> : null}
        <div className="composer-box">
          <textarea
            rows={1}
            value={input}
            placeholder={placeholder}
            disabled={status === 'running' || status === 'awaiting'}
            onChange={(event) => setInput(event.target.value)}
            onKeyDown={(event) => {
              if (event.key === 'Enter' && !event.shiftKey) {
                event.preventDefault()
                send()
              }
            }}
          />
          <button className="send-button" type="button" disabled={!canSend} onClick={send}>
            发送
          </button>
        </div>
        <div className="composer-meta">Enter 发送 · Shift + Enter 换行 · 演示数据，不涉及真实报销</div>
      </footer>
    </div>
  )
}
