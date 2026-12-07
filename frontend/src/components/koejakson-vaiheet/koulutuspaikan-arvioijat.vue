<template>
  <b-row>
    <b-col v-if="!isReadonly" lg="10">
      <h3>{{ $t('koulutuspaikan-arvioijat') }}</h3>
      <p>
        {{ $t('valitse-arvioijat-help') }}
        <b-link :to="{ name: 'profiili' }">{{ $t('profiilissasi') }}</b-link>
      </p>
      <div v-if="arvioijienLataus" class="text-center">
        <b-spinner variant="primary" :label="$t('ladataan')" />
      </div>
      <b-alert v-else-if="arvioijienHakuEpaonnistui" variant="warning" show>
        {{ $t('arvioijien-hakeminen-epaonnistui') }}
        <b-button variant="link" @click="haeArvioijat">{{ $t('yrita-uudelleen') }}</b-button>
      </b-alert>
      <div v-else>
        <elsa-form-group
          :label="$t('lahikouluttaja')"
          :add-new-enabled="true"
          :add-new-label="$t('lisaa-kouluttaja')"
          :required="true"
          @submit="onLahikouluttajaSubmit"
        >
          <template #modal-content="{ submit, cancel }">
            <kouluttaja-form :kouluttajat="kouluttajat" @submit="submit" @cancel="cancel" />
          </template>
          <template #default="{ uid }">
            <elsa-form-multiselect
              :id="uid"
              v-model="form.lahikouluttaja"
              :options="lahikouluttajatList"
              :state="validateState('lahikouluttaja')"
              label="nimi"
              track-by="id"
              @input="onLahikouluttajaSelect"
            >
              <template #option="{ option }">
                <div v-if="option.nimi">{{ optionDisplayName(option) }}</div>
              </template>
            </elsa-form-multiselect>
            <b-form-invalid-feedback :id="`${uid}-feedback`">
              {{ $t('pakollinen-tieto') }}
            </b-form-invalid-feedback>
          </template>
        </elsa-form-group>

        <elsa-form-group
          :label="$t('lahiesimies-tai-muu')"
          :add-new-enabled="true"
          :add-new-label="$t('lisaa-henkilo')"
          :required="true"
          @submit="onLahiesimiesSubmit"
        >
          <template #modal-content="{ submit, cancel }">
            <kouluttaja-form :kouluttajat="kouluttajat" @submit="submit" @cancel="cancel" />
          </template>
          <template #default="{ uid }">
            <elsa-form-multiselect
              :id="uid"
              v-model="form.lahiesimies"
              :options="lahiesimiesList"
              :state="validateState('lahiesimies')"
              label="nimi"
              track-by="id"
              @input="onLahiesimiesSelect"
            >
              <template #option="{ option }">
                <div v-if="option.nimi">{{ optionDisplayName(option) }}</div>
              </template>
            </elsa-form-multiselect>
            <b-form-invalid-feedback :id="`${uid}-feedback`">
              {{ $t('pakollinen-tieto') }}
            </b-form-invalid-feedback>
          </template>
        </elsa-form-group>
      </div>
    </b-col>
    <b-col v-else lg="10">
      <h3>{{ $t('koulutuspaikan-arvioijat') }}</h3>
      <h5>{{ $t('lahikouluttaja') }}</h5>
      <p>
        {{
          lahikouluttaja.nimike
            ? lahikouluttaja.nimi + ', ' + lahikouluttaja.nimike
            : lahikouluttaja.nimi
        }}
      </p>
      <h5>{{ $t('lahiesimies-tai-muu') }}</h5>
      <p>
        {{ lahiesimies.nimike ? lahiesimies.nimi + ', ' + lahiesimies.nimike : lahiesimies.nimi }}
      </p>
    </b-col>
  </b-row>
</template>

