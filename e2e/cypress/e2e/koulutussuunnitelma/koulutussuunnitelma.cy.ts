import {E2E_ERIKOISTUVA_EMAIL} from "../../support/commands";
import { editorBody } from '../../support/rich-text'


// Käyttötapaus 5.
// Koulutusjakson lisääminen koulutussuunnitelmaan
// Käyttäjä: Erikoistuja
// Tavoite: Kirjata ELSA-palveluun koulutusjakso ja sen tavoitteet
// Laukaisija: Erikoistuja suunnittelee omia opintojaan
// Esiehto: Erikoistuvalla on opinto-oikeus opintotietojärjestelmässä
// Poikkeukset: -
// Käyttötapauksen kulku:
// 1. Erikoistuja kirjautuu järjestelmään Suomi.fi-tunnistautumisella
// 2. Erikoistuja siirtyy Koulutussuunnitelma-välilehdelle
// 3. Erikoistuja lisää koulutusjakson
// 4. Erikoistuja täyttää koulutusjakson tiedot ja oppimistavoitteet
// 5. Erikoistuja tallentaa koulutusjakson

describe('Koulutussuunnitelma', () => {
  before(() => {
    cy.resetErikoistuvaE2eState()
  })

  beforeEach(() => {
    cy.loginAsErikoistuva()
  })

  it('Käyttötapaus 5: Koulutusjakson lisääminen koulutussuunnitelmaan', () => {
    const tavoite = 'Testataan e2e-automaatiolla.'

    // 2. Siirtyminen Koulutussuunnitelma-välilehdelle
    cy.visit('/koulutussuunnitelma')
    cy.contains('h1', 'Koulutussuunnitelma').should('be.visible')

    // 3. Uuden koulutusjakson lisääminen
    cy.visit('/koulutussuunnitelma/koulutusjaksot/uusi')
    cy.contains('h1', 'Lisää koulutusjakso').should('be.visible')

    // 4. Koulutusjakson tietojen ja oppimistavoitteiden täyttäminen
    // Odotetaan, että lomake latautuu (spinner häviää)
    cy.get('.lisaa-koulutusjakso').should('be.visible')
    cy.get('[role="status"]', { timeout: 10000 }).should('not.exist')

    // Koulutusjakson nimi (pakollinen)
    cy.contains('label', 'Koulutusjakson nimi')
      .parent()
      .find('input[type="text"]')
      .first()
      .clear()
      .type('E2E Testi Koulutusjakso')

    // Muut osaamistavoitteet (valinnainen)
    editorBody('').find('p').type(`${tavoite}{selectall}`)
    cy.get('.tox-toolbar__primary button[aria-label="Bold"]').click()
    editorBody(tavoite).contains('strong', tavoite).should('be.visible')

    // 5. Koulutusjakson tallentaminen
    cy.intercept('POST', '**/erikoistuva-laakari/koulutussuunnitelma/koulutusjaksot').as(
      'koulutusjaksoPost'
    )
    cy.contains('button', 'Tallenna koulutusjakso').click()
    cy.wait('@koulutusjaksoPost').then(({ response }) => {
      expect(response?.statusCode).to.eq(201)
      expect(response?.body?.id).to.be.a('number')
      expect(response?.body?.nimi).to.eq('E2E Testi Koulutusjakso')
      expect(response?.body?.muutOsaamistavoitteet).to.contain(`<strong>${tavoite}</strong>`)
    })

    // Tallennuksen jälkeen ohjaudutaan koulutusjakson sivulle
    cy.url().should('match', /\/koulutussuunnitelma\/koulutusjaksot\/\d+$/)
    cy.contains('E2E Testi Koulutusjakso').should('be.visible')
    cy.contains('strong', tavoite).should('be.visible')

    // Muokkauslinkki on käytettävissä koulutusjakson sivulla
    cy.url().then((url) => {
      const id = url.split('/').pop()
      cy.visit(`/koulutussuunnitelma/koulutusjaksot/${id}/muokkaus`)
    })
    cy.get('[role="status"]', { timeout: 10000 }).should('not.exist')
    // Lomakkeessa on jo täytetty nimi
    cy.contains('label', 'Koulutusjakson nimi')
      .parent()
      .find('input[type="text"]')
      .first()
      .should('have.value', 'E2E Testi Koulutusjakso')
    editorBody(tavoite).contains('strong', tavoite).should('be.visible')

    // Uusi koulutusjakso näkyy koulutussuunnitelmassa
    cy.visit('/koulutussuunnitelma')
    cy.contains('E2E Testi Koulutusjakso').should('be.visible')
  })

  it('tallentaa henkilökohtaisen koulutussuunnitelman kaikki tekstikentät', () => {
    const motivaatiokirje = {
      label: 'Motivaatiokirje',
      key: 'motivaatiokirje',
      value: 'Haluan kehittyä lääkärinä.',
    }
    const muotoiltavatKentat = [
      { label: 'Opiskelu- ja työhistoria', key: 'opiskeluJaTyohistoria', value: 'Työskentelin vastaanotolla.' },
      { label: 'Vahvuudet', key: 'vahvuudet', value: 'Kuuntelen potilasta huolellisesti.' },
      {
        label: 'Tulevaisuuden visiointi',
        key: 'tulevaisuudenVisiointi',
        value: 'Haluan toimia kouluttajana.',
      },
      {
        label: 'Osaamisen kartuttaminen',
        key: 'osaamisenKartuttaminen',
        value: 'Harjoittelen palautteen antamista.',
      },
      { label: 'Elämänkenttä', key: 'elamankentta', value: 'Varaan aikaa palautumiselle.' },
    ]
    const suunnitelmaApi = '**/erikoistuva-laakari/koulutussuunnitelma'
    const lomake = '.muokkaa-koulutussuunnitelma'
    const muotoiltavaKentta = (label: string) =>
      cy.get(lomake).contains('label', label).closest('.form-group')
    const otsikko = 'Oppiminen & palaute'
    const ohjeenOsoite = 'https://example.org/ohje'
    const motivaatiokirjeHtml = `
      <h2>Oppiminen &amp; palaute</h2>
      <p><strong>${motivaatiokirje.value}</strong></p>
      <p>Tavoite &lt; 10 tapausta<br>Seuranta &gt; 2 viikkoa</p>
      <ul><li>Vastaanotto</li><li>Konsultaatio</li></ul>
      <ol><li>Pyydä palautetta</li><li>Palaa tavoitteeseen</li></ol>
      <table>
        <thead><tr><th>Tavoite</th><th>Seuranta</th></tr></thead>
        <tbody><tr><td>Hoidon jatkuvuus</td><td>Palaute kuukauden kuluttua</td></tr></tbody>
      </table>
      <p><a href="${ohjeenOsoite}">Koulutusohje</a></p>`
    const kappaleenRivit = (kappale: HTMLElement) => {
      const rivit = ['']
      kappale.childNodes.forEach((solmu) => {
        if (solmu.nodeName === 'BR') {
          rivit.push('')
        } else {
          rivit[rivit.length - 1] += solmu.textContent ?? ''
        }
      })
      return rivit.map((rivi) => rivi.replace(/\s+/g, ' ').trim())
    }
    const tarkistaMotivaatiokirje = (sisalto: JQuery<HTMLElement>, vaihe: string) => {
      const tekstit = (valitsin: string) =>
        sisalto.find(valitsin).toArray().map((elementti) => elementti.textContent)

      expect(tekstit('h2')).to.deep.eq([otsikko])
      expect(tekstit('strong')).to.deep.eq([motivaatiokirje.value])
      expect(tekstit('ul > li')).to.deep.eq(['Vastaanotto', 'Konsultaatio'])
      expect(tekstit('ol > li')).to.deep.eq(['Pyydä palautetta', 'Palaa tavoitteeseen'])
      expect(tekstit('table thead th')).to.deep.eq(['Tavoite', 'Seuranta'])
      expect(tekstit('table tbody td')).to.deep.eq(['Hoidon jatkuvuus', 'Palaute kuukauden kuluttua'])
      expect(
        sisalto.find('p').toArray().map(kappaleenRivit),
        `Motivaatiokirjeen rivinvaihto: ${vaihe}`
      ).to.deep.include(['Tavoite < 10 tapausta', 'Seuranta > 2 viikkoa'])
      const linkki = sisalto.find('a')
      expect(linkki.text()).to.eq('Koulutusohje')
      expect(linkki.attr('href')).to.eq(ohjeenOsoite)
    }

    cy.intercept('PUT', suunnitelmaApi).as('tallennaSuunnitelma')
    cy.visit('/koulutussuunnitelma/muokkaus')
    cy.get(lomake).contains('h2', 'Henkilökohtainen koulutussuunnitelma').should('be.visible')
    muotoiltavatKentat.forEach(({ label, value }) => {
      muotoiltavaKentta(label).within(() => {
        editorBody('').find('p').first().type(`{selectall}${value}{selectall}`)
        cy.get('.tox-toolbar__primary button[aria-label="Bold"]').click()
        editorBody(value).contains('strong', value).should('be.visible')
      })
    })

    muotoiltavaKentta(motivaatiokirje.label).within(() => {
      editorBody('').should('be.visible')
      cy.get('.tox-toolbar__primary button[aria-label="Source code"]').click()
    })
    cy.get('.tox-dialog textarea')
      .clear()
      .type(motivaatiokirjeHtml, { parseSpecialCharSequences: false })
    cy.get('.tox-dialog').contains('button', 'Save').click()
    muotoiltavaKentta(motivaatiokirje.label).within(() => {
      editorBody(otsikko).should((sisalto) =>
        tarkistaMotivaatiokirje(sisalto, 'editori ennen tallennusta')
      )
    })

    cy.get(lomake).contains('button[type="submit"]', 'Tallenna').click()
    cy.wait('@tallennaSuunnitelma').then(({ response }) => {
      expect(response?.statusCode).to.eq(200)
      muotoiltavatKentat.forEach(({ key, value }) => {
        expect(response?.body?.[key]).to.contain(`<strong>${value}</strong>`)
      })
      const { body } = new DOMParser().parseFromString(
        response?.body?.[motivaatiokirje.key] ?? '',
        'text/html'
      )
      tarkistaMotivaatiokirje(Cypress.$(body), 'PUT-vastaus')
    })
    cy.location('pathname').should('eq', '/koulutussuunnitelma')
    cy.get('.koulutussuunnitelma')
      .contains('h2', otsikko)
      .should('be.visible')
      .parent()
      .should((sisalto) => tarkistaMotivaatiokirje(sisalto, 'katselunäkymä'))

    cy.intercept('GET', suunnitelmaApi).as('haeTallennettuSuunnitelma')
    cy.visit('/koulutussuunnitelma/muokkaus')
    cy.wait('@haeTallennettuSuunnitelma').its('response.statusCode').should('eq', 200)
    muotoiltavatKentat.forEach(({ label, value }) => {
      muotoiltavaKentta(label).within(() => {
        editorBody(value).contains('strong', value).should('be.visible')
      })
    })
    muotoiltavaKentta(motivaatiokirje.label).within(() => {
      editorBody(otsikko).should((sisalto) =>
        tarkistaMotivaatiokirje(sisalto, 'editori uudelleen avattuna')
      )
    })
  })
})
