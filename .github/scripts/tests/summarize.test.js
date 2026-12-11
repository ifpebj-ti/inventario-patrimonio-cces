const assert = require("node:assert/strict");
const fs = require("node:fs");
const os = require("node:os");
const path = require("node:path");
const test = require("node:test");

const { parseArgs, readJUnit, readJaCoCo, buildSummary } = require("./summarize");

function tempDir(files) {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), "summarize-"));
  for (const [name, content] of Object.entries(files)) {
    const file = path.join(root, name);
    fs.mkdirSync(path.dirname(file), { recursive: true });
    fs.writeFileSync(file, content);
  }
  return root;
}

const GRADLE = `<?xml version="1.0" encoding="UTF-8"?>
<testsuite name="A" tests="3">
  <testcase name="ok a -> b" classname="A" time="1.5"/>
  <testcase name="quebra" classname="A" time="0.5"><failure message="x">stack</failure></testcase>
  <testcase name="pulado" classname="A" time="0"><skipped/></testcase>
  <system-out><![CDATA[<testcase name="falso"><error/></testcase>]]></system-out>
</testsuite>`;

// O reporter junit do node:test coloca testcases soltos, sem testsuite.
const NODE = `<?xml version="1.0" encoding="utf-8"?>
<testsuites>
  <testcase name="um" time="0.25" classname="test"/>
  <testcase name="dois" time="0.25" classname="test">
    <error message="y"/>
  </testcase>
</testsuites>`;

test("soma testcases de varios arquivos e ignora o que esta em CDATA", () => {
  const root = tempDir({ "a/gradle.xml": GRADLE, "b/node.xml": NODE, "c.html": "<testcase/>" });

  assert.deepEqual(readJUnit(root), { tests: 5, failures: 2, skipped: 1, seconds: 2.5 });
});

test("aceita um arquivo unico e devolve null quando nao ha relatorio", () => {
  const root = tempDir({ "node.xml": NODE });

  assert.equal(readJUnit(path.join(root, "node.xml")).tests, 2);
  assert.equal(readJUnit(path.join(root, "nao-existe.xml")), null);
  assert.equal(readJUnit(tempDir({})), null);
});

test("le a cobertura total (ultimos contadores do XML do JaCoCo)", () => {
  const root = tempDir({
    "reports/jacocoTestReport.xml":
      '<report><package><counter type="LINE" missed="9" covered="1"/></package>' +
      '<counter type="LINE" missed="10" covered="90"/><counter type="BRANCH" missed="1" covered="3"/></report>',
  });

  assert.deepEqual(readJaCoCo(root), { line: 90, branch: 75 });
  assert.equal(readJaCoCo(tempDir({})), null);
});

