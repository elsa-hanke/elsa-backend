import { E2E_ERIKOISTUVA_EMAIL, KOULUTTAJA_EMAIL, VASTUUHENKILO_EMAIL, VIRKAILIJA_EMAIL } from '../../support/commands/credentials'

import {
  APPROVAL_IN_PROGRESS_ALIAS,
  APPROVAL_IN_PROGRESS_TOAST,
  stubApprovalInProgress,
} from '../../support/approval-in-progress'
import { downloadPdfPages, expectTextInOrder } from '../../support/pdf'
import { editorBody } from '../../support/rich-text'

export {}

// Käyttötapaus 13.
// Valmistumispyynnön tekeminen
// Käyttäjä: Erikoistuja, Vastuuhenkilö, Virkailija
// Tavoite: Erikoistuja tekee valmistumispyynnön, vastuuhenkilö arvioi ja virkailija tarkistaa,
//          jonka jälkeen vastuuhenkilö hyväksyy valmistumisen
// Laukaisija: Erikoistuja on suorittanut erikoistumiskoulutuksen ja pyytää valmistumista
// Esiehto: Erikoistujalla on opinto-oikeus opintotietojärjestelmässä. Koejakso on hyväksytty.
// Käyttötapauksen kulku:
// 1. Erikoistuja siirtyy valmistumispyyntö-sivulle
// 2. Erikoistuja täyttää valmistumispyynnön tiedot ja lähettää pyynnön
// 3. Vastuuhenkilö arvioi erikoistujan osaamisen
// 4. Virkailija tarkistaa tiedot
// 5. Vastuuhenkilö hyväksyy tai hylkää valmistumisen

const KOULUTTAJA_ETUNIMI     = 'E2E'
const KOULUTTAJA_SUKUNIMI    = 'Kouluttaja'
const VASTUUHENKILO_ETUNIMI  = 'Mia'
const VASTUUHENKILO_SUKUNIMI = 'Ålands'
const VIRKAILIJA_ETUNIMI     = 'Daniel'
const VIRKAILIJA_SUKUNIMI    = 'Siekkinen'

