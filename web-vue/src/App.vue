<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import GenUiRenderer from './components/GenUiRenderer.vue'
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

const timeline = ref<TimelineItem[]>([])
const input = ref('')
const status = ref<RunStatus>('idle')
const runId = ref('')
const connection = ref<EventSource | null>(null)
const bottom = ref<HTMLElement | null>(null)
const error = ref('')
const consumed = ref<Set<string>>(new Set())

const statusText = computed(
  () =>
    ({
      idle: '就绪',
      running: 'Agent 正在处理',
      awaiting: '等待你的操作',
      completed: '已完成',
      cancelled: '已取消',
      failed: '执行失败',
    })[status.value],
)

const canSend = computed(
  () =>
    input.value.trim().length > 0 &&
    status.value !== 'running' &&
    status.value !== 'awaiting',
)

const placeholder = computed(() => {
  if (status.value === 'running') return 'Agent 正在处理…'
  if (status.value === 'awaiting') return '请先完成上方卡片中的操作'
  return '描述你的需求，例如：帮我处理上周去上海的出差报销'
})

function closeConnection() {
  connection.value?.close()
  connection.value = null
}

function reset() {
  closeConnection()
  timeline.value = []
  input.value = ''
  status.value = 'idle'
  runId.value = ''
  error.value = ''
  consumed.value = new Set()
}

function useExample() {
  if (status.value === 'running' || status.value === 'awaiting') return
  input.value = '帮我处理上周去上海的出差报销'
  send()
}

async function send() {
  if (status.value === 'running' || status.value === 'awaiting') return
  const text = input.value.trim()
  if (!text) return
  closeConnection()
  timeline.value = [{ kind: 'message', id: uid('msg'), role: 'user', text }]
  input.value = ''
  error.value = ''
  status.value = 'running'
  try {
    const created = await createRun(text)
    runId.value = created.runId
    connection.value = connectRun(created.runId, handleEvent, () => {
      if (connection.value?.readyState === EventSource.CLOSED) {
        error.value = 'SSE 连接已断开，正在自动重连…'
      }
    })
  } catch (cause) {
    status.value = 'failed'
    error.value = cause instanceof Error ? cause.message : '创建运行失败'
  }
}

function handleEvent(event: AgentEvent) {
  error.value = ''
  switch (event.type) {
    case 'RUN_STARTED':
      status.value = 'running'
      break
    case 'MESSAGE_DELTA':
      appendDelta(String(event.data.delta ?? ''))
      break
    case 'UI_RENDER':
      upsertComponent(event.data.component as UiComponent)
      break
    case 'UI_UPDATE':
      updateComponent(String(event.data.componentId ?? ''), event.data.props as Record<string, unknown>)
      break
    case 'UI_REMOVE':
      timeline.value = timeline.value.filter(
        (item) => !(item.kind === 'component' && item.component.componentId === event.data.componentId),
      )
      break
    case 'TOOL_CALL':
      timeline.value.push({
        kind: 'trace',
        id: uid('trace'),
        callId: String(event.data.callId ?? ''),
        name: String(event.data.name ?? 'tool'),
        state: 'pending',
      })
      break
    case 'TOOL_RESULT': {
      const callId = String(event.data.callId ?? '')
      const trace = timeline.value.find((item) => item.kind === 'trace' && item.callId === callId)
      if (trace && trace.kind === 'trace') {
        trace.state = event.data.ok ? 'ok' : 'error'
        trace.summary = String(event.data.summary ?? '')
        trace.durationMs = Number(event.data.durationMs ?? 0)
      }
      break
    }
    case 'ACTION_ACK':
      status.value = 'running'
      break
    case 'RUN_AWAITING_ACTION':
      status.value = 'awaiting'
      break
    case 'RUN_COMPLETED': {
      const finalStatus = String(event.data.status ?? 'COMPLETED').toLowerCase()
      status.value =
        finalStatus === 'completed' ? 'completed' : finalStatus === 'cancelled' ? 'cancelled' : 'failed'
      closeConnection()
      break
    }
    case 'ERROR':
      timeline.value.push({
        kind: 'error',
        id: uid('error'),
        message: String(event.data.message ?? 'Agent 执行失败'),
      })
      status.value = 'failed'
      break
  }
}

function appendDelta(delta: string) {
  if (!delta) return
  const last = timeline.value[timeline.value.length - 1]
  if (last && last.kind === 'message' && last.role === 'assistant') {
    last.text += delta
  } else {
    timeline.value.push({ kind: 'message', id: uid('msg'), role: 'assistant', text: delta })
  }
}

