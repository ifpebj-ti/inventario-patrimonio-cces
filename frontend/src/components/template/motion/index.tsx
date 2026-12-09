'use client'

import { JSX } from 'react'

type Props = {
  children: JSX.Element
}

// Sem animação de transição: aplicar um efeito (deslize/fade) ao app inteiro a cada troca
// de rota fazia a tela "tremer" e recriava a sidebar, fechando o menu de inventários.
export default function MotionWrapper({ children }: Props): JSX.Element {
  return children
}
