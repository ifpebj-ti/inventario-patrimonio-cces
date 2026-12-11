const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const test = require("node:test");

const read = (file) =>
  fs.readFileSync(path.resolve(__dirname, "../../..", file), "utf8").replace(/\r\n/g, "\n");

const workflow = read(".github/workflows/dast.yml");
const rules = new Map(
  read(".zap/rules.tsv")
    .split("\n")
    .filter((line) => line && !line.startsWith("#"))
    .map((line) => line.split("\t"))
    .map(([id, action]) => [id, action]),
);

test("o scan ativo reprova a execucao: sem continue-on-error", () => {
  assert.doesNotMatch(workflow, /^\s*continue-on-error:\s*true/m);
  assert.doesNotMatch(workflow, /zap-api-scan\.py[\s\S]*?\|\|\s*true/);
});

test("injecoes e execucao remota sao FAIL", () => {
  // path traversal, RFI, XSS, SQLi, injecao de codigo e de comando, XXE, SSTI, Log4Shell, Spring4Shell
  for (const id of ["6", "7", "40012", "40014", "40018", "90019", "90020", "90023", "90035", "40043", "40045"]) {
    assert.equal(rules.get(id), "FAIL", `regra ${id}`);
  }
});

test("toda linha de regra tem id numerico e acao valida", () => {
  assert.ok(rules.size > 0);
  for (const [id, action] of rules) {
    assert.match(id, /^\d+$/);
    assert.ok(["IGNORE", "INFO", "WARN", "FAIL"].includes(action), `${id}: ${action}`);
  }
});

// Check obrigatorio precisa reportar em todo PR: o filtro e no job, nao no workflow.
test("o workflow roda em todo PR, sem filtro de caminho", () => {
  assert.doesNotMatch(workflow, /^\s+paths(-ignore)?:/m);
  assert.match(workflow, /needs: changes\n\s+if: needs\.changes\.outputs\.scan == 'true'/);
});

test("o scan roda quando muda o backend ou a configuracao do ZAP", () => {
  const pattern = /grep -Eq '([^']+)'/.exec(workflow);
  assert.ok(pattern, "filtro de caminhos ausente");
  const scope = new RegExp(pattern[1]);

  for (const file of ["backend/build.gradle", ".zap/rules.tsv", "docker-compose.yml", ".github/workflows/dast.yml"]) {
    assert.match(file, scope);
  }
  for (const file of ["frontend/src/app/page.tsx", "docs/wiki/Home.md", "docker-compose.production.yml"]) {
    assert.doesNotMatch(file, scope);
  }
});
