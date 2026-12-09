import type { ComponentType } from 'react'
import BarChartCard from './cards/BarChartCard'
import ConfirmCard from './cards/ConfirmCard'
import FormCard from './cards/FormCard'
import NoticeCard from './cards/NoticeCard'
import TableCard from './cards/TableCard'
import UnknownCard from './cards/UnknownCard'
import type { CardProps } from './types'

const registry: Record<string, ComponentType<CardProps>> = {
  form: FormCard,
  table: TableCard,
  'chart.bar': BarChartCard,
  confirm: ConfirmCard,
  notice: NoticeCard,
}

export default function GenUiRenderer(props: CardProps) {
  const Card = registry[props.component.type]
  return Card ? <Card {...props} /> : <UnknownCard {...props} />
}
