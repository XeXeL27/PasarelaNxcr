import type { InjectionKey, Ref } from 'vue'

export const fichaKey: InjectionKey<{ editing: Ref<boolean> }> = Symbol('ficha')
