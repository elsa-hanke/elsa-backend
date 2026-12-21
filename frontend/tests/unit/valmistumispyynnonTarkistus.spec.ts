import '@/plugins/registerComponentHooks'

import { createLocalVue, shallowMount } from '@vue/test-utils'
import Vue, { CreateElement, VueConstructor } from 'vue'
import VueI18n from 'vue-i18n'
import Vuelidate from 'vuelidate'

import { putValmistumispyynto } from '@/api/virkailija'
import ConfirmationModal from '@/components/modal/confirmation-modal.vue'
import ReturnToSenderModal from '@/components/modal/return-to-sender-modal.vue'
import YekReview from '@/views/valmistumispyynnot-yek/virkailija/valmistumispyynnon-tarkistus-yek.vue'
import Review from '@/views/valmistumispyynnot/virkailija/valmistumispyynnon-tarkistus.vue'

jest.mock('@/api', () => ({ ELSA_API_LOCATION: '' }))
jest.mock('@/api/virkailija', () => ({ putValmistumispyynto: jest.fn() }))
jest.mock('@/components/erikoistuva-details/erikoistuva-details.vue', () => ({
  render: (h: CreateElement) => h('div')
}))
jest.mock('@/components/text-editor/text-editor.vue', () => ({
  render: (h: CreateElement) => h('div')
}))
jest.mock('@/views/opintosuoritukset/opintosuoritus-tab.vue', () => ({
  render: (h: CreateElement) => h('div')
}))

Vue.use(VueI18n)
const localVue = createLocalVue()
localVue.use(VueI18n)
localVue.use(Vuelidate)
const fi = jest.requireActual('@/locales/fi.json')

const save = putValmistumispyynto as jest.Mock
const reason = 'Täydennä tiedot'
const actions = [
  { id: 'confirm-send', draft: false },
  { id: 'confirm-save', draft: true },
  { id: 'return-to-sender', draft: false }
]

describe.each<[string, VueConstructor<Vue>]>([
  ['EL', Review],
  ['YEK', YekReview]
])('%s graduation review', (_, component) => {
  beforeEach(() => save.mockReset())

  it.each(actions)('blocks repeated $id during saving and navigation', async ({ id, draft }) => {
    let rejectSave!: () => void
    const pending = new Promise((_, reject) => {
      rejectSave = () => reject(new Error('Network error'))
    })
    save.mockReturnValue(pending)

    let finishNavigation!: () => void
    const navigation = new Promise<void>((resolve) => {
      finishNavigation = resolve
    })
    const replace = jest.fn().mockReturnValue(navigation)
    const wrapper = shallowMount(component, {
      localVue,
      i18n: new VueI18n({ locale: 'fi', messages: { fi } }),
      mocks: {
        $router: { replace },
        $bvToast: { toast: jest.fn() }
      },
      stubs: ['b-container', 'b-row', 'b-col', 'b-spinner', 'b-breadcrumb'],
      data: () => ({ valmistumispyynto: { id: 42 } })
    })

    function confirm(actionId: string) {
      if (actionId === 'return-to-sender') {
        wrapper.findComponent(ReturnToSenderModal).vm.$emit('submit', reason)
      } else {
        const dialog = wrapper
          .findAllComponents(ConfirmationModal)
          .wrappers.find((modal) => modal.props('id') === actionId)
        if (!dialog) throw new Error(`Missing confirmation dialog: ${actionId}`)
        dialog.vm.$emit('submit')
      }
    }

    try {
      confirm(id)
      confirm(id)
      expect(save).toHaveBeenCalledTimes(1)
      expect(save).toHaveBeenCalledWith(expect.objectContaining({ id: 42, keskenerainen: draft }))
      expect(save.mock.calls[0][0].korjausehdotus).toBe(
        id === 'return-to-sender' ? reason : undefined
      )

      await wrapper.vm.$nextTick()
      actions.forEach(({ id: actionId }) => confirm(actionId))
      expect(save).toHaveBeenCalledTimes(1)

      rejectSave()
      await wrapper.vm.$nextTick()

      save.mockResolvedValue({ data: { id: 42 } })
      confirm(draft ? 'confirm-send' : id)
      await new Promise((resolve) => setTimeout(resolve, 0))
      expect(save).toHaveBeenCalledTimes(2)
      expect(save.mock.calls[1][0]).toEqual({
        ...save.mock.calls[0][0],
        keskenerainen: false
      })
      expect(replace).toHaveBeenCalledTimes(1)

      actions.forEach(({ id: actionId }) => confirm(actionId))
      expect(save).toHaveBeenCalledTimes(2)
    } finally {
      finishNavigation()
      await navigation
      wrapper.destroy()
    }
  })
})
