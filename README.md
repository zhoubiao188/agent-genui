# AgentGenUI

**给 AI Agent 一套类型化的生成式 UI 协议：组件白名单、服务端契约校验、幂等动作、SSE 断点回放，以及 Vue 3 / React 18 两个渲染器。**

[![CI](https://github.com/zhoubiao188/agent-genui/actions/workflows/ci.yml/badge.svg)](https://github.com/zhoubiao188/agent-genui/actions/workflows/ci.yml)
[![Java 17+](https://img.shields.io/badge/Java-17%2B-blue.svg)](https://adoptium.net/)
[![Spring Boot 3.5](https://img.shields.io/badge/Spring%20Boot-3.5-6db33f.svg)](https://spring.io/projects/spring-boot)
[![Vue 3](https://img.shields.io/badge/Vue-3-42b883.svg)](https://vuejs.org/)
[![React 18](https://img.shields.io/badge/React-18-61dafb.svg)](https://react.dev/)
[![License: MIT](https://img.shields.io/badge/license-MIT-green.svg)](LICENSE)

> Agent 不该直接生成 HTML。它应该生成**可验证的 UI 数据**：表单、表格、图表、确认卡、通知。渲染、校验、动作和回放由运行时负责。
>
> 这不是一个「让模型写页面」的 Demo，而是一套把生成式 UI 关进契约里的参考实现：11 种事件、5 类组件、54 个离线测试、两个前端渲染器。

📄 **配套 CSDN 实战文章**：[Agent 别再直接吐 HTML 了：Spring Boot 3 + Spring Cloud Gateway + Vue 3/React 18 实现可校验的生成式 UI](https://blog.csdn.net/qwe86314/article/details/172104628)

![AgentGenUI 确认卡](docs/ui-confirm.png)

## 它解决什么问题

让 Agent 直接返回 Markdown 或 HTML，短期很爽，上线后会集中暴露四类问题：

| 问题 | 典型现场 | 本项目 |
| --- | --- | --- |
| 模型输出不可信 | 输出带 `onerror` 的图片标签、伪协议 URL | 组件 `props` 固定 schema，未知字段/类型直接拒绝 |
| 字段无法校验 | 前端正则被绕过，空值/超长值进入业务 | 动作提交后服务端重新校验类型、必填、长度、枚举、格式 |
| 动作没有身份 | 「确认」到底确认什么，模型每次理解不同 | `componentId + actionId`，动作一次性，服务端只认渲染过的组件 |
| 过程不可回放 | 断线后不知道用户看到了什么、点了什么 | 事件日志 + `seq` + SSE `Last-Event-ID` 精确重放 |

设计原则只有一句话：**模型负责提议，运行时负责裁决。**

## 功能

- **类型化 UI 协议**：`UI_RENDER` 携带组件数据，不携带 HTML。
- **组件白名单**：`form`、`table`、`chart.bar`、`confirm`、`notice`。
- **契约校验**：schema + 语义检查，整个 Plan 全有或全无。
- **动作回路**：服务端按「用户当时看到的那张卡」校验 payload。
- **幂等**：`Idempotency-Key` + 一次性动作键，重试不重复执行副作用。
- **断点回放**：SSE `id=seq`，重连自动补发遗漏事件。
- **双渲染器**：同一事件流，Vue 3 与 React 18 各实现一遍。
- **双 Planner**：确定性脚本 Planner（离线）与 OpenAI 兼容 Planner（真实模型）。
- **失败关闭**：模型输出不合法时最多修复一次，仍失败则报错，不渲染半成品。

## 架构

```text
┌──────────────┐    POST /api/agent/runs      ┌──────────────────┐
│  Vue 3 /     │ ───────────────────────────▶ │  Spring Cloud     │
│  React 18    │                              │  Gateway :8080    │
│  :5173/5174  │ ◀───────── SSE ───────────── │                   │
└──────────────┘                              └────────┬─────────┘
                                                       │ /api/**
                                                       ▼
                                              ┌──────────────────┐
                                              │  agent-service   │
                                              │  :8081           │
                                              │  ┌────────────┐  │
                                              │  │ Plan 校验   │  │
                                              │  │ 组件契约    │  │
                                              │  │ 动作幂等    │  │
                                              │  │ SSE 事件日志│  │
                                              │  └────────────┘  │
                                              └────────┬─────────┘
                                                       │
                                              ┌────────▼─────────┐
                                              │  工具白名单       │
                                              │  policy / submit │
                                              └──────────────────┘
```

模块：

- `genui-core`：协议模型、组件目录、schema、动作校验，无 Spring 依赖。
- `agent-service`：运行状态机、SSE、Planner、工具、REST API。
- `gateway`：Spring Cloud Gateway，统一入口与 CORS，SSE 透传。
- `web-vue` / `web-react`：两个独立渲染器，消费同一条事件流。
- `docs`：真实运行截图。

## 快速开始

环境：Java 17+、Maven 3.9+、Node 18+。

```bash
# 1. 启动 agent-service（8081）
mvn -pl agent-service spring-boot:run

# 2. 启动 gateway（8080）
mvn -pl gateway spring-boot:run

# 3. 启动前端（二选一）
cd web-vue && npm install && npm run dev     # http://localhost:5173
cd web-react && npm install && npm run dev   # http://localhost:5174
```

打开页面，点击「运行示例」。默认使用脚本 Planner，不需要任何 API Key。

也可以直接调 API：

```bash
# 创建运行
curl -X POST http://localhost:8080/api/agent/runs \
  -H 'Content-Type: application/json' \
  -d '{"message":"帮我处理上周去上海的出差报销"}'

# 订阅事件（支持 Last-Event-ID）
curl -N http://localhost:8080/api/agent/runs/<runId>/events

# 提交表单动作
curl -X POST http://localhost:8080/api/agent/runs/<runId>/actions \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: demo-details-0001' \
  -d '{"componentId":"details_form","actionId":"submit_details",
       "payload":{"costCenter":"CC-1001","invoiceTitle":"成都云启科技有限公司",
                  "invoiceType":"normal","remark":"客户接待费用已核对"}}'
```

## 一次真实运行

```text
1  RUN_STARTED          {"message":"帮我处理上周去上海的出差报销","phase":"start"}
2  MESSAGE_DELTA        {"delta":"好的，我来处理你上周去上海的出差报销。先读取一下发票草稿。"}
3  TOOL_CALL            {"callId":"call_draft","name":"expense.lookupDraft","arguments":{}}
4  TOOL_RESULT          {"callId":"call_draft","ok":true,"summary":"读取到 3 张发票，合计 ¥1,999.50"}
5  MESSAGE_DELTA        {"delta":"草稿里有 3 张发票，合计 ¥1,999.50。我按费用类别做了汇总："}
6  UI_RENDER            {"component":{"componentId":"invoice_table","type":"table",...}}
7  UI_RENDER            {"component":{"componentId":"expense_chart","type":"chart.bar",...}}
8  MESSAGE_DELTA        {"delta":"报销单还缺成本中心和发票信息，填好后我来生成。"}
9  UI_RENDER            {"component":{"componentId":"details_form","type":"form",...}}
10 RUN_AWAITING_ACTION  {"phase":"awaiting_details","componentIds":["details_form"]}
```

表单提交后进入确认阶段；确认动作被标记为 `dangerous=true`，只有用户显式确认后才会执行 `expense.submit`。

防护点的真实返回：

```text
# 伪造字段
HTTP 400 {"code":"INVALID_ACTION_PAYLOAD","message":"payload.amount: confirm/cancel 动作只允许 note 字段"}

# 同一 Idempotency-Key 重放
{"runId":"run_a9e478fff54b4e19","eventId":"run_a9e478fff54b4e19:15","duplicate":true,"status":"COMPLETED"}

# 运行结束后换 key 重放
HTTP 409 {"code":"RUN_NOT_AWAITING_ACTION","message":"运行当前状态为 COMPLETED，不接受新的动作"}
```

## 协议

### 事件类型

| 事件 | 含义 |
| --- | --- |
| `RUN_STARTED` | 运行开始 |
| `MESSAGE_DELTA` | 助手文本增量 |
| `TOOL_CALL` / `TOOL_RESULT` | 工具调用与结果摘要 |
| `UI_RENDER` | 渲染组件数据 |
| `UI_UPDATE` / `UI_REMOVE` | 更新 / 移除组件 |
| `ACTION_ACK` | 动作已接受 |
| `RUN_AWAITING_ACTION` | 等待用户操作 |
| `RUN_COMPLETED` | 运行结束 |
| `ERROR` | 失败 |

每条事件：

```json
{
  "eventId": "run_xxx:12",
  "seq": 12,
  "runId": "run_xxx",
  "type": "UI_RENDER",
  "ts": 1796783678493,
  "data": {"component": {"componentId": "...", "type": "form", "version": 1, "props": {}, "actions": []}}
}
```

SSE 使用 `seq` 作为 `id`；断线重连时浏览器自动带上 `Last-Event-ID`，服务端先重放、再注册、继续广播。心跳间隔 15 秒。

### 组件契约

| 类型 | 主要限制 | 动作 |
| --- | --- | --- |
| `form` | ≤12 字段；类型 text/number/date/select；必填、长度、枚举、格式 | 恰好 1 个 submit |
| `table` | ≤8 列、≤50 行；单元格仅标量；行 key 必须来自列 | 无 |
| `chart.bar` | ≤12 个点；值非负有限 | 无 |
| `confirm` | 最多 10 行摘要；`tone` 三档 | 1 个 confirm（dangerous=true）+ 1 个 cancel |
| `notice` | level 四档；消息 ≤300 字 | 无 |

所有组件在发出 `UI_RENDER` 之前统一校验；任一组件不合法，整个 Plan 失败，不渲染半成品。

### 动作接口

```text
POST /api/agent/runs/{runId}/actions
Idempotency-Key: <8~100 位字母/数字/下划线/短横线>
```

处理顺序：幂等表 → 运行状态 → 组件归属 → 动作一次性 → payload 校验 → `ACTION_ACK` → 恢复运行。

服务端只信 `run.components()` 里记录的那张卡，不信客户端传来的 schema。

## 接真实模型

默认 `genui.planner=scripted`。切换到任意 OpenAI 兼容接口：

```bash
export GENUI_PLANNER=openai
export LLM_BASE_URL=https://api.deepseek.com/v1
export LLM_API_KEY=sk-...
export LLM_MODEL=deepseek-chat
mvn -pl agent-service spring-boot:run
```

模型输出会经过：严格 JSON 解析 → 组件契约校验 → 工具白名单校验。失败时把错误回传模型修复一次，仍失败则关闭运行，不渲染任何 UI。

## 测试

```bash
mvn test
```

当前 54 个测试，全部离线：

- `UiComponentCatalogTest`：19 个（白名单、schema、语义约束、XSS/未知组件反例）
- `UiActionValidatorTest`：13 个（表单、伪造字段、类型、枚举、日期、邮箱、confirm）
- `AgentRunServiceTest`：14 个（生命周期、事件顺序、等待动作、幂等、重复动作、非法状态）
- `PlanParserTest`：8 个（合法计划、非法 JSON、未知步骤、缺失字段、代码围栏）

前端构建：

```bash
cd web-vue && npm ci && npm run build
cd ../web-react && npm ci && npm run build
```

## 项目结构

```text
agent-genui/
├── genui-core/          # 协议、组件目录、schema、动作校验
├── agent-service/       # 运行时、SSE、Planner、工具、REST
├── gateway/             # Spring Cloud Gateway
├── web-vue/             # Vue 3 渲染器
├── web-react/           # React 18 渲染器
├── docs/                # 运行截图
└── pom.xml
```

## 生产化清单

- 运行归属与租户隔离：`runId` 不是凭证，动作接口必须校验当前用户拥有该运行。
- 持久化事件日志：Redis Stream / Kafka / 数据库，先落盘再广播。
- 快照与压缩：长运行定期快照「当前组件 + collected」，避免全量重放。
- 背压与限流：单用户并发运行数、单运行事件数、消息长度都要有上限。
- 组件版本治理：`version` + 前端注册表 + 未知组件降级。
- 安全：CSP、CSRF、Cookie 安全属性、动作限流；新增 link/image 组件时做 URL 白名单。
- 可观测性：首屏 UI 延迟、动作确认延迟、契约拒绝率、模型修复率、SSE 重连次数、工具超时率。
- 审计：危险动作、金额变更、审批结果可追溯到用户、组件、动作和 payload。
- 成本：Planner 步数、修复次数、工具超时、消息长度都有硬上限。

## License

MIT
