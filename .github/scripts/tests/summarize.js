// Resume relatorios JUnit (Gradle, Playwright e node:test) e o XML do JaCoCo em Markdown, para o
// resumo do job no GitHub Actions e para o pacote anexado a cada release.
//
// Uso: node summarize.js [--title T] --suite "Nome=arquivo-ou-diretorio" ... [--jacoco diretorio]
//        [--badge arquivo.json] [--badge-branches arquivo.json]
//        (selos de cobertura de linhas e de ramos do README, no formato "endpoint" do shields.io)
const fs = require("node:fs");
const path = require("node:path");

const ATTRIBUTES = '((?:\\s+[\\w:.-]+="[^"]*")*)';
const TESTCASE = new RegExp(`<testcase\\b${ATTRIBUTES}\\s*(?:/>|>([\\s\\S]*?)</testcase>)`, "g");

function listFiles(target) {
  if (!fs.existsSync(target)) return [];
  if (!fs.statSync(target).isDirectory()) return [target];
  return fs
    .readdirSync(target)
    .sort()
    .flatMap((name) => listFiles(path.join(target, name)));
}

// CDATA e comentarios podem conter texto parecido com XML (saida dos testes).
function readXml(file) {
  let xml = fs.readFileSync(file, "utf8");
  let previous;
  // Repete ate estabilizar: remover um trecho pode formar outro marcador.
  do {
    previous = xml;
    xml = xml.replace(/<!\[CDATA\[[\s\S]*?\]\]>|<!--[\s\S]*?-->/g, "");
  } while (xml !== previous);
  return xml;
}

function readJUnit(target) {
  const total = { tests: 0, failures: 0, skipped: 0, seconds: 0 };

  for (const file of listFiles(target).filter((name) => name.endsWith(".xml"))) {
    for (const [, attributes, body = ""] of readXml(file).matchAll(TESTCASE)) {
      total.tests += 1;
      if (/<(failure|error)\b/.test(body)) total.failures += 1;
      else if (/<skipped\b/.test(body)) total.skipped += 1;
      total.seconds += Number(/\stime="([^"]*)"/.exec(attributes)?.[1]) || 0;
    }
  }

  return total.tests > 0 ? total : null;
}

function readJaCoCo(target) {
  const file = listFiles(target).find((name) => path.basename(name) === "jacocoTestReport.xml");
  if (!file) return null;

  const xml = readXml(file);
  const percent = (type) => {
    // Os contadores do relatorio inteiro vem depois dos de cada pacote.
    const counters = [...xml.matchAll(new RegExp(`<counter type="${type}" missed="(\\d+)" covered="(\\d+)"`, "g"))];
    const last = counters.at(-1);
    if (!last) return null;
    const [missed, covered] = [Number(last[1]), Number(last[2])];
    return missed + covered === 0 ? null : (covered / (missed + covered)) * 100;
  };

  return { line: percent("LINE"), branch: percent("BRANCH") };
}

const decimal = (value) => value.toFixed(1).replace(".", ",");

function buildSummary({ title, suites, jacoco }) {
  const lines = [`## ${title}`, "", "| Suíte | Testes | Falhas | Ignorados | Tempo |", "| --- | --- | --- | --- | --- |"];
  const total = { tests: 0, failures: 0, skipped: 0, seconds: 0 };
  const row = (name, data) =>
    `| ${name} | ${data.tests} | ${data.failures} | ${data.skipped} | ${decimal(data.seconds)} s |`;

  for (const suite of suites) {
    const result = readJUnit(suite.path);
    if (!result) {
      lines.push(`| ${suite.name} | sem relatório | - | - | - |`);
      continue;
    }
    for (const key of Object.keys(total)) total[key] += result[key];
    lines.push(row(suite.name, result));
  }
  lines.push(row("**Total**", total));

  const coverage = jacoco ? readJaCoCo(jacoco) : null;
  if (jacoco) {
    lines.push("");
    if (coverage?.line == null) {
      lines.push("Cobertura do backend: não medida nesta execução.");
    } else {
      const branch = coverage.branch == null ? "" : ` (ramos: ${decimal(coverage.branch)}%)`;
      lines.push(`Cobertura de linhas do backend: ${decimal(coverage.line)}%${branch}.`);
    }
  }

  return `${lines.join("\n")}\n`;
}

const BADGE_LABELS = { line: "cobertura backend (linhas)", branch: "cobertura backend (ramos)" };

function buildBadge(coverage, metric = "line") {
  const value = coverage?.[metric];
  if (value == null) return null;
  const color = value >= 90 ? "brightgreen" : value >= 80 ? "green" : value >= 70 ? "yellow" : "red";
  return { schemaVersion: 1, label: BADGE_LABELS[metric], message: `${value.toFixed(1)}%`, color };
}

function parseArgs(argv) {
  const options = { title: "Resultado dos testes", suites: [], jacoco: null };

  for (let index = 0; index < argv.length; index += 2) {
    const [flag, value] = [argv[index], argv[index + 1]];
    if (value === undefined) throw new Error(`Falta o valor de ${flag}`);
    if (flag === "--title") options.title = value;
    else if (flag === "--jacoco") options.jacoco = value;
    else if (flag === "--badge") options.badge = value;
    else if (flag === "--badge-branches") options.badgeBranches = value;
    else if (flag === "--suite") {
      const separator = value.indexOf("=");
      if (separator < 1) throw new Error(`Use --suite nome=caminho (recebido: ${value})`);
      options.suites.push({ name: value.slice(0, separator), path: value.slice(separator + 1) });
    } else throw new Error(`Argumento desconhecido: ${flag}`);
  }

  return options;
}

if (require.main === module) {
  const options = parseArgs(process.argv.slice(2));
  process.stdout.write(buildSummary(options));
  const coverage = options.jacoco ? readJaCoCo(options.jacoco) : null;
  for (const [file, metric] of [
    [options.badge, "line"],
    [options.badgeBranches, "branch"],
  ]) {
    const badge = file ? buildBadge(coverage, metric) : null;
    if (badge) fs.writeFileSync(file, `${JSON.stringify(badge)}\n`);
  }
}

module.exports = { parseArgs, readJUnit, readJaCoCo, buildSummary, buildBadge };
