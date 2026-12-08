// Perfis de carga e mix da jornada. Sem imports do k6, para o teste em node conseguir ler.
// Cada iteracao faz exatamente UMA requisicao, entao a taxa configurada e a taxa em req/s.

export const MIX = [
  { operacao: "sessao", peso: 20 },
  { operacao: "listarInventarios", peso: 20 },
  { operacao: "detalheInventario", peso: 10 },
  { operacao: "itensDoInventario", peso: 10 },
  { operacao: "salasDoSetor", peso: 10 },
  { operacao: "item", peso: 20 },
  { operacao: "validarPlanilha", peso: 7 },
  { operacao: "etiquetasPdf", peso: 3 },
];

// `limitado`: o cenario passa de proposito dos limites do Nginx/WAF, entao 429 e resposta esperada.
export const PERFIS = {
  smoke: { descricao: "Verificacao rapida", limitado: false, inicial: 2, estagios: [{ duration: "50s", target: 2 }] },
  baixa: { descricao: "Carga baixa", limitado: false, inicial: 5, estagios: [{ duration: "5m", target: 5 }] },
  media: { descricao: "Carga media", limitado: false, inicial: 15, estagios: [{ duration: "10m", target: 15 }] },
  // Fica entre o limite do Nginx (20 req/s) e o do WAF (30 req/s) pelo tempo que o alerta
  // NginxRateLimitAcionado precisa para disparar no Discord.
  limite: { descricao: "Sustentado acima do limite do Nginx", limitado: true, inicial: 28, estagios: [{ duration: "5m", target: 28 }] },
  pico: {
    descricao: "Pico acima dos limites de borda",
    limitado: true,
    inicial: 5,
    estagios: [
      { duration: "30s", target: 5 },
      { duration: "20s", target: 100 },
      { duration: "90s", target: 100 },
      { duration: "20s", target: 5 },
      { duration: "30s", target: 5 },
    ],
  },
  estresse: {
    descricao: "Estresse do backend (exige a excecao temporaria de limite)",
    limitado: false,
    inicial: 10,
    estagios: [
      { duration: "2m", target: 25 },
      { duration: "3m", target: 50 },
      { duration: "3m", target: 100 },
      { duration: "3m", target: 150 },
      { duration: "3m", target: 200 },
      { duration: "1m", target: 10 },
    ],
  },
};

function segundos(duracao) {
  const valor = Number(duracao.slice(0, -1));
  return duracao.endsWith("m") ? valor * 60 : valor;
}

/** Numero aproximado de requisicoes de um perfil (area sob a curva de chegada). */
export function requisicoesAproximadas(perfil) {
  let anterior = perfil.inicial;
  let total = 0;
  for (const { duration, target } of perfil.estagios) {
    total += ((anterior + target) / 2) * segundos(duration);
    anterior = target;
  }
  return Math.round(total);
}

export function sortearOperacao(aleatorio) {
  const total = MIX.reduce((soma, item) => soma + item.peso, 0);
  let ponto = aleatorio * total;
  for (const item of MIX) {
    ponto -= item.peso;
    if (ponto < 0) return item.operacao;
  }
  return MIX[MIX.length - 1].operacao;
}
