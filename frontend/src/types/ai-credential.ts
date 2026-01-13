/**
 * AI 凭证
 */
export interface AiCredential {
  apiKey: string | null
}

/**
 * AI 凭证保存请求
 */
export interface AiCredentialForm {
  apiKey: string
}

/**
 * DeepSeek 余额信息
 */
export interface DeepSeekBalance {
  isAvailable: boolean
  currency: string
  totalBalance: string
  grantedBalance: string
  toppedUpBalance: string
}