<script lang="ts">
  import { AxiosError } from 'axios'
  import { BModal } from 'bootstrap-vue'
  import { Component, Prop, Watch } from 'vue-property-decorator'
  import { validationMixin } from 'vuelidate'
  import { required } from 'vuelidate/lib/validators'

  import ElsaFormGroup from '@/components/form-group/form-group.vue'
  import ElsaFormMultiselect from '@/components/multiselect/multiselect.vue'
  import KouluttajaForm from '@/forms/kouluttaja-form.vue'
  import ArvioijalistaMixin from '@/mixins/arvioijalista'
  import store from '@/store'
  import { Kayttaja, KayttajaValinta, KoejaksonVaiheHyvaksyja, ElsaError } from '@/types'
  import { formatList } from '@/utils/kouluttajaAndVastuuhenkiloListFormatter'
  import { toastFail, toastSuccess } from '@/utils/toast'

  @Component({
    mixins: [validationMixin],
    components: {
      ElsaFormGroup,
      ElsaFormMultiselect,
      KouluttajaForm
    }
  })
  export default class KoulutuspaikanArvioijat extends ArvioijalistaMixin {
    validations() {
      return {
        form: {
          lahikouluttaja: {
            nimi: {
              required
            }
          },
          lahiesimies: {
            nimi: {
              required
            }
          }
        }
      }
    }

    @Prop({ required: true })
    lahikouluttaja!: KoejaksonVaiheHyvaksyja

    @Prop({ required: true })
    lahiesimies!: KoejaksonVaiheHyvaksyja

    @Prop({ required: false, default: false })
    isReadonly!: boolean

    @Prop({ required: false, default: false })
    allowDuplicates!: boolean

    form = {
      lahikouluttaja: null,
      lahiesimies: null
    } as any

    get lahikouluttajatList() {
      const lahikouluttajat = this.kouluttajat.map((k) => {
        if (this.lahiesimies?.id === k.id && !this.allowDuplicates) {
          return {
            ...k,
            $isDisabled: true
          }
        }
        return k
      })
      return formatList(this, lahikouluttajat)
    }

    get lahiesimiesList() {
      const lahiesimiehet = this.kouluttajat.map((k) => {
        if (this.lahikouluttaja?.id === k.id && !this.allowDuplicates) {
          return {
            ...k,
            $isDisabled: true
          }
        }
        return k
      })
      return formatList(this, lahiesimiehet)
    }

    onLahikouluttajaSelect(lahikouluttaja: KoejaksonVaiheHyvaksyja | null) {
      this.form.lahikouluttaja = lahikouluttaja
      this.$emit('lahikouluttajaSelect', this.form.lahikouluttaja)
    }

    onLahiesimiesSelect(lahiesimies: KoejaksonVaiheHyvaksyja | null) {
      this.form.lahiesimies = lahiesimies
      this.$emit('lahiesimiesSelect', this.form.lahiesimies)
    }

    async onLahikouluttajaSubmit(value: Kayttaja, params: { saving: boolean }, modal: BModal) {
      params.saving = true
      await this.onKouluttajaSubmit(value, modal, false)
      params.saving = false
    }

    async onLahiesimiesSubmit(value: Kayttaja, params: { saving: boolean }, modal: BModal) {
      params.saving = true
      await this.onKouluttajaSubmit(value, modal, true)
      params.saving = false
    }

    private async onKouluttajaSubmit(value: Kayttaja, modal: BModal, isLahiesimies: boolean) {
      try {
        const kouluttaja: Kayttaja = await store.dispatch('erikoistuva/postLahikouluttaja', value)
        const koejaksonVaiheHyvaksyja = {
          id: kouluttaja.id,
          kayttajaUserId: kouluttaja.userId,
          nimi: kouluttaja.nimi
        } as KoejaksonVaiheHyvaksyja
        modal.hide('confirm')
        toastSuccess(this, this.$t('uusi-kouluttaja-lisatty'))
        if (isLahiesimies) {
          this.onLahiesimiesSelect(koejaksonVaiheHyvaksyja)
        } else {
          this.onLahikouluttajaSelect(koejaksonVaiheHyvaksyja)
        }
        await this.haeArvioijat()
      } catch (err) {
        const axiosError = err as AxiosError<ElsaError>
        const message = axiosError?.response?.data?.message
        toastFail(
          this,
          message
            ? `${this.$t('uuden-kouluttajan-lisaaminen-epaonnistui')}: ${this.$t(message)}`
            : this.$t('uuden-kouluttajan-lisaaminen-epaonnistui')
        )
      }
    }

    optionDisplayName(option: KayttajaValinta) {
      return option.nimike ? option.nimi + ', ' + option.nimike : option.nimi
    }

    validateState(name: string) {
      const { $dirty, $error } = this.$v.form[name] as any
      return $dirty ? !$error : null
    }

    validateForm(): boolean {
      this.$v.form.$touch()
      return !this.$v.$anyError
    }

    @Watch('lahikouluttaja', { immediate: true })
    onLahikouluttajaChanged(value: KoejaksonVaiheHyvaksyja | null) {
      this.form.lahikouluttaja = value?.id ? value : null
    }

    @Watch('lahiesimies', { immediate: true })
    onLahiesimiesChanged(value: KoejaksonVaiheHyvaksyja | null) {
      this.form.lahiesimies = value?.id ? value : null
    }

    @Watch('isReadonly', { immediate: true })
    onReadonlyChanged(isReadonly: boolean) {
      if (!isReadonly) void this.haeArvioijat()
    }
  }
</script>
