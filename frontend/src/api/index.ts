import axios from 'axios'

import store from '@/store'
import { OmatTiedotLomake, OmatTiedotLomakeErikoistuja } from '@/types'
import { runActiveContextChange } from '@/utils/active-context-channel'
import { setCookie, getCookie } from '@/utils/cookies'
import { wrapToFormData } from '@/utils/functions'

export const ELSA_API_LOCATION =
  process.env.NODE_ENV === 'production'
    ? `${window.location.protocol}//api.${window.location.hostname}${
        window.location.port ? ':' + window.location.port : ''
      }`
    : ''

const KOEJAKSO_WORK_PERIOD_ATTACHMENT_URL =
  /^\/?vastuuhenkilo\/koejakso\/vastuuhenkilonarvio\/\d+\/tyoskentelyjakso-liite\/\d+$/

axios.defaults.baseURL = `${ELSA_API_LOCATION}/api/`
axios.defaults.withCredentials = true
axios.interceptors.request.use((req) => {
  const xsrfToken = getCookie('XSRF-TOKEN')
  if (xsrfToken) {
    req.headers['X-XSRF-TOKEN'] = xsrfToken
  }
  const hostname = window.location.hostname
  if (hostname !== 'testi.elsapalvelu.fi') {
    return req
  }
  let accessKey
  const queryString = window.location.search
  const urlParams = new URLSearchParams(queryString)
  accessKey = urlParams.get('accessKey')
  if (accessKey) {
    setCookie('ACCESS-KEY', accessKey, 60 * 60 * 24 * 3650)
  } else {
    accessKey = getCookie('ACCESS-KEY')
  }

  if (accessKey) {
    req.headers['X-Access-Key'] = accessKey
  }

  return req
})
axios.interceptors.response.use(
  (response) => {
    return response
  },
  (error) => {
    const status = error.response?.status
    if (
      status === 403 &&
      error.config?.method === 'get' &&
      KOEJAKSO_WORK_PERIOD_ATTACHMENT_URL.test(error.config.url ?? '')
    ) {
      return Promise.reject(error)
    }

    switch (status) {
      case 401:
      case 403:
        if (window.location.pathname !== '/kirjautuminen' && store.getters['auth/isLoggedIn']) {
          store.dispatch('auth/logout')
          window.location.href = '/kirjautuminen'
        }
        break
    }
    return Promise.reject(error)
  }
)

export async function getKayttaja() {
  return await axios.get('kayttaja')
}

export async function putKayttaja(form: OmatTiedotLomake) {
  return await axios.put('kayttaja', wrapToFormData(form), {
    headers: { 'Content-Type': 'multipart/form-data' }
  })
}

export async function putErikoistuvaLaakari(form: OmatTiedotLomakeErikoistuja) {
  return await axios.put('erikoistuva-laakari', wrapToFormData(form), {
    headers: { 'Content-Type': 'multipart/form-data' }
  })
}

export async function localLogout() {
  return await axios.get('local-logout')
}

export async function sloKaytossa() {
  return await axios.get('slo-kaytossa')
}

export async function vaihdaRooli(rooli: string) {
  // ELSAINSI-73: tämä välilehti latautuu itse uudelleen, muut välilehdet synkronoidaan
  return await runActiveContextChange(() =>
    axios.post('vaihda-rooli', wrapToFormData({ rooli: rooli }))
  )
}