function upsertComponent(component: UiComponent) {
  const index = timeline.value.findIndex(
    (item) => item.kind === 'component' && item.component.componentId === component.componentId,
  )
  if (index >= 0) {
    timeline.value[index] = { kind: 'component', id: uid('card'), component }
  } else {
    timeline.value.push({ kind: 'component', id: uid('card'), component })
  }
}

function updateComponent(componentId: string, props: Record<string, unknown>) {
  const item = timeline.value.find(
    (candidate) => candidate.kind === 'component' && candidate.component.componentId === componentId,
  )
  if (item && item.kind === 'component') {
    item.component = {
      ...item.component,
      props: { ...item.component.props, ...props },
    }
  }
}

async function onAction(component: UiComponent, event: ActionEvent) {
  if (status.value !== 'awaiting') return
  status.value = 'running'
  error.value = ''
  try {
    await submitAction(runId.value, component.componentId, event.action.actionId, event.payload)
    consumed.value = new Set(consumed.value).add(component.componentId)
  } catch (cause) {
    status.value = 'awaiting'
    error.value = cause instanceof Error ? cause.message : '动作提交失败'
  }
}

function isLocked(component: UiComponent): boolean {
  return status.value !== 'awaiting' || consumed.value.has(component.componentId)
}

watch(
  [timeline, status],
  () => {
    nextTick(() => bottom.value?.scrollIntoView({ behavior: 'smooth', block: 'end' }))
  },
  { deep: true },
)

onBeforeUnmount(closeConnection)
</script>

<template>
  <div class="app-shell">
    <header class="app-header">
      <div class="brand">
        <div class="brand-mark">G</div>
        <div class="brand-copy">
          <strong>GenUI Agent</strong>
          <span>Spring Boot 3.5 · Spring Cloud Gateway · Vue 3</span>
        </div>
      </div>
      <div class="header-right">
        <span class="status-pill" :class="`status-${status}`"><i></i>{{ statusText }}</span>
        <button class="reset-button" type="button" @click="reset">新对话</button>
      </div>
    </header>

    <main class="app-main">
      <section v-if="timeline.length === 0" class="welcome">
        <div class="welcome-badge">Generative UI · AI Agent</div>
        <h1>让 Agent 不只回文字，<br />而是直接生成可操作的界面。</h1>
        <p>
          后端通过 SSE 推送声明式组件，前端按注册表渲染表单、表格、图表与确认卡片。
          组件白名单 + 契约校验 + 默认转义，模型输出再野也进不了 DOM。
        </p>
        <div class="welcome-chips">
          <span>Spring Boot 3.5</span>
          <span>SSE 事件流</span>
          <span>Vue 3</span>
          <span>组件契约</span>
        </div>
        <button class="example" type="button" @click="useExample">
          试试：帮我处理上周去上海的出差报销 →
        </button>
      </section>

      <section v-else class="stream">
        <template v-for="item in timeline" :key="item.id">
          <div v-if="item.kind === 'message'" class="message-row" :class="item.role">
            <div v-if="item.role === 'assistant'" class="avatar assistant">AI</div>
            <div class="bubble" :class="item.role">{{ item.text }}</div>
            <div v-if="item.role === 'user'" class="avatar user">你</div>
          </div>

          <GenUiRenderer
            v-else-if="item.kind === 'component'"
            :component="item.component"
            :disabled="isLocked(item.component)"
            @action="onAction(item.component, $event)"
          />

          <div v-else-if="item.kind === 'trace'" class="trace-row" :class="item.state">
            <span class="trace-icon">
              {{ item.state === 'pending' ? '…' : item.state === 'ok' ? '✓' : '×' }}
            </span>
            <span class="trace-name">{{ item.name }}</span>
            <span v-if="item.summary" class="trace-summary">{{ item.summary }}</span>
            <span v-if="item.durationMs !== undefined" class="trace-time">{{ item.durationMs }} ms</span>
          </div>

          <div v-else class="error-row">⚠ {{ item.message }}</div>
        </template>

        <div v-if="status === 'awaiting'" class="awaiting-hint">
          <span class="pulse"></span>
          Agent 已暂停，请在上方卡片中完成操作
        </div>
        <div v-if="status === 'running'" class="typing">
          <span></span><span></span><span></span>
        </div>
        <div ref="bottom"></div>
      </section>
    </main>

    <footer class="composer">
      <div v-if="error" class="composer-error">{{ error }}</div>
      <div class="composer-box">
        <textarea
          v-model="input"
          rows="1"
          :placeholder="placeholder"
          :disabled="status === 'running' || status === 'awaiting'"
          @keydown.enter.exact.prevent="send"
        ></textarea>
        <button class="send-button" type="button" :disabled="!canSend" @click="send">发送</button>
      </div>
      <div class="composer-meta">Enter 发送 · Shift + Enter 换行 · 演示数据，不涉及真实报销</div>
    </footer>
  </div>
</template>
