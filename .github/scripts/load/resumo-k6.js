#!/usr/bin/env node
// Transforma os JSON do k6 (e, se houver, <cenario>-servidor.json do Prometheus) em tabelas markdown.
//   node .github/scripts/load/resumo-k6.js <pasta-de-resultados>
const fs = require("node:fs");
const path = require("node:path");

const ORDEM = ["smoke", "baixa", "media", "limite", "pico", "estresse"];

function valor(resumo, metrica, chave) {
  const m = resumo.metricas[metrica];
  return m && m.values[chave] !== undefined ? m.values[chave] : 0;
}

function metasAtendidas(resumo) {
  return Object.values(resumo.metricas).every((m) => Object.values(m.thresholds || {}).every((t) => t.ok));
}

function linhaCliente(r) {
  const ms = (v) => `${Math.round(v)} ms`;
  return [
    r.cenario,
    Math.round(valor(r, "http_reqs", "count")),
    valor(r, "http_reqs", "rate").toFixed(1),
    ms(valor(r, "latencia_atendidas", "med")),
    ms(valor(r, "latencia_atendidas", "p(95)")),
    ms(valor(r, "latencia_atendidas", "p(99)")),
    `${(valor(r, "http_req_failed", "rate") * 100).toFixed(2)}%`,
    Math.round(valor(r, "bloqueios_429", "count")),
    Math.round(valor(r, "erros_servidor", "count")),
    metasAtendidas(r) ? "Sim" : "Não",
  ];
}

function maximo(serie) {
  const pontos = ((serie && serie.data && serie.data.result) || []).flatMap((s) => s.values || []);
  const numeros = pontos.map(([, v]) => Number(v)).filter(Number.isFinite);
  return numeros.length ? Math.max(...numeros) : null;
}

function linhaServidor(cenario, servidor) {
  const f = (nome, formato) => {
    const v = maximo(servidor[nome]);
    return v === null ? "-" : formato(v);
  };
  return [
    cenario,
    f("req_por_segundo", (v) => v.toFixed(1)),
    f("p95_segundos", (v) => `${Math.round(v * 1000)} ms`),
    f("cpu_vm_app_percentual", (v) => `${Math.round(v)}%`),
    f("memoria_vm_app_percentual", (v) => `${Math.round(v)}%`),
    f("hikari_ativas", (v) => String(Math.round(v))),
    f("hikari_pendentes", (v) => String(Math.round(v))),
    f("heap_bytes", (v) => `${Math.round(v / 1048576)} MiB`),
    f("nginx_429_por_segundo", (v) => v.toFixed(1)),
  ];
}

function tabela(cabecalho, linhas) {
  return [
    `| ${cabecalho.join(" | ")} |`,
    `| ${cabecalho.map(() => "---").join(" | ")} |`,
    ...linhas.map((l) => `| ${l.join(" | ")} |`),
  ].join("\n");
}

function gerar(resumos, servidores = {}) {
  const ordenados = [...resumos].sort((a, b) => ORDEM.indexOf(a.cenario) - ORDEM.indexOf(b.cenario));
  const partes = [
    "### Medido pelo k6 (cliente)",
    "",
    tabela(
      ["Cenário", "Requisições", "req/s", "p50", "p95", "p99", "Falhas", "429", "5xx", "Metas atendidas"],
      ordenados.map(linhaCliente),
    ),
  ];
  const comServidor = ordenados.filter((r) => servidores[r.cenario]);
  if (comServidor.length) {
    partes.push(
      "",
      "### Medido no servidor (máximos da janela, Prometheus)",
      "",
      tabela(
        ["Cenário", "req/s no backend", "p95 do backend", "CPU da VM", "Memória da VM", "Conexões ativas", "Conexões esperando", "Heap", "429/s no Nginx"],
        comServidor.map((r) => linhaServidor(r.cenario, servidores[r.cenario])),
      ),
    );
  }
  return `${partes.join("\n")}\n`;
}

function carregar(pasta) {
  const resumos = [];
  const servidores = {};
  for (const nome of fs.readdirSync(pasta).filter((n) => n.endsWith(".json"))) {
    const dados = JSON.parse(fs.readFileSync(path.join(pasta, nome), "utf8"));
    if (nome.endsWith("-servidor.json")) servidores[nome.replace("-servidor.json", "")] = dados;
    else if (dados.metricas) resumos.push(dados);
  }
  return { resumos, servidores };
}

if (require.main === module) {
  const pasta = process.argv[2];
  if (!pasta) {
    console.error("uso: resumo-k6.js <pasta-de-resultados>");
    process.exit(2);
  }
  const { resumos, servidores } = carregar(pasta);
  process.stdout.write(gerar(resumos, servidores));
}

module.exports = { gerar, metasAtendidas };
