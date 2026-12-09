import type { CardProps } from '../types'

const icons: Record<string, string> = {
  info: 'i',
  success: '✓',
  warning: '!',
  error: '×',
}

export default function NoticeCard({ component }: CardProps) {
  const level = String(component.props.level ?? 'info')

  return (
    <section className={`genui-card notice-card notice-${level}`}>
      <div className="notice-icon">{icons[level] ?? 'i'}</div>
      <div className="notice-body">
        {component.props.title ? <h3>{String(component.props.title)}</h3> : null}
        <p>{String(component.props.message ?? '')}</p>
      </div>
      <span className="card-kind">notice</span>
    </section>
  )
}
