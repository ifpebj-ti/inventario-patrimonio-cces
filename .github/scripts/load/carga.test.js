const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const { pathToFileURL } = require("node:url");
const { gerar, metasAtendidas } = require("./resumo-k6");

const root = path.resolve(__dirname, "../../..");
const ler = (arquivo) => fs.readFileSync(path.join(root, arquivo), "utf8");

// O modulo dos perfis e ES module sem imports do k6; importado por data URL para o node aceitar.
const perfis = () =>
  import(`data:text/javascript;base64,${Buffer.from(ler("tests/load/lib/perfis.js")).toString("base64")}`);

test("the journey never calls endpoints that write permanent data or send e-mail", () => {
  const jornada = ler("tests/load/lib/jornada.js").replace(/\/\/.*$/gm, "");
  for (const proibido of [/\/validate`/, /not-found/, /add-items/, /export-sheet/, /send-email/, /http\.(del|patch|put)\b/]) {
    assert.doesNotMatch(jornada, proibido);
  }
});

test("scenarios cover the request volumes asked by the course (100, 1000 and 10000)", async () => {
  const { PERFIS, requisicoesAproximadas } = await perfis();
  assert.equal(requisicoesAproximadas(PERFIS.smoke), 100);
  assert.equal(requisicoesAproximadas(PERFIS.baixa), 1500);
  assert.equal(requisicoesAproximadas(PERFIS.media), 9000);
  assert.ok(requisicoesAproximadas(PERFIS.pico) >= 10000);
});

test("only the rate limit and spike scenarios exceed the edge limits without the exemption", async () => {
  const { PERFIS } = await perfis();
  for (const nome of ["smoke", "baixa", "media"]) {
    const maior = Math.max(PERFIS[nome].inicial, ...PERFIS[nome].estagios.map((e) => e.target));
    assert.ok(maior < 20, `${nome} passa do limite de 20 req/s do Nginx`);
    assert.equal(PERFIS[nome].limitado, false);
  }
  assert.equal(PERFIS.pico.limitado, true);
  assert.equal(PERFIS.limite.limitado, true);
  // Acima do Nginx (20 req/s) e abaixo do WAF (1800 por minuto), por mais de 4 minutos.
  assert.ok(PERFIS.limite.inicial > 20 && PERFIS.limite.inicial * 60 < 1800);
  assert.equal(PERFIS.limite.estagios[0].duration, "5m");
});

test("every weighted operation exists and the mix adds up to 100", async () => {
  const { MIX, sortearOperacao } = await perfis();
  const jornada = ler("tests/load/lib/jornada.js");
  assert.equal(MIX.reduce((s, i) => s + i.peso, 0), 100);
  for (const { operacao } of MIX) assert.match(jornada, new RegExp(`\\n  ${operacao}:`));
  assert.equal(sortearOperacao(0), MIX[0].operacao);
  assert.equal(sortearOperacao(0.999999), MIX[MIX.length - 1].operacao);
});

test("no password or token is stored in the load test files", () => {
  for (const arquivo of ["cenarios.js", "dados.mjs", "run.sh"]) {
    assert.doesNotMatch(ler(`tests/load/${arquivo}`), /(SENHA_GESTOR|password)\s*[:=]\s*["'][^"'$]{6,}["']/);
  }
});

const resumo = (cenario, ok) => ({
  cenario,
  metricas: {
    http_reqs: { values: { count: 1500, rate: 5 } },
    latencia_atendidas: { values: { med: 20, "p(95)": 80.4, "p(99)": 150 }, thresholds: { "p(95)<1500": { ok } } },
    http_req_failed: { values: { rate: 0.001 } },
  },
});

test("the report table orders scenarios and flags missed targets", () => {
  const texto = gerar([resumo("media", false), resumo("baixa", true)]);
  assert.ok(texto.indexOf("| baixa |") < texto.indexOf("| media |"));
  assert.match(texto, /\| baixa \| 1500 \| 5\.0 \| 20 ms \| 80 ms \| 150 ms \| 0\.10% \| 0 \| 0 \| Sim \|/);
  assert.match(texto, /\| media .*\| Não \|/);
  assert.equal(metasAtendidas(resumo("x", false)), false);
});

test("server metrics are summarised by their maximum in the window", () => {
  const servidor = {
    cpu_vm_app_percentual: { data: { result: [{ values: [[1, "10"], [2, "87.6"]] }] } },
  };
  assert.match(gerar([resumo("baixa", true)], { baixa: servidor }), /\| baixa \| - \| - \| 88% \|/);
});
