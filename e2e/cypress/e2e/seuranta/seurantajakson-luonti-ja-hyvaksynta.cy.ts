import {
  KOULUTTAJA_EMAIL,
  VASTUUHENKILO_EMAIL,
} from '../../support/commands/credentials'

import { assertTextParagraph, editorBody } from '../../support/rich-text'

const omaArviointiEditor = (text = '') =>
  editorBody(text, cy.contains('label', 'Oma arviointi seurantajaksolta')
    .closest('.form-group').find<HTMLIFrameElement>('iframe.tox-edit-area__iframe'))

const KOULUTTAJA_NIMI = 'Lassekalevi Hummaamistes'

describe('Seurantajakson luonti', () => {
  before(() => {
    cy.prepareKoejaksoE2e({
      cleanupSupportUsers: true,
      storeTokens: true,
      kouluttaja: {
        email: KOULUTTAJA_EMAIL,
        etunimi: 'Lassekalevi',
        sukunimi: 'Hummaamistes',
      },
      vastuuhenkilo: {
        email: VASTUUHENKILO_EMAIL,
        etunimi: 'Mia',
        sukunimi: 'Ålands',
      },
    })
  })

  beforeEach(() => {
    cy.loginAsErikoistuva()
  })

  it('estää PDF-fontista puuttuvan merkin tallentamisen ja kertoo korjattavan kentän', () => {
    cy.intercept(
      'GET',
      '**/erikoistuva-laakari/seurantakeskustelut/seurantajaksontiedot**'
    ).as('getUnsupportedCharacterSeurantajaksonTiedot')
    cy.intercept(
      'POST',
      '**/erikoistuva-laakari/seurantakeskustelut/seurantajakso'
    ).as('postUnsupportedCharacterSeurantajakso')

    cy.visit('/seurantakeskustelut/seurantajakso/uusi')
    cy.contains('label', 'Seurantajakso alkaa')
      .parent()
      .find('input.date-input')
      .clear()
      .type('01.01.2025')
      .blur()
    cy.contains('label', 'Seurantajakso päättyy')
      .parent()
      .find('input.date-input')
      .clear()
      .type('30.06.2025')
      .blur()
    cy.contains('button', 'Hae tiedot').click()
    cy.wait('@getUnsupportedCharacterSeurantajaksonTiedot')
      .its('response.statusCode')
      .should('eq', 200)

    omaArviointiEditor().find('p')
      .type('Erikoistuminen etenee suunnitellusti ✓')
    cy.contains('label', 'Kouluttaja').parent().find('.multiselect').click()
    cy.get('.multiselect--active .multiselect__option')
      .contains(KOULUTTAJA_NIMI)
      .click({ force: true })

    cy.contains('button', 'Tallenna ja lähetä').click()
    cy.get('#confirm-modal').find('button').contains('Tallenna ja lähetä').click()

    cy.wait('@postUnsupportedCharacterSeurantajakso').then(({ request, response }) => {
      expect(request.body.omaArviointi).to.eq('<p>Erikoistuminen etenee suunnitellusti ✓</p>')
      expect(response?.statusCode).to.eq(400)
      expect(response?.body).to.include({
        message: 'error.dataillegal.pdf-tiedostossa-tukemattomia-merkkeja',
        field: 'oma-arviointi-seurantajaksolta',
      })
      expect(response?.body?.unsupportedCharacters).to.deep.eq(['✓ (U+2713)'])
    })

    cy.contains(
      'Kenttä "Oma arviointi seurantajaksolta" sisältää merkkejä, joita ei voida ' +
        'lisätä arkistoitavaan PDF-tiedostoon: ✓ (U+2713). Poista tai korvaa merkit ' +
        'ja tallenna uudelleen.'
    ).should('be.visible')
    omaArviointiEditor('Erikoistuminen etenee suunnitellusti ✓').find('p')
      .type('{selectall}Erikoistuminen etenee suunnitellusti.')

    cy.contains('button', 'Tallenna ja lähetä').click()
    cy.get('#confirm-modal').find('button').contains('Tallenna ja lähetä').click()

    cy.wait('@postUnsupportedCharacterSeurantajakso').then(({ request, response }) => {
      expect(request.body.omaArviointi).to.eq('<p>Erikoistuminen etenee suunnitellusti.</p>')
      expect(response?.statusCode).to.eq(201)
      expect(response?.body?.id).to.be.a('number')
      Cypress.expose('unsupportedCharacterSeurantajaksoId', response?.body?.id)
    })

    cy.url().should('match', /\/seurantakeskustelut\/seurantajakso\/\d+$/)
    cy.contains('Erikoistuminen etenee suunnitellusti.').should('be.visible')

    cy.then(() => {
      const seurantajaksoId = Number(Cypress.expose('unsupportedCharacterSeurantajaksoId'))
      cy.apiRequest({
        method: 'GET',
        url: `/api/erikoistuva-laakari/seurantakeskustelut/seurantajakso/${seurantajaksoId}`,
      }).then(({ status, body }) => {
        expect(status).to.eq(200)
        expect(body.omaArviointi).to.eq('<p>Erikoistuminen etenee suunnitellusti.</p>')
      })
      cy.apiRequest({
        method: 'DELETE',
        url: `/api/erikoistuva-laakari/seurantakeskustelut/seurantajakso/${seurantajaksoId}`,
      }).its('status').should('eq', 204)
    })
  })

  it('erikoistuja luo seurantajakson ja tiedot säilyvät sivun uudelleenlatauksessa', () => {
    const lisahuomioita = 'E2E: Harjoittelin potilaan ohjaamista.'
    const seuraavanJaksonTavoitteet = 'E2E: Harjoittelen itsenäistä vastaanottotyötä.'

    cy.intercept(
      'GET',
      '**/erikoistuva-laakari/seurantakeskustelut/seurantajaksontiedot**'
    ).as('getSeurantajaksonTiedot')
    cy.intercept(
      'POST',
      '**/erikoistuva-laakari/seurantakeskustelut/seurantajakso'
    ).as('postSeurantajakso')

    cy.visit('/seurantakeskustelut/seurantajakso/uusi')
    cy.contains('h1', 'Lisää seurantajakso').should('be.visible')

    cy.contains('label', 'Seurantajakso alkaa')
      .parent()
      .find('input.date-input')
      .clear()
      .type('01.01.2025')
      .blur()
    cy.contains('label', 'Seurantajakso päättyy')
      .parent()
      .find('input.date-input')
      .clear()
      .type('30.06.2025')
      .blur()
    cy.contains('button', 'Hae tiedot').click()
    cy.wait('@getSeurantajaksonTiedot').its('response.statusCode').should('eq', 200)

    omaArviointiEditor().find('p')
      .type('E2E oma arviointi seurantajaksolta.')
    const lisahuomioitaKentta = cy.contains('label', 'Lisähuomioita')
      .closest('.form-group').find<HTMLIFrameElement>('iframe.tox-edit-area__iframe')
    editorBody('', lisahuomioitaKentta).find('p').type(lisahuomioita)
    const seuraavanJaksonTavoitteetKentta = cy.contains('label', 'Seuraavan jakson tavoitteet')
      .closest('.form-group').find<HTMLIFrameElement>('iframe.tox-edit-area__iframe')
    editorBody('', seuraavanJaksonTavoitteetKentta).find('p').type(seuraavanJaksonTavoitteet)
    cy.contains('label', 'Kouluttaja').parent().find('.multiselect').click()
    cy.get('.multiselect--active .multiselect__option')
      .contains(KOULUTTAJA_NIMI)
      .click({ force: true })

    cy.contains('button', 'Tallenna ja lähetä').click()
    cy.get('#confirm-modal').find('button').contains('Tallenna ja lähetä').click()

    cy.wait('@postSeurantajakso').then(({ request, response }) => {
      expect(request.body).to.include({
        alkamispaiva: '2025-01-01',
        paattymispaiva: '2025-06-30',
      })
      assertTextParagraph(request.body.omaArviointi, 'E2E oma arviointi seurantajaksolta.')
      assertTextParagraph(request.body.lisahuomioita, lisahuomioita)
      assertTextParagraph(request.body.seuraavanJaksonTavoitteet, seuraavanJaksonTavoitteet)
      expect(Number(request.body.kouluttaja.id)).to.eq(Number(Cypress.expose('kouluttajaId')))
      expect(response?.statusCode).to.eq(201)
      expect(response?.body?.id).to.be.a('number')
      Cypress.expose('seurantajaksoId', response?.body?.id)
    })

    cy.url().should('match', /\/seurantakeskustelut\/seurantajakso\/\d+$/)
    cy.contains('E2E oma arviointi seurantajaksolta.').should('be.visible')
    cy.contains(KOULUTTAJA_NIMI).should('be.visible')

    cy.reload()
    cy.contains('E2E oma arviointi seurantajaksolta.').should('be.visible')
    cy.contains(lisahuomioita).should('be.visible')
    cy.contains(seuraavanJaksonTavoitteet).should('be.visible')
    cy.contains(KOULUTTAJA_NIMI).should('be.visible')

    cy.then(() => {
      const seurantajaksoId = Number(Cypress.expose('seurantajaksoId'))

      cy.apiRequest({
        method: 'GET',
        url: `/api/erikoistuva-laakari/seurantakeskustelut/seurantajakso/${seurantajaksoId}`,
      }).then(({ status, body }) => {
        expect(status).to.eq(200)
        assertTextParagraph(body.lisahuomioita, lisahuomioita)
        assertTextParagraph(body.seuraavanJaksonTavoitteet, seuraavanJaksonTavoitteet)
        expect(body.tila).to.eq('ODOTTAA_ARVIOINTIA_JA_YHTEISIA_MERKINTOJA')
      })

      cy.task<string | null>('tokens:get', 'kouluttajaToken', { log: false }).then((token) => cy.loginAsKouluttaja(token ?? undefined))
      cy.apiRequest({
        method: 'GET',
        url: `/api/kouluttaja/seurantakeskustelut/seurantajakso/${seurantajaksoId}`,
      }).then(({ body }) => {
        cy.apiRequest({
          method: 'PUT',
          url: `/api/kouluttaja/seurantakeskustelut/seurantajakso/${body.id}`,
          body: {
            ...body,
            edistyminenTavoitteidenMukaista: true,
            kouluttajanArvio: 'E2E kouluttajan arvio seurantajaksosta.',
          },
        }).its('status').should('eq', 200)
      })

      cy.loginAsErikoistuva()
      cy.apiRequest({
        method: 'GET',
        url: `/api/erikoistuva-laakari/seurantakeskustelut/seurantajakso/${seurantajaksoId}`,
      }).then(({ body }) => {
        expect(body.tila).to.eq('ODOTTAA_YHTEISIA_MERKINTOJA')
        cy.apiRequest({
          method: 'PUT',
          url: `/api/erikoistuva-laakari/seurantakeskustelut/seurantajakso/${body.id}`,
          body: {
            ...body,
            seurantakeskustelunYhteisetMerkinnat: 'E2E hyväksyttävät yhteiset merkinnät.',
          },
        }).its('status').should('eq', 200)
      })

      cy.task<string | null>('tokens:get', 'kouluttajaToken', { log: false }).then((token) => cy.loginAsKouluttaja(token ?? undefined))
      cy.apiRequest({
        method: 'GET',
        url: `/api/kouluttaja/seurantakeskustelut/seurantajakso/${seurantajaksoId}`,
      }).then(({ body }) => {
        expect(body.tila).to.eq('ODOTTAA_HYVAKSYNTAA')
        cy.apiRequest({
          method: 'PUT',
          url: `/api/kouluttaja/seurantakeskustelut/seurantajakso/${body.id}`,
          body,
        }).then(({ status, body: approvedBody }) => {
          expect(status).to.eq(200)
          expect(approvedBody.hyvaksytty).to.eq(true)
        })
      })

      cy.visit(`/seurantakeskustelut/seurantajakso/${seurantajaksoId}`)
      cy.contains('Seurantajakso on arvioitu ja yhteiset merkinnät hyväksytty.').should(
        'be.visible'
      )
      cy.contains('Muokkaa arviointia').should('not.exist')
    })
  })
})
