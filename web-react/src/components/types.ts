import type { ActionEvent, UiComponent } from '../lib/genui'

export interface CardProps {
  component: UiComponent
  disabled?: boolean
  onAction: (event: ActionEvent) => void
}
