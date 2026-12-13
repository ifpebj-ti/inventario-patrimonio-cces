// Uma posicao mapeada por coluna. Cada segmento e relativo ao anterior, em VLQ base64.
const BASE64 =
  'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/'
const vlq = (value) => {
  let rest = value < 0 ? (-value << 1) | 1 : value << 1
  let encoded = ''
  do {
    const digit = rest & 31
    rest >>>= 5
    encoded += BASE64[rest > 0 ? digit | 32 : digit]
  } while (rest > 0)
  return encoded
}

const identitySourceMap = (url, content) => {
  let previousLine = 0
  let previousColumn = 0
  const lines = content.split('\n').map((text, line) => {
    const segments = []
    for (let column = 0; column <= text.length; column += 1) {
      segments.push(
        vlq(column === 0 ? 0 : 1) +
          vlq(0) +
          vlq(line - previousLine) +
          vlq(column - previousColumn),
      )
      previousLine = line
      previousColumn = column
    }
    return segments.join(',')
  })
  return {
    version: 3,
    sources: [url],
    sourcesContent: [content],
    names: [],
    mappings: lines.join(';'),
  }
}

module.exports = { identitySourceMap }
