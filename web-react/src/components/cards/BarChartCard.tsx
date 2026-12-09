import type { CardProps } from '../types'

interface Point {
  label: string
  value: number
}

export default function BarChartCard({ component }: CardProps) {
  const series = (component.props.series as Point[]) ?? []
  const maxValue = Math.max(1, ...series.map((point) => Number(point.value) || 0))

  return (
    <section className="genui-card chart-card">
      <header className="card-head">
        <div>
          <h3>{String(component.props.title ?? '')}</h3>
        </div>
        <span className="card-kind">chart.bar</span>
      </header>

      <div className="bar-chart">
        {series.map((point) => (
          <div className="bar-column" key={point.label}>
            <span className="bar-value">
              {Number(point.value).toLocaleString('zh-CN', { maximumFractionDigits: 2 })}
              {String(component.props.unit ?? '')}
            </span>
            <div className="bar-track">
              <div
                className="bar-fill"
                style={{ height: `${Math.max(4, (Number(point.value) / maxValue) * 100)}%` }}
              />
            </div>
            <span className="bar-label">{point.label}</span>
          </div>
        ))}
      </div>
    </section>
  )
}
