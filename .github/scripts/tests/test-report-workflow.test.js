const assert = require("node:assert/strict");
const { readFileSync } = require("node:fs");
const path = require("node:path");
const test = require("node:test");

const read = (file) =>
  readFileSync(path.resolve(__dirname, "../../..", file), "utf8").replace(/\r\n/g, "\n");

// Bloco de um job: da sua chave ate a proxima chave com o mesmo recuo.
const job = (workflow, name) => {
  const block = new RegExp(`^  ${name}:\\n([\\s\\S]*?)(?=^  [\\w-]+:\\n|(?![\\s\\S]))`, "m").exec(workflow);
  assert.ok(block, `job ${name} ausente`);
  return block[1];
};

const release = read(".github/workflows/release.yml");

test("o deploy nao depende dos testes do relatorio", () => {
  assert.doesNotMatch(job(release, "deploy-production"), /test-report/);
});

test("so o job que anexa o relatorio escreve no repositorio", () => {
  assert.match(job(release, "test-report"), /contents: read/);
  assert.doesNotMatch(job(release, "test-report"), /write/);
  assert.match(job(release, "attach-test-report"), /contents: write/);
  assert.doesNotMatch(read(".github/workflows/test-report.yml"), /: write/);
});

test("o relatorio nao faz checkout de ref informada por quem dispara", () => {
  const report = read(".github/workflows/test-report.yml");

  assert.doesNotMatch(report, /inputs\./);
  assert.match(report, /ref: \$\{\{ github\.event_name == 'pull_request_target' && 'main' \|\| '' \}\}/);
});

test("os checks obrigatorios do ruleset mantem o nome", () => {
  const quality = read(".github/workflows/quality.yml");

  for (const name of ["Secret scan", "Commit messages", "Backend format and tests"]) {
    assert.ok(quality.includes(`name: ${name}\n`), name);
  }
});

test("os testes dos scripts rodam quando um Dockerfile muda", () => {
  const infra = read(".github/workflows/infra-ci.yml");

  assert.match(infra, /- "backend\/Dockerfile"/);
  assert.match(infra, /- "frontend\/Dockerfile"/);
});

test("o job que baixa artefatos nao faz checkout nem executa codigo do repositorio", () => {
  const bundle = job(read(".github/workflows/test-report.yml"), "bundle");

  assert.match(bundle, /path: \$\{\{ runner\.temp \}\}\/test-report/);
  assert.doesNotMatch(bundle, /actions\/checkout/);
  assert.doesNotMatch(bundle, /summarize[.]js|gradlew|npm (run|ci)|npx /);
});

test("cada suite gera o proprio resumo, mesmo quando falha", () => {
  const report = read(".github/workflows/test-report.yml");

  for (const name of ["backend", "frontend", "scripts"]) {
    const block = job(report, name);
    assert.match(block, /- name: Summarize [a-z ]+ results\s+if: always\(\)/, name);
    assert.match(block, /RESUMO-\d-/, name);
  }
});
