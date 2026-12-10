import { createLocalVue, mount } from '@vue/test-utils'
import axios from 'axios'
import { BootstrapVue } from 'bootstrap-vue'
import Vue from 'vue'
import VueI18n from 'vue-i18n'

import ArvioinnitErikoistuva from '@/views/arvioinnit/arvioinnit-erikoistuva.vue'

jest.mock('axios')
jest.mock('@/store', () => ({ getters: { 'auth/account': { impersonated: false } } }))

const localVue = createLocalVue()
Vue.use(VueI18n)
localVue.use(BootstrapVue)
localVue.use(VueI18n)
const get = axios.get as jest.MockedFunction<typeof axios.get>
const flush = () => new Promise((resolve) => setTimeout(resolve, 0))

function render() {
  return mount(ArvioinnitErikoistuva, {
    localVue,
    i18n: new VueI18n({ locale: 'fi', silentTranslationWarn: true }),
    stubs: {
      ElsaButton: true,
      ElsaFormGroup: true,
      ArvioinninKategoriat: true,
      ArviointipyyntoCard: true,
      'font-awesome-icon': true
    }
  })
}

beforeEach(() => get.mockReset())

it.each([false, true])(
  'waits for options before classifying evaluations (historical: %s)',
  async (historical) => {
    const item = { id: 1, nimi: 'Item', kategoria: { id: 10, nimi: 'Category' } }
    const resolveOptions = jest.fn<void, [unknown]>()
    const options = new Promise((resolve) => {
      resolveOptions.mockImplementation(resolve)
    })
    get.mockImplementation((url) => {
      if (url.endsWith('-rajaimet')) return options
      return Promise.resolve({
        data: [
          {
            arvioitavatKokonaisuudet: [
              { arvioitavaKokonaisuusId: item.id, arvioitavaKokonaisuus: item }
            ]
          }
        ]
      })
    })
    const wrapper = render()
    await flush()
    const previousHeading = () =>
      wrapper.findAll('h2').wrappers.some((h) => h.text() === 'aiemmat-arvioinnit')
    expect(previousHeading()).toBe(false)
    expect(get).toHaveBeenCalledTimes(1)

    resolveOptions({
      data: {
        arvioitavatKokonaisuudet: historical ? [] : [item],
        kouluttajatAndVastuuhenkilot: [],
        tyoskentelyjaksot: []
      }
    })
    await flush()
    expect(get).toHaveBeenCalledTimes(2)
    expect(previousHeading()).toBe(historical)
    wrapper.destroy()
  }
)

it('honors a tab selected while options are still loading', async () => {
  const resolveOptions = jest.fn<void, [unknown]>()
  get.mockReturnValueOnce(
    new Promise((resolve) => {
      resolveOptions.mockImplementation(resolve)
    })
  )
  get.mockResolvedValue({ data: [] })
  const wrapper = render()
  await flush()
  await wrapper.findAll('[role="tab"]').at(1).trigger('click')
  await flush()
  expect(get).toHaveBeenCalledTimes(1)
  resolveOptions({
    data: { arvioitavatKokonaisuudet: [], kouluttajatAndVastuuhenkilot: [], tyoskentelyjaksot: [] }
  })
  await flush()
  expect(get).toHaveBeenCalledTimes(2)
  expect(get).toHaveBeenLastCalledWith('erikoistuva-laakari/suoritusarvioinnit', {
    params: expect.objectContaining({ 'arviointiAika.specified': false })
  })
  wrapper.destroy()
})
