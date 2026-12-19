import { editorBody } from '../../support/rich-text'

// Käyttötapaus 5b.
// Koulutusjakson muokkaaminen
// Käyttäjä: Erikoistuja
// Tavoite: Päivittää olemassa olevan koulutusjakson nimi ja osaamistavoitteet
// Laukaisija: Erikoistuja haluaa tarkentaa koulutusjaksonsa tietoja
// Esiehto: Erikoistuvalla on opinto-oikeus ja vähintään yksi koulutusjakso tallennettuna.
// Käyttötapauksen kulku:
// 1. Luodaan koulutusjakso, jonka osaamistavoitteet sisältävät muotoiltua tekstiä
// 2. Erikoistuja siirtyy koulutusjakson muokkauslomakkeelle
// 3. Erikoistuja muuttaa nimeä ja osaamistavoitteita
// 4. Erikoistuja tallentaa muutokset
// 5. Muutokset näkyvät koulutusjakson tiedoissa ja koulutussuunnitelmassa

describe('Koulutusjakson muokkaaminen', () => {
  // Esialustetaan tietokanta koko testisarjaa varten
  before(() => {
    cy.resetErikoistuvaE2eState()
    // Kirjautuminen luo erikoistuvan ja opinto-oikeuden (createWithoutOpintotietodata)
    cy.loginAsErikoistuva()
  })

  it('Käyttötapaus 5b: Erikoistuja muokkaa olemassa olevaa koulutusjaksoa', () => {
    const alkuperainenTavoite = 'Vertaile <havaintoja> & kirjaa tulos.'
    const toinenRivi = 'Tarkista tulos seuraavalla jaksolla.'
    const alkuperainenHtml = `<p>Vertaile &lt;havaintoja&gt; &amp; kirjaa tulos.<br /><br />${toinenRivi}</p>`
    const muokattuTavoite = 'Muokatut osaamistavoitteet e2e-testillä.'
    const koulutusjaksot = '/koulutussuunnitelma/koulutusjaksot'

    cy.visit('/koulutussuunnitelma')
    cy.apiRequest({
      method: 'POST',
      url: `/api/erikoistuva-laakari${koulutusjaksot}`,
      body: {
        nimi: 'Alkuperäinen E2E Koulutusjakso',
        muutOsaamistavoitteet: alkuperainenHtml,
      },
    }).then(({ status, body }) => {
      expect(status).to.eq(201)
      cy.visit(`${koulutusjaksot}/${body.id}`)
    })
    cy.contains('Alkuperäinen E2E Koulutusjakso').should('be.visible')
    cy.contains('p', alkuperainenTavoite).should('contain.text', toinenRivi)

    // 2. Siirtyminen muokkauslomakkeelle
    cy.location('pathname').then((path) => cy.visit(`${path}/muokkaus`))
    cy.get('[role="status"]', { timeout: 10000 }).should('not.exist')

    // Varmistetaan, että lomake on ladattu ja nimi on esi-täytetty
    cy.contains('label', 'Koulutusjakson nimi')
      .parent()
      .find('input[type="text"]')
      .first()
      .should('not.have.value', '')

    editorBody(alkuperainenTavoite).find('p').should(($paragraph) => {
      expect($paragraph.text()).to.contain(toinenRivi)
      expect($paragraph.find('br')).to.have.length(2)
    })

    // Nimen muuttaminen säilyttää muokkaamattomien osaamistavoitteiden HTML:n.
    cy.contains('label', 'Koulutusjakson nimi')
      .parent()
      .find('input[type="text"]')
      .first()
      .clear()
      .type('E2E Muokattu Koulutusjakso')

    cy.intercept('PUT', '**/erikoistuva-laakari/koulutussuunnitelma/koulutusjaksot/**').as('koulutusjaksoPut')
    cy.contains('button', 'Tallenna koulutusjakso').click()
    cy.wait('@koulutusjaksoPut').then(({ response }) => {
      expect(response?.statusCode).to.eq(200)
      expect(response?.body?.muutOsaamistavoitteet).to.eq(alkuperainenHtml)
    })
    cy.contains('p', alkuperainenTavoite).should('contain.text', toinenRivi)

    // Osaamistavoitteiden muuttaminen tallentaa editorin HTML:n.
    cy.location('pathname').then((path) => cy.visit(`${path}/muokkaus`))
    editorBody(alkuperainenTavoite).find('p').type(`{selectall}${muokattuTavoite}`)
    cy.contains('button', 'Tallenna koulutusjakso').click()

    cy.wait('@koulutusjaksoPut', { timeout: 15000 }).then(({ response }) => {
      expect(response?.statusCode).to.eq(200)
      expect(response?.body?.nimi).to.eq('E2E Muokattu Koulutusjakso')
      expect(response?.body?.muutOsaamistavoitteet).to.eq(`<p>${muokattuTavoite}</p>`)
    })

    // 5. Muutokset näkyvät koulutusjakson tiedoissa
    cy.url().should('match', /\/koulutussuunnitelma\/koulutusjaksot\/\d+$/)
    cy.contains('E2E Muokattu Koulutusjakso').should('be.visible')
    cy.contains('p', muokattuTavoite).should('be.visible')

    // Vanha nimi ei enää näy
    cy.contains('Alkuperäinen E2E Koulutusjakso').should('not.exist')

    // Muokattu koulutusjakso näkyy koulutussuunnitelmassa
    cy.visit('/koulutussuunnitelma')
    cy.contains('E2E Muokattu Koulutusjakso').should('be.visible')
  })
})

