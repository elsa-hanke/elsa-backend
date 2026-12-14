import { E2E_ERIKOISTUVA_EMAIL, KOULUTTAJA_EMAIL } from '../../support/commands/credentials'
import { editorBody } from '../../support/rich-text'

export {}

// Käyttötapaus 2.
// Arviointipyynnön tekeminen ja itsearviointi, erikoistuja
// Käyttäjä: Erikoistuja
// Tavoite: Lähettää arviointipyyntö ja tehdä itsearviointi
// Laukaisija: Erikoistuja on tekemässä arvioitavaa kokonaisuutta
// Esiehto: Erikoistuvalla on opinto-oikeus opintotietojärjestelmässä.
//          Erikoistuja on lisännyt kouluttajalle katseluoikeudet.
// Poikkeukset:
// - Kouluttajalla ei vielä ole katseluoikeutta. Uuden katseluoikeuden saa lisättyä
//   lomakkeelta kouluttajavalinnan kohdalta (Lisää kouluttaja)
// Käyttötapauksen kulku:
// 1. Erikoistuja siirtyy sivulle Osaaminen: Arvioinnit
// 2. Erikoistuja avaa uuden arviointipyynnön (Pyydä arviointia)
// 3. Erikoistuja täyttää arviointipyynnön tiedot ja valitsee arvioinnin antajan
// 4. Erikoistuja lähettää arviointipyynnön
// 5. Erikoistuja saa tiedon, että arviointipyyntö on lähetetty ja siirtyy tekemään itsearviointia
// 6. Erikoistuja täyttää itsearvioinnin tiedot ja tallentaa
//
// Käyttötapaus 3.
// Arvioinnin antaminen, kouluttaja
// Käyttäjä: Kouluttaja
// Tavoite: Antaa erikoistujalle arviointi
// Laukaisija: Erikoistuja on lähettänyt arviointipyynnön kouluttajalle
// Esiehto: Erikoistuja on lisännyt kouluttajalle katseluoikeudet ja arviointipyynnön.
// Poikkeukset:
// - Kouluttaja ei ole ennen kirjautunut ELSA-palveluun, jolloin hänen on ensimmäisellä
//   kerralla kirjauduttava kutsulinkistä.
// Käyttötapauksen kulku:
// 1. Kouluttaja saa sähköpostiinsa herätteen arviointipyynnön saapumisesta
// 2. Kouluttaja kirjautuu ELSA-palveluun Suomi.fi-tunnistautumisella
// 3. Kouluttaja näkee etusivullaan Avoimissa asioissa arviointipyynnön
// 4. Kouluttaja valitsee arviointityökalun ja kirjaa arviointinsa lomakkeelle
// 5. Kouluttaja lähettää arvioinnin

// Kutsun nimen on vastattava kouluttajan Suomi.fi-testihenkilön nimeä.
const KOULUTTAJA_ETUNIMI = 'Lassekalevi'
const KOULUTTAJA_SUKUNIMI = 'Hummaamistes'
const KOULUTTAJA_TOKEN = 'arviointipyyntoKouluttajaToken'

