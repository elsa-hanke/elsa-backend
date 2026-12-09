import { E2E_ERIKOISTUVA_EMAIL, VIRKAILIJA_EMAIL } from '../../support/commands/credentials'
import type { OpintoOikeus } from '../../plugins/db-tasks/opintooikeus'

const API = '/api/yek-koulutettava'
const PERIODS = '/yektyoskentelyjaksot'
const EDUCATION_CHOICE = 'input[type="radio"][name="laakarikoulutus"]'
const CREDIT_MESSAGE = 'Aiemmin suoritetusta lääkärikoulutuksesta hyväksiluettu koulutusta yksi vuosi.'

const yekOpintooikeus: OpintoOikeus = {
  id: 610507,
  asetus_id: 5,
  erikoisala_id: 61,
  erikoistuva_laakari_id: 0,
  kaytossa: true,
  muokkausaika: '2021-01-04',
  muokkausoikeudet_virkailijoilla: true,
  myontamispaiva: '2021-01-04',
  opintoopas_id: 17,
  osaamisen_arvioinnin_oppaan_pvm: '2022-09-07',
  paattymispaiva: '2029-05-05',
  terveyskeskuskoulutusjakso_suoritettu: false,
  tila: 'AKTIIVINEN',
  viimeinen_katselupaiva: '2029-11-05',
  yliopisto_id: 1,
  yliopisto_opintooikeus_id: 'e2e-yek-ensimmainen-tyoskentelyjakso',
}

type YekPeriods = {
  opintooikeusId: number
  firstPeriodId: number
  laterPeriodId: number
}

function openYekAsVirkailija(firstPeriodLocked: boolean) {
  return cy.task<YekPeriods>('db:seedYekFirstPeriods', { firstPeriodLocked }).then((periods) => {
    cy.task<string | null>('tokens:get', 'virkailijaToken', { log: false })
      .then((token) => cy.loginAsVirkailija(token ?? undefined))
    cy.request(`/api/login/impersonate?opintooikeusId=${periods.opintooikeusId}`)
    cy.request('/api/kayttaja').its('body').should('include', {
      impersonated: true,
      activeAuthority: 'ROLE_YEK_KOULUTETTAVA',
    })
    return cy.wrap(periods, { log: false })
  })
}

function openPeriodEditor(periodId: number, firstPeriodId: number) {
  cy.visit(`${PERIODS}/${periodId}`)
  cy.intercept('GET', `${API}/ensimmainen-tyoskentelyjakso`).as('firstPeriod')
  cy.intercept('GET', `${API}/laillistamispaiva`).as('licensing')
  cy.contains('Muokkaa jaksoa').click()
  cy.wait('@firstPeriod').its('response.body.id').should('eq', firstPeriodId)
  cy.wait('@licensing').its('response.statusCode').should('eq', 200)
}

describe('YEK: aiempi lääkärikoulutus', () => {
  beforeEach(() => {
    cy.resetErikoistuvaE2eState()
    cy.prepareVirkailijaE2e()
    cy.loginAsErikoistuva()
    cy.task('db:seedOpintooikeus', {
      email: E2E_ERIKOISTUVA_EMAIL,
      opintoOikeus: { ...yekOpintooikeus },
      updateCurrent: true,
    })
    cy.logout()
  })

  after(() => {
    cy.resetErikoistuvaE2eState()
    cy.task('db:cleanupVirkailija', { email: VIRKAILIJA_EMAIL })
  })

  it('tallentaa aiemman lääkärikoulutuksen alkamispäivältään ensimmäisellä jaksolla', () => {
    openYekAsVirkailija(false).then(({ firstPeriodId, laterPeriodId }) => {
      cy.intercept('PUT', `${API}/tyoskentelyjaksot`).as('savePeriod')

      openPeriodEditor(laterPeriodId, firstPeriodId)
      cy.get(EDUCATION_CHOICE).should('not.exist')
      cy.contains('button', 'Tallenna').click()
      cy.wait('@savePeriod').its('response.statusCode').should('eq', 200)
      cy.location('pathname').should('eq', `${PERIODS}/${laterPeriodId}`)

      openPeriodEditor(firstPeriodId, firstPeriodId)
      cy.contains('label', 'Olen suorittanut lääkärikoulutuksen Suomessa tai Belgiassa')
        .should('be.visible')
        .click()
      cy.intercept('PUT', `${API}/laillistamispaiva`).as('saveEducation')
      cy.contains('button', 'Tallenna').click()
      cy.wait('@savePeriod').its('response.statusCode').should('eq', 200)
      cy.wait('@saveEducation').its('response.statusCode').should('eq', 200)
      cy.location('pathname').should('eq', `${PERIODS}/${firstPeriodId}`)

      cy.visit(PERIODS)
      cy.contains(CREDIT_MESSAGE).should('be.visible')
    })
  })

  it('pitää terveyskeskuskoulutukseen liitetyn ensimmäisen jakson lukittuna', () => {
    openYekAsVirkailija(true).then(({ firstPeriodId, laterPeriodId }) => {
      cy.visit(`${PERIODS}/${firstPeriodId}`)
      cy.contains('Muokkaa jaksoa').should('have.attr', 'aria-disabled', 'true')

      openPeriodEditor(laterPeriodId, firstPeriodId)
      cy.get(EDUCATION_CHOICE).should('not.exist')
    })
  })
})
