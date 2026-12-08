// Cria ou apaga o inventario usado pelo teste de carga, no Setor de Testes, com a conta teste.gestor.
//   SENHA_GESTOR=... node tests/load/dados.mjs preparar <url-da-api> [quantidade-de-itens]
//   SENHA_GESTOR=... node tests/load/dados.mjs limpar   <url-da-api> <inventario-id>
// Os itens nunca sao validados pelo teste, entao nao ganham historico e podem ser apagados.

const NOME = "Inventário de carga";
const [acao, urlBase, argumento] = process.argv.slice(2);
const base = (urlBase || "").replace(/\/$/, "");

if (!["preparar", "limpar"].includes(acao) || !base || !process.env.SENHA_GESTOR) {
  console.error("uso: SENHA_GESTOR=... node dados.mjs <preparar|limpar> <url-da-api> [itens|inventario-id]");
  process.exit(2);
}

async function chamar(metodo, caminho, { token, json, form } = {}) {
  const headers = {};
  if (token) headers.Authorization = `Bearer ${token}`;
  if (json) headers["Content-Type"] = "application/json";
  const resposta = await fetch(`${base}${caminho}`, {
    method: metodo,
    headers,
    body: json ? JSON.stringify(json) : form,
  });
  const texto = await resposta.text();
  if (!resposta.ok) throw new Error(`${metodo} ${caminho}: HTTP ${resposta.status} ${texto.slice(0, 200)}`);
  return texto.startsWith("{") || texto.startsWith("[") ? JSON.parse(texto) : texto;
}

const { token } = await chamar("POST", "/auth/login", {
  json: { username: "teste.gestor", password: process.env.SENHA_GESTOR },
});

if (acao === "preparar") {
  const quantidade = Number(argumento || 1000);
  const { sectorIds } = await chamar("GET", "/auth/me", { token });
  const prazo = new Date(Date.now() + 30 * 24 * 3600 * 1000).toISOString().slice(0, 10);
  const inventario = await chamar("POST", "/inventory/new-inventory", {
    token,
    json: { name: NOME, description: "Dados temporários do teste de carga.", plannedEndDate: prazo, sectorId: sectorIds[0] },
  });
  // Sem a coluna Sala, para a importacao nao criar salas no setor.
  const linhas = ["Código;Descrição;Responsável;Valor;Observações"];
  for (let i = 1; i <= quantidade; i += 1) linhas.push(`CARGA-${i};Item de carga ${i};Equipe de teste;100,00;`);
  const form = new FormData();
  form.append("file", new Blob([linhas.join("\n")], { type: "text/csv" }), "carga.csv");
  form.append("inventoryId", String(inventario.id));
  await chamar("POST", "/inventory/add-items", { token, form });
  console.log(`INVENTARIO_ID=${inventario.id}`);
} else {
  const id = Number(argumento);
  const { inventory } = await chamar("GET", `/inventory/${id}`, { token });
  // Trava de seguranca: so apaga o inventario criado por este script.
  if (inventory.name !== NOME) throw new Error(`o inventario ${id} nao e o "${NOME}"; nada foi apagado`);
  await chamar("DELETE", `/inventory/clear-items?inventoryId=${id}`, { token });
  await chamar("DELETE", `/inventory/${id}`, { token });
  console.log(`inventario ${id} apagado`);
}
await chamar("POST", "/auth/logout", { token });
