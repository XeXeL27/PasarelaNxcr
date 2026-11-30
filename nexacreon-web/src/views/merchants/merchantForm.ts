// Datos y reglas del formulario de comercio: los usan el alta y la ficha editable.
// Las reglas son las mismas que valida el servidor (MerchantRequests.java).
import { v } from '@/lib/rules'
import type { BankAccount, Merchant } from '@/lib/types'

export type ProfileForm = {
  tradeName: string
  legalName: string
  taxId: string
  contactName: string
  email: string
  phone: string
  commissionPercent: string
  settlementMode: string
  qrLifetimeMinutes: string
}

export type BankForm = {
  bankName: string
  accountType: string
  accountNumber: string
  holderName: string
  holderDocument: string
  currency: string
}

export type BankCredentialsForm = {
  accountId: string
  authorizationId: string
  destinationAccountId: string
}

export function profileFrom(m: Merchant | null, defaultPercent = 1): ProfileForm {
  return {
    tradeName: m?.tradeName ?? '',
    legalName: m?.legalName ?? '',
    taxId: m?.taxId ?? '',
    contactName: m?.contactName ?? '',
    email: m?.email ?? '',
    phone: m?.phone ?? '',
    commissionPercent: m ? String(m.commissionPercent) : String(defaultPercent),
    settlementMode: m?.settlementMode ?? 'COLLECTED',
    qrLifetimeMinutes: String(m?.qrLifetimeMinutes ?? 1440),
  }
}

export function bankFrom(b: BankAccount | null | undefined): BankForm {
  return {
    bankName: b?.bankName ?? '',
    accountType: b?.accountType ?? '',
    accountNumber: b?.accountNumber ?? '',
    holderName: b?.holderName ?? '',
    holderDocument: b?.holderDocument ?? '',
    currency: b?.currency ?? 'BOB',
  }
}

export function bankCredentialsFrom(m: Merchant | null): BankCredentialsForm {
  return {
    accountId: m?.bankCredentials.accountId ?? '',
    authorizationId: '',
    destinationAccountId: m?.bankCredentials.destinationAccountId ?? '1',
  }
}

export const profileRules = {
  tradeName: [v.required('Ingrese el nombre comercial'), v.max(100), v.businessName],
  legalName: [v.required('Ingrese la razon social'), v.max(150), v.businessName],
  taxId: [v.required('Ingrese el NIT'), v.digits, v.between(5, 15)],
  contactName: [v.required('Ingrese el nombre del contacto'), v.max(100), v.personName],
  email: [v.required('Ingrese el correo'), v.max(120), v.email],
  phone: [v.required('Ingrese el telefono'), v.digits, v.between(7, 15)],
  commissionPercent: [v.required('Ingrese la comision'), v.range(0, 20, 'Entre 0 y 20 %')],
  settlementMode: [v.required('Elija el modo de liquidacion')],
  qrLifetimeMinutes: [v.required('Elija la duracion del QR')],
}

export const bankRules = {
  bankName: [v.required('Elija el banco')],
  accountType: [v.required('Elija el tipo de cuenta')],
  accountNumber: [v.required('Ingrese el numero de cuenta'), v.digits, v.between(6, 20)],
  holderName: [v.required('Ingrese el titular'), v.max(120), v.businessName],
  holderDocument: [v.required('Ingrese el documento del titular'), v.max(20), v.document],
  currency: [v.required('Elija la moneda')],
}

export function bankIsEmpty(b: BankForm) {
  return !b.bankName && !b.accountType && !b.accountNumber && !b.holderName && !b.holderDocument
}

export function profilePayload(p: ProfileForm) {
  return { ...trimAll(p), commissionPercent: Number(p.commissionPercent), qrLifetimeMinutes: Number(p.qrLifetimeMinutes) }
}

export function bankPayload(b: BankForm) {
  return trimAll(b)
}

function trimAll<T extends object>(o: T): T {
  return Object.fromEntries(Object.entries(o).map(([k, val]) => [k, typeof val === 'string' ? val.trim() : val])) as T
}

export const qrLifetimeHelp =
  'Si el cliente no paga en ese tiempo, el QR se anula solo en el banco y el cobro queda VENCIDO. Maximo un dia.'

export const modeHelp: Record<string, string> = {
  COLLECTED: 'Los QR se generan con la cuenta de Nexacreon. Nexacreon le transfiere el neto en cada liquidacion.',
  DIRECT: 'Los QR se generan con las credenciales del banco del comercio y el banco le deposita directo. Nexacreon le cobra la comision aparte.',
}
