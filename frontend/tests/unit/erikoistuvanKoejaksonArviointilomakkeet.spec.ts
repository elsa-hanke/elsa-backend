import '@/plugins/registerComponentHooks'

import { createLocalVue, mount, shallowMount } from '@vue/test-utils'
import { BootstrapVue, BSpinner } from 'bootstrap-vue'
import Vue from 'vue'
import VueI18n from 'vue-i18n'
import Vuelidate from 'vuelidate'

import ElsaButton from '@/components/button/button.vue'
import KoulutuspaikanArvioijat from '@/components/koejakson-vaiheet/koulutuspaikan-arvioijat.vue'
import ConfirmationModal from '@/components/modal/confirmation-modal.vue'
import store from '@/store'
import { LomakeTilat } from '@/utils/constants'
import { toastFail } from '@/utils/toast'
import Kehittamistoimenpiteet from '@/views/koejakso/erikoistuva/arviointilomake-kehittamistoimenpiteet/erikoistuva-arviointilomake-kehittamistoimenpiteet.vue'
import Loppukeskustelu from '@/views/koejakso/erikoistuva/arviointilomake-loppukeskustelu/erikoistuva-arviointilomake-loppukeskustelu.vue'
import Valiarviointi from '@/views/koejakso/erikoistuva/arviointilomake-valiarviointi/erikoistuva-arviointilomake-valiarviointi.vue'

jest.mock('@/store', () => ({ dispatch: jest.fn() }))
jest.mock('@/utils/toast', () => ({ toastSuccess: jest.fn(), toastFail: jest.fn() }))

Vue.use(VueI18n)
const localVue = createLocalVue()
localVue.use(BootstrapVue)
localVue.use(VueI18n)
localVue.use(Vuelidate)

const cases = [
  {
    component: Valiarviointi,
    action: 'Valiarviointi',
    assessmentKey: 'valiarviointi',
    statusKey: 'valiarvioinninTila',
    previousFields: { edistyminenTavoitteidenMukaista: true, vahvuudet: 'Previous assessment' },
    newFields: { edistyminenTavoitteidenMukaista: null, vahvuudet: '' }
  },
  {
    component: Kehittamistoimenpiteet,
    action: 'Kehittamistoimenpiteet',
    assessmentKey: 'kehittamistoimenpiteet',
    statusKey: 'kehittamistoimenpiteidenTila',
    previousFields: { kehittamistoimenpiteetRiittavat: true },
    newFields: { kehittamistoimenpiteetRiittavat: null }
  },
  {
    component: Loppukeskustelu,
    action: 'Loppukeskustelu',
    assessmentKey: 'loppukeskustelu',
    statusKey: 'loppukeskustelunTila',
    previousFields: {
      koejaksonPaattymispaiva: '2026-08-03',
      esitetaanKoejaksonHyvaksymista: true,
      jatkotoimenpiteet: 'Previous assessment'
    },
    newFields: {
      koejaksonPaattymispaiva: '2026-08-03',
      esitetaanKoejaksonHyvaksymista: null,
      jatkotoimenpiteet: null
    }
  }
]

const dispatch = store.dispatch as jest.Mock
const loadAssessors = 'erikoistuva/getKouluttajatJaVastuuhenkilot'

async function mountAssessment(
  { component, action, assessmentKey, statusKey, previousFields }: typeof cases[number],
  {
    editable = false,
    pendingAssessors,
    renderAssessors = false
  }: {
    editable?: boolean
    pendingAssessors?: Promise<void>
    renderAssessors?: boolean
  } = {}
) {
  const savedAssessment = {
    id: 21,
    ...previousFields,
    erikoistuvanKuittausaika: '2026-12-01',
    lahikouluttaja: {
      id: 101,
      nimi: 'Trainer',
      sopimusHyvaksytty: true,
      kuittausaika: '2026-12-03'
    },
    lahiesimies: { id: 102, nimi: 'Supervisor', sopimusHyvaksytty: false, kuittausaika: null }
  }
  const koejakso: Record<string, unknown> = {
    aloituskeskustelu: { koejaksonAlkamispaiva: '2026-01-03' },
    valiarviointi: { kehittamistoimenpiteet: 'Agreed development actions' },
    [statusKey]: editable ? LomakeTilat.UUSI : LomakeTilat.ODOTTAA_HYVAKSYNTAA,
    [assessmentKey]: editable ? null : savedAssessment
  }
  const getters = Vue.observable({
    'auth/account': {
      firstName: 'Resident',
      lastName: 'Doctor',
      erikoistuvaLaakari: {
        erikoisalaNimi: 'Psykiatria',
        opiskelijatunnus: '1234',
        opintooikeudet: [],
        yliopisto: 'UEF'
      }
    },
    'erikoistuva/koejakso': koejakso,
    'erikoistuva/kouluttajatJaVastuuhenkilot': null
  })
  Object.assign(store, { getters })
  dispatch.mockImplementation(async (dispatchedAction: string) => {
    if (dispatchedAction === loadAssessors) {
      await pendingAssessors
    }
    if (dispatchedAction === `erikoistuva/delete${action}`) {
      getters['erikoistuva/koejakso'] = {
        ...getters['erikoistuva/koejakso'],
        [statusKey]: LomakeTilat.UUSI,
        [assessmentKey]: null
      }
    }
  })

  const i18n = new VueI18n({
    locale: 'fi',
    messages: { fi: jest.requireActual('@/locales/fi.json') }
  })
  const render = renderAssessors ? mount : shallowMount
  const wrapper = render<Vue>(component, {
    localVue,
    i18n,
    mocks: { $date: (value: string) => value },
    stubs: { 'font-awesome-icon': true, ElsaFormGroup: true, ErikoistuvaDetails: true }
  })
  await settleRequest()
  const modals = wrapper.findAllComponents(ConfirmationModal).wrappers
  const clearForm = modals.find((modal) => modal.props('id') === 'confirm-form-delete')
  const sendForm = modals.find((modal) => modal.props('id') === 'confirm-send')
  if (!clearForm || !sendForm) {
    throw new Error('Expected confirmation modals for clearing and sending the assessment')
  }
  return { wrapper, clearForm, sendForm }
}

