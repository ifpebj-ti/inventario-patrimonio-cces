const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const os = require("node:os");
const path = require("node:path");
const { getTraceLine, writeReleaseNotes } = require("./prepare-release.js");

test("a linha de rastreio cita o PR e a issue que ele fecha", () => {
  const body = "## Issue vinculada\n\nCloses #439\n";
  assert.equal(getTraceLine("440", body), "Entregue no PR #440. Fecha #439.");
});

test("sem issue (PR do Dependabot) a linha cita so o PR", () => {
  assert.equal(getTraceLine("341", "Bumps something."), "Entregue no PR #341.");
});

test("issue citada apenas em comentario do template nao conta", () => {
  assert.equal(getTraceLine("7", "<!-- Closes #1 -->"), "Entregue no PR #7.");
});

test("sem numero de PR nao ha linha de rastreio", () => {
  assert.equal(getTraceLine("", "Closes #1"), "");
});

test("as notas da release terminam com a linha de rastreio", () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), "notes-"));
  const previous = process.env.RUNNER_TEMP;
  process.env.RUNNER_TEMP = dir;
  try {
    const file = writeReleaseNotes("v1.2.3", "Fixed", "- item", "Entregue no PR #2.");
    assert.equal(
      fs.readFileSync(file, "utf8"),
      "## v1.2.3\n\n### Fixed\n\n- item\n\nEntregue no PR #2.\n",
    );
  } finally {
    if (previous === undefined) delete process.env.RUNNER_TEMP;
    else process.env.RUNNER_TEMP = previous;
  }
});
