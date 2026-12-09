// A API devolve o valor do item já formatado ("R$ 600,00"), mas aceita número ao salvar.
// Aqui o texto digitado ou recebido vira número, e o número vira o texto do campo de edição.

// Aceita "R$ 1.234,56", "1234,56", "1234.56", "600" e "4.500". Devolve null se não for um valor.
export const parseMoney = (text: string | number | null | undefined) => {
  if (typeof text === 'number') return Number.isFinite(text) ? text : null
  const raw = (text ?? '').replace(/R\$/gi, '').replace(/\s/g, '')
  if (!/^\d[\d.,]*$/.test(raw)) return null
  let normalized: string
  if (raw.includes(',')) {
    // Vírgula é o decimal; pontos são separador de milhar.
    normalized = raw.replace(/\./g, '').replace(',', '.')
  } else if (/^\d{1,3}(\.\d{3})+$/.test(raw)) {
    // "4.500": ponto de milhar, sem decimais.
    normalized = raw.replace(/\./g, '')
  } else {
    normalized = raw
  }
  const value = Number(normalized)
  return Number.isFinite(value) ? value : null
}

// Valor inicial do campo de edição: "R$ 600,00" -> "600,00"; sem valor -> ''.
export const moneyInputValue = (price: string | number | null | undefined) => {
  const value = parseMoney(price)
  if (value === null) return ''
  return value.toLocaleString('pt-BR', {
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
    useGrouping: false,
  })
}

// Texto de exibição: "R$ 600,00".
export const formatMoney = (price: string | number | null | undefined) => {
  const value = parseMoney(price)
  if (value === null) return '—'
  return value.toLocaleString('pt-BR', { style: 'currency', currency: 'BRL' })
}
