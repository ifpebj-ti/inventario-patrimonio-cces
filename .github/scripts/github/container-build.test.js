const assert = require("node:assert/strict");
const { readFileSync } = require("node:fs");
const path = require("node:path");
const test = require("node:test");

const read = (file) =>
  readFileSync(path.resolve(__dirname, "../../..", file), "utf8").replace(/\r\n/g, "\n");

const stages = (dockerfile) => dockerfile.split("\n").filter((line) => line.startsWith("FROM "));

for (const service of ["frontend", "backend"]) {
  test(`${service}: so o estagio final roda na arquitetura de destino (sem build sob QEMU)`, () => {
    const froms = stages(read(`${service}/Dockerfile`));

    for (const from of froms.slice(0, -1)) {
      assert.match(from, /^FROM --platform=\$BUILDPLATFORM /);
    }
    assert.doesNotMatch(froms.at(-1), /--platform/);
  });
}

test("frontend: a imagem final recebe os binarios nativos da arquitetura de destino", () => {
  const dockerfile = read("frontend/Dockerfile");

  assert.match(dockerfile, /--os=linux --libc=musl --cpu="\$npm_cpu"/);
  assert.match(dockerfile, /rm -rf \.\/node_modules\/@img\n/);
  assert.match(dockerfile, /COPY --from=native-deps .*\/app\/node_modules\/@img \.\/node_modules\/@img/);
});

test("o job de build de imagens tem limite de tempo", () => {
  assert.match(read(".github/workflows/build-container-images.yml"), /^ {4}timeout-minutes: \d+$/m);
});