describe('Arviointipyyntö', () => {
  // Esialustetaan tietokanta koko testisarjaa varten
  before(() => {
    cy.resetErikoistuvaE2eState()
    cy.task('db:cleanupKouluttaja', { email: KOULUTTAJA_EMAIL })
    cy.seedKouluttajaUser(
      {
        email: KOULUTTAJA_EMAIL,
        etunimi: KOULUTTAJA_ETUNIMI,
        sukunimi: KOULUTTAJA_SUKUNIMI,
      },
      KOULUTTAJA_TOKEN
    )
    // Kirjautuminen luo erikoistuvan ja opinto-oikeuden tietokantaan (createWithoutOpintotietodata)
    cy.loginAsErikoistuva()
    // Luodaan työskentelyjakso opinto-oikeuden luomisen jälkeen, jotta arviointipyyntö-lomakkeen
    // Työskentelyjakso-valikossa on valittavia vaihtoehtoja
    cy.task('db:seedTyoskentelyjakso', { email: E2E_ERIKOISTUVA_EMAIL })
  })

  beforeEach(() => {
    cy.loginAsErikoistuva()
  })

  const lahetaArviointipyynto = (tapahtuma: string) => {
    // 1. Erikoistuja siirtyy sivulle Osaaminen: Arvioinnit
    cy.visit('/arvioinnit')
    cy.contains('h1', 'Arvioinnit').should('be.visible')

    // 2. Erikoistuja avaa uuden arviointipyynnön
    cy.visit('/arvioinnit/arviointipyynto')
    cy.contains('h1', 'Pyydä arviointia').should('be.visible')

    // 3. Erikoistuja täyttää arviointipyynnön tiedot ja valitsee arvioinnin antajan
    // Odotetaan lomakkeen latautumista
    cy.get('.arviointipyynto').should('be.visible')
    cy.get('[role="status"]', { timeout: 10000 }).should('not.exist')

    // Työskentelyjakso – valitaan ensimmäinen vaihtoehto
    cy.contains('label', 'Työskentelyjakso').parent().find('.multiselect').click()
    cy.get('.multiselect--active .multiselect__option:not(.multiselect__option--group):not(.multiselect__option--disabled)')
      .first()
      .click()

    // Arvioitavat kokonaisuudet – valitaan ensimmäinen ei-ryhmäotsikko-vaihtoehto
    cy.contains('label', 'Arvioitavat kokonaisuudet').parent().find('.multiselect').click()
    cy.get('.multiselect--active .multiselect__option:not(.multiselect__option--group):not(.multiselect__option--disabled)')
      .first()
      .click()
    // Suljetaan monivalintavalikko painamalla Escape ennen seuraavan avaamista.
    // Monivalintavalikko (multiple=true) jää muuten auki ja seuraava klikkaus
    // sulkee avoinna olevan valikon eikä avaa kouluttajavalikkoa.
    // Käytetään ehdollista sulkemista, koska valikko saattaa jo sulkeutua automaattisesti.
    cy.get('body').then(($body) => {
      if ($body.find('.multiselect--active').length > 0) {
        cy.get('.multiselect--active').type('{esc}')
      }
    })
    cy.get('.multiselect--active').should('not.exist')

    // Kouluttaja / Vastuuhenkilö – valitaan esialustettu kouluttaja
    cy.contains('label', 'Kouluttaja').parent().find('.multiselect').as('kouluttajaSelect').click()
    cy.get('@kouluttajaSelect').should('have.class', 'multiselect--active')
    // cy.contains(selector, text) palauttaa .multiselect__option-elementin itsensä (ei sisällä
    // olevan divin), jolloin klikkaus kohdistuu oikeaan event-kohteeseen.
    // force:true tarvitaan, koska Vue Multiselectin scroll-konttainer voi peittää optionin.
    cy.contains('.multiselect--active .multiselect__option', `${KOULUTTAJA_ETUNIMI} ${KOULUTTAJA_SUKUNIMI}`)
      .click({ force: true })

    // Arvioitava tapahtuma – kirjataan tapahtuman nimi (näkyy korttinäkymässä)
    cy.contains('label', 'Arvioitava tapahtuma')
      .parent()
      .find('input[type="text"]')
      .clear()
      .type(tapahtuma)

    // Tapahtuman ajankohta – päivämäärä työskentelyjakson aikavälillä (2020-01-01 – avoin)
    cy.contains('label', 'Tapahtuman ajankohta')
      .parent()
      .find('input.date-input')
      .clear()
      .type('01.01.2025')
      .blur()

    // 4. Erikoistuja lähettää arviointipyynnön
    cy.intercept('POST', '**/erikoistuva-laakari/suoritusarvioinnit/arviointipyynto').as(
      'luoArviointipyynto'
    )
    cy.contains('button', 'Lähetä').click()

    // 5. Erikoistuja saa tiedon, että arviointipyyntö on lähetetty
    cy.url().should('include', 'arviointipyynto-lahetetty')
    cy.contains('Arviointipyyntö lähetetty').should('be.visible')
    return cy.wait('@luoArviointipyynto').then(({ response }) => {
      expect(response?.statusCode).to.eq(201)
      expect(response?.body?.id).to.be.a('number')
      return response?.body?.id as number
    })
  }

  // Käyttötapaus 2 – Erikoistuja
  it('Käyttötapaus 2: Arviointipyynnön tekeminen ja itsearviointi (erikoistuja)', () => {
    lahetaArviointipyynto('E2E Testitapahtuma')

    // 6. Erikoistuja siirtyy tekemään itsearviointia
    cy.visit('/arvioinnit')
    // Siirrytään Arviointipyynnöt-välilehdelle, jossa odottavat pyynnöt näkyvät
    cy.contains('.nav-link', 'Arviointipyynnöt').click()
    // Odotetaan, että välilehti on aktiivinen ennen kuin haetaan sen sisältöä.
    // Bootstrap Vue lisää .active-luokan (ei välttämättä .show-luokkaa ilman fade-animaatiota).
    cy.get('.tab-pane.active').should('be.visible')
    // Varmistetaan, että luotu arviointipyyntö näkyy tapahtuman nimen perusteella aktiivisessa välilehdessä
    cy.get('.tab-pane.active').contains('E2E Testitapahtuma').should('be.visible')
    // Klikataan Tee itsearviointi -painiketta
    cy.get('.tab-pane.active').contains('Tee itsearviointi').click()

    cy.url().should('include', '/itsearviointi')
    cy.contains('h1', 'Tee itsearviointi').should('be.visible')
    // Odotetaan, että lomake on täysin latautunut – EPA-kentät ovat renderöityneet
    cy.get('[role="status"]', { timeout: 10000 }).should('not.exist')
    cy.contains('label', /Etappi/).should('be.visible')

    // Itsearvioinnin täyttäminen – kaikki pakolliset kentät
    // Vaativuustaso – ei merkitty pakolliseksi, mutta valitaan ensimmäinen vaihtoehto
    cy.selectFirstMultiselectOption(
      cy.contains('label', 'Vaativuustaso').parent()
    )

    // Etappi – pakollinen kenttä (*), valitaan ensimmäinen vaihtoehto
    cy.selectFirstMultiselectOption(
      cy.contains('label', /Etappi/).parent()
    )

    // Sanallinen kokonaisarviointi – pakollinen tekstikenttä
    const itsearviointi = 'E2E itsearviointi vastaus.'
    editorBody('').find('p').type(itsearviointi)

    // Tallennetaan itsearviointi
    cy.intercept('PUT', '**/erikoistuva-laakari/suoritusarvioinnit').as('itsearviointiPut')
    cy.contains('button', 'Tallenna').click()

    // Vue-multiselect-valinnat eivät aina rekisteröidy lomakkeen validointitilaan,
    // joten vahvistusdialogi (#confirm-save) ilmestyy käytännössä aina.
    // Hyväksytään tallennus – dialogi käynnistää saman PUT-pyynnön kuin täysi tallennus.
    cy.get('#confirm-save', { timeout: 10000 }).should('be.visible')
    cy.get('#confirm-save').contains('button', /Tallenna|Vahvista|Kyllä/).click({ force: true })

    cy.wait('@itsearviointiPut', { timeout: 15000 }).then(({ response }) => {
      expect(response?.statusCode).to.eq(200)
      expect(response?.body?.sanallinenItsearviointi).to.eq(`<p>${itsearviointi}</p>`)
    })

    // Tallennettu – ohjataan arvioinnin detail-sivulle (/arvioinnit/{id})
    cy.url().should('not.include', '/itsearviointi')
    cy.url().should('match', /\/arvioinnit\/\d+$/)

    // Varmistetaan, että itsearviointi on tallennettu oikein detail-sivulla
    cy.contains('h1', 'Arviointi').should('be.visible')
    cy.contains('E2E Testitapahtuma').should('be.visible')
    cy.contains('p', itsearviointi).should('be.visible')

    // Arviointi näkyy myös listauksessa
    cy.visit('/arvioinnit')
    cy.contains('h1', 'Arvioinnit').should('be.visible')
    cy.contains('E2E Testitapahtuma').should('be.visible')
  })

  it('kouluttajan sanallinen arviointi säilyy luonnoksessa ja näkyy erikoistujalle lähetyksen jälkeen', () => {
    const luonnos = 'E2E: Erikoistuja arvioi potilaan tilanteen rauhallisesti.'
    const arvio = 'E2E: Erikoistuja arvioi tilanteen ja perustelee hoitosuunnitelman.'
    lahetaArviointipyynto('E2E Kouluttajan arviointitapahtuma').then((arviointiId) => {
      const arviointiUrl = `/arvioinnit/${arviointiId}`
      cy.task<string>('tokens:get', KOULUTTAJA_TOKEN, { log: false }).then((token) => {
        cy.loginAsKouluttaja(token)
      })
      cy.intercept('PUT', '**/kouluttaja/suoritusarvioinnit').as('tallennaKouluttajanArvio')
      cy.visit(`${arviointiUrl}/muokkaa`)
      cy.request('/api/kayttaja').its('body.email').should('eq', KOULUTTAJA_EMAIL)
      cy.contains('h1', 'Tee arviointi').should('be.visible')
      editorBody('').find('p').type(luonnos)

      cy.contains('button', 'Tallenna keskeneräisenä').click()
      cy.get('#confirm-save').contains('button', 'Tallenna keskeneräisenä').click()
      cy.wait('@tallennaKouluttajanArvio').then(({ response }) => {
        expect(response?.statusCode).to.eq(200)
        expect(response?.body).to.include({ sanallinenArviointi: `<p>${luonnos}</p>`, keskenerainen: true })
      })
      cy.location('pathname').should('eq', arviointiUrl)

      cy.visit(`${arviointiUrl}/muokkaa`)
      editorBody(luonnos).find('p').type(`{selectall}${arvio}`)
      cy.selectFirstMultiselectOption(
        cy.contains('label', /Etappi|Suoriutumisen taso/).parent()
      )
      cy.get('.arviointi form').contains('button[type="submit"]', 'Lähetä').click()
      cy.wait('@tallennaKouluttajanArvio').then(({ response }) => {
        expect(response?.statusCode).to.eq(200)
        expect(response?.body).to.include({ sanallinenArviointi: `<p>${arvio}</p>`, keskenerainen: false })
        expect(response?.body?.arviointiAika).to.be.a('string')
      })
      cy.location('pathname').should('eq', arviointiUrl)

      cy.loginAsErikoistuva()
      cy.visit(arviointiUrl)
      cy.contains('p', arvio).should('be.visible')
    })
  })
})
