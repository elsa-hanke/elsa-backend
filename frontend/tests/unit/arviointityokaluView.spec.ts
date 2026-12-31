import { createLocalVue, shallowMount } from '@vue/test-utils'
import { BootstrapVue } from 'bootstrap-vue'
import Vue from 'vue'
import VueI18n from 'vue-i18n'

import { getArviointityokalu } from '@/api/tekninen-paakayttaja'
import ElsaButton from '@/components/button/button.vue'
import { ArviointityokaluTila } from '@/utils/constants'
import ArviointityokaluView from '@/views/arviointityokalut/arviointityokalu.vue'

jest.mock('@/api/tekninen-paakayttaja', () => ({ getArviointityokalu: jest.fn() }))

Vue.use(VueI18n)
const localVue = createLocalVue()
localVue.use(BootstrapVue)
localVue.use(VueI18n)
const fi = jest.requireActual('@/locales/fi.json')

it('shows the Edit link only after the assessment tool has loaded', async () => {
  const tool = {
    id: 11,
    nimi: 'Arviointityökalu',
    tila: ArviointityokaluTila.JULKAISTU,
    kaytossa: true,
    kysymykset: []
  }
  const response = Promise.resolve({ data: tool })
  ;(getArviointityokalu as jest.Mock).mockReturnValue(response)

  const wrapper = shallowMount(ArviointityokaluView, {
    localVue,
    i18n: new VueI18n({ locale: 'fi', messages: { fi } }),
    mocks: { $route: { params: { arviointityokaluId: tool.id } } }
  })
  const editLink = () =>
    wrapper
      .findAllComponents(ElsaButton)
      .wrappers.find((button) => button.text() === fi['muokkaa-arviointityokalua'])

  try {
    expect(editLink()).toBeUndefined()

    await response
    await wrapper.vm.$nextTick()

    expect(editLink()?.exists()).toBe(true)
  } finally {
    wrapper.destroy()
  }
})
