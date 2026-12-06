const test = require("node:test");
const assert = require("node:assert/strict");
const { spawnSync } = require("node:child_process");
const fs = require("node:fs");
const path = require("node:path");

const repoRoot = path.resolve(__dirname, "../../..");
const obsDir = path.join(repoRoot, "infra/observability");
const promDir = path.join(obsDir, "prometheus");
const rulesDir = path.join(promDir, "rules");
const composeFile = path.join(obsDir, "docker-compose.observability.yml");
const alloyDir = path.join(repoRoot, "infra/alloy");
const vmScripts = path.join(repoRoot, "infra/scripts/observability-vm");

const read = (...parts) => fs.readFileSync(path.join(...parts), "utf8");
const lines = (text) => text.split(/\r?\n/);

const docker = spawnSync("docker", ["version", "--format", "{{.Server.Version}}"], {
  encoding: "utf8",
});
const skip = docker.status === 0 ? false : "docker indisponível";

function composeConfig() {
  const result = spawnSync(
    "docker",
    ["compose", "-f", composeFile, "config", "--format", "json"],
    {
      encoding: "utf8",
      env: {
        ...process.env,
        GRAFANA_ADMIN_PASSWORD: "grafana-password-for-test",
        SONAR_DB_PASSWORD: "sonar-password-for-test",
      },
    },
  );
  assert.equal(result.status, 0, result.stderr);
  return JSON.parse(result.stdout);
}

function imageOf(service) {
  return composeConfig().services[service].image;
}

function run(image, entrypoint, args, mounts) {
  const dockerArgs = ["run", "--rm"];
  if (entrypoint) dockerArgs.push("--entrypoint", entrypoint);
  for (const [host, container] of mounts) dockerArgs.push("-v", `${host}:${container}:ro`);
  dockerArgs.push(image, ...args);
  return spawnSync("docker", dockerArgs, { encoding: "utf8" });
}

function alertNames() {
  return fs
    .readdirSync(rulesDir)
    .filter((name) => name.endsWith(".yml"))
    .flatMap((name) =>
      [...read(rulesDir, name).matchAll(/^\s*- alert:\s*(\w+)\s*$/gm)].map((m) => m[1]),
    );
}

// ---------------------------------------------------------------- Regras do Prometheus

test("promtool accepts the Prometheus configuration and every rule file", { skip }, () => {
  const result = run(
    imageOf("prometheus"),
    "promtool",
    ["check", "config", "/etc/prometheus/prometheus.yml"],
    [[promDir, "/etc/prometheus"]],
  );
  assert.equal(result.status, 0, result.stdout + result.stderr);
});

test("every alert rule passes its promtool unit tests", { skip }, () => {
  const result = run(
    imageOf("prometheus"),
    "promtool",
    ["test", "rules", "/p/tests/alertas.test.yml"],
    [[promDir, "/p"]],
  );
  assert.equal(result.status, 0, result.stdout + result.stderr);
});

test("every alert has at least one unit test", () => {
  const tests = read(promDir, "tests/alertas.test.yml");
  const tested = new Set([...tests.matchAll(/alertname:\s*(\w+)/g)].map((m) => m[1]));
  const names = alertNames();
  assert.ok(names.length >= 20, `esperados ao menos 20 alertas, achei ${names.length}`);
  for (const name of names) {
    assert.ok(tested.has(name), `o alerta ${name} nao tem teste em tests/alertas.test.yml`);
  }
});

test("no alert depends on per-container metrics (the cAdvisor of this VM only exposes the root cgroup)", () => {
  for (const file of fs.readdirSync(rulesDir).filter((name) => name.endsWith(".yml"))) {
    const code = lines(read(rulesDir, file))
      .filter((line) => !line.trimStart().startsWith("#"))
      .join("\n");
    assert.doesNotMatch(code, /container_[a-z_]+/, `${file} usa metrica por container`);
  }
});

test("alert names are unique", () => {
  const names = alertNames();
  assert.equal(new Set(names).size, names.length);
});

