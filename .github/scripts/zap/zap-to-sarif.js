// Converte o relatório JSON tradicional do OWASP ZAP (-J) em SARIF 2.1.0 para o Code Scanning.
// Uso: node zap-to-sarif.js <zap-report.json> <saida.sarif> [uri-base-do-artefato]

const fs = require("node:fs");

const LEVEL_BY_RISKCODE = { 3: "error", 2: "warning", 1: "note", 0: "note" };
const SECURITY_SEVERITY_BY_RISKCODE = { 3: "8.0", 2: "5.5", 1: "3.0", 0: "0.0" };

function stripHtml(value) {
  return String(value ?? "")
    .replace(/<[^>]*>/g, " ")
    .replace(/\s+/g, " ")
    .trim();
}

function buildRule(alert) {
  const riskcode = Number(alert.riskcode);
  const cwe = Number(alert.cweid) > 0 ? [`external/cwe/cwe-${alert.cweid}`] : [];
  return {
    id: String(alert.pluginid),
    name: alert.name || alert.alert,
    shortDescription: { text: alert.name || alert.alert },
    fullDescription: { text: stripHtml(alert.desc) || alert.alert },
    help: { text: stripHtml(alert.solution) || "Sem recomendação do ZAP." },
    helpUri: "https://www.zaproxy.org/docs/alerts/" + alert.pluginid + "/",
    defaultConfiguration: { level: LEVEL_BY_RISKCODE[riskcode] ?? "note" },
    properties: {
      tags: ["security", "dast", "zap", ...cwe],
      "security-severity": SECURITY_SEVERITY_BY_RISKCODE[riskcode] ?? "0.0",
    },
  };
}

// O Code Scanning exige um arquivo do repositório em cada resultado. Um achado de DAST é de uma URL,
// então usamos um arquivo âncora (o workflow que executa o scan) e colocamos a URL na mensagem.
function convert(report, options = {}) {
  const anchorUri = options.anchorUri || ".github/workflows/release.yml";
  const rules = new Map();
  const results = [];

  for (const site of report.site ?? []) {
    for (const alert of site.alerts ?? []) {
      const riskcode = Number(alert.riskcode);
      if (riskcode < 1 && !options.includeInformational) continue;

      const ruleId = String(alert.pluginid);
      if (!rules.has(ruleId)) rules.set(ruleId, buildRule(alert));

      const instances = alert.instances ?? [];
      const sample = instances
        .slice(0, 5)
        .map((i) => `${i.method ?? "GET"} ${i.uri}`)
        .join("; ");
      const extra = instances.length > 5 ? ` (+${instances.length - 5})` : "";

      results.push({
        ruleId,
        level: LEVEL_BY_RISKCODE[riskcode] ?? "note",
        message: {
          text: `${alert.name || alert.alert} (${alert.riskdesc ?? "risco desconhecido"}) em ${site["@name"] ?? "alvo"}: ${sample || "sem instâncias"}${extra}`,
        },
        locations: [{ physicalLocation: { artifactLocation: { uri: anchorUri }, region: { startLine: 1 } } }],
        partialFingerprints: { zapAlert: `${ruleId}:${site["@name"] ?? ""}` },
      });
    }
  }

  return {
    $schema: "https://json.schemastore.org/sarif-2.1.0.json",
    version: "2.1.0",
    runs: [
      {
        tool: {
          driver: {
            name: "OWASP ZAP",
            version: String(report["@version"] ?? "desconhecida"),
            informationUri: "https://www.zaproxy.org/",
            rules: [...rules.values()],
          },
        },
        results,
      },
    ],
  };
}

if (require.main === module) {
  const [input, output, anchorUri] = process.argv.slice(2);
  if (!input || !output) {
    console.error("Uso: node zap-to-sarif.js <zap-report.json> <saida.sarif> [arquivo-ancora]");
    process.exit(2);
  }
  const sarif = convert(JSON.parse(fs.readFileSync(input, "utf8")), { anchorUri });
  fs.writeFileSync(output, JSON.stringify(sarif, null, 2));
  console.log(`SARIF gerado com ${sarif.runs[0].results.length} resultado(s).`);
}

module.exports = { convert, stripHtml };
