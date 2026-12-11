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

test("o selo de cobertura e gerado e anexado a release com nome fixo", () => {
  const report = read(".github/workflows/test-report.yml");
  const readme = read("README.md");

  assert.match(job(report, "backend"), /--badge build\/coverage-backend\.json/);
  assert.match(job(release, "attach-test-report"), /gh release upload [^\n]*coverage-backend\.json|coverage-backend\.json[\s\S]*gh release upload/);
  // O shields.io bloqueia github.com em badge "endpoint": o README le a branch "badges" por raw.githubusercontent.com.
  assert.ok(readme.includes("raw.githubusercontent.com%2Fifpebj-ti%2Finventario-patrimonio-cces%2Fbadges%2Fcoverage-backend.json"));
  assert.doesNotMatch(readme, /endpoint[^)]*url=https%3A%2F%2Fgithub\.com/);
});

test("o job de selos escreve so na branch badges, sem checkout, e o README usa esses selos", () => {
  const badges = job(release, "publish-badges");
  const readme = read("README.md");

  assert.match(badges, /contents: write/);
  assert.doesNotMatch(badges, /actions\/checkout/);
  assert.match(badges, /branch=badges/);
  assert.match(badges, /coverage-backend\.json/);
  assert.match(badges, /deploy\.json/);
  assert.ok(readme.includes("raw.githubusercontent.com%2Fifpebj-ti%2Finventario-patrimonio-cces%2Fbadges%2Fdeploy.json"));
  // CI e DAST usam workflows que rodam na main; Quality e Security so rodam em PR e nao entram no README.
  assert.match(read(".github/workflows/test-report.yml"), /push:\s+branches:\s+- main/);
  assert.ok(readme.includes("test-report.yml?branch=main&event=push"));
  assert.doesNotMatch(readme, /workflows\/(quality|security-scans)\.yml\/badge\.svg/);
});

test("o gate do backend exige 90% de linhas e de ramos", () => {
  const gradle = read("backend/build.gradle");

  for (const counter of ["LINE", "BRANCH"]) {
    assert.match(gradle, new RegExp(`counter = '${counter}'\\s+value = 'COVEREDRATIO'\\s+minimum = 0\\.90`), counter);
  }
});

test("o selo de ramos e gerado, anexado, publicado e exibido no README", () => {
  const report = read(".github/workflows/test-report.yml");

  assert.match(job(report, "backend"), /--badge-branches build\/coverage-backend-branches\.json/);
  assert.match(job(release, "attach-test-report"), /coverage-backend-branches/);
  assert.match(job(release, "publish-badges"), /coverage-backend-branches/);
  assert.ok(read("README.md").includes("badges%2Fcoverage-backend-branches.json"));
});

test("a CI mede a cobertura do frontend com o gate", () => {
  assert.match(job(read(".github/workflows/quality.yml"), "frontend-tests"), /npm run test:coverage:all/);
  assert.match(job(read(".github/workflows/test-report.yml"), "frontend"), /npm run test:coverage:all/);
});

test("os selos do frontend sao gerados, publicados e exibidos no README", () => {
  const report = job(read(".github/workflows/test-report.yml"), "frontend");
  const readme = read("README.md");

  for (const name of ["coverage-frontend.json", "coverage-frontend-branches.json"]) {
    assert.ok(report.includes(name), name);
    assert.ok(job(release, "attach-test-report").includes(name), name);
    assert.ok(job(release, "publish-badges").includes(name), name);
    assert.ok(readme.includes(`badges%2F${name}`), name);
  }
});

test("lint, formatacao e testes bloqueiam o PR", () => {
  assert.doesNotMatch(read(".github/workflows/quality.yml"), /continue-on-error:\s*true/);
});

test("o selo de vulnerabilidades conta alertas altos e criticos do code scanning", () => {
  const badges = job(release, "publish-badges");

  assert.match(badges, /security-events: read/);
  assert.match(badges, /code-scanning\/alerts\?state=open/);
  assert.match(badges, /security_severity_level == "high"/);
  assert.match(badges, /security_severity_level == "critical"/);
  assert.match(badges, /put security-alerts\.json/);
  assert.ok(read("README.md").includes("badges%2Fsecurity-alerts.json"));
});
