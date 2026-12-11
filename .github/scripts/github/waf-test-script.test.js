const test = require("node:test");
const assert = require("node:assert/strict");
const { spawn, spawnSync } = require("node:child_process");
const http = require("node:http");
const path = require("node:path");

const script = path.resolve(__dirname, "../../../infra/scripts/waf-test.sh");

const hasTools =
  spawnSync("bash", ["-c", "command -v curl >/dev/null && command -v xargs >/dev/null"], { encoding: "utf8" })
    .status === 0;
const skip = hasTools ? false : "bash/curl indisponiveis";

const ATTACK_PATTERNS = [/union\s+select/i, /or\s+'1'='1/i, /<script/i, /onerror=/i, /\.\.\//, /cmd=/i];

// Servidor que imita o LB+WAF+backend. wafBlocks=true: ataques recebem o 403 estatico do WAF; falsePositive=true:
// o WAF passa a barrar tambem o login legitimo com aspas (o script precisa acusar).
function startServer({ wafBlocks, falsePositive = false }) {
  let count = 0;
  const server = http.createServer((req, res) => {
    count += 1;
    const chunks = [];
    req.on("data", (c) => chunks.push(c));
    req.on("end", () => {
      const url = decodeURIComponent(req.url);
      const body = Buffer.concat(chunks).toString("utf8");
      const agent = req.headers["user-agent"] || "";
      const attack =
        ATTACK_PATTERNS.some((p) => p.test(url)) ||
        /sqlmap|nikto|jndi/i.test(agent) ||
        /jndi/i.test(req.headers["x-api-version"] || "") ||
        req.method === "PROPFIND";
      const quotedLogin = req.url.startsWith("/auth/login") && req.method === "POST" && /['"]/.test(body);
      if (wafBlocks && req.url.startsWith("/?n=") && count > 1800) {
        res.writeHead(429, { "Content-Type": "text/plain" });
        res.end("Too many requests");
        return;
      }
      if (wafBlocks && (attack || (falsePositive && quotedLogin))) {
        res.writeHead(403, { "Content-Type": "application/json" });
        res.end('{"error":"blocked"}');
        return;
      }
      if (req.method === "TRACE") {
        res.writeHead(405);
        res.end();
      } else if (req.url.includes("..%2f")) {
        res.writeHead(400);
        res.end();
      } else if (req.method === "OPTIONS" || req.url === "/" || req.url === "/login") {
        res.writeHead(200);
        res.end("ok");
      } else if (req.url === "/actuator/health") {
        res.writeHead(200, { "Content-Type": "application/json" });
        res.end('{"status":"UP"}');
      } else if (req.url.includes("/api/stacks/webhooks")) {
        res.writeHead(404);
        res.end();
      } else if (req.url.startsWith("/auth/login") && req.method === "POST" && /429/.test(req.headers["x-fake"] || "")) {
        res.writeHead(429);
        res.end("Too many attempts");
      } else {
        res.writeHead(401);
        res.end();
      }
    });
  });
  return new Promise((resolve) => server.listen(0, "127.0.0.1", () => resolve(server)));
}

function run(server, args) {
  return new Promise((resolve) => {
    const child = spawn("bash", [script, "127.0.0.1", ...args], {
      env: { ...process.env, WAF_TEST_SCHEME: "http", WAF_TEST_PORT: String(server.address().port) },
    });
    let out = "";
    child.stdout.on("data", (d) => (out += d));
    child.stderr.on("data", (d) => (out += d));
    child.on("close", (code) => resolve({ code, out }));
  });
}

test("detection: legitimate and attack traffic pass, exit code 0", { skip }, async () => {
  const server = await startServer({ wafBlocks: false });
  try {
    const { code, out } = await run(server, ["detection", "all"]);
    assert.equal(code, 0, out);
    assert.match(out, /Resultado: \d+ ok, 0 falha/);
    assert.match(out, /passou como esperado em detection/);
  } finally {
    server.close();
  }
});

test("block: every WAF attack is blocked and no legitimate request is, exit code 0", { skip }, async () => {
  const server = await startServer({ wafBlocks: true });
  try {
    const { code, out } = await run(server, ["block", "all"]);
    assert.equal(code, 0, out);
    assert.match(out, /OK\s+attack: SQL injection \(UNION SELECT\) na query\s+bloqueado/);
    assert.match(out, /OK\s+outra camada: metodo TRACE/);
    assert.doesNotMatch(out, /FALHA/);
  } finally {
    server.close();
  }
});

test("block against a WAF that is still in detection fails the attack checks", { skip }, async () => {
  const server = await startServer({ wafBlocks: false });
  try {
    const { code, out } = await run(server, ["block", "attack"]);
    assert.equal(code, 1, out);
    assert.match(out, /FALHA\s+attack: .*NAO bloqueado/);
  } finally {
    server.close();
  }
});

test("a false positive on legitimate traffic fails the run in block mode", { skip }, async () => {
  const server = await startServer({ wafBlocks: true, falsePositive: true });
  try {
    const { code, out } = await run(server, ["block", "legit"]);
    assert.equal(code, 1, out);
    assert.match(out, /FALHA\s+legit: login por senha .*BLOQUEADO \(falso positivo\)/);
  } finally {
    server.close();
  }
});

test("detection against a WAF already blocking is reported", { skip }, async () => {
  const server = await startServer({ wafBlocks: true });
  try {
    const { code, out } = await run(server, ["detection", "attack"]);
    assert.equal(code, 1, out);
    assert.match(out, /bloqueado em detection/);
  } finally {
    server.close();
  }
});

test("invalid arguments are refused before any request", { skip }, () => {
  const bad = spawnSync("bash", [script, "nao-e-ip", "block"], { encoding: "utf8" });
  assert.equal(bad.status, 1);
  const badMode = spawnSync("bash", [script, "127.0.0.1", "talvez"], { encoding: "utf8" });
  assert.equal(badMode.status, 1);
});

test("rate: block mode needs WAF 429s after 1800 requests, detection must see none", { skip }, async () => {
  const blocking = await startServer({ wafBlocks: true });
  try {
    const { code, out } = await run(blocking, ["block", "legit", "--rate"]);
    assert.equal(code, 0, out);
    assert.match(out, /OK\s+rate: limite de 1800\/min\s+\d+ de 2000 receberam o 429 do WAF/);
  } finally {
    blocking.close();
  }
  const passive = await startServer({ wafBlocks: false });
  try {
    const { code, out } = await run(passive, ["detection", "legit", "--rate"]);
    assert.equal(code, 0, out);
    assert.match(out, /OK\s+rate: .*sem 429 do WAF em detection/);
  } finally {
    passive.close();
  }
});

test("rate: a block-mode WAF that never limits is reported as a failure when volume was enough", { skip }, async () => {
  const server = await startServer({ wafBlocks: false });
  try {
    const { code, out } = await run(server, ["block", "legit", "--rate"]);
    // Sem 429: ou falha (volume suficiente) ou aviso de inconclusivo (maquina lenta); nunca "OK".
    assert.doesNotMatch(out, /OK\s+rate:/);
    assert.match(out, /FALHA\s+rate: .*nenhum 429 do WAF|AVISO rate: inconclusivo/);
    assert.equal(code, /AVISO rate/.test(out) ? 0 : 1, out);
  } finally {
    server.close();
  }
});
