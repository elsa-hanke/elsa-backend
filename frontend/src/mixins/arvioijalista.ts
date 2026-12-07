import Vue from 'vue'
import Component from 'vue-class-component'

import store from '@/store'
import { KayttajaValinta } from '@/types'

@Component
export default class ArvioijalistaMixin extends Vue {
  arvioijienLataus = false
  arvioijienHakuEpaonnistui = false

  get kouluttajat(): KayttajaValinta[] {
    return store.getters['erikoistuva/kouluttajatJaVastuuhenkilot'] ?? []
  }

  async haeArvioijat() {
    this.arvioijienHakuEpaonnistui = false
    this.arvioijienLataus = store.getters['erikoistuva/kouluttajatJaVastuuhenkilot'] == null
    try {
      await store.dispatch('erikoistuva/getKouluttajatJaVastuuhenkilot')
    } catch {
      this.arvioijienHakuEpaonnistui = true
    } finally {
      this.arvioijienLataus = false
    }
  }
}
