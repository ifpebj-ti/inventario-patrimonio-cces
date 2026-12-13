// Configuracao unica da cobertura do frontend (monocart-coverage-reports), usada pela fixture do
// Playwright (coleta) e pelo run.cjs (relatorio final).
const { stripTypeScriptTypes } = require('node:module')
const path = require('node:path')
const { fileURLToPath } = require('node:url')
const ts = require('typescript')

const { identitySourceMap } = require('./source-map.cjs')

const root = path.resolve(__dirname, '../..')

// Os source maps do Turbopack trazem o app como "src/..." e as bibliotecas como "node_modules/..."
// (varias delas tambem tem uma pasta src/). Os arquivos lidos pelo "all" vem com o caminho completo.
const toSourcePath = (sourcePath) => {
  const normalized = sourcePath.replaceAll('\\', '/')
  const prefix = `${root.replaceAll('\\', '/')}/`
  const index = normalized.toLowerCase().indexOf(prefix.toLowerCase())
  return index < 0 ? normalized : normalized.slice(index + prefix.length)
}

const isAppSource = (sourcePath) => {
  const relative = toSourcePath(sourcePath)
  return /^src\/.+\.tsx?$/.test(relative) && !relative.endsWith('.d.ts')
}

module.exports = {
  name: 'Cobertura do frontend',
  baseDir: root,
  outputDir: path.join(root, 'coverage/all'),
  reports: ['json-summary', 'lcovonly', 'html', 'console-summary'],
  // Do navegador entram os chunks com source map (os sem mapa sao o carregador do Turbopack);
  // do Node (testes unitarios), os arquivos de src.
  entryFilter: (entry) =>
    entry.url.startsWith('file:')
      ? isAppSource(fileURLToPath(entry.url))
      : entry.url.includes('/_next/static/') &&
        Boolean(entry.source?.includes('//# sourceMappingURL=')),
  // O Node executa o TypeScript sem os tipos, trocando-os por espacos: as posicoes se mantem. O
  // mapa identidade faz a cobertura dele cair no mesmo arquivo (caminho + conteudo original) que o
  // navegador mapeia; sem isso, um dos dois sobrescreve o outro no relatorio.
  onEntry: (entry) => {
    if (
      entry.url.startsWith('file:') &&
      entry.url.endsWith('.ts') &&
      !entry.empty
    ) {
      const original = entry.source
      entry.source = stripTypeScriptTypes(original, { mode: 'strip' })
      entry.sourceMap = identitySourceMap(entry.url, original)
    }
  },
  sourceFilter: isAppSource,
  sourcePath: toSourcePath,
  // Todo arquivo de src entra na conta: o que nenhum teste carrega vale 0%.
  all: {
    dir: [path.join(root, 'src')],
    filter: (filePath) => isAppSource(filePath),
    transformer: (entry) => {
      const original = entry.source
      const { outputText, sourceMapText } = ts.transpileModule(original, {
        fileName: entry.url,
        compilerOptions: {
          jsx: ts.JsxEmit.ReactJSX,
          module: ts.ModuleKind.ESNext,
          target: ts.ScriptTarget.ES2022,
          sourceMap: true,
        },
      })
      entry.source = outputText
      // O mapa do TypeScript so traz o nome do arquivo; o filtro precisa do caminho "src/...".
      entry.sourceMap = {
        ...JSON.parse(sourceMapText),
        sources: [entry.url],
        sourcesContent: [original],
      }
    },
  },
}
