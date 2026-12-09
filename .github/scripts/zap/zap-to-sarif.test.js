const test = require("node:test");
const assert = require("node:assert/strict");
const { convert, stripHtml } = require("./zap-to-sarif.js");

const report = {
  "@version": "2.16.0",
  site: [
    {
      "@name": "https://api.example.test",
      alerts: [
        {
          pluginid: "10038",
          name: "Content Security Policy Header Not Set",
          riskcode: "2",
          riskdesc: "Medium (High)",
          cweid: "693",
          desc: "<p>CSP ausente.</p>",
          solution: "<p>Defina a CSP.</p>",
          instances: [{ uri: "https://api.example.test/", method: "GET" }],
        },
        { pluginid: "10049", name: "Info", riskcode: "0", riskdesc: "Informational", cweid: "-1", instances: [] },
        { pluginid: "10096", name: "Timestamp", riskcode: "1", riskdesc: "Low (Low)", cweid: "0", instances: [] },
      ],
    },
  ],
};

test("remove HTML das descrições", () => {
  assert.equal(stripHtml("<p>a  <b>b</b></p>"), "a b");
});

test("gera SARIF 2.1.0 ignorando alertas informativos", () => {
  const sarif = convert(report);
  assert.equal(sarif.version, "2.1.0");
  const run = sarif.runs[0];
  assert.equal(run.tool.driver.name, "OWASP ZAP");
  assert.deepEqual(run.results.map((r) => r.ruleId), ["10038", "10096"]);
  assert.equal(run.results[0].level, "warning");
  assert.equal(run.results[1].level, "note");
});

test("mapeia severidade, CWE e arquivo âncora", () => {
  const run = convert(report, { anchorUri: "x.yml" }).runs[0];
  const rule = run.tool.driver.rules.find((r) => r.id === "10038");
  assert.equal(rule.properties["security-severity"], "5.5");
  assert.ok(rule.properties.tags.includes("external/cwe/cwe-693"));
  assert.equal(run.results[0].locations[0].physicalLocation.artifactLocation.uri, "x.yml");
  assert.match(run.results[0].message.text, /GET https:\/\/api\.example\.test\//);
});

test("relatório vazio gera SARIF válido sem resultados", () => {
  assert.deepEqual(convert({}).runs[0].results, []);
});
