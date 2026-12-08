// Teste de carga do Inventarium. Uso: veja docs/wiki/Relatorio-de-Testes-de-Carga.md e run.sh.
//   BASE_URL      URL da API
//   CENARIO       smoke | baixa | media | limite | pico | estresse
//   SENHA_GESTOR  senha da conta teste.gestor (so por variavel de ambiente)
//   INVENTARIO_ID inventario de carga criado por dados.mjs (opcional: usa o primeiro do usuario)
import http from "k6/http";
import { check, fail } from "k6";
import { Counter, Trend } from "k6/metrics";
import { PERFIS, requisicoesAproximadas, sortearOperacao } from "./lib/perfis.js";
import { OPERACOES } from "./lib/jornada.js";

const CENARIO = __ENV.CENARIO || "smoke";
const BASE_URL = (__ENV.BASE_URL || "http://localhost:8080").replace(/\/$/, "");
const perfil = PERFIS[CENARIO];
if (!perfil) throw new Error(`CENARIO desconhecido: ${CENARIO}`);

const errosServidor = new Counter("erros_servidor");
const bloqueios = new Counter("bloqueios_429");
const latenciaAtendidas = new Trend("latencia_atendidas", true);

// No pico, o 429 do WAF/Nginx e a protecao funcionando, nao uma falha.
if (perfil.limitado) {
  http.setResponseCallback(http.expectedStatuses({ min: 200, max: 399 }, 429));
}

const metas = {
  checks: ["rate>0.99"],
  latencia_atendidas: ["p(95)<1500"],
  http_req_failed: ["rate<0.01"],
  erros_servidor: [perfil.limitado ? "count==0" : "count<100000"],
};
if (CENARIO === "estresse") {
  // O objetivo e achar o ponto de ruptura: interrompe quando o sistema ja degradou muito.
  metas.http_req_failed = [{ threshold: "rate<0.10", abortOnFail: true, delayAbortEval: "1m" }];
  metas.latencia_atendidas = [{ threshold: "p(95)<5000", abortOnFail: true, delayAbortEval: "1m" }];
}

export const options = {
  scenarios: {
    [CENARIO]: {
      executor: "ramping-arrival-rate",
      startRate: perfil.inicial,
      timeUnit: "1s",
      stages: perfil.estagios,
      preAllocatedVUs: 50,
      maxVUs: 600,
    },
  },
  thresholds: metas,
  summaryTrendStats: ["avg", "min", "med", "p(90)", "p(95)", "p(99)", "max"],
};

export function setup() {
  if (!__ENV.SENHA_GESTOR) fail("defina SENHA_GESTOR");
  const login = http.post(
    `${BASE_URL}/auth/login`,
    JSON.stringify({ username: "teste.gestor", password: __ENV.SENHA_GESTOR }),
    { headers: { "Content-Type": "application/json" }, tags: { name: "setup" } },
  );
  if (login.status !== 200) fail(`login falhou: HTTP ${login.status}`);
  const token = login.json("token");
  const auth = { headers: { Authorization: `Bearer ${token}` }, tags: { name: "setup" } };

  const setorId = http.get(`${BASE_URL}/auth/me`, auth).json("sectorIds.0");
  let inventarioId = __ENV.INVENTARIO_ID;
  if (!inventarioId) {
    inventarioId = http.get(`${BASE_URL}/inventory/user-inventories`, auth).json("0.id");
  }
  if (!setorId || !inventarioId) fail("conta de teste sem setor ou sem inventario");

  const resposta = http.get(
    `${BASE_URL}/inventory/inventory-items?inventoryId=${inventarioId}&page=0&pageSize=200`,
    auth,
  );
  const corpo = resposta.json();
  const itens = (Array.isArray(corpo) ? corpo : corpo.content || []).map((item) => item.id);
  if (itens.length === 0) fail(`inventario ${inventarioId} sem itens`);

  return { token, setorId, inventarioId, itens, inicio: new Date().toISOString() };
}

export default function (ctx) {
  const resposta = OPERACOES[sortearOperacao(Math.random())](BASE_URL, ctx);
  if (resposta.status >= 500 || resposta.status === 0) errosServidor.add(1);
  if (resposta.status === 429) bloqueios.add(1);
  if (resposta.status === 200) latenciaAtendidas.add(resposta.timings.duration);
  check(resposta, {
    "resposta esperada": (r) => r.status === 200 || (perfil.limitado && r.status === 429),
  });
}

export function handleSummary(data) {
  const resumo = {
    cenario: CENARIO,
    descricao: perfil.descricao,
    alvo: BASE_URL,
    requisicoesPlanejadas: requisicoesAproximadas(perfil),
    inicio: data.setup_data ? data.setup_data.inicio : null,
    fim: new Date().toISOString(),
    metricas: data.metrics,
  };
  const m = data.metrics;
  const valor = (nome, chave) => (m[nome] && m[nome].values[chave] !== undefined ? m[nome].values[chave] : 0);
  const texto = [
    `cenario=${CENARIO} requisicoes=${valor("http_reqs", "count")} req/s=${valor("http_reqs", "rate").toFixed(1)}`,
    `p95_atendidas_ms=${valor("latencia_atendidas", "p(95)").toFixed(0)} falhas=${(valor("http_req_failed", "rate") * 100).toFixed(2)}%`,
    `429=${valor("bloqueios_429", "count")} erros_servidor=${valor("erros_servidor", "count")}`,
    "",
  ].join("\n");
  // O token do setup nunca vai para o arquivo: so as metricas.
  const saida = { stdout: texto };
  if (__ENV.SAIDA) saida[__ENV.SAIDA] = JSON.stringify(resumo, null, 2);
  return saida;
}
