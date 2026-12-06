// Opções do cookie de sessão. O path explícito é obrigatório na gravação e na remoção: sem ele o
// cookie é gravado com o path da página do login ('/') e o destroyCookie é emitido com o path da
// página onde o logout aconteceu ('/dashboard'), que não casa, e o cookie sobrevive ao logout.
export const sessionCookieOptions = (protocol: string) => ({
  maxAge: 8 * 60 * 60, // o JWT do backend também expira em 8h
  path: '/',
  sameSite: 'lax' as const,
  // Em HTTPS o navegador nunca envia o token por HTTP. Em HTTP (ambiente local) um cookie Secure
  // não seria gravado e o login não funcionaria.
  secure: protocol === 'https:',
})
