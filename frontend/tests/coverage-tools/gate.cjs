// Gate em catraca: a cobertura nao pode cair abaixo do piso de thresholds.json. O piso sobe junto
// com os testes novos ate a meta de 90%.
const LABELS = { lines: 'linhas', branches: 'ramos' }

function checkThresholds(summary, thresholds) {
  return Object.entries(LABELS).flatMap(([metric, label]) => {
    const pct = summary.total?.[metric]?.pct
    if (typeof pct !== 'number') return [`${label}: sem medicao no relatorio`]
    if (pct >= thresholds[metric]) return []
    return [`${label}: ${pct}% abaixo do piso de ${thresholds[metric]}%`]
  })
}

module.exports = { checkThresholds }