const settleRequest = () => new Promise((resolve) => setTimeout(resolve, 0))

beforeEach(() => jest.clearAllMocks())

describe.each(cases)('$action', (assessmentCase) => {
  const { action, previousFields, newFields } = assessmentCase

  it('sends a new assessment without the earlier approval after clearing', async () => {
    const { wrapper, clearForm, sendForm } = await mountAssessment(assessmentCase)
    clearForm.vm.$emit('submit')
    await settleRequest()
    expect(dispatch).toHaveBeenLastCalledWith(`erikoistuva/delete${action}`, expect.anything())
    sendForm.vm.$emit('submit')
    await wrapper.vm.$nextTick()

    expect(dispatch).toHaveBeenLastCalledWith(
      `erikoistuva/post${action}`,
      expect.objectContaining({
        id: null,
        lahikouluttaja: expect.objectContaining({
          id: 101,
          nimi: 'Trainer',
          sopimusHyvaksytty: false,
          kuittausaika: ''
        }),
        lahiesimies: expect.objectContaining({
          id: 102,
          nimi: 'Supervisor',
          sopimusHyvaksytty: false,
          kuittausaika: ''
        }),
        ...newFields
      })
    )
    wrapper.destroy()
  })

  it('preserves the assessment and lets the resident retry if clearing fails', async () => {
    const { wrapper, clearForm } = await mountAssessment(assessmentCase)
    const clearButton = wrapper.getComponent(ElsaButton)
    dispatch.mockRejectedValueOnce(new Error('Delete failed'))

    clearForm.vm.$emit('submit')
    await settleRequest()

    expect(toastFail).toHaveBeenCalledWith(
      wrapper.vm,
      wrapper.vm.$t('lomakkeen-tyhjennys-epaonnistui')
    )
    expect(clearButton.props('loading')).toBe(false)

    const callsBeforeRetry = dispatch.mock.calls.length
    clearForm.vm.$emit('submit')
    await settleRequest()

    expect(dispatch).toHaveBeenCalledTimes(callsBeforeRetry + 1)
    expect(dispatch).toHaveBeenLastCalledWith(
      `erikoistuva/delete${action}`,
      expect.objectContaining({
        id: 21,
        lahikouluttaja: expect.objectContaining({
          id: 101,
          sopimusHyvaksytty: true,
          kuittausaika: '2026-12-03'
        }),
        lahiesimies: expect.objectContaining({ id: 102 }),
        ...previousFields
      })
    )
    wrapper.destroy()
  })
})

describe.each(cases)('$action reviewer loading', (assessmentCase) => {
  const loadCount = () => dispatch.mock.calls.filter(([action]) => action === loadAssessors).length

  it('displays the assigned reviewers without requesting the options for a submitted assessment', async () => {
    const { wrapper } = await mountAssessment(assessmentCase, { renderAssessors: true })
    await settleRequest()

    const reviewers = wrapper.getComponent(KoulutuspaikanArvioijat)
    expect(reviewers.text()).toContain('Trainer')
    expect(reviewers.text()).toContain('Supervisor')
    expect(loadCount()).toBe(0)
    wrapper.destroy()
  })

  it('requests the options once when opening an editable assessment', async () => {
    const { wrapper } = await mountAssessment(assessmentCase, {
      editable: true,
      renderAssessors: true
    })
    await settleRequest()

    expect(loadCount()).toBe(1)
    wrapper.destroy()
  })

  it('requests the options when clearing makes the assessment editable', async () => {
    const { wrapper, clearForm } = await mountAssessment(assessmentCase, { renderAssessors: true })
    await settleRequest()
    dispatch.mockClear()

    clearForm.vm.$emit('submit')
    await settleRequest()

    expect(loadCount()).toBe(1)
    wrapper.destroy()
  })

  it('shows a spinner in the reviewer fields while loading the options', async () => {
    let finishLoading: () => void = () => undefined
    const pendingAssessors = new Promise<void>((resolve) => {
      finishLoading = resolve
    })
    const { wrapper } = await mountAssessment(assessmentCase, {
      editable: true,
      pendingAssessors,
      renderAssessors: true
    })
    try {
      const reviewers = wrapper.findComponent(KoulutuspaikanArvioijat)
      expect(reviewers.exists()).toBe(true)
      expect(reviewers.findComponent(BSpinner).exists()).toBe(true)
    } finally {
      finishLoading()
      await settleRequest()
      wrapper.destroy()
    }
  })
})
