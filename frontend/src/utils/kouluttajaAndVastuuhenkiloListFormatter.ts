import Vue from 'vue'

export function formatList<T extends { nimi: string; sahkoposti?: string | null }>(
  vue: Vue,
  kouluttajatAndVastuuhenkilot?: T[]
): T[] {
  return kouluttajatAndVastuuhenkilot
    ? kouluttajatAndVastuuhenkilot.map((kayttaja) => {
        if (kayttaja.sahkoposti) {
          const formattedKayttaja = Object.assign({}, kayttaja)
          formattedKayttaja.nimi = `${kayttaja.nimi} (${kayttaja.sahkoposti})`
          return formattedKayttaja
        } else {
          return kayttaja
        }
      })
    : []
}
