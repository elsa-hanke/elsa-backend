import { createLocalVue } from '@vue/test-utils'
import Vuex, { Store } from 'vuex'

import { getKouluttajatJaVastuuhenkilot, postLahikouluttaja } from '@/api/erikoistuva'
import erikoistuva from '@/store/erikoistuva'

jest.mock('@/api/erikoistuva', () => ({
  getKouluttajatJaVastuuhenkilot: jest.fn(),
  postLahikouluttaja: jest.fn()
}))

const localVue = createLocalVue()
localVue.use(Vuex)

const fetchAssessors = getKouluttajatJaVastuuhenkilot as jest.Mock
const addTrainer = postLahikouluttaja as jest.Mock
const loadAssessors = 'erikoistuva/getKouluttajatJaVastuuhenkilot'
const assessorList = 'erikoistuva/kouluttajatJaVastuuhenkilot'
const assessor = { id: 101, nimi: 'Test Trainer', sukunimi: 'Trainer' }

const createStore = () =>
  new Store({
    modules: {
      auth: {
        namespaced: true,
        state: { account: { id: 'resident', erikoistuvaLaakari: { opintooikeusKaytossaId: 1 } } },
        getters: {
          account: (state) => state.account
        },
        mutations: {
          selectStudyRight: (state, id: number) => {
            state.account.erikoistuvaLaakari.opintooikeusKaytossaId = id
          }
        }
      },
      erikoistuva
    }
  })

beforeEach(() => {
  fetchAssessors.mockReset()
  addTrainer.mockReset()
})

it.each([{ assessors: [assessor] }, { assessors: [] }])(
  'reuses the loaded reviewer list $assessors',
  async ({ assessors }) => {
    const store = createStore()
    fetchAssessors.mockResolvedValue({ data: assessors })

    await store.dispatch(loadAssessors)
    await store.dispatch(loadAssessors)

    expect(store.getters[assessorList]).toEqual(assessors)
    expect(fetchAssessors).toHaveBeenCalledTimes(1)
  }
)

it('shares a pending reviewer request between concurrent callers', async () => {
  const store = createStore()
  let finishRequest: () => void = () => undefined
  const response = new Promise<{ data: typeof assessor[] }>((resolve) => {
    finishRequest = () => resolve({ data: [assessor] })
  })
  fetchAssessors.mockReturnValue(response)

  const first = store.dispatch(loadAssessors)
  const second = store.dispatch(loadAssessors)
  finishRequest()
  await Promise.all([first, second])

  expect(store.getters[assessorList]).toEqual([assessor])
  expect(fetchAssessors).toHaveBeenCalledTimes(1)
})

it('can retry loading reviewer options after a failed request', async () => {
  const store = createStore()
  fetchAssessors.mockRejectedValueOnce(new Error('Request failed'))
  fetchAssessors.mockResolvedValueOnce({ data: [assessor] })

  await expect(store.dispatch(loadAssessors)).rejects.toThrow('Request failed')
  await store.dispatch(loadAssessors)

  expect(store.getters[assessorList]).toEqual([assessor])
  expect(fetchAssessors).toHaveBeenCalledTimes(2)
})

it('loads the reviewer options for the newly selected study right', async () => {
  const store = createStore()
  const otherAssessor = { id: 102, nimi: 'Other Trainer', sukunimi: 'Trainer' }
  fetchAssessors.mockResolvedValueOnce({ data: [assessor] })
  fetchAssessors.mockResolvedValueOnce({ data: [otherAssessor] })

  await store.dispatch(loadAssessors)
  store.commit('auth/selectStudyRight', 2)
  expect(store.getters[assessorList]).toBeNull()
  await store.dispatch(loadAssessors)

  expect(store.getters[assessorList]).toEqual([otherAssessor])
  expect(fetchAssessors).toHaveBeenCalledTimes(2)
})

it('keeps the active study right options when an earlier request finishes late', async () => {
  const store = createStore()
  const otherAssessor = { id: 102, nimi: 'Other Trainer', sukunimi: 'Trainer' }
  let finishRequest: () => void = () => undefined
  fetchAssessors.mockReturnValueOnce(
    new Promise((resolve) => {
      finishRequest = () => resolve({ data: [assessor] })
    })
  )
  fetchAssessors.mockResolvedValueOnce({ data: [otherAssessor] })

  const earlierRequest = store.dispatch(loadAssessors)
  store.commit('auth/selectStudyRight', 2)
  await store.dispatch(loadAssessors)
  finishRequest()
  await earlierRequest

  expect(store.getters[assessorList]).toEqual([otherAssessor])
  expect(fetchAssessors).toHaveBeenCalledTimes(2)
})

it('reloads reviewer options after adding a trainer', async () => {
  const store = createStore()
  const newTrainer = { id: 103, nimi: 'New Trainer', sukunimi: 'Trainer' }
  fetchAssessors.mockResolvedValueOnce({ data: [assessor] })
  fetchAssessors.mockResolvedValueOnce({ data: [assessor, newTrainer] })
  addTrainer.mockResolvedValueOnce({ data: newTrainer })

  await store.dispatch(loadAssessors)
  await expect(store.dispatch('erikoistuva/postLahikouluttaja', newTrainer)).resolves.toEqual(
    newTrainer
  )
  expect(store.getters[assessorList]).toBeNull()
  await store.dispatch(loadAssessors)

  expect(store.getters[assessorList]).toEqual([assessor, newTrainer])
  expect(fetchAssessors).toHaveBeenCalledTimes(2)
})
