import { E2E_ERIKOISTUVA_EMAIL, KOULUTTAJA_EMAIL } from '../../support/commands/credentials'
import { editorBody } from '../../support/rich-text'

export {}

// Käyttötapaus 9.
// Aloituskeskustelun täyttäminen ja lähettäminen, erikoistuja ja kouluttaja
// Käyttäjä: Erikoistuja (9a) ja Kouluttaja (9b – vaatii DevLoginResource)
// Tavoite: Täyttää aloituskeskustelu-lomake ja saada kouluttajan hyväksyntä
// Laukaisija: Koejakson koulutussopimus on hyväksytty
// Esiehto: Koulutussopimus on hyväksytty vastuuhenkilön puolesta.
//
// Käyttötapaus 10.
// Väliarvioinnin täyttäminen ja hyväksyminen
// Käyttäjä: Erikoistuja (10a) ja Kouluttaja (10b – vaatii DevLoginResource)
// Laukaisija: Aloituskeskustelu on hyväksytty
//
// Käyttötapaus 11.
// Loppukeskustelun täyttäminen ja hyväksyminen
// Käyttäjä: Erikoistuja (11a) ja Kouluttaja (11b – vaatii DevLoginResource)
// Laukaisija: Väliarviointi on hyväksytty
//
describe('Koejakson arvioinnit', () => {
  // ── Esialustetaan tietokanta testisarjaa varten ──────────────────────────────
  before(() => {
    cy.prepareKoejaksoE2e({ seedVirkailija: true })
  })

  // ── Käyttötapaukset 9a, 10a, 11a: kaikki erikoistuja-toimet yhdessä testissä ─
  // Kouluttajan ja esihenkilön hyväksynnät (9b/10b/11b) simuloidaan tietokantatehtävillä,
  // jotta erikoistujan voi jatkaa seuraavaan lomakkeeseen ilman erillistä kirjautumista.

  it('Käyttötapaukset 9a, 10a, 11a: Erikoistuja täyttää ja lähettää koejakson arviointilomakkeet', () => {
    // Siivotaan mahdolliset vanhat lomakkeet ja siemennetään hyväksytty koulutussopimus
    cy.task('db:cleanupKoejakso', { erikoistuvaEmail: E2E_ERIKOISTUVA_EMAIL })
    cy.task('db:ensureKoulutussopimusHyvaksytty', {
      erikoistuvaEmail: E2E_ERIKOISTUVA_EMAIL,
      kouluttajaEmail: KOULUTTAJA_EMAIL,
    })

    // ── Käyttötapaus 9a: Erikoistuja täyttää ja lähettää aloituskeskustelun ──
    cy.intercept('POST', '**/koejakso/aloituskeskustelu').as('aloituskeskusteluPost')

    cy.visit('/koejakso/aloituskeskustelu')
    cy.get('[role="status"]', { timeout: 10000 }).should('not.exist')

    // Sähköpostiosoite
    cy.contains('label', 'Sähköpostiosoite')
      .parent().find('input').first().clear().type(E2E_ERIKOISTUVA_EMAIL)

    // Koejakson suorituspaikka
    cy.contains('label', 'Koejakson suorituspaikka')
      .parent().find('input').clear().type('E2E Testisairaala')

    // Koejakson alkamispäivä – käytetään tämän päivän päivämäärää, jotta se ei ole ennen opinto-oikeuden myöntämispäivää
    const today = new Date()
    const dd = String(today.getDate()).padStart(2, '0')
    const mm = String(today.getMonth() + 1).padStart(2, '0')
    const yyyy = today.getFullYear()
    const todayStr = `${dd}.${mm}.${yyyy}`
    const endStr = `${dd}.${mm}.${yyyy + 1}`

    cy.contains('label', 'Koejakson alkamispäivä')
      .parent()
      .find('input.date-input, input[type="text"]')
      .first().clear().type(todayStr).blur()

    // Koejakson päättymispäivä
    cy.contains('label', 'Koejakson päättymispäivä')
      .parent()
      .find('input.date-input, input[type="text"]')
      .first().clear().type(endStr).blur()

    // Koejakso suoritetaan kokoaikatyössä – valitaan "Kyllä"
    cy.contains('Kyllä').click()

    // Kouluttaja – valitaan ensimmäinen vaihtoehto multiselect-alasvetovalikosta
    cy.selectFirstMultiselectOption(
      cy.contains('label', 'Kouluttaja').parent()
    )

    // Lähiesimies – valitaan ensimmäinen vaihtoehto multiselect-alasvetovalikosta
    cy.selectFirstMultiselectOption(
      cy.contains('label', /Lähiesihenkilo|Lähiesimies/).parent()
    )

    // Koejakson osaamistavoitteet
    const tavoitteet = 'E2E-testiosaamistavoitteet'
    editorBody('').find('p').type(`${tavoitteet}{selectall}`)
    cy.get('.tox-toolbar__primary button[aria-label="Bold"]').click()
    editorBody(tavoitteet).contains('strong', tavoitteet).should('be.visible')

    cy.contains('button', 'Lähetä').click()
    // Vahvistetaan lähetys-modaalin "Lähetä"-painikkeella (confirm-send -modaali)
    cy.get('#confirm-send').find('button').contains('Lähetä').click()
    cy.wait('@aloituskeskusteluPost', { timeout: 15000 }).then(({ response }) => {
      expect(response?.statusCode).to.eq(201)
      expect(response?.body?.id).to.be.a('number')
      expect(response?.body?.koejaksonSuorituspaikka).to.eq('E2E Testisairaala')
      expect(response?.body?.koejaksonOsaamistavoitteet).to.contain(`<strong>${tavoitteet}</strong>`)
      expect(response?.body?.erikoistuvanKuittausaika).to.not.be.null
    })
    // Lomake lähetetty – sivu pysyy samalla URL:lla mutta näyttää vain luku -tilan
    cy.contains('lähetetty kouluttajan', { timeout: 15000 }).should('be.visible')
    cy.contains('strong', tavoitteet).should('be.visible')

    // Simuloidaan kouluttajan ja esihenkilön hyväksyntä tietokannassa
    // (korvaa käyttötapauksen 9b, joka vaatii dev-kirjautumispisteen)
    cy.task('db:ensureAloituskeskusteluHyvaksytty', {
      erikoistuvaEmail: E2E_ERIKOISTUVA_EMAIL,
      kouluttajaEmail: KOULUTTAJA_EMAIL,
    })

    // ── Käyttötapaus 10a: Erikoistuja täyttää ja lähettää väliarvioinnin ──

    // Poistetaan mahdolliset vanhat väliarviointi- ja loppukeskustelu-rivit
    cy.task('db:cleanupValiarviointi', { erikoistuvaEmail: E2E_ERIKOISTUVA_EMAIL })

    cy.visit('/koejakso/valiarviointi')
    cy.get('[role="status"]', { timeout: 10000 }).should('not.exist')


    // Edistyminen tavoitteiden mukaisesti – valitaan "Kyllä"
    cy.get('body').then(($body) => {
      if ($body.find('label:contains("Kyllä")').length > 0) {
        cy.contains('label', 'Kyllä').first().click()
      }
    })

    // Kouluttaja – valitaan ensimmäinen vaihtoehto multiselect-alasvetovalikosta
    cy.selectFirstMultiselectOption(
      cy.contains('label', 'Kouluttaja').parent()
    )

    // Lähiesimies – valitaan ensimmäinen vaihtoehto multiselect-alasvetovalikosta
    cy.selectFirstMultiselectOption(
      cy.contains('label', /Lähiesihenkilo|Lähiesimies/).parent()
    )

    // Odotetaan onnistunutta pyyntöä ennen etenemistä
    cy.intercept('POST', '**/koejakso/valiarviointi').as('valiarviointiPost')
    cy.contains('button', 'Lähetä').click()
    // Vahvistetaan lähetys-modaalin "Lähetä"-painikkeella (confirm-send -modaali)
    cy.get('#confirm-send').find('button').contains('Lähetä').click()
    cy.wait('@valiarviointiPost', { timeout: 15000 }).then(({ response }) => {
      expect(response?.statusCode).to.eq(201)
      expect(response?.body?.id).to.be.a('number')
    })
    cy.contains('Väliarviointi odottaa kouluttajan ja lähiesihenkilön toimia', {
      timeout: 15000,
    }).should('be.visible')

    // Simuloidaan kouluttajan hyväksyntä tietokannassa (korvaa käyttötapauksen 10b)
    cy.task('db:ensureValiarviointiHyvaksytty', {
      erikoistuvaEmail: E2E_ERIKOISTUVA_EMAIL,
      kouluttajaEmail: KOULUTTAJA_EMAIL,
    })

    // ── Käyttötapaus 11a: Erikoistuja täyttää ja lähettää loppukeskustelun ──

    // Poistetaan mahdollinen vanha loppukeskustelu-rivi ennen lomakkeen täyttämistä
    cy.task('db:cleanupLoppukeskustelu', { erikoistuvaEmail: E2E_ERIKOISTUVA_EMAIL })

    cy.visit('/koejakso/loppukeskustelu')
    cy.get('[role="status"]', { timeout: 10000 }).should('not.exist')


    // Kouluttaja – valitaan ensimmäinen vaihtoehto multiselect-alasvetovalikosta
    cy.selectFirstMultiselectOption(
      cy.contains('label', 'Kouluttaja').parent()
    )

    // Lähiesimies – valitaan ensimmäinen vaihtoehto multiselect-alasvetovalikosta
    cy.selectFirstMultiselectOption(
      cy.contains('label', /Lähiesihenkilo|Lähiesimies/).parent()
    )

    cy.contains('label', 'Koejakson päättymispäivä')
      .parent()
      .find('input.date-input, input[type="text"]')
      .first().clear().type(endStr).blur()

    // Odotetaan onnistunutta pyyntöä ennen etenemistä
    cy.intercept('POST', '**/koejakso/loppukeskustelu').as('loppukeskusteluPost')
    cy.contains('button', 'Lähetä').click()
    // Vahvistetaan lähetys-modaalin "Lähetä"-painikkeella (confirm-send -modaali)
    cy.get('#confirm-send').find('button').contains('Lähetä').click()
    cy.wait('@loppukeskusteluPost', { timeout: 15000 }).then(({ response }) => {
      expect(response?.statusCode).to.eq(201)
      expect(response?.body?.id).to.be.a('number')
    })
    cy.contains('Loppukeskustelu odottaa kouluttajan ja lähiesihenkilön käsittelyä', {
      timeout: 15000,
    }).should('be.visible')
  })
})
