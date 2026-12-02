/**
 * sa-token 凭证工具
 * tokenName 与后端返回的 saTokenInfo.tokenName 保持一致
 */
export const TOKEN_NAME = 'circuit-token'

export function getToken(): string | null {
  return localStorage.getItem(TOKEN_NAME)
}

export function setToken(token: string): void {
  localStorage.setItem(TOKEN_NAME, token)
}

export function clearToken(): void {
  localStorage.removeItem(TOKEN_NAME)
}
