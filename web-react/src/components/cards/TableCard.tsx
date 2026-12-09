import type { CardProps } from '../types'

interface Column {
  key: string
  label: string
  align?: 'left' | 'right' | 'center'
}

export default function TableCard({ component }: CardProps) {
  const columns = (component.props.columns as Column[]) ?? []
  const rows = (component.props.rows as Record<string, unknown>[]) ?? []

  return (
    <section className="genui-card table-card">
      <header className="card-head">
        <div>
          <h3>{String(component.props.title ?? '数据表')}</h3>
        </div>
        <span className="card-kind">table</span>
      </header>

      <div className="table-wrap">
        <table>
          <thead>
            <tr>
              {columns.map((column) => (
                <th key={column.key} style={{ textAlign: column.align ?? 'left' }}>
                  {column.label}
                </th>
              ))}
            </tr>
          </thead>
          <tbody>
            {rows.map((row, index) => (
              <tr key={index}>
                {columns.map((column) => (
                  <td key={column.key} style={{ textAlign: column.align ?? 'left' }}>
                    {String(row[column.key] ?? '')}
                  </td>
                ))}
              </tr>
            ))}
            {rows.length === 0 ? (
              <tr>
                <td colSpan={columns.length} className="empty-cell">
                  {String(component.props.emptyText ?? '暂无数据')}
                </td>
              </tr>
            ) : null}
          </tbody>
        </table>
      </div>
    </section>
  )
}