describe('Valmistumispyyntö', () => {
  let historicalAssessment: { assessmentId: number; toolId: number; blockId: number; categoryId: number } | undefined

  after(() => {
    if (historicalAssessment) cy.task('db:cleanupOwnerlessGraduationAssessment', historicalAssessment)
  })

  // ── Esialustetaan tietokanta testisarjaa varten ──────────────────────────────
  before(() => {
    cy.prepareKoejaksoE2e({
      cleanupSupportUsers: true,
      seedVirkailija: true,
      storeTokens: true,
      kouluttaja: {
        email: KOULUTTAJA_EMAIL,
        etunimi: KOULUTTAJA_ETUNIMI,
        sukunimi: KOULUTTAJA_SUKUNIMI,
      },
      vastuuhenkilo: {
        email: VASTUUHENKILO_EMAIL,
        etunimi: VASTUUHENKILO_ETUNIMI,
        sukunimi: VASTUUHENKILO_SUKUNIMI,
      },
      virkailija: {
        email: VIRKAILIJA_EMAIL,
        etunimi: VIRKAILIJA_ETUNIMI,
        sukunimi: VIRKAILIJA_SUKUNIMI,
      },
    })
  })

  // ── Käyttötapaus 13a: Erikoistuja tekee valmistumispyynnön ──────────────────

  it('Käyttötapaus 13: Valmistumispyyntö hyväksytään', () => {
    const selvitys = 'E2E: Aiempi työskentelyjakso & koulutuksen tavoitteet.'
    const tarkistaSelvitys = (html: string) => {
      const { body } = new DOMParser().parseFromString(html, 'text/html')
      expect(body.querySelector('p > strong')?.textContent).to.eq(selvitys)
    }

    // Varmistetaan esiehto tietokannassa: loppukeskustelu hyväksytty
    cy.task('db:ensureLoppukeskusteluHyvaksytty', {
      erikoistuvaEmail: E2E_ERIKOISTUVA_EMAIL,
      kouluttajaEmail: KOULUTTAJA_EMAIL,
    })

    // The koejakso fixture approves forms but does not create a working period.
    cy.task<{ tyoskentelyjaksoId: number } | null>('db:seedTyoskentelyjakso', {
      email: E2E_ERIKOISTUVA_EMAIL,
    }).should('not.be.null')
    cy.task('db:seedVanhentunutTyoskentelyjakso', { email: E2E_ERIKOISTUVA_EMAIL })

    const today = new Date()
    const dd = String(today.getDate()).padStart(2, '0')
    const mm = String(today.getMonth() + 1).padStart(2, '0')
    const yyyy = today.getFullYear()
    const todayStr = `${dd}.${mm}.${yyyy}`

    // 1. Erikoistuja siirtyy valmistumispyyntö-sivulle
    cy.intercept('GET', '**/erikoistuva-laakari/valmistumispyynto').as('getValmistumispyynto')
    cy.intercept('GET', '**/erikoistuva-laakari/valmistumispyynto-suoritusten-tila').as('getSuoritustenTila')
    cy.intercept('POST', '**/erikoistuva-laakari/valmistumispyynto').as('postValmistumispyynto')

    cy.visit('/valmistumispyynto')
    cy.wait('@getValmistumispyynto').its('response.statusCode').should('eq', 200)
    cy.get('[role="status"]', { timeout: 10000 }).should('not.exist')
    cy.wait('@getSuoritustenTila').then(({ response }) => {
      expect(response?.statusCode).to.eq(200)
      expect(response?.body?.vanhojaTyoskentelyjaksojaOrSuorituksiaExists).to.eq(true)
    })

    // 2. Erikoistuja vahvistaa esitietovaatimukset ja avaa lomakkeen
    cy.get('input[type="checkbox"]').each(($checkbox) => {
      cy.wrap($checkbox).check({ force: true })
    })
    cy.contains('button', 'Tee valmistumispyyntö').click()

    // 3. Täytetään valmistumispyyntö-lomake
    cy.contains('label', 'Sähköpostiosoite')
      .parent()
      .find('input')
      .clear()
      .type(E2E_ERIKOISTUVA_EMAIL)

    cy.contains('label', 'Matkapuhelinnumero')
      .parent()
      .find('input')
      .clear()
      .type('+358401234567')

    cy.get('body').then(($body) => {
      if ($body.find('label:contains("Valviran laillistamispäivä")').length > 0) {
        cy.contains('label', 'Valviran laillistamispäivä')
          .parent()
          .find('input.date-input, input[type="text"]')
          .first()
          .clear()
          .type(todayStr)
          .blur()
      }
    })

    cy.get('body').then(($body) => {
      if ($body.find('input[type="file"]').length > 0) {
        cy.get('input[type="file"]').first().selectFile(
          'cypress/fixtures/test.pdf',
          { force: true }
        )
      }
    })

    cy.contains('label', 'Selvitys vanhentuneiden suoritusten hyväksymisen perusteista')
      .closest('.form-group')
      .within(() => {
        editorBody('').find('p').type(`${selvitys}{selectall}`)
        cy.get('.tox-toolbar__primary button[aria-label="Bold"]').click()
        editorBody(selvitys).contains('strong', selvitys).should('be.visible')
      })

    // 4. Lähetetään valmistumispyyntö
    cy.contains('button', 'Lähetä pyyntö').click()
    cy.get('#confirm-send').find('button').contains('Lähetä pyyntö').click()

    cy.wait('@postValmistumispyynto').then(({ response }) => {
      expect(response?.statusCode).to.eq(201)
      expect(response?.body?.id).to.be.a('number')
      tarkistaSelvitys(response?.body?.selvitysVanhentuneistaSuorituksista)
      Cypress.expose('valmistumispyyntoId', response?.body?.id)
    })

    cy.contains('Valmistumispyyntö lähetetty', { timeout: 15000 }).should('be.visible')
    cy.contains('Valmistumispyyntö odottaa vastuuhenkilön suorittamaa osaamisten tarkastusta', {
      timeout: 15000,
    }).should('be.visible')

    cy.then(() => {
      const valmistumispyyntoId = Cypress.expose('valmistumispyyntoId')

      // 3. Vastuuhenkilö arvioi erikoistujan osaamisen.
      cy.task<string | null>('tokens:get', 'vastuuhenkiloToken', { log: false }).then((token) => cy.loginAsVastuuhenkilo(token ?? undefined))
      cy.apiRequest({
        method: 'GET',
        url: `/api/vastuuhenkilo/valmistumispyynnon-arviointi/${valmistumispyyntoId}`,
      }).its('status').should('eq', 200)
      cy.apiRequest({
        method: 'PUT',
        url: `/api/vastuuhenkilo/valmistumispyynnon-arviointi/${valmistumispyyntoId}`,
        body: {
          osaaminenRiittavaValmistumiseen: true,
          korjausehdotus: null,
        },
      }).then(({ status, body }) => {
        expect(status).to.eq(200)
        expect(body.tila).to.eq('ODOTTAA_VIRKAILIJAN_TARKASTUSTA')
      })

      // 4. Virkailija tarkistaa valmistumispyynnön tiedot.
      cy.task<string | null>('tokens:get', 'virkailijaToken', { log: false }).then((token) => cy.loginAsVirkailija(token ?? undefined))
      cy.apiRequest({
        method: 'GET',
        url: `/api/virkailija/valmistumispyynnon-tarkistus/${valmistumispyyntoId}`,
      }).then(({ status, body }) => {
        expect(status).to.eq(200)
        tarkistaSelvitys(body.valmistumispyynto.selvitysVanhentuneistaSuorituksista)
      })
      cy.apiRequest({
        method: 'PUT',
        url: `/api/virkailija/valmistumispyynnon-tarkistus/${valmistumispyyntoId}`,
        form: true,
        body: {
          id: valmistumispyyntoId,
          yekSuoritettu: false,
          ptlSuoritettu: false,
          aiempiElKoulutusSuoritettu: false,
          ltTutkintoSuoritettu: false,
          terveyskeskustyoTarkistettu: true,
          yliopistosairaalanUlkopuolinenTyoTarkistettu: true,
          yliopistosairaalatyoTarkistettu: true,
          kokonaistyoaikaTarkistettu: true,
          teoriakoulutusTarkistettu: true,
          koejaksoEiVaadittu: false,
          kommentitVirkailijoille: 'E2E virkailijan kommentti.',
          lisatiedotVastuuhenkilolle: 'E2E virkailijan saate vastuuhenkilölle.',
          keskenerainen: false,
          virkailijanYhteenveto: 'E2E virkailijan yhteenveto.',
        },
      }).then(({ status, body }) => {
        expect(status).to.eq(200)
        expect(body.valmistumispyynto.virkailijanKuittausaika).to.not.be.null
      })

      // 5. Vastuuhenkilö hyväksyy valmistumisen.
      cy.task<string | null>('tokens:get', 'vastuuhenkiloToken', { log: false }).then((token) => cy.loginAsVastuuhenkilo(token ?? undefined))
      cy.apiRequest({
        method: 'GET',
        url: `/api/vastuuhenkilo/valmistumispyynnon-hyvaksynta/${valmistumispyyntoId}`,
      }).then(({ status, body }) => {
        expect(status).to.eq(200)
        expect(body.valmistumispyynto.tila).to.eq('ODOTTAA_VASTUUHENKILON_HYVAKSYNTAA')
      })

      // Legacy invalid PDF attachments block approval and the UI identifies the file
      // and assessment so that it can be removed or replaced intentionally.
      cy.intercept(
        {
          method: 'PUT',
          url: `**/api/vastuuhenkilo/valmistumispyynnon-hyvaksynta/${valmistumispyyntoId}`,
          times: 1,
        },
        {
          statusCode: 400,
          headers: { 'content-type': 'application/problem+json' },
          body: {
            message: 'error.dataillegal.valmistumispyynnon-liite-ei-ole-kelvollinen-pdf',
            attachmentId: 27536,
            attachmentName: 'Leikkaustaitojen arviointityökalu.pdf',
            attachmentSource: 'arviointi',
            attachmentDate: '2023-02-23',
          },
        }
      ).as('invalidPdfApproval')

      cy.visit(`/valmistumispyynnon-hyvaksynta/${valmistumispyyntoId}`)
      cy.contains('label', 'Matkapuhelinnumero')
        .parent()
        .find('input')
        .clear()
        .type('+358501234567')
        .should('have.value', '+358501234567')
      cy.contains('button', 'Hyväksy').click()
      cy.get('#confirm-send').should('be.visible').contains('button', 'Hyväksy').click()
      cy.wait('@invalidPdfApproval').its('response.statusCode').should('eq', 400)
      cy.contains(
        '.toast-body',
        'Valmistumispyynnön hyväksynnän lähetys epäonnistui: ' +
          'Valmistumispyyntöön liittyvä liite "Leikkaustaitojen arviointityökalu.pdf" ' +
          '(Arviointi 23.2.2023) ei ole kelvollinen PDF-tiedosto. ' +
          'Pyydä liitteen lisääjää poistamaan se tai korvaamaan se kelvollisella ' +
          'PDF-tiedostolla ja yritä hyväksyntää uudelleen.'
      )
        .should('be.visible')
        .closest('.toast')
        .find('button.close')
        .click()
      cy.get('.toast-body').should('not.exist')
      cy.location('pathname').should(
        'eq',
        `/valmistumispyynnon-hyvaksynta/${valmistumispyyntoId}`
      )

      cy.intercept(
        {
          method: 'PUT',
          url: `**/api/vastuuhenkilo/valmistumispyynnon-hyvaksynta/${valmistumispyyntoId}`,
          times: 1,
        },
        {
          statusCode: 400,
          headers: { 'content-type': 'application/problem+json' },
          body: {
            message: 'error.dataillegal.pdf-tiedostossa-tukemattomia-merkkeja',
            field: 'oma-arviointi-seurantajaksolta',
            unsupportedCharacters: ['✓ (U+2713)'],
            seurantajaksoId: 123,
            seurantajaksoStartDate: '2025-01-01',
            pdfSource: 'seurantajakso',
          },
        }
      ).as('invalidPdfTextApproval')

      cy.contains('button', 'Hyväksy').click()
      cy.get('#confirm-send').should('be.visible').contains('button', 'Hyväksy').click()
      cy.wait('@invalidPdfTextApproval').its('response.statusCode').should('eq', 400)
      cy.contains(
        '.toast-body',
        'Valmistumispyynnön hyväksynnän lähetys epäonnistui: ' +
          'Valmistumispyyntöön liittyvän seurantajakson kenttä ' +
          '"Oma arviointi seurantajaksolta" (1.1.2025) sisältää merkkejä, joita ei ' +
          'voida lisätä arkistoitavaan PDF-tiedostoon: ✓ (U+2713). Pyydä kentän ' +
          'täyttäjää poistamaan tai korvaamaan merkit ja yritä hyväksyntää uudelleen.'
      ).should('be.visible')

      // Another approval of the same valmistumispyyntö is already running: the server refuses
      // with 409 and the approver sees the root cause ("approval already in progress"), not a
      // generic failure. The page stays usable so the approval can be retried.
      cy.contains('.toast-body', 'sisältää merkkejä')
        .closest('.toast')
        .find('button.close')
        .click()
      cy.get('.toast-body').should('not.exist')

      stubApprovalInProgress(valmistumispyyntoId)

      cy.contains('button', 'Hyväksy').click()
      cy.get('#confirm-send').should('be.visible').contains('button', 'Hyväksy').click()
      cy.wait(`@${APPROVAL_IN_PROGRESS_ALIAS}`).its('response.statusCode').should('eq', 409)
      cy.contains('.toast-body', APPROVAL_IN_PROGRESS_TOAST).should('be.visible')
      cy.location('pathname').should(
        'eq',
        `/valmistumispyynnon-hyvaksynta/${valmistumispyyntoId}`
      )

      cy.contains('.toast-body', APPROVAL_IN_PROGRESS_TOAST)
        .closest('.toast').find('button.close').click()
      cy.get('.toast-body').should('not.exist')

      // Seed just before approval so earlier API requests cannot warm Hibernate's cache.
      cy.task<{ assessmentId: number; toolId: number; blockId: number; categoryId: number }>('db:seedOwnerlessGraduationAssessment', {
        valmistumispyyntoId,
        reviewerEmail: KOULUTTAJA_EMAIL,
      }).then((fixture) => { historicalAssessment = fixture })

      cy.intercept('PUT', `**/api/vastuuhenkilo/valmistumispyynnon-hyvaksynta/${valmistumispyyntoId}`)
        .as('approveWithHistoricalAssessment')
      cy.contains('button', 'Hyväksy').click()
      cy.get('#confirm-send').should('be.visible').contains('button', 'Hyväksy').click()
      cy.wait('@approveWithHistoricalAssessment', { responseTimeout: 120000 }).then(({ response }) => {
        expect(response?.statusCode).to.eq(200)
        const body = response!.body
        expect(body.valmistumispyynto.tila).to.eq('HYVAKSYTTY')
        expect(body.valmistumispyynto.yhteenvetoAsiakirjaId).to.be.a('number')
        expect(body.valmistumispyynto.liitteetAsiakirjaId).to.be.a('number')
        expect(body.valmistumispyynto.erikoistujanTiedotAsiakirjaId).to.be.a('number')

        // The assessment archive PDF is internal; the approver API exposes only
        // the summary and attachments. Read this document from the test DB.
        cy.task<string>('db:readGraduationAssessmentPdf', { valmistumispyyntoId })
          .then((base64) => cy.task<string[]>('pdfPages', { base64 }))
          .then((pages) => {
            expect(pages.join(' ')).to.include('E2E historical ownerless assessment')
          })

        // Regression guard for PDF generation: the summary keeps its sections and data.
        downloadPdfPages(
          `/api/vastuuhenkilo/valmistumispyynto/${valmistumispyyntoId}/asiakirja/${body.valmistumispyynto.yhteenvetoAsiakirjaId}`
        ).then((pages) => {
          expect(pages.length).to.be.greaterThan(0)
          const text = pages.join(' ')
          expectTextInOrder(
            text,
            'Erikoistumiskoulutuksen valmistumisen yhteenveto',
            'Erikoistuva lääkäri',
            'Osaamisen arviointi',
            'Opintohallinnon virkailijan yhteenveto',
            'E2E virkailijan yhteenveto.',
            'Työskentelyjaksot',
            'Koulutukset',
            'Muut tarkistukset',
            'Vanhat suoritukset',
            'Erikoistujan selvitys vanhentuneiden suoritusten hyväksymisen perusteista',
            selvitys,
            'Tarkistanut'
          )
          expect(text).not.to.match(/<\/?(?:p|strong)>|&amp;/i)
        })

        // The attachments PDF is a valid, parseable PDF.
        downloadPdfPages(
          `/api/vastuuhenkilo/valmistumispyynto/${valmistumispyyntoId}/asiakirja/${body.valmistumispyynto.liitteetAsiakirjaId}`
        ).its('length').should('be.greaterThan', 0)
      })

      cy.location('pathname').should('eq', '/valmistumispyynnot')
      cy.intercept('GET', `**/api/vastuuhenkilo/valmistumispyynnon-hyvaksynta/${valmistumispyyntoId}`)
        .as('getApprovedGraduation')
      cy.visit(`/valmistumispyynnon-hyvaksynta/${valmistumispyyntoId}`)
      cy.wait('@getApprovedGraduation').then(({ response }) => {
        expect(response?.statusCode).to.eq(200)
        expect(response?.body.valmistumispyynto.tila).to.eq('HYVAKSYTTY')
        expect(response?.body.valmistumispyynto.vastuuhenkiloHyvaksyjaKuittausaika).to.not.be.null
      })
      cy.contains('Valmistumispyyntö on hyväksytty vastuuhenkilön toimesta.').should('be.visible')
      cy.reload()
      cy.wait('@getApprovedGraduation').its('response.body.valmistumispyynto.tila').should('eq', 'HYVAKSYTTY')
      cy.contains('Valmistumispyyntö on hyväksytty vastuuhenkilön toimesta.').should('be.visible')
    })
  })
})