test("every alert has severity, summary and description", () => {
  for (const file of fs.readdirSync(rulesDir).filter((name) => name.endsWith(".yml"))) {
    const blocks = read(rulesDir, file).split(/^\s*- alert:/m).slice(1);
    for (const block of blocks) {
      const name = block.trim().split(/\s/)[0];
      assert.match(block, /severity:\s*(warning|critical|none)/, `${name} sem severity`);
      assert.match(block, /summary:\s*"/, `${name} sem summary`);
      assert.match(block, /description:\s*"/, `${name} sem description`);
    }
  }
});

test("the plan covers the resources the project must be warned about", () => {
  const names = new Set(alertNames());
  for (const required of [
    "CpuAlta",
    "MemoriaAlta",
    "DiscoCheio",
    "VmSemMetricas",
    "BackendFora",
    "BackendErros5xx",
    "BackendLatenciaAlta",
    "NginxPicoDeRequisicoes",
    "SiteForaDoAr",
    "CertificadoVencendo",
    "Watchdog",
    "AlertmanagerFalhaNoEnvio",
  ]) {
    assert.ok(names.has(required), `alerta ${required} ausente`);
  }
});

test("critical alerts have a warning counterpart that they inhibit by vm and resource", () => {
  const alertmanager = read(obsDir, "alertmanager/alertmanager.yml");
  assert.match(alertmanager, /source_matchers:\s*\r?\n\s*- severity = "critical"/);
  assert.match(alertmanager, /target_matchers:\s*\r?\n\s*- severity = "warning"/);
  assert.match(alertmanager, /equal: \[vm, resource\]/);
});

// ---------------------------------------------------------------- Alertmanager e segredo

test("amtool accepts the Alertmanager configuration", { skip }, () => {
  const result = run(
    imageOf("alertmanager"),
    "amtool",
    ["check-config", "/etc/alertmanager/alertmanager.yml"],
    [[path.join(obsDir, "alertmanager"), "/etc/alertmanager"]],
  );
  assert.equal(result.status, 0, result.stdout + result.stderr);
});

test("the Discord webhook is read from a secret file, never written in the repository", () => {
  const alertmanager = read(obsDir, "alertmanager/alertmanager.yml");
  assert.match(alertmanager, /webhook_url_file:\s*\/etc\/alertmanager\/secrets\/discord-webhook/);
  assert.doesNotMatch(alertmanager, /^\s*webhook_url:/m);

  // Monta o padrao so aqui para este arquivo nao casar com ele mesmo.
  const webhook = new RegExp(["discord(app)?\\.com", "api", "webhooks", "\\d{5,}", "[\\w-]{20,}"].join("/"));
  const roots = [path.join(repoRoot, "infra"), path.join(repoRoot, "docs")];
  const stack = [...roots];
  while (stack.length > 0) {
    const current = stack.pop();
    for (const entry of fs.readdirSync(current, { withFileTypes: true })) {
      const full = path.join(current, entry.name);
      if (entry.isDirectory()) {
        if (!["node_modules", ".terraform"].includes(entry.name)) stack.push(full);
      } else if (/\.(ya?ml|sh|md|alloy|json|tf|tftpl|conf)$/.test(entry.name)) {
        assert.doesNotMatch(fs.readFileSync(full, "utf8"), webhook, `webhook em ${full}`);
      }
    }
  }
});

test("alertmanager and blackbox are internal, limited and pinned", { skip }, () => {
  const { services } = composeConfig();
  for (const name of ["alertmanager", "blackbox"]) {
    assert.equal(services[name].ports, undefined, `${name} nao pode publicar porta`);
    assert.ok(Number(services[name].mem_limit) > 0, `${name} sem mem_limit`);
    assert.ok(!services[name].image.endsWith(":latest"), `${name} sem versao fixa`);
  }
  const webhook = services.alertmanager.volumes.find((v) =>
    v.target.endsWith("/secrets/discord-webhook"),
  );
  assert.ok(webhook, "o arquivo do webhook deve ser montado no Alertmanager");
  assert.equal(webhook.read_only, true);
  assert.equal(webhook.type, "bind");

  const rules = services.prometheus.volumes.find((v) => v.target === "/etc/prometheus/rules");
  assert.ok(rules && rules.read_only, "as regras devem ser montadas somente leitura no Prometheus");
  assert.match(read(promDir, "prometheus.yml"), /alertmanager:9093/);
});

test("blackbox_exporter accepts its configuration", { skip }, () => {
  const result = run(
    imageOf("blackbox"),
    null,
    ["--config.check", "--config.file=/etc/blackbox/blackbox.yml"],
    [[path.join(obsDir, "blackbox"), "/etc/blackbox"]],
  );
  assert.equal(result.status, 0, result.stdout + result.stderr);
});

test("blackbox probes the public front, the API health and Grafana over HTTPS", () => {
  const prometheus = read(promDir, "prometheus.yml");
  for (const url of [
    "https://inventariumifpe.me/",
    "https://api.inventariumifpe.me/actuator/health",
    "https://grafana.inventariumifpe.me/api/health",
  ]) {
    assert.ok(prometheus.includes(url), `${url} nao e testado`);
  }
  assert.match(read(obsDir, "blackbox/blackbox.yml"), /fail_if_body_not_matches_regexp:/);
});

// ---------------------------------------------------------------- Scripts da VM

test("the bootstrap prepares the webhook secret file before starting the stack", () => {
  const script = read(vmScripts, "bootstrap-observability.sh");
  const secret = script.indexOf('chown 65534:65534 "$WEBHOOK_FILE"');
  const up = script.indexOf("up -d");
  assert.ok(secret > 0 && up > secret, "o arquivo do webhook deve existir antes do up -d");
  assert.match(script, /chmod 600 "\$WEBHOOK_FILE"/);
  assert.match(script, /install -d -m 0700 "\$SECRETS_DIR"/);
  assert.match(script, /for item in [^\n]*alertmanager[^\n]*blackbox/);
  assert.match(script, /nao foi configurado/);
});

test("the bootstrap restarts Prometheus, Alertmanager and blackbox (never SIGHUP: the copy replaces the inodes)", () => {
  const script = read(vmScripts, "bootstrap-observability.sh");
  const up = script.indexOf("up -d");
  const reload = script.search(/ restart prometheus alertmanager blackbox/);
  assert.ok(up > 0 && reload > up, "o restart deve vir depois do up -d");
  const code = lines(script)
    .filter((line) => !line.trimStart().startsWith("#"))
    .join(" ");
  assert.doesNotMatch(code, /SIGHUP|kill -s HUP/, "SIGHUP nao refaz o bind mount e carregaria regras vazias");
});

test("set-discord-webhook.sh validates the format, never echoes the URL and keeps the inode", () => {
  const script = read(vmScripts, "set-discord-webhook.sh");
  assert.doesNotMatch(script, /set -x|set -o xtrace/);
  const code = lines(script)
    .filter((line) => !line.trimStart().startsWith("#"))
    .join("\n");
  assert.doesNotMatch(code, /\bmv\b/, "mv trocaria o inode e o container leria o arquivo antigo");
  assert.match(script, /read -r -s url/, "a URL deve ser lida sem eco");
  assert.match(script, /--from-stdin/);
  assert.match(script, /\^https:\/\/\(discord\|discordapp\)\\\.com\/api\/webhooks\//);
  // O unico lugar que escreve a URL e o arquivo de segredo (e a validacao por grep).
  for (const line of lines(script).filter((l) => l.includes("$url") && !l.trimStart().startsWith("#"))) {
    assert.match(line, /read|printf '%s' "\$url" \| grep|printf '%s\\n' "\$url" > "\$WEBHOOK_FILE"|url="\$\{url|unset url/, line);
  }
});

test("send-test-alert.sh sends a self-resolving test alert", () => {
  const script = read(vmScripts, "send-test-alert.sh");
  assert.match(script, /amtool alert add TesteDeAlerta/);
  assert.match(script, /--end=/);
  assert.match(script, /warning \| critical/);
});

// ---------------------------------------------------------------- Access log do Nginx no Alloy

test("the Alloy nginx pipeline parses the log format the Nginx really writes", () => {
  const hardening = read(repoRoot, "infra/nginx/app-vm/conf.d/00-hardening.conf");
  assert.ok(
    hardening.includes(
      `log_format redacted '$remote_addr [$time_local] "$request_method $uri $server_protocol" '`,
    ) && hardening.includes(`'$status $body_bytes_sent "$http_referer" "$http_user_agent" '`) &&
      hardening.includes(`'rt=$request_time host=$host';`),
    "o formato do log do Nginx mudou: ajuste a expressao de infra/alloy/nginx.alloy",
  );

  const alloy = read(alloyDir, "nginx.alloy");
  const expression = alloy.match(/expression = `([^`]+)`/);
  assert.ok(expression, "expressao regex nao encontrada em nginx.alloy");
  // Go (RE2) usa (?P<nome>...); o JavaScript usa (?<nome>...).
  const regex = new RegExp(expression[1].replaceAll("(?P<", "(?<"));
  const line =
    '203.0.113.5 [06/Dec/2026:03:58:28 +0000] "GET /api/itens HTTP/1.1" 200 512 "-" "Mozilla/5.0 (X11)" rt=0.045 host=api.inventariumifpe.me';
  const groups = regex.exec(line)?.groups;
  assert.ok(groups, "a linha de exemplo nao casou");
  assert.equal(groups.status, "200");
  assert.equal(groups.method, "GET");
  assert.equal(groups.rt, "0.045");
  assert.equal(groups.host, "api.inventariumifpe.me");
  assert.equal(groups.ua, "Mozilla/5.0 (X11)");
});

test("the Alloy nginx pipeline never turns client-controlled values into labels", () => {
  const alloy = read(alloyDir, "nginx.alloy");
  const labels = alloy.match(/stage\.labels \{\s*values = \{([^}]*)\}/);
  assert.ok(labels, "stage.labels nao encontrado");
  const keys = [...labels[1].matchAll(/(\w+)\s*=/g)].map((m) => m[1]).sort();
  assert.deepEqual(keys, ["host", "method", "status"]);
  // Host e metodo passam por uma lista fechada (o resto vira "outro").
  assert.match(alloy, /source\s*=\s*"method_label"/);
  assert.match(alloy, /source\s*=\s*"host_label"/);
  assert.match(alloy, /\{\{ else \}\}outro\{\{ end \}\}/);
  assert.match(alloy, /tail_from_end\s*=\s*true/);
  assert.match(alloy, /\/host\/root\/var\/log\/nginx\/access\.log/);
});

test("the nginx.alloy file is mounted read-only and only the app VM receives it", () => {
  const compose = read(alloyDir, "docker-compose.alloy.yml");
  assert.match(compose, /\.\/nginx\.alloy:\/etc\/alloy\/nginx\.alloy:ro/);
  const script = read(repoRoot, "infra/scripts/alloy-vm/bootstrap-alloy.sh");
  assert.match(script, /if \[ "\$vm_name" = "app" \]; then[\s\S]*install[^\n]*nginx\.alloy/);
  assert.match(script, /else[\s\S]*: > "\$APP_DIR\/nginx\.alloy"/);
});

test("rules and dashboard use only metrics that nginx.alloy produces", () => {
  const alloy = read(alloyDir, "nginx.alloy");
  const produced = new Set(
    [...alloy.matchAll(/name\s*=\s*"(nginx_[a-z_]+)"/g)].map((m) => `loki_process_custom_${m[1]}`),
  );
  assert.ok(produced.size >= 2);

  const sources = [
    ...fs.readdirSync(rulesDir).map((name) => read(rulesDir, name)),
    read(obsDir, "grafana/provisioning/dashboards/borda.json"),
  ];
  const used = new Set(
    sources.flatMap((text) => [...text.matchAll(/loki_process_custom_nginx_[a-z_]+/g)].map((m) => m[0])),
  );
  assert.ok(used.size >= 2);
  for (const metric of used) {
    const base = metric.replace(/_(total|bucket|count|sum)$/, "");
    assert.ok(
      produced.has(metric) || produced.has(base),
      `${metric} nao e produzida por nginx.alloy`,
    );
  }
});

test("the edge dashboard exists and links Prometheus, Loki and the nginx service", () => {
  const dashboard = JSON.parse(read(obsDir, "grafana/provisioning/dashboards/borda.json"));
  assert.equal(dashboard.uid, "inventarium-borda");
  assert.ok(dashboard.panels.length >= 10);
  assert.ok(dashboard.panels.some((p) => p.type === "logs" && p.targets[0].expr.includes('service="nginx"')));
  assert.ok(dashboard.panels.some((p) => p.title === "Alertas ativos agora"));
});
