import '@/plugins/registerComponentHooks'

import { createLocalVue, shallowMount } from '@vue/test-utils'
import { BootstrapVue, BSpinner } from 'bootstrap-vue'
import Vue, { CreateElement } from 'vue'
import VueI18n from 'vue-i18n'
import Vuelidate from 'vuelidate'

import { getKoulutusjaksoLomake, getKoulutusjaksot } from '@/api/erikoistuva'
import SeurantajaksoForm from '@/forms/seurantajakso-form.vue'
import SeurantajaksoHakuForm from '@/forms/seurantajakso-haku-form.vue'
import store from '@/store'
import LisaaSeurantajakso from '@/views/seurantakeskustelut/erikoistuva/lisaa-seurantajakso.vue'

jest.mock('@/api/erikoistuva', () => ({
  getKoulutusjaksot: jest.fn(),
  getKoulutusjaksoLomake: jest.fn()
}))
jest.mock('@/components/text-editor/text-editor.vue', () => ({
  render: (h: CreateElement) => h('div')
}))
jest.mock('@/store', () => ({ getters: {}, dispatch: jest.fn() }))

Vue.use(VueI18n)
const localVue = createLocalVue()
localVue.use(BootstrapVue)
localVue.use(VueI18n)
localVue.use(Vuelidate)
const i18n = new VueI18n({
  locale: 'fi',
  messages: { fi: jest.requireActual('@/locales/fi.json') }
})

const loadAssessors = 'erikoistuva/getKouluttajatJaVastuuhenkilot'
const dispatch = store.dispatch as jest.Mock
const getPeriods = getKoulutusjaksot as jest.Mock
const getPeriodForm = getKoulutusjaksoLomake as jest.Mock
const mocks = { $isErikoistuva: () => true, $screen: { sm: true }, $date: (value: string) => value }
const settleRequest = () => new Promise((resolve) => setTimeout(resolve, 0))

beforeEach(() => {
  dispatch.mockReset()
})

it('opens the follow-up period search without loading reviewer options', async () => {
  getPeriods.mockResolvedValue({ data: [] })
  getPeriodForm.mockResolvedValue({ data: {} })
  const wrapper = shallowMount(LisaaSeurantajakso, { localVue, i18n, mocks })
  await settleRequest()

  expect(wrapper.findComponent(SeurantajaksoHakuForm).exists()).toBe(true)
  expect(dispatch).not.toHaveBeenCalledWith(loadAssessors)
  wrapper.destroy()
})

it.each([
  { id: undefined, expectedCalls: 1 },
  { id: 21, expectedCalls: 0 }
])(
  'loads reviewer options only for a new follow-up period ($id)',
  async ({ id, expectedCalls }) => {
    let finishRequest: () => void = () => undefined
    dispatch.mockReturnValue(
      new Promise<void>((resolve) => {
        finishRequest = resolve
      })
    )
    const wrapper = shallowMount(SeurantajaksoForm, {
      localVue,
      i18n,
      mocks,
      propsData: {
        editing: true,
        seurantajakso: { id, koulutusjaksot: [] },
        seurantajaksonTiedot: {
          koulutusjaksot: [],
          arvioinnit: [],
          suoritemerkinnat: [],
          teoriakoulutukset: []
        }
      }
    })
    try {
      await wrapper.vm.$nextTick()
      expect(dispatch.mock.calls.filter(([action]) => action === loadAssessors)).toHaveLength(
        expectedCalls
      )
      expect(wrapper.findComponent(BSpinner).exists()).toBe(expectedCalls === 1)
    } finally {
      finishRequest()
      await settleRequest()
      wrapper.destroy()
    }
  }
)
