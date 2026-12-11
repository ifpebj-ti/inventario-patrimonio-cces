// `npm run test:coverage:all`: testes unitarios e de tela com cobertura, um relatorio unico em
// coverage/all/ e o gate do piso. Argumentos extras vao para o Playwright.
const { spawnSync } = require('node:child_process')
const fs = require('node:fs')
const path = require('node:path')
const { CoverageReport } = require('monocart-coverage-reports')

const { checkThresholds } = require('./gate.cjs')
const options = require('./options.cjs')
const thresholds = require('./thresholds.json')

const root = options.baseDir
const unitData = path.join(root, 'coverage/unit-v8')

const run = (args, env) =>
  spawnSync(process.execPath, args, {
    cwd: root,
    stdio: 'inherit',
    env: { ...process.env, ...env },
  }).status ?? 1

async function main() {
  fs.rmSync(path.join(root, 'coverage'), { recursive: true, force: true })
  fs.mkdirSync(path.join(root, 'test-reports'), { recursive: true })

  const unit = run(
    [
      '--test',
      '--test-reporter=spec',
      '--test-reporter-destination=stdout',
      '--test-reporter=junit',
      '--test-reporter-destination=test-reports/unit.xml',
      'tests/unit/*.test.ts',
    ],
    { NODE_V8_COVERAGE: unitData },
  )
  const e2e = run(
    [require.resolve('@playwright/test/cli'), 'test', ...process.argv.slice(2)],
    { COVERAGE: '1' },
  )

  const report = new CoverageReport(options)
  await report.addFromDir(unitData)
  await report.generate()

  if (unit !== 0 || e2e !== 0) {
    console.error('Ha testes falhando; veja a saida acima.')
    process.exitCode = 1
    return
  }

  const summary = JSON.parse(
    fs.readFileSync(
      path.join(options.outputDir, 'coverage-summary.json'),
      'utf8',
    ),
  )
  const failures = checkThresholds(summary, thresholds)
  for (const failure of failures) console.error(`Cobertura de ${failure}`)
  if (failures.length > 0) process.exitCode = 1
}

main()
