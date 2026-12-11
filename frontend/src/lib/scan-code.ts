// Limpeza do texto lido por câmera ou leitor de código (USB/Bluetooth) antes de procurar o item.
//
// Alguns leitores e navegadores entregam o conteúdo com lixo na frente: caracteres de controle
// (como o ESC, que aparece como "^[" e vem de uma sequência de escape, ex.: ESC + "c") ou o
// identificador de simbologia AIM (ex.: "]Q1" para QR Code). Nada disso faz parte do código.

// ESC + "[" ... byte final (CSI), ESC + "]" ... BEL ou ESC \ (OSC), ou ESC + um caractere (ex.: ESC c).
// Os caracteres de controle são justamente o que esta limpeza procura.
/* eslint-disable no-control-regex */
const ESCAPE_SEQUENCE =
  /\u001b(?:\[[0-?]*[ -/]*[@-~]|\][^\u0007\u001b]*(?:\u0007|\u001b\\)|[@-_a-z])/g
/* eslint-enable no-control-regex */

// Caracteres de controle C0 (inclui ESC, CR, LF, TAB), DEL e C1.
// eslint-disable-next-line no-control-regex
const CONTROL_CHARS = /[\u0000-\u001f\u007f-\u009f]/g

// Identificador AIM: "]" + letra da simbologia + modificador (ex.: "]Q1", "]C0").
const AIM_IDENTIFIER = /^\][A-Za-z][0-9A-Za-z]/

function stripAimIdentifier(value: string): string {
  return value.replace(AIM_IDENTIFIER, '')
}

/**
 * Candidatos de código a procurar, do mais provável ao menos provável, sem repetição.
 *
 * 1. Sequências de escape removidas por inteiro ("^[c" some) e prefixo AIM removido.
 * 2. Só os caracteres de controle removidos (o "c" depois do ESC é mantido) e prefixo AIM
 *    removido. Existe porque um ESC sozinho na frente de um código que começa com "c" seria
 *    apagado por engano no candidato 1.
 * 3. Só os caracteres de controle removidos, sem mexer em prefixo AIM. Existe para um código
 *    legítimo que por acaso comece com "]" + letra + caractere não ser cortado por engano.
 *
 * Não assume formato do código (tamanho, só dígitos, letras): só descarta o que não é conteúdo.
 */
export function scanCodeCandidates(raw: string): string[] {
  const withoutControls = raw.replace(CONTROL_CHARS, '').trim()
  const withoutSequences = raw
    .replace(ESCAPE_SEQUENCE, '')
    .replace(CONTROL_CHARS, '')
    .trim()

  return [
    ...new Set([
      stripAimIdentifier(withoutSequences),
      stripAimIdentifier(withoutControls),
      withoutControls,
    ]),
  ].filter(Boolean)
}
