// Operacoes da jornada. SOMENTE leitura ou processamento sem gravacao: validar item, "nao localizado",
// importacao, exportacao e e-mail gravam auditoria permanente e ficam fora de proposito.
import http from "k6/http";

const CABECALHO_CSV = "Código;Descrição;Responsável;Valor;Observações";

export function planilhaCsv(linhas) {
  const corpo = [CABECALHO_CSV];
  for (let i = 1; i <= linhas; i += 1) {
    corpo.push(`CARGA-V-${i};Item de carga ${i};Equipe de teste;100,00;`);
  }
  return corpo.join("\n");
}

const PLANILHA = planilhaCsv(200);

function sortear(lista) {
  return lista[Math.floor(Math.random() * lista.length)];
}

function opcoes(ctx, nome, extra) {
  const headers = { Authorization: `Bearer ${ctx.token}` };
  if (extra && extra.json) headers["Content-Type"] = "application/json";
  const params = { headers, tags: { name: nome } };
  if (extra && extra.binario) params.responseType = "binary";
  return params;
}

export const OPERACOES = {
  sessao: (base, ctx) => http.get(`${base}/auth/me`, opcoes(ctx, "GET /auth/me")),
  listarInventarios: (base, ctx) =>
    http.get(`${base}/inventory/user-inventories`, opcoes(ctx, "GET /inventory/user-inventories")),
  detalheInventario: (base, ctx) =>
    http.get(`${base}/inventory/${ctx.inventarioId}`, opcoes(ctx, "GET /inventory/{id}")),
  itensDoInventario: (base, ctx) =>
    http.get(
      `${base}/inventory/inventory-items?inventoryId=${ctx.inventarioId}&page=0&pageSize=2000`,
      opcoes(ctx, "GET /inventory/inventory-items"),
    ),
  salasDoSetor: (base, ctx) =>
    http.get(`${base}/sectors/${ctx.setorId}/rooms`, opcoes(ctx, "GET /sectors/{id}/rooms")),
  item: (base, ctx) => http.get(`${base}/item/${sortear(ctx.itens)}`, opcoes(ctx, "GET /item/{id}")),
  validarPlanilha: (base, ctx) =>
    http.post(
      `${base}/inventory/validate-sheet`,
      { file: http.file(PLANILHA, "carga.csv", "text/csv") },
      opcoes(ctx, "POST /inventory/validate-sheet"),
    ),
  etiquetasPdf: (base, ctx) =>
    http.post(
      `${base}/item/pdf`,
      JSON.stringify(ctx.itens.slice(0, 10)),
      opcoes(ctx, "POST /item/pdf", { json: true, binario: true }),
    ),
};
