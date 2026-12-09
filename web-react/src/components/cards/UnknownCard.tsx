import type { CardProps } from '../types'

export default function UnknownCard({ component }: CardProps) {
  return (
    <section className="genui-card unknown-card">
      <span className="unknown-badge">已拦截</span>
      <h3>未知组件类型</h3>
      <p>
        组件 <code>{component.type}</code> 不在前端注册表中，已安全忽略。
      </p>
    </section>
  )
}
