import { createLocalVue, mount } from '@vue/test-utils'
import axios from 'axios'
import { BootstrapVue } from 'bootstrap-vue'
import Vue from 'vue'
import VueI18n from 'vue-i18n'

import ArvioinnitErikoistuva from '@/views/arvioinnit/arvioinnit-erikoistuva.vue'

jest.mock('axios')
jest.mock('@/store', () => ({ getters: { 'auth/account': {} } }))

const fi = jest.requireActual('@/locales/fi.json')
Vue.use(VueI18n)
const localVue = createLocalVue()
localVue.use(BootstrapVue)
localVue.use(VueI18n)

const get = axios.get as jest.Mock
const assessmentsUrl = 'erikoistuva-laakari/suoritusarvioinnit'
const optionsUrl = 'erikoistuva-laakari/suoritusarvioinnit-rajaimet'
const category = { id: 1, nimi: 'Kliininen työ' }
const currentEpa = { id: 10, nimi: 'Voimassa oleva EPA', kategoria: category }
const previousEpa = { id: 20, nimi: 'Aiempi EPA', kategoria: category }
const options = {
  arvioitavatKokonaisuudet: [currentEpa],
  tyoskentelyjaksot: [],
  kouluttajatAndVastuuhenkilot: []
}

function assessment(epa: typeof currentEpa, event: string) {
  return {
    arvioitavaTapahtuma: event,
    tapahtumanAjankohta: '2026-10-01',
    arvioinninAntaja: { nimi: 'Kouluttaja' },
    tyoskentelyjakso: { tyoskentelypaikka: { nimi: 'Sairaala' } },
    arvioitavatKokonaisuudet: [{ arvioitavaKokonaisuusId: epa.id, arvioitavaKokonaisuus: epa }]
  }
}

function deferredResponse(data: unknown) {
  let release!: () => void
  const response = new Promise((resolve) => {
    release = () => resolve({ data })
  })
  return { response, release }
}

function render() {
  return mount(ArvioinnitErikoistuva, {
    localVue,
    i18n: new VueI18n({ locale: 'fi', messages: { fi } }),
    mocks: { $date: (value: string) => value, $screen: { lg: true } },
    stubs: { ElsaFormMultiselect: true, 'font-awesome-icon': true }
  })
}

function flushRendering() {
  return new Promise((resolve) => setTimeout(resolve, 0))
}

describe('Assessments for a trainee', () => {
  beforeEach(() => get.mockReset())

  it('keeps current assessments out of the previous section while the EPA options are loading', async () => {
    const pendingOptions = deferredResponse(options)
    get.mockImplementation((url) =>
      url === optionsUrl
        ? pendingOptions.response
        : Promise.resolve({ data: [assessment(currentEpa, 'Nykyinen arviointi')] })
    )

    const wrapper = render()
    try {
      await flushRendering()
      expect(wrapper.text()).not.toContain(fi['aiemmat-arvioinnit'])
      expect(get.mock.calls.map(([url]) => url)).toEqual([optionsUrl])

      pendingOptions.release()
      await flushRendering()

      expect(wrapper.find('.tab-pane.active').text()).toContain('Nykyinen arviointi')
      expect(wrapper.text()).not.toContain(fi['aiemmat-arvioinnit'])
      expect(get.mock.calls.map(([url]) => url)).toEqual([optionsUrl, assessmentsUrl])
    } finally {
      wrapper.destroy()
    }
  })

  it('renders the previous section for an assessment outside the current EPA options', async () => {
    get.mockImplementation((url) =>
      Promise.resolve({
        data: url === optionsUrl ? options : [assessment(previousEpa, 'Aiempi arviointi')]
      })
    )

    const wrapper = render()
    try {
      await flushRendering()

      const previousHeading = wrapper.find('.tab-pane.active h2')
      expect(previousHeading.text()).toBe(fi['aiemmat-arvioinnit'])
      expect(previousHeading.element.parentElement?.textContent).toContain('Aiempi arviointi')
    } finally {
      wrapper.destroy()
    }
  })

  it('loads assessment requests while options are pending and ignores late assessments on the requests tab', async () => {
    const pendingOptions = deferredResponse(options)
    const pendingAssessments = deferredResponse([assessment(currentEpa, 'Nykyinen arviointi')])
    get.mockImplementation((url, config) => {
      if (url === optionsUrl) return pendingOptions.response
      return config.params['arviointiAika.specified'] === false
        ? Promise.resolve({ data: [] })
        : pendingAssessments.response
    })

    const wrapper = render()
    try {
      await flushRendering()
      const tabs = wrapper.findAll('[role="tab"]')
      await tabs.at(1).trigger('click')
      expect(get).toHaveBeenLastCalledWith(assessmentsUrl, {
        params: expect.objectContaining({ 'arviointiAika.specified': false })
      })
      await flushRendering()
      const emptyRequestsMessage = fi['kaikkiin-arviointipyyntoihisi-on-tehty-arviointi']
      expect(wrapper.find('.tab-pane.active').text()).toContain(emptyRequestsMessage)

      pendingOptions.release()
      await flushRendering()
      expect(get).toHaveBeenCalledTimes(2)

      await tabs.at(0).trigger('click')
      expect(get).toHaveBeenCalledTimes(3)
      await tabs.at(1).trigger('click')

      pendingAssessments.release()
      await flushRendering()
      expect(wrapper.find('.tab-pane.active').text()).toContain(emptyRequestsMessage)
    } finally {
      wrapper.destroy()
    }
  })
})
