// Tipos de la API de la pasarela (ver nexacreon-gateway/api/dto).

export type Role = 'ADMIN' | 'MERCHANT'
export type PaymentStatus = 'PENDING' | 'PAID' | 'EXPIRED' | 'CANCELLED' | 'FAILED'
export type FundsDestination = 'NEXACREON' | 'MERCHANT'
export type MerchantStatus = 'ACTIVE' | 'SUSPENDED' | 'INACTIVE'
export type SettlementMode = 'DIRECT' | 'COLLECTED'
export type BankAccountType = 'CAJA_AHORRO' | 'CUENTA_CORRIENTE'
export type SettlementType = 'PAYOUT' | 'COMMISSION_CHARGE'
export type SettlementStatus = 'PENDING' | 'COMPLETED' | 'CANCELLED'
export type Currency = 'BOB' | 'USD'

export interface SessionUser {
  username: string
  fullName: string
  role: Role
  merchantId: string | null
  merchantName: string | null
}

export interface SessionResponse {
  token: string
  expiresAt: string
  user: SessionUser
}

export interface SystemInfo {
  bankEnvironment: 'SIMULATOR' | 'TEST' | 'PROD'
  simulator: boolean
  defaultCommissionPercent: number
}

export interface Payment {
  id: string
  merchantId: string
  externalReference: string
  status: PaymentStatus
  amount: number
  currency: Currency
  commission: number
  netAmount: number
  description: string
  provider: string
  providerQrId: string | null
  qrImageBase64: string | null
  expiresOn: string | null
  /** Momento en que el QR se anula solo si sigue pendiente. */
  expiresAt: string | null
  voucherId: string | null
  fundsDestination: FundsDestination
  settlementId: string | null
  createdAt: string
  paidAt: string | null
}

export interface CurrencySummary {
  currency: Currency
  paidCount: number
  paidAmount: number
  commission: number
  netAmount: number
  pendingCount: number
  pendingAmount: number
  unsettledPayoutCount: number
  unsettledPayout: number
  unsettledCommissionCount: number
  unsettledCommission: number
}

export interface BankAccount {
  bankName: string
  accountType: BankAccountType
  accountNumber: string
  holderName: string
  holderDocument: string
  currency: Currency
}

export interface Merchant {
  id: string
  tradeName: string
  legalName: string | null
  taxId: string | null
  contactName: string | null
  email: string | null
  phone: string | null
  status: MerchantStatus
  commissionPercent: number
  settlementMode: SettlementMode
  bankAccount: BankAccount | null
  bankCredentials: { configured: boolean; accountId: string | null; destinationAccountId: string | null }
  apiKey: { configured: boolean; prefix: string | null; createdAt: string | null }
  /** Minutos que dura un QR antes de anularse solo (maximo 1440 = un dia). */
  qrLifetimeMinutes: number
  webhook: { url: string | null; secretConfigured: boolean; secretCreatedAt: string | null }
  createdAt: string
  updatedAt: string
}

export type WebhookStatus = 'PENDING' | 'DELIVERED' | 'FAILED'

/** Aviso al sistema del comercio. */
export interface WebhookDelivery {
  id: string
  event: string
  paymentId: string | null
  status: WebhookStatus
  attempts: number
  lastStatusCode: number | null
  lastError: string | null
  createdAt: string
  lastAttemptAt: string | null
  nextAttemptAt: string | null
  deliveredAt: string | null
  payload: string
}

export interface NewWebhookSecret {
  secret: string
  createdAt: string
}

export interface IntegrationResponse {
  merchant: Merchant
  webhookSecret: NewWebhookSecret | null
}

/** Aviso recibido por el receptor de prueba del simulador (/sim/merchant-hooks). */
export interface SimMerchantHook {
  receivedAt: string
  store: string
  event: string | null
  delivery: string | null
  timestamp: string | null
  signature: string | null
  body: string | null
}

export interface MerchantProfile {
  tradeName: string
  legalName: string
  taxId: string
  contactName: string
  email: string
  phone: string
  commissionPercent: number | string
  settlementMode: SettlementMode
}

export interface NewApiKey {
  apiKey: string
  prefix: string
  createdAt: string
}

export interface AppUser {
  id: string
  username: string
  fullName: string
  role: Role
  merchantId: string | null
  active: boolean
  createdAt: string
  lastLoginAt: string | null
}

export interface Settlement {
  id: string
  code: string
  merchantId: string
  type: SettlementType
  status: SettlementStatus
  currency: Currency
  paymentsCount: number
  grossAmount: number
  commission: number
  netAmount: number
  amountDue: number
  cutoffDate: string
  firstPaidAt: string | null
  lastPaidAt: string | null
  bankName: string | null
  bankAccountType: string | null
  bankAccountNumber: string | null
  bankAccountHolder: string | null
  bankHolderDocument: string | null
  transferReference: string | null
  notes: string | null
  createdAt: string
  createdBy: string | null
  completedAt: string | null
  completedBy: string | null
  cancelledAt: string | null
  payments: Payment[] | null
}

/** QR del simulador de cobros (/sim/qr). */
export interface SimQr {
  id: number
  accountId: string
  destinationAccountId: string
  amount: number
  currency: Currency
  gloss: string
  additionalData: string
  statusId: number
  cancelled: boolean
  voucherId: string | null
  expirationDate: string
  paidAt: string | null
}
