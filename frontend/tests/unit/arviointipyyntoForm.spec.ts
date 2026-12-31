import { createLocalVue, mount } from '@vue/test-utils'
import { BootstrapVue } from 'bootstrap-vue'
import VueI18n from 'vue-i18n'
import Vuelidate from 'vuelidate'

import ArviointipyyntoForm from '@/forms/arviointipyynto-form.vue'

jest.mock('@/store', () => ({ getters: {} }))

const fi = jest.requireActual('@/locales/fi.json')
const localVue = createLocalVue()
localVue.use(BootstrapVue)
localVue.use(VueI18n)
localVue.use(Vuelidate)

async function render() {
  const wrapper = mount(ArviointipyyntoForm, {
    localVue,
    i18n: new VueI18n({ locale: 'fi', messages: { fi } }),
    propsData: {
      value: {
        tyoskentelyjakso: {
          id: 1,
          alkamispaiva: '2026-10-01',
          tyoskentelypaikka: { nimi: 'Sairaala' }
        },
        arvioitavatKokonaisuudet: [{ arvioitavaKokonaisuus: { id: 2, nimi: 'Kliininen työ' } }],
        arvioinninAntaja: { id: 3, nimi: 'Kouluttaja' },
        tapahtumanAjankohta: '2026-10-02'
      }
    },
    mocks: { $date: (value: string) => value },
    stubs: {
      ElsaFormDatepicker: {
        template: '<div />',
        methods: { validateForm: () => true }
      },
      ElsaFormMultiselect: true,
      'font-awesome-icon': true
    }
  })
  await wrapper.vm.$nextTick()
  return wrapper
}

describe('Arviointipyynto event length validation', () => {
  it('rejects 256 characters and submits the event after it is shortened to 255', async () => {
    const wrapper = await render()
    const input = wrapper.find('input[type="text"]')
    const feedback = wrapper.find(`[id="${input.attributes('aria-describedby')}"]`)
    const form = wrapper.find('form')

    await input.setValue('ä'.repeat(256))
    await input.trigger('blur')
    expect(input.classes()).toContain('is-invalid')
    expect(feedback.text()).toBe(fi['tieto-on-liian-pitka-enintaan-255-merkkia'])
    expect((input.element as HTMLInputElement).value).toHaveLength(256)

    await form.trigger('submit')
    expect(wrapper.emitted('submit')).toBeUndefined()

    const event = 'ä'.repeat(255)
    await input.setValue(event)
    expect(input.classes()).not.toContain('is-invalid')
    await form.trigger('submit')
    const submissions = wrapper.emitted('submit')
    expect(submissions).toHaveLength(1)
    expect(submissions?.[0][0]).toMatchObject({ arvioitavaTapahtuma: event })
    wrapper.destroy()
  })

  it('shows the length error on submit without requiring blur', async () => {
    const wrapper = await render()
    const input = wrapper.find('input[type="text"]')

    await input.setValue('a'.repeat(256))
    await wrapper.find('form').trigger('submit')

    expect(input.classes()).toContain('is-invalid')
    expect(wrapper.emitted('submit')).toBeUndefined()
    wrapper.destroy()
  })
})
