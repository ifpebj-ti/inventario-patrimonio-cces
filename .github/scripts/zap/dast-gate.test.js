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

test("o scan roda em PR que muda o backend", () => {
  assert.match(workflow, /pull_request:\n\s+paths:\n(?:\s+- .*\n)*?\s+- "backend\/\*\*"/);
});
