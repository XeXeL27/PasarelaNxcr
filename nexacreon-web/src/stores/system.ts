import { defineStore } from 'pinia'
import { ref } from 'vue'
import { api } from '@/lib/api'
import type { Merchant, SystemInfo } from '@/lib/types'

/** Datos generales del sistema y, para el admin, la lista de comercios (para mostrar nombres). */
export const useSystem = defineStore('system', () => {
  const info = ref<SystemInfo | null>(null)
  const merchants = ref<Merchant[]>([])

  async function loadInfo() {
    info.value = await api.get<SystemInfo>('/api/panel/system')
  }

  async function loadMerchants() {
    merchants.value = await api.get<Merchant[]>('/api/admin/merchants')
  }

  function merchantName(id: string | null | undefined) {
    if (!id) return ''
    return merchants.value.find((m) => m.id === id)?.tradeName ?? id
  }

  function reset() {
    info.value = null
    merchants.value = []
  }

  return { info, merchants, loadInfo, loadMerchants, merchantName, reset }
})
