'use client'
import { homeRoute } from '@/lib/home-route'
import { sessionCookieOptions } from '@/lib/session-cookie'

import { useCallback, useEffect, useState } from 'react'
import { useRouter } from 'next/navigation'
import { setCookie, parseCookies, destroyCookie } from 'nookies'
import { toast } from 'sonner'

import { AuthContext } from './context'
import { ProviderProps, User } from './types'
import {
  googleSignInRequest,
  passwordSignInRequest,
  recoverUserInformation,
  signOutRequest,
} from '@/services/auth'

export const TOKEN_COOKIE = 'inventarium.token'

// Este componente gerencia todo o estado e lógica de autenticação da aplicação,
// disponibilizando-os para todos os componentes filhos através de um Contexto.
export const AuthProvider = ({ children }: ProviderProps) => {
  const [user, setUser] = useState<User | null>(null)
  // Controla o carregamento inicial e evita redirecionamentos indevidos.
  const [loading, setLoading] = useState(true)
  const router = useRouter()

  const isAuthenticated = !!user

  const refreshSession = useCallback(async () => {
    const response = await recoverUserInformation()
    setUser(response.data)
    return response.data
  }, [])

  // Roda uma única vez para restaurar a sessão a partir do cookie.
  useEffect(() => {
    const { [TOKEN_COOKIE]: token } = parseCookies()

    if (!token) {
      setLoading(false)
      return
    }

    refreshSession()
      .catch(() => {
        destroyCookie(undefined, TOKEN_COOKIE, { path: '/' })
        setUser(null)
      })
      .finally(() => setLoading(false))
  }, [refreshSession])

  // Parte comum aos dois logins: o backend devolve o mesmo { token, user }.
  const startSession = useCallback(
    (token: string, user: User) => {
      setCookie(
        undefined,
        TOKEN_COOKIE,
        token,
        sessionCookieOptions(window.location.protocol),
      )
      setUser(user)
      router.replace(homeRoute(user.administrator))
    },
    [router],
  )

  // Nos dois logins o AuthError sobe: quem chama decide a mensagem exibida.
  const signInWithGoogle = useCallback(
    async (credential: string) => {
      const { token, user } = await googleSignInRequest(credential)
      startSession(token, user)
    },
    [startSession],
  )

  const signInWithPassword = useCallback(
    async (username: string, password: string) => {
      const { token, user } = await passwordSignInRequest(username, password)
      startSession(token, user)
    },
    [startSession],
  )

  const signOut = useCallback(() => {
    // Encerra a sessão no servidor para que o token deixe de valer mesmo se tiver sido copiado.
    // É melhor esforço: se falhar (rede, token já expirado), a saída local acontece igual.
    const { [TOKEN_COOKIE]: token } = parseCookies()
    if (token) {
      signOutRequest(token).catch(() => undefined)
    }

    // Limpa a sessão antes de navegar: o guard de rota reage a isAuthenticated
    // e tira o usuário das páginas protegidas por conta própria.
    destroyCookie(undefined, TOKEN_COOKIE, { path: '/' })
    setUser(null)
    router.replace('/')
    toast.success('Você saiu com sucesso do Inventarium.')
  }, [router])

  return (
    <AuthContext.Provider
      value={{
        user,
        loading,
        isAuthenticated,
        signInWithGoogle,
        signInWithPassword,
        refreshSession,
        signOut,
      }}
    >
      {children}
    </AuthContext.Provider>
  )
}