test("monta a tabela, o total e a cobertura", () => {
  const root = tempDir({
    "node.xml": NODE,
    "jacocoTestReport.xml": '<report><counter type="LINE" missed="1" covered="9"/></report>',
  });

  const text = buildSummary({
    title: "Testes",
    suites: [
      { name: "Scripts", path: path.join(root, "node.xml") },
      { name: "Backend", path: path.join(root, "vazio") },
    ],
    jacoco: root,
  });

  assert.match(text, /^## Testes\n/);
  assert.match(text, /\| Scripts \| 2 \| 1 \| 0 \| 0,5 s \|/);
  assert.match(text, /\| Backend \| sem relatório \| - \| - \| - \|/);
  assert.match(text, /\| \*\*Total\*\* \| 2 \| 1 \| 0 \| 0,5 s \|/);
  assert.match(text, /Cobertura de linhas do backend: 90,0%/);
});

test("interpreta os argumentos da linha de comando", () => {
  assert.deepEqual(parseArgs(["--title", "T", "--suite", "A=x/y.xml", "--jacoco", "d"]), {
    title: "T",
    suites: [{ name: "A", path: "x/y.xml" }],
    jacoco: "d",
  });
  assert.throws(() => parseArgs(["--suite", "sem-caminho"]), /nome=caminho/);
  assert.throws(() => parseArgs(["--outro", "1"]), /desconhecido/);
});

test("selo de cobertura no formato endpoint do shields, com cor pela meta", () => {
  const { buildBadge } = require("./summarize");

  assert.deepEqual(buildBadge({ line: 94.14, branch: 80 }), {
    schemaVersion: 1,
    label: "cobertura backend (linhas)",
    message: "94.1%",
    color: "brightgreen",
  });
  assert.equal(buildBadge({ line: 85 }).color, "green");
  assert.equal(buildBadge({ line: 72 }).color, "yellow");
  assert.equal(buildBadge({ line: 40 }).color, "red");
});

test("selo de ramos usa o contador de branches", () => {
  const { buildBadge } = require("./summarize");

  assert.deepEqual(buildBadge({ line: 96.4, branch: 82.9 }, "branch"), {
    schemaVersion: 1,
    label: "cobertura backend (ramos)",
    message: "82.9%",
    color: "green",
  });
  assert.equal(buildBadge({ line: 96.4, branch: null }, "branch"), null);
});

test("sem cobertura medida nao ha selo", () => {
  const { buildBadge } = require("./summarize");

  assert.equal(buildBadge(null), null);
  assert.equal(buildBadge({ line: null }), null);
});

test("--badge grava o arquivo do selo junto com o resumo", () => {
  const { execFileSync } = require("node:child_process");
  const root = tempDir({
    "jacoco/jacocoTestReport.xml": '<report><counter type="LINE" missed="1" covered="9"/></report>',
  });
  const badge = path.join(root, "badge.json");

  execFileSync(process.execPath, [
    path.join(__dirname, "summarize.js"),
    "--jacoco",
    path.join(root, "jacoco"),
    "--badge",
    badge,
  ]);

  assert.equal(JSON.parse(fs.readFileSync(badge, "utf8")).message, "90.0%");
});

test("--badge-branches grava o selo de ramos", () => {
  const { execFileSync } = require("node:child_process");
  const root = tempDir({
    "jacoco/jacocoTestReport.xml":
      '<report><counter type="LINE" missed="1" covered="9"/><counter type="BRANCH" missed="1" covered="3"/></report>',
  });
  const badge = path.join(root, "ramos.json");

  execFileSync(process.execPath, [
    path.join(__dirname, "summarize.js"),
    "--jacoco",
    path.join(root, "jacoco"),
    "--badge-branches",
    badge,
  ]);

  assert.equal(JSON.parse(fs.readFileSync(badge, "utf8")).message, "75.0%");
});

const SUMMARY = JSON.stringify({ total: { lines: { pct: 41.5 }, branches: { pct: 30 } } });

test("le o resumo de cobertura do frontend (json-summary)", () => {
  const { readCoverageSummary } = require("./summarize");
  const root = tempDir({ "coverage-summary.json": SUMMARY });

  assert.deepEqual(readCoverageSummary(path.join(root, "coverage-summary.json")), { line: 41.5, branch: 30 });
  assert.equal(readCoverageSummary(path.join(root, "nao-existe.json")), null);
});

test("mostra a cobertura do frontend no resumo", () => {
  const root = tempDir({ "coverage-summary.json": SUMMARY });

  const text = buildSummary({ title: "T", suites: [], frontendCoverage: path.join(root, "coverage-summary.json") });

  assert.match(text, /Cobertura de linhas do frontend: 41,5% \(ramos: 30,0%\)/);
});

test("--frontend-coverage grava os selos do frontend", () => {
  const { execFileSync } = require("node:child_process");
  const root = tempDir({ "coverage-summary.json": SUMMARY });
  const [lines, branches] = [path.join(root, "l.json"), path.join(root, "r.json")];

  execFileSync(process.execPath, [
    path.join(__dirname, "summarize.js"),
    "--frontend-coverage",
    path.join(root, "coverage-summary.json"),
    "--badge",
    lines,
    "--badge-branches",
    branches,
  ]);

  assert.equal(JSON.parse(fs.readFileSync(lines, "utf8")).label, "cobertura frontend (linhas)");
  assert.deepEqual(JSON.parse(fs.readFileSync(branches, "utf8")), {
    schemaVersion: 1,
    label: "cobertura frontend (ramos)",
    message: "30.0%",
    color: "red",
  });
});
