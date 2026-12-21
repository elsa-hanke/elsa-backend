export {}

const ASSESSMENTS_API = '/api/erikoistuva-laakari/suoritusarvioinnit'
const PREVIOUS_HEADING = /^Aiemmat arvioinnit$/

const category = { id: 1, nimi: 'Kliininen työ', jarjestysnumero: 1 }
const currentEpa = { id: 101, nimi: 'Voimassa oleva EPA', kategoria: category }
const previousEpa = { id: 102, nimi: 'Aiempi EPA', kategoria: category }

function createAssessment(id: number, event: string, date: string, epa: typeof currentEpa) {
  return {
    id,
    arvioitavaTapahtuma: event,
    tapahtumanAjankohta: date,
    arviointiAika: date,
    itsearviointiAika: date,
    arvioinninAntaja: { nimi: 'Testikouluttaja' },
    tyoskentelyjakso: { tyoskentelypaikka: { nimi: 'Testisairaala' } },
    arvioitavatKokonaisuudet: [
      {
        arvioitavaKokonaisuusId: epa.id,
        arvioitavaKokonaisuus: epa,
        arviointiasteikonTaso: 3,
        itsearviointiArviointiasteikonTaso: 3,
      },
    ],
  }
}

const currentAssessment = createAssessment(201, 'Nykyinen EPA-arviointi', '2025-01-15', currentEpa)
const previousAssessment = createAssessment(202, 'Aiempi EPA-arviointi', '2024-01-15', previousEpa)

function openAssessments(assessments: ReturnType<typeof createAssessment>[]) {
  cy.intercept({ method: 'GET', pathname: `${ASSESSMENTS_API}-rajaimet` }, {
    body: {
      arvioitavatKokonaisuudet: [currentEpa],
      tyoskentelyjaksot: [],
      kouluttajatAndVastuuhenkilot: [],
    },
  }).as('assessmentFilters')
  cy.intercept({ method: 'GET', pathname: ASSESSMENTS_API }, { body: assessments }).as('assessments')

  cy.visit('/arvioinnit')
  cy.wait(['@assessmentFilters', '@assessments'])
  cy.contains('h1', /^Arvioinnit$/).should('be.visible')
}

describe('Erikoistujan arviointien listaus', () => {
  before(() => {
    cy.resetErikoistuvaE2eState()
  })

  beforeEach(() => {
    cy.loginAsErikoistuva()
  })

  it('näyttää voimassa olevan EPAn arvioinnin ilman aiempien arviointien osiota', () => {
    openAssessments([currentAssessment])

    cy.get('.tab-pane.active').within(() => {
      cy.contains('tbody tr', currentAssessment.arvioitavaTapahtuma).should('be.visible')
      cy.contains('h2', PREVIOUS_HEADING).should('not.exist')
    })
  })

  it('näyttää vanhentuneen EPAn arvioinnin aiempien arviointien osiossa', () => {
    openAssessments([currentAssessment, previousAssessment])

    cy.get('.tab-pane.active').within(() => {
      cy.contains('tbody tr', currentAssessment.arvioitavaTapahtuma).should('be.visible')
      cy.get('tbody tr').should('have.length', 2)
      cy.contains('h2', PREVIOUS_HEADING).should('be.visible').parent().within(() => {
        cy.contains('tbody tr', previousAssessment.arvioitavaTapahtuma).should('be.visible')
        cy.contains('tbody tr', currentAssessment.arvioitavaTapahtuma).should('not.exist')
      })
    })
  })
})
