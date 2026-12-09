const test = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const os = require("node:os");
const path = require("node:path");
const { deploy, writeOutput } = require("./deploy-production.js");

test("sem webhook o deploy é ignorado e deployed=false", async () => {
  assert.deepEqual(await deploy({}), { deployed: false });
});

test("com webhook e health ok o deploy retorna deployed=true", async () => {
  const calls = [];
  const fetchImpl = async (url) => {
    calls.push(url);
    return { ok: true, status: 200 };
  };
  const env = {
    PORTAINER_STACK_WEBHOOK_URL: "https://portainer.example.test/hook",
    API_HEALTH_URL: "https://api.example.test/health",
    FRONTEND_URL: "https://front.example.test/",
  };
  assert.deepEqual(await deploy(env, fetchImpl, { attempts: 1, sleep: async () => {} }), { deployed: true });
  assert.equal(calls.length, 3);
});

test("writeOutput grava no arquivo GITHUB_OUTPUT e ignora quando ausente", () => {
  const file = path.join(fs.mkdtempSync(path.join(os.tmpdir(), "out-")), "output");
  writeOutput({ GITHUB_OUTPUT: file }, "deployed", "true");
  assert.equal(fs.readFileSync(file, "utf8"), "deployed=true\n");
  assert.doesNotThrow(() => writeOutput({}, "deployed", "true"));
});
