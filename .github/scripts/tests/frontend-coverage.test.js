const assert = require("node:assert/strict");
const { readFileSync } = require("node:fs");
const path = require("node:path");
const test = require("node:test");
const { SourceMap } = require("node:module");

const root = path.resolve(__dirname, "../../..");
const read = (file) => readFileSync(path.join(root, file), "utf8").replace(/\r\n/g, "\n");
const { checkThresholds } = require("../../../frontend/tests/coverage-tools/gate.cjs");
const { identitySourceMap } = require("../../../frontend/tests/coverage-tools/source-map.cjs");

const summary = (lines, branches) => ({ total: { lines: { pct: lines }, branches: { pct: branches } } });

test("passa quando linhas e ramos alcancam o piso", () => {
  assert.deepEqual(checkThresholds(summary(50, 40), { lines: 50, branches: 40 }), []);
});

test("reprova a metrica que cair abaixo do piso", () => {
  const failures = checkThresholds(summary(49.9, 41), { lines: 50, branches: 40 });

  assert.equal(failures.length, 1);
  assert.match(failures[0], /linhas: 49\.9% abaixo do piso de 50%/);
});

test("reprova quando o relatorio nao traz a metrica", () => {
  assert.equal(checkThresholds({ total: {} }, { lines: 50, branches: 40 }).length, 2);
});

test("o piso versionado nunca passa da meta de 90%", () => {
  const thresholds = JSON.parse(read("frontend/tests/coverage-tools/thresholds.json"));

  for (const metric of ["lines", "branches"]) {
    assert.ok(thresholds[metric] > 0 && thresholds[metric] <= 90, metric);
  }
});

test("todos os specs usam a fixture que coleta a cobertura", () => {
  const { readdirSync } = require("node:fs");
  const dir = "frontend/tests/e2e";

  for (const name of readdirSync(path.join(root, dir)).filter((file) => file.endsWith(".spec.ts"))) {
    const spec = read(`${dir}/${name}`);
    assert.doesNotMatch(spec, /import \{[^}]*\btest\b[^}]*\} from '@playwright\/test'/, name);
  }
});

test("o mapa dos testes unitarios aponta cada posicao para ela mesma no original", () => {
  // Linhas longas (VLQ com continuacao), vazias e com CRLF.
  const content = `const a: number = 1\r\n\r\n${"x".repeat(80)}\nfim`;
  const payload = identitySourceMap("file:///x.ts", content);
  const map = new SourceMap(payload);

  assert.deepEqual(payload.sourcesContent, [content]);
  content.split("\n").forEach((text, line) => {
    for (let column = 0; column < text.length; column += 1) {
      const entry = map.findEntry(line, column);
      assert.deepEqual([entry.originalLine, entry.originalColumn], [line, column]);
    }
  });
});
