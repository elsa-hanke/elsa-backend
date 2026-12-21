# Asynkroninen arkistointi

ELSA voi arkistoida valmistumisen ja koejakson asiakirjat hyväksynnän jälkeen. Onnistunut hyväksyntä tarkoittaa, että päätös, toimitettava aineisto ja ajastus on tallennettu yhdessä. Arkistoon lähettämisen tulos selviää erikseen arkistointityön tilasta. Tässä kuvataan ensimmäisen tuotantoehdokkaan testausta varten tarkastettu lähdekoodiversio `dfd3f82fcfb8` (29.11.2026). Käytössä olevan ympäristön asetukset voivat poiketa lähdekoodin oletuksista.

[Toimitusreitit](#toimitusreitit) · [Hyväksyntä ja asiakirjat](#hyväksyntä-ja-asiakirjat) · [Taustakäsittely](#taustakäsittely) · [Siilo ja Louhi](#siilo-ja-louhi) · [Dynasty](#dynasty) · [Häiriöstä palautuminen](#häiriöstä-palautuminen) · [Seuranta](#seuranta) · [Testaus](#testaus) · [Lähdekartta](#lähdekartta)

## Toimitusreitit

| Yliopisto ja arkisto | Valmistuminen (`VALMISTUMINEN`) | Koejakson lopullinen arvio (`KOEJAKSO`) | Hyväksytty koulutussopimus (`SOPIMUS`) |
| --- | --- | --- | --- |
| Helsinki · Siilo | `YHTEENVETO` | `ARVIOINTI` | `SOPIMUS` |
| Tampere · Louhi | `YHTEENVETO`, `LIITE` | `ARVIOINTI` | Ei reittiä |
| Turku · Dynasty | `YHTEENVETO`, `LIITE`, `LAILLISTAMISTODISTUS` | `ARVIOINTI` | Ei reittiä |
| Itä-Suomi (UEF) · Dynasty | `YHTEENVETO`, `LIITE`, `LAILLISTAMISTODISTUS` | `ARVIOINTI` | Ei reittiä |

Valmistumisen asiakirjavalinta koskee EL-, EHL- ja YEK-koulutusta. `LIITE` on yksi liitekooste. Lopullinen koejakson arvio arkistoidaan myös hylkäävän päätöksen jälkeen. Korjattavaksi palautus ja välivaiheen kuittaus eivät käynnistä arkistointia. Oululle on asetuksissa paikka, mutta mukana toimitetussa kokoonpanossa ei ole Oulun toimitusreittiä. [Yhteiset asetukset][asetukset] · [Reitin valinta][reititys] · [Dynastyn yliopistoprofiilit][profiilit]

### Käyttöönoton asetukset

1. Yliopiston pääkytkin on `application.arkistointi.<yliopisto>.kaytossa`. Kaikkien neljän oletus on `false`. Ympäristömuuttujissa avaimet ovat `HKI`, `TRE`, `TURKU` ja `UEF`, esimerkiksi `APPLICATION_ARKISTOINTI_HKI_KAYTOSSA=true`.
2. Helsingillä ja Tampereella toimitustavan voi valita asiatyypeittäin. Sovelluksen yhteisessä `application.yml`-tiedostossa taulukon tuetuille asiatyypeille `async-enabled` on oletuksena **true**. Pääkytkimen avaaminen riittää siis valitsemaan jonon, jos ympäristö ei ylikirjoita arvoa. Esimerkiksi `APPLICATION_ARKISTOINTI_TRE_METADATA_CASES_VALMISTUMINEN_ASYNCENABLED=false` valitsee Tampereen valmistumiselle synkronisen lähetyksen. Muuttujan pääte on `ASYNCENABLED`. Sama kaava toimii Helsingin kolmelle ja Tampereen kahdelle asiatyypille.
3. Turussa ja UEF:ssa `DynastyArchiveProfile` määrittää tuetut asiakirjat ja asettaa kummankin asiatyypin asynkroniseksi. Käyttöönotto tapahtuu yliopiston pääkytkimellä. Dynasty tarvitsee lisäksi kohdekohtaiset yhteysasetukset.
4. `db-scheduler.enabled` ohjaa jonon käsittelyä. Yhteiset asetukset ovat kaksi käsittelysäiettä ja 10 sekunnin kyselyväli. Taustakäsittelijä on oletuksena käytössä peruskokoonpanossa ja pois käytöstä `dev`- ja `replica`-profiileissa. Paikallista testikantaa varten sen voi käynnistää asetuksella `DB_SCHEDULER_ENABLED=true`. `application.scheduling.enabled` ohjaa eri ajastusta.

Hyväksyntöjä vastaanottava palvelu voi jonottaa töitä, vaikka sen oma taustakäsittelijä olisi suljettu. `ArkistointiRouteValidator` tarkistaa jokaisella palvelimella käyttöön otetut synkroniset reitit. Taustakäsittelijän käynnistyessä `ArkistointiAdapterRegistry` tarkistaa asynkronisten reittien sovittimet ja asiatyypit. Samalle yliopistolle saa rekisteröidä vain yhden asynkronisen sovittimen. Käynnistystarkistus on paikallinen. Vastaanottajan tavoitettavuus selviää yhteyskokeessa tai toimituksessa.

Reitin asetuksen muuttaminen vaikuttaa uusiin hyväksyntöihin. Aiemmin jonoon lisätyt työt jäävät asynkronisen käsittelijän vastuulle. Jos toimitukset pitää keskeyttää, pysäytä käsittelijät. Pidä käsittelijä suljettuna tuotantokannan kopiossa, jossa myös jonorivit ja toimitustunnisteet ovat alkuperäisiä. [Kehitysympäristön asetukset][dev] · [Replikan asetukset][replica] · [Käynnistystarkistus][ajastin] · [Asetusten reititystestit][reititystesti]

## Hyväksyntä ja asiakirjat

```mermaid
flowchart TD
    V[ValmistumispyynnonViimeistelyService] -->|valmistuminen| E[ArkistointiJobEnqueuer]
    S[KoejaksonKoulutussopimusServiceImpl] --> K[KoejaksoArkistointiService]
    A[KoejaksonVastuuhenkilonArvioServiceImpl] --> K
    K -->|sopimus tai lopullinen arvio| E
    E -->|asiakirjojen pysyvät kopiot| D[ArkistointiAsiakirjaSnapshotService]
    E -->|viitteet ja hyväksymishetken tiedot| C[ArkistointiJobCreatorImpl]
    C -->|työ ja asiakirjaluettelo| J[(arkistointi_job ja arkistointi_job_asiakirja)]
    C --> Q[DbSchedulerArkistointiJobScheduler]
    Q --> T[(scheduled_tasks)]
    V -.->|synkroninen reitti| Y[SynchronousArkistointiServiceImpl]
    K -.->|synkroninen reitti| Y
    Y --> F[SynchronousArkistointiDispatcher]
```

Valmistumisen hyväksynnässä `ValmistumispyyntoServiceImpl` kutsuu viimeistelypalvelua. `ValmistumispyynnonAsiakirjojenLuontiService` tuottaa ladattavat asiakirjat. `ValmistuminenArkistointiAsiakirjat` täydentää ne kohteen edellyttämällä todistuksella ja viimeistelypalvelu valitsee arkistoon kuuluvat asiakirjat. Koejakson palvelut toimittavat lopullisen sopimuksen tai arvion ja sitä vastaavan PDF:n. Asynkroninen hyväksyntä lukitsee päätösrivin ennen lopullista tilatarkistusta. Sähköposti-ilmoitus lähtee vasta hyväksymistransaktion vahvistamisen jälkeen. [Valmistumisen viimeistely][viimeistely] · [Todistuksen valinta][todistus] · [Koejakson arkistointi][koejakso]

**Sama päätös tuottaa yhden työn.** `ArkistointiJobEnqueuer` tarvitsee avoimen hyväksymistransaktion (`MANDATORY`). Se muodostaa liiketoiminta-avaimen alla olevassa muodossa ja tarkistaa sen ennen arkistokopioiden muodostamista. Valmistumisessa tarkistus tehdään jo ennen PDF-tiedostojen luontia. Jos työ on jo olemassa, sen aineisto ja ajastus säilyvät. Luontipalvelu tarkistaa avaimen vielä ennen tallennusta, ja tietokanta edellyttää avaimen yksilöllisyyttä. [Liiketoiminta-avaimet][avaimet] · [Jonotus][jonotus] · [Työn luonti][luonti]

| Päätös | Paikallinen liiketoiminta-avain (`job_key`) |
| --- | --- |
| Valmistuminen | `valmistuminen:<YLIOPISTO>:<valmistumispyynnön tunniste>` |
| Koulutussopimus | `koejakso-sopimus:<YLIOPISTO>:<sopimuksen tunniste>` |
| Koejakson arvio | `koejakso-arvio:<YLIOPISTO>:<arvion tunniste>` |

Työn pysyvä UUID on eri asia kuin liiketoiminta-avain. Sama UUID on `arkistointi_job.id`, ajastimen `task_instance` ja sovittimelle välitettävä `ArkistointiSubmission.jobId` (myös `key`). Uusinta säilyttää UUID:n. Siilo ja Louhi eivät välitä sitä vastaanottajan kaksoistoimitusten estoon.

**Hyväksymishetken aineisto.** Työn JSON-tiedoissa ovat kokonaislukuna `version=1`, yhteinen `caseId`, yliopisto, opinto-oikeus sekä asiatyypin edellyttämät henkilö-, päätös- ja päiväystiedot. Koejakson arvion tulos on kentässä `koejaksoHyvaksytty`. Asiakirjaluettelon `sourceDocumentId`, `snapshotDocumentId`, `recordType` ja `jarjestysnumero` sitovat lähteen, kopion, asiakirjan lajin ja järjestyksen. Lukija tarkistaa version ja kenttien tyypit. Sovitin tarkistaa myös asiakirjojen vastaavuuden ennen lähetystä. Puuttuvia hyväksymishetken tietoja ei voi täydentää myöhemmistä opiskelijatiedoista. [Tietosisällön määrittely ja lukija][sisalto] · [Asiakirjaluettelon tarkistus][luettelo]

Kopio säilyttää alkuperäiset tavut, tiedostonimen ja MIME-tyypin. Työn viitteeseen tallennetaan myös SHA-256-tiiviste. Luontipalvelu tarkistaa lopullisen kopion tietokantahaulla. JPA voi palauttaa jo samassa transaktiossa ladatun olion. Ennen lähetystä tehtävä erillinen JDBC-luku tarkistaa tietokantaan tallentuneet tavut. Kopiointi ei muunna liitteitä PDF/A-muotoon, pienennä kuvia tai yhdistä liitteitä uudelleen. Sovelluksen oma HTML-pohjainen PDF-tuotanto käyttää edelleen PDF/A-2b-muotoa. Turun ja UEF:n laillistamistodistus tallennetaan suoraan yhdeksi piilotetuksi `Asiakirja`-kopioksi alkuperäisessä tiedostomuodossa. Sillä ei ole erillistä lähdeasiakirjariviä, joten molempien tunnisteiden arvona on kopion `Asiakirja.id`. Helsingissä ja Tampereella todistusta ei tarvita arkistointiin.

**Tietokannan eheys.** Päätös, kopiot, `arkistointi_job`, `arkistointi_job_asiakirja` ja `scheduled_tasks` vahvistetaan samassa transaktiossa. Myös tietojen sarjallistusvirhe peruuttaa hyväksynnän. Positiivisen `expected_document_count`-arvon on vastattava viitteiden lopullista määrää. PostgreSQL tarkistaa sen transaktion vahvistuksessa. Tietokannan rajoitteet ja laukaisimet suojaavat työn identiteettiä ja aineistoa, viitteitä sekä kopioiden metatietoja ja tavuja muutoksilta ja poistamiselta. Tila, virhe, ulkoinen tunniste ja käsittelyajat voivat päivittyä. Tavalliselle sovellusroolille ei kuulu laukaisinten ohitusoikeutta. [Työn ja viitteiden skeema][tyomigraatio] · [Kopioiden suojaus][kopiomigraatio]

**Virhe hyväksynnän aikana.** Puuttuva tai tyhjä pakollinen asiakirja ja puutteelliset tiedostometatiedot estävät arkistokopion luonnin. Nimen ja MIME-tyypin on mahduttava 255 merkin sarakkeisiin. Lähdeaineiston virhe (`INPUT_DOCUMENT`) palauttaa HTTP 400:n. Tallennetun asiakirjan eheysvirhe (`STORED_DOCUMENT`) ja käsittelyvirhe (`PROCESSING_FAILURE`) palauttavat HTTP 500:n. Vastauksen `errorKey` on vakaa `ARCHIVE_DOCUMENT_*`-koodi. Valmistumisen lomake näyttää suomenkielisen korjausohjeen lähdevirheelle ja yleisen käsittelyohjeen palvelinvirheelle. Vastaukseen ei sisälly tiedostonimeä eikä sisältöä. [Virheiden HTTP-käsittely][virheet] · [Käyttöliittymän virhetesti][virhetesti]

## Taustakäsittely

```mermaid
sequenceDiagram
    participant A as db-scheduler
    participant P as ArkistointiJobProcessorImpl
    participant T as ArkistointiJobStateService
    participant L as ArkistointiAsiakirjaLoaderImpl
    participant R as ArkistointiAdapterRegistry
    participant K as Yliopiston sovitin
    A->>P: Käsittele työn UUID ja suorituksen versio
    P->>T: prepare • tarkista versio ja merkitse KASITTELYSSA
    P->>R: Hae yliopiston sovitin
    loop Jokainen asiakirja järjestyksessä
        P->>L: Lue kopio ja tarkista SHA-256
    end
    P->>T: checkBeforeSend • tarkista sama suoritus
    P->>K: arkistoi • lähetä aineisto
    K-->>P: Toimituksen tulos
    alt Toimitus onnistui
        P->>T: succeed • vahvista LAHETETTY
        P-->>A: Ajastusrivi voidaan poistaa
    else Toimitus epäonnistui
        P-->>A: Luokiteltu käsittelyvirhe
        A->>T: ArkistointiJobFailureHandler tallentaa virheen
        Note over A,T: Uusi ajastus tai pysäköinti työn tilan mukaan
    end
```

Ajastustehtävän nimi on `arkistointi-job`. `ArkistointiJobExecution` yksilöi suorituksen tehtävän nimellä, työn UUID:lla ja ajastusrivin versiolla. Tilapalvelu lukitsee ensin poimitun ajastusrivin, sitten työn. Lyhyt transaktio vahvistaa tilan `KASITTELYSSA` ja palauttaa metatiedot sekä asiakirjaviitteet. Lataaja lukee jokaisen kopion JDBC:llä uudelleen ja tarkistaa tiivisteen ilman näitä lukkoja. Versio tarkistetaan uudelleen ennen verkkokutsua ja tuloksen tallennusta. Lähetys tapahtuu tilatransaktioiden ulkopuolella. Vanhentunut suoritus ei saa muuttaa uudemman työn tilaa tai kuitata sen ajastusta. Jo alkanut verkkokutsu voi kuitenkin jatkua. [Ajastustehtävä][ajastin] · [Käsittelijä][kasittelija] · [Tilapalvelu][tila] · [Kopioiden lataaja][lataaja]

| Työn tila | Merkitys | Ajastimen toiminta |
| --- | --- | --- |
| `ODOTTAA` | Uusi työ tai tilapäinen virhe on tallennettu | Poimii työn ajastusajan täytyttyä |
| `KASITTELYSSA` | Kopioiden lataus tai toimitus on alkanut | Sama suoritus lataa, lähettää ja tallentaa tuloksen |
| `LAHETETTY` | Vastaanottajan onnistunut tulos on tallennettu | Poistaa ajastusrivin. Myös palautuminen tunnistaa jo tallennetun onnistumisen |
| `VAATII_TOIMENPITEITA` | Pysyvä virhe, epävarma toimitus tai yritysrajan täyttyminen | Säilyttää rivin pysäköitynä ajassa `Schedule.NEVER` (1.1.2500 klo 12 UTC) |

Onnistuminen tallentaa valmistumisajan ja mahdollisen ulkoisen tunnisteen. Siilo ja Louhi palauttavat `null`, Dynasty asian tunnisteen. Tunnisteen enimmäispituus on 255 UTF-16-koodiyksikköä. Virheellinen tunniste pysäyttää työn koodilla `ARCHIVE_ADAPTER_RESPONSE_INVALID`, koska vastaanottaja on voinut jo hyväksyä aineiston. Puuttuva sovitin (`ARCHIVE_ADAPTER_MISSING`), tukematon asiatyyppi (`ARCHIVE_CASE_TYPE_UNSUPPORTED`) ja pysyvä aineistovirhe edellyttävät myös toimenpiteitä. Tilan vahvistus ja ajastimen kuittaus ovat erilliset. Jos kuittaus keskeytyy, tallennettu tila ohjaa palautumista. [Tulos ja toimituspyyntö][toimitus] · [Virhekäsittelijä][virhekasittelija]

Taustakäsittelyssä lähdeasiakirjan tai tallennetun kopion eheysvirhe pysäyttää työn. Käsittelyn tilapäinen virhe voi johtaa uusintaan. Aineisto ja alkuperäinen poikkeusketju eivät kuulu ajastimelle välitettävään virheeseen.

## Siilo ja Louhi

Molemmat sovittimet käyttävät `AsyncSahkeDelivery`-palvelua ja `AsyncSahkePackageBuilder`-rakentajaa. Ne kokoavat hyväksymishetken tiedoista ja tarkistetuista kopioista saman SÄHKE-rakenteen kuin synkroninen toimitus. ZIP sisältää `sahke.xml`-tiedoston ja asiakirjat hakemistossa `pdf/`. XML:n `Record.nativeId` tulee alkuperäisestä asiakirjatunnisteesta. Luontipäivä ja siirron vuosiluku perustuvat hyväksymispäivään. Organisaatio-, yhteys- ja säilytystiedot luetaan yliopiston asetuksista. Jokaisella yrityksellä on oma tilapäishakemistonsa, joka siivotaan myös virhetilanteessa. [Paketin muodostus ja siivous][sahke] · [SÄHKE-tietomalli][sahkemalli]

SÄHKE-paketin tunnetut pysyvät virheet erotetaan yliopistotunnuksella (`SIILO_` tai `LOUHI_`) ja päätteellä `PAYLOAD_INVALID`, `CONFIGURATION_INVALID` tai `LOCALIZATION_MISSING`. Tilapäisen työtiedoston kirjoitusvirhe kuuluu rajattuun uusintakäsittelyyn.

### Helsinki ja Siilo

`SiiloAsyncArkistointiAdapter` kutsuu `HelsinkiSiiloService.lahetaAsync`-metodia. Se lähettää ZIP-tiedoston HTTPS POST -pyynnöllä polkuun `/unisign/elsa/archive/<siilo-koodi>`. Lomakekenttä on `file` ja tunniste kulkee `X-Api-Key`-otsakkeessa. Tarvittavat asetukset ovat `application.arkistointi.hki.host`, `api-key` sekä kunkin asiatyypin `siilo-koodi`. Koko asynkronisen kutsun aikaraja `async-transfer-timeout` on oletuksena kaksi minuuttia. Asiakas ei seuraa uudelleenohjauksia eikä uusi yhteyttä omatoimisesti. HTTP on sallittu vain testeissä erillisellä `async-allow-loopback-http-for-tests=true`-asetuksella osoitteisiin `127.0.0.1` ja `::1`. Synkroninen reitti käyttää `SiiloArkistointiAdapter`-sovitinta ja `laheta`-metodia. [Siilon sovittimet ja siirtopalvelu][siilo]

Siilon vastaukset 408, 425, 429 ja 5xx sallivat rajatun uusinnan. Muut virhevastaukset pysäyttävät työn. Ennen pyyntöotsakkeiden lähettämistä tapahtunut tilapäinen yhteysvirhe voidaan uusia. TLS-virhe vaatii asetusten tarkistuksen. Jos otsakkeiden lähettäminen ehti alkaa ja vastaus puuttuu, virhe on `SIILO_DELIVERY_UNCONFIRMED`. Selvitä tällöin vastaanotto Siilosta ennen uusintapäätöstä. [HTTP-pyynnön eteneminen][http]

### Tampere ja Louhi

`LouhiAsyncArkistointiAdapter` ja synkroninen `LouhiArkistointiAdapter` käyttävät samaa `TampereLouhiService.laheta`-metodia. Siirtoon tarvitaan SFTP-palvelin, portti, käyttäjä ja yksityisen avaimen sijainti. Paketti kirjoitetaan ensin polkuun `InProgress/<nimi>.zip`. Nimenmuutos julkaisee sen polkuun `Finished/ELSA/<nimi>.zip` tai `Finished/YEK/<nimi>.zip`. Tiedostonimi muodostuu pienillä kirjaimilla mallista `<asiatyyppi>_<etunimi>_<sukunimi>.zip`. Yhteiset asetukset ovat `application.arkistointi.tre.transfer.operation-timeout` (30 s) ja asynkronisessa siirtovaiheessa `transfer-timeout` (2 min). Yhteyden avaus ja tunnistautuminen käyttävät omia aikarajojaan ennen siirtovaihetta. Siirtovaiheen aikarajan täyttyminen sulkee SSH-yhteyden. [Louhin sovittimet, siirtovaiheet ja virhekoodit][louhi]

Yhteyden avauksen, hakemistolistauksen ja kirjoituksen tilapäiset virheet voivat johtaa uusintaan samaan `InProgress`-polkuun. Nimenmuutoksen yksilöity kielteinen SFTP-vastaus ratkaisee jatkon. Esimerkiksi levytilan puute tai lukkoristiriita voi sallia uusinnan. Puuttuva polku tai käyttöoikeus edellyttää selvitystä. Jos nimenmuutoksen tulos jää epäselväksi, koodi on `LOUHI_DELIVERY_UNCERTAIN`. Tarkista sekä SFTP-siirto että vastaanottajan jatkokäsittely. Diagnostiikassa säilyvät siirron vaihe (`CONNECT`, `LIST`, `WRITE`, `RENAME`), kiinteä syyluokka ja mahdollinen SFTP-tilakoodi. Osittainen tiedosto voi jäädä etäpalvelimelle. Valmiin tiedoston puuttuminen voi tarkoittaa, että se on jo käsitelty. Eri töille voi syntyä sama nimi, ja nimenmuutos voi korvata aiemman tiedoston. Siilo ja Louhi eivät takaa, että uusittu aineisto käsitellään vastaanottajalla vain kerran. [SFTP-siirron integraatiotesti][louhitesti]

## Dynasty

Turulla ja UEF:lla on omat `DynastyClient`-asiakkaansa, yhteytensä ja OAuth-tunnisteiden välimuistinsa. Molemmat käyttävät samaa `DynastyArkistointiAdapter`-luokkaa. Yliopistoprofiili määrittää luokitukset, käsittelyvaiheet ja kentät. `DynastyMetadataMapper` tarkistaa tietosisällön ja muodostaa koko toimitussuunnitelman ennen ensimmäistä ulkoista luontipyyntöä. [Asiakkaiden määritys][dynastyasetus] · [Sovitin][dynastysovitin] · [Metatietojen muodostus][dynastymuunnos]

| Yliopisto | Valmistumisen TOS-luokka ja käsittelyvaihe | Koejakson TOS-luokka ja käsittelyvaihe |
| --- | --- | --- |
| Turku | `05.06.02.04` · `Hakeminen` | `05.06.02.00` · `Arviointi` |
| UEF | `03.11` · `ELSA valmistumispyyntö ja sen liitteet` | `03.11` · `ELSA Koejaksojen yhteenvedot` |

```mermaid
sequenceDiagram
    participant S as DynastyArkistointiAdapter
    participant M as DynastyMetadataMapper
    participant V as DynastyStepExecutor
    participant K as DynastyStepLedger
    participant A as DynastyClient
    S->>M: Tarkista aineisto ja muodosta suunnitelma
    S->>V: Hae aiemmat asia- ja asiakirjavaiheet
    V->>K: Lue aiempien vaiheiden tulokset
    opt Asiakirjoja on vielä lähettämättä
        S->>A: Hae TOS-vaihe ja tarkista asiakirjojen nimikkeet
    end
    loop Puuttuvat vaiheet järjestyksessä CASE, DOCUMENT, ARCHIVE_CASE
        S->>V: Suorita vaihe
        V->>K: Vahvista ALOITETTU ennen pyyntöä
        V->>A: Lähetä sovittimen määrittämä pyyntö
        A-->>V: Tunniste tai arkistoinnin kuittaus
        V->>K: Vahvista VALMIS ja mahdollinen tunniste
    end
    Note over S: Onnistuneen toimituksen tulos on Dynastyn asian tunniste
```

1. Asiakas tunnistautuu OAuth-menetelmällä `client_credentials`. Se hakee TOS-luokan käsittelyvaiheet ja valitun vaiheen asiakirjatyypit. Vaiheen ja asiakirjojen ylätason nimikkeiden pitää täsmätä. Tarkistus koskee vielä lähettämättömiä asiakirjoja. Jos kaikki on jo vahvistettu, TOS-haku voidaan ohittaa.
2. `CASE` luo asian pyynnöllä `POST api/v1/cases?tosClass=…`. Kullekin asiakirjalle tehdään vaihe `DOCUMENT:<järjestysnumero>` pyynnöllä `POST api/v1/documents`. Asiakirjat liitetään suoraan samaan TOS-vaiheeseen kentillä `PhaseSelector.smartAttachOptions.pathSelector` ja `TOSTitle`. Kumpikin yliopisto käyttää olemassa olevaa vaihetta. Uutta `TASK`-vaihetta ei luoda.
3. `ARCHIVE_CASE` siirtää asian arkistoiduksi pyynnöllä `POST api/v1/cases/<asian tunniste>/state/Archived`. Asian tunniste tallennetaan työn `external_id`-kenttään. [Dynasty-asiakas][dynastyasiakas] · [TOS-haku][tos] · [Vaihekirjanpito][vaiheet]

**Turun metatiedot.** Valmistumisen yhteenvedon TOS-nimike on `Valmistumisen yhteenveto,  EL, EHL tai YEK`. Sekä liitekoosteen että laillistamistodistuksen nimike on `Valmistumisen yhteenvedon liitteet,  EL, EHL tai YEK`. Kummassakin nimikkeessä on kaksi välilyöntiä ennen lyhennettä `EL`. Asiakirjojen kieli on `fi-FI`. Yhteenvedon `ExtElsaTunniste` on ELSAn asian tunniste ja `UTUvalmistumispaiva` on hyväksymispäivä. Liitteet käyttävät yhteenvedon skeemaa, ja Dynasty johtaa niiden tyypin `Liite`, julkisuuden ja kymmenen vuoden säilytysajan TOS-nimikkeestä. Todistukselle välitetään myös laillistamispäivä.

**UEF:n metatiedot.** Yhteenvedolla, muilla liitteillä ja laillistamistodistuksella on omat TOS-nimikkeensä. ELSA lähettää kaikille kolmelle asiakirjalle saman `AD`-lohkon, johon kuuluvat saatavilla olevat henkilön, koulutuksen ja tutkintoasetuksen tiedot sekä laillistamispäivä. Profiili käyttää `UEF`-alkuisia lisäkenttiä ja asian pysyvän säilytyksen päättymispäivää `9999-12-31`. Moniosaisen pyynnön kentät ovat `MetaData`, `CaseAttachmentOptions` ja `File`. Turun vastaavat kentät alkavat pienellä kirjaimella. Molempien yliopistojen koejaksossa julkisuusluokka tulee TOS:sta ja salassapitoaika alkaa toimituspäivän alusta Suomen ajassa ja päättyy sata vuotta myöhemmin. [Yliopistokohtaiset nimikkeet][profiilit] · [Metatietojen vertailuaineisto][vertailu]

### Ympäristökohtaiset arvot

Asetusryhmät ovat `application.arkistointi.turku.dynasty` ja `application.arkistointi.uef.dynasty`. Ympäristömuuttujien etuliitteet ovat `APPLICATION_ARKISTOINTI_DYNASTY_TURKU_` ja `APPLICATION_ARKISTOINTI_DYNASTY_UEF_`. Kohdekohtaisia päätteitä ovat `BASE_URL`, `TOKEN_URL`, `CLIENT_ID`, `CLIENT_SECRET`, `ORGANIZATION`, `CASE_SCHEMA_ID` ja `DOCUMENT_SCHEMA_ID`. OAuth-kutsun ja rajapintakutsujen aikaraja (`call-timeout`) on oletuksena kaksi minuuttia. Keskeneräisen vaiheen odotusaika (`in-progress-grace`) on viisi minuuttia, ja sen on oltava vähintään kaksi kutsun aikarajaa sekä yksi minuutti.

Yhteiset asetukset osoittavat **testipalvelimiin**, myös `prod`-profiilin pohjana. Tuotannossa sekä osoitteet että organisaatio, tunnukset ja skeemat on annettava kyseiselle yliopistolle. UEF:n aineisto valitaan integraatiotilin asetuksilla. Aiemmassa käyttöönotto-ohjeessa UEF:n testiaineiston tunnus on `IB29`. Alla kaksi ensimmäistä riviä ovat versionhallinnan oletuksia. Turun tuotantorivi on aiemmin kirjattu käyttöönottotieto, joka tulee vahvistaa kohdeympäristöstä.

| Kohde | Asian skeema | Asiakirjan skeema |
| --- | --- | --- |
| Turun testi | `30e1cd27-54f9-44c1-9853-401cbdc871de` | `b11af6ae-afc6-42e8-b09b-6b37d3f29397` |
| UEF:n testi | `a31e955d-b12b-4eec-960c-15e26e75bac2` | `cc64ac32-083e-4a80-ab98-a1763be20658` |
| Turun tuotanto | `80cdec85-07fa-455b-9d7d-6c08ac1e2863` | `f9352666-327a-4262-b888-9c4c847590b6` |

`tutkintoasetukset` yhdistää ELSAn asetusavaimen yliopiston hyväksymään tekstiin. Lähdeasetuksissa Turun tekstin `56/2015` pohjana on asiakkaan esimerkki. Muiden tekstien vahvistustarve on merkitty asetustiedostoon. Puuttuva kohdistus tuottaa virheen `DYNASTY_REGULATION_UNCONFIGURED`. [Yhteiset arvot][asetukset] · [Yhteysasetusten tarkistus][dynastyasiakas] · [Ulkoisten testien asetukset][ulkoinenprofiili]

## Häiriöstä palautuminen

`application.arkistointi.retry` määrää rajatun uusinnan. `max-attempts=25` sisältää ensimmäisen yrityksen. `initial-delay=1m`, `multiplier=2.0` ja `max-delay=4h` kasvattavat viivettä neljään tuntiin asti. `jitter-factor=0.1` arpoo kullekin uusinnalle 90–100 % lasketusta viiveestä. Oletuksilla 24 viiveen yhteiskesto on enintään 68 h 15 min. Siirtojen kesto, kyselyvälit ja käyttökatkot tulevat sen lisäksi. Yritykset lasketaan ajastimen `consecutive_failures`-arvosta. [Uusintakäytäntö][uusinta] · [Yritysrajat ja viiveet][asetukset]

| Tilanne | Toiminta |
| --- | --- |
| Tilapäinen virhe tai käsittelyn aikainen tietokantahäiriö | Virhekäsittelijä palauttaa työn tilaan `ODOTTAA` ja ajastaa uusinnan, jos yrityksiä on jäljellä. Jos tilan vahvistus epäonnistuu, ajastusta ei kuitata. |
| Ajastimen elonmerkki katoaa | Tilassa `ODOTTAA` sallitaan rajattu palautuminen. Tilassa `KASITTELYSSA` työ pysäköidään virheellä `ARCHIVE_EXECUTION_LOST`, myös jos kopioiden lataus oli kesken. `LAHETETTY` johtaa ajastusrivin poistoon. `VAATII_TOIMENPITEITA` säilyttää aiemman virheen ja pysäköinnin. |
| Vastaanottaja hyväksyi lähetyksen, mutta onnistumisen tallennus epäonnistui | `ARCHIVE_SUCCESS_PERSISTENCE_FAILED` pysäyttää Siilon ja Louhin työn vastaanoton selvittämistä varten. Dynasty voi uusia samalla UUID:lla, koska sen vahvistetut vaiheet voidaan käyttää uudelleen. |
| Dynasty ei saa tunnistetta tai TOS-tietoja | Tilapäinen tunnistuspalvelun häiriö tai `DYNASTY_TOS_UNAVAILABLE` sallii uusinnan. Virheellinen luokka, vaihe tai nimike (`DYNASTY_TOS_INVALID`) edellyttää selvitystä ennen jatkoa. |
| Dynastya muuttavan pyynnön tulos on epäselvä | Ennen otsakkeiden lähettämistä havaittu tilapäinen yhteysvirhe voidaan uusia ja varmasti lähettämättä jääneen vaiheen aloitusmerkintä poistaa. TLS-virhe vaatii korjauksen. Otsakkeiden lähettämisen jälkeen epäselvä tulos, esimerkiksi 429 tai 503, pysäyttää työn ja säilyttää aloitusmerkinnän. Virheellinen paluutunniste (`DYNASTY_RESPONSE_INVALID`) edellyttää myös vastaanoton tarkistamista. |

### Saman työn hallittu uusinta

1. Selvitä työn UUID, yliopisto, tila ja virhekoodi. Jos elonmerkki katosi tai lähetys jäi epäselväksi, pysäytä vanha lähettäjä tai odota sen hallittu alasajo. Vanhan suorituksen myöhäinen vastaus ei voi korvata pysäköityä työn tilaa. Dynastyn vahvistettu vastaus voi vielä täydentää alkuperäisen aloitusmerkinnän.
2. Siilossa tarkista arkiston vastaanottokuittaus. Louhissa tarkista myös tiedoston jatkokäsittely vastaanottajalta. Jos jompikumpi on jo vastaanottanut paketin, selvitä paikallinen kirjaus erikseen. Uusi lähetys voisi tuottaa kaksoiskappaleen.
3. Dynastyssa tarkista vastaava asia ja asiakirjat vastaanottajan käyttöliittymästä. Taulussa `arkistointi_dynasty_step` vaihe on `ALOITETTU` tai `VALMIS`. Tuore keskeneräinen vaihe odottaa, vanha vahvistamaton vaihe vaatii selvityksen. Ikä lasketaan tietokannan kellosta lukituksen jälkeen. Aikaleimat ovat `timestamptz`-arvoja. Valmiin vaiheen tunniste käytetään sellaisenaan.
4. Jos Dynastyn aloitettu vaihe on ratkaistava, käytä skriptiä [dynasty-resolve-step.sql][ratkaisu]. Anna kaikki neljä psql-muuttujaa, `job_id`, `step_key`, `remote_id` ja `action`. Toiminnolla `confirm` vahvistetaan löydetty `CASE` tai `DOCUMENT:<järjestysnumero>` positiivisella kokonaislukutunnisteella. Vahvistetulle `ARCHIVE_CASE`-vaiheelle annetaan tyhjä `remote_id`. Skripti tunnistaa myös `TASK`-avaimen ja sen UUID-muotoisen tunnisteen, jos sellainen löytyy aiemmasta kirjanpidosta. Valitse `discard` ja tyhjä `remote_id` vain, kun on varmistettu, ettei kohdetta syntynyt eikä pyyntö voi enää valmistua. Skripti hyväksyy vain pysäköidyn työn keskeneräisen vaiheen.
5. Kun virhe on korjattu ja toimituksen jatkaminen turvallista, tekninen ylläpito voi suorittaa [retry-job.sql][uusintaskripti]-skriptin samalle UUID:lle. Aja komento projektin juuresta oikeaa tietokantaa vasten. Aseta `JOB_ID` selvitettävän työn UUID:ksi.

```sh
psql -v ON_ERROR_STOP=1 -v job_id="$JOB_ID" -f ops/arkistointi/retry-job.sql
```

Skripti lukitsee ajastusrivin ennen työtä. Vain poimimaton, pysäköity `VAATII_TOIMENPITEITA`-työ kelpaa. Skripti palauttaa tilan `ODOTTAA`, nollaa ajastimen virhelaskurin, kasvattaa version ja ajastaa saman työn. Edellinen virhe säilyy seuraavaan tulokseen asti. Puuttuva ajastusrivi vaatii erillisen selvityksen. Sen luominen uudelleen nollaisi suorituksen versiohistorian. Skriptit on sidottu db-schedulerin version 16.12.0 skeemaan. [Uusinnan integraatiotesti][uusintatesti] · [Dynasty-vaiheen selvityksen integraatiotesti][ratkaisutesti]

## Seuranta

Hyväksynnän vahvistuksen jälkeen lokiin tulee `Arkistointi-job luotu`, liiketoiminta-avain ja työn UUID. AWS Logs Insightsissa voi aloittaa hyväksyjän `userId`-kentästä ja hakea sitten UUID:lla kentästä `archiveJobId`. Samalla tunnisteella löytyvät yrityksen aloitus, asiakirjojen tarkistus, Dynasty-vaiheet ja lopputulos. `requested_by_user_id` tallennetaan hyväksyntäpyynnön lokikontekstista. Se voi puuttua aiemmista töistä ja ilman pyyntökontekstia luoduista töistä. Ajastinkirjaston omilla riveillä tunniste voi löytyä vain viestin tekstistä. [Lokikonteksti][lokit] · [Hyväksyjän tunnisteen migraatio][kayttajamigraatio]

| Mittari tai ilmoitus | Milloin se syntyy |
| --- | --- |
| `arkistointi.async.attempts.total` | Jokaisesta vahvistetusta yrityksen tuloksesta yliopiston, asiatyypin ja tuloksen mukaan. Mukana ovat myös palautettujen suoritusten tulokset. |
| `arkistointi.requests.total` ja `arkistointi.errors.total` | Onnistunut toimitus kasvattaa ensimmäistä, lopullinen epäonnistuminen toista. Tilapäisen virheen näkee yritysmittarista. |
| SNS-ilmoitus viiveestä | Uusittava virhe asetuksen `application.arkistointi.retry.alert-attempts` yrityksillä, oletuksena 3, 10 ja 20. |
| SNS-ilmoitus toimenpidetarpeesta | Heti, kun `VAATII_TOIMENPITEITA` on vahvistettu. Viestiin tulevat työn ja saatavilla olevat asian, opinto-oikeuden ja hyväksyjän tunnisteet sekä rajatut virhetiedot. Dynasty-kohteen palvelunimi näkyy nykyisessä ilmoituksessa arvona `Ei tiedossa`. |

`ArkistointiJobObserver` päivittää mittarit ja lähettää ilmoitukset transaktion vahvistamisen jälkeen. Ilmoituksen lähetysvirhe ei muuta työn tilaa. Prosessin keskeytyminen voi jättää ilmoituksen lähettämättä, ja saman suorituksen rinnakkainen virhekäsittely voi tuottaa toistuvan ilmoituksen. [Mittarit][mittarit] · [Yritysten seuranta][seuranta] · [Ilmoitusten sisältö][ilmoitukset] · [Tuotantoprofiilin mittarivalinta][prod]

## Testaus

| Tarkistettava asia | Missä ja mitä tarkistetaan |
| --- | --- |
| Reitin valinta ja hyväksynnän atomisuus | [Asetustestit][asetustestit], [valmistumisen testit][valmistumistestit] ja [koejakson testit][koejaksotestit] kattavat asetukset, lukitukset, hyväksynnän vahvistuksen ja peruutuksen sekä synkronisen reitin. Peruutuksen jälkeen jonoon ei saa jäädä osittaista työtä. |
| Muuttumaton aineisto ja uusinnat | [Työn käsittelytestit][kasittelytestit] ja [tietokantatestit][kantatestit] tarkistavat muun muassa SHA-256:n, ajastusrivin version, vanhentuneen suorituksen, elonmerkin katoamisen sekä käsin tehdyn uusinnan. Valmistumisen testeissä on myös pitkiä 30, 100 ja 201 sivun PDF-tiedostoja sekä CMYK-kuvia. |
| Helsinki ja Tampere | [HelsinkiAsyncApprovalIT][siilotesti] ja [TampereAsyncApprovalIT][tamperetesti] seuraavat HTTP-hyväksyntää PostgreSQL:n, ajastimen ja oikean sovittimen kautta paikalliseen HTTP- tai SFTP-vastaanottajaan. Tarkistuksiin kuuluvat ZIP, XML-tunnisteet, asiakirjatavut ja ajastusrivin poistuminen. Viisi ennen asynkronista toteutusta tallennettua XML-vertailutiedostoa kattavat myös synkronisen yhteensopivuuden. [Vertailutiedostojen alkuperä](#vertailuaineistojen-alkuperä-ja-päivitys) |
| Turku ja UEF | [Dynasty-testit][dynastytestit] vertaavat 12 JSON-aineistoa (kaksi yliopistoa × kaksi asiatyyppiä × kolme koulutusta), tarkistavat HTTP-pyynnöt paikallisella palvelimella sekä simuloivat häiriöitä kesken toimituksen. Vertailuarvot perustuvat asiakaskohtaisiin määrityksiin. Muutettu kenttä tai järjestys tarkistetaan asiakkaan määrityksestä. |
| Käyttöliittymästä käsiteltyyn työhön | [Cypress-ohje][e2e] ja [PDF-tapausten ohje][pdfkokeet] kuvaavat kertakäyttöistä ympäristöä. `dev,e2e-archive` ja `application.e2e.archive-stub-enabled=true` käynnistävät oikean ajastimen ja lataajan testisovittimilla. Helsingin EL/EHL-valmistuminen, koulutussopimus ja myönteinen tai kielteinen arvio sekä UEF:n YEK-valmistuminen kuuluvat käyttöliittymäkattavuuteen. Tampereen rekisteröity testisovitin ei yksin anna Tampereelle käyttöliittymäkattavuutta. |
| Ulkoisen vastaanottajan yhteensopivuus | [Ulkoiset arkistointitestit][ulkoiset] ja [CodeBuild-asetukset][codebuild] käyttävät oikeita yliopistojen testipalveluja. Siilon ja Louhin sarjat toimittavat SÄHKE-paketit synkronisen palvelun kautta. Dynasty-sarjat käyttävät oikeaa OAuth-asiakasta ja sovitinta, mutta korvaavat paikallisen vaihekirjanpidon testitoteutuksella. |

### Hyväksynnän tuloksen tarkistus

Työn ja ajastusrivin voi etsiä samalla liiketoiminta-avaimella. Anna psql-muuttujalle `job_key` testissä syntyneen päätöksen avain. Kysely näyttää työn myös sen jälkeen, kun ajastin on poistanut onnistuneen suorituksen rivin.

```sql
SELECT j.id, j.status, j.expected_document_count, j.external_id, j.error_code,
       j.completed_at, s.task_instance, s.execution_time, s.consecutive_failures
FROM arkistointi_job AS j
LEFT JOIN scheduled_tasks AS s
       ON s.task_name = 'arkistointi-job' AND s.task_instance = j.id::text
WHERE j.job_key = :'job_key';
```

Vertaa arkistokopioita yliopistotaulukon asiakirjaluetteloon. Onnistuneen toimituksen jälkeen työn tila on `LAHETETTY`, valmistumisaika on tallennettu ja ajastusrivi on poistunut. Tällöin kyselyn `task_instance` on tyhjä. Käyttöliittymätestin `assertArchiveProcessed` tarkistaa lisäksi testisovittimen kuittauksen `e2e:<yliopisto>:<UUID>`, asiakirjojen järjestyksen ja tarkistussummat. PDF-tapausten painopiste on aineiston hylkäämisessä ja muutosten peruuntumisessa. Kertakäyttöisen kannan siivous tarvitsee erilliselle testiroolille oikeuden ohittaa muuttumattomuuslaukaisimet. [Tarkistusapu][cypressapu] · [Testikannan tarkistukset][cypresskanta] · [Testikannan siivous][cypresssiivous]

Kertakäyttöinen ympäristö käynnistyy paikallisesti komennolla `just br-e2e`. Profiili edellyttää nimenomaista testisovittimen käyttöä ja estää käynnistyksen yhdessä `prod`- tai `replica`-profiilin kanssa. Tavallisessa kehitysympäristössä hyväksyntä voi onnistua ilman arkistointityötä, joten valmistumisen testi tarkistaa ensin arvon `arkistoitava=true`.

Testikannan siivous rajataan testitapauksen opinto-oikeuksiin. Se poistaa omassa transaktiossaan ajastusrivit, viitteet, työt, kopiot ja niiden tavut asetuksella `SET LOCAL session_replication_role = replica`. Myös viiteavainten automaattiset poistot ovat tällöin pois käytöstä. Vahvistus tai peruutus palauttaa asetuksen aikaisemman arvon. Testeillä on oma PostgreSQL-kanta jokaisessa rinnakkaisessa testiryhmässä. Tarkista paikallisessa ajossa `CYPRESS_DB_HOST`, `CYPRESS_DB_PORT`, `CYPRESS_DB_NAME`, `CYPRESS_DB_USER` ja `CYPRESS_DB_PASSWORD`. Jos testiroolilta puuttuu asetuksen muuttamiseen tarvittava oikeus, siivoustransaktio peruutetaan. Tätä oikeutta tarvitaan ainoastaan kertakäyttöisessä testikannassa.

### Paikalliset ja ulkoiset testiajot

Paikalliset yksikkö- ja integraatiotestit voi suorittaa projektin juuresta. Tietokantaa käyttävät integraatiotestit käynnistävät PostgreSQL-kontin. Ulkoiset testit käyttävät erillistä `external-integration`-profiilia ilman paikallista tietokantaa. Jälkimmäiset komennot luovat aineistoa valitun yliopiston testiarkistoon. Helsingin Siilo-testi on merkitty `@NightlyTest`-annotaatiolla, joten CI ajaa sen vain yöllisessä `nightlyTests`-ajossa eikä jokaisen commitin yhteydessä.

```sh
./gradlew test integrationTest
./gradlew nightlyTests --tests '*HelsinkiArkistointiExternalIntegrationTests'
./gradlew externalIntegrationTests --tests '*TampereArkistointiExternalIntegrationTests'
./gradlew externalIntegrationTests --tests '*TurkuArkistointiExternalIntegrationTests'
./gradlew externalIntegrationTests --tests '*UefArkistointiExternalIntegrationTests'
```

Ulkoisten testien aineiston voi jäljittää CodeBuild-ajon `CODEBUILD_BUILD_ID`-arvosta johdetulla tunnisteella. Dynasty-testissä YEK-valmistumisen todistus lähetetään PNG-tiedostona. Turun ja UEF:n testit lukevat tallentuneet asiakirjat takaisin ja tarkistavat niiden suorat linkit yhteiseen vaiheeseen, tyypit sekä arvion julkisuusluokan. UEF tarkistaa myös asian säilytysperusteen. Turun valmistumisessa tarkista vielä käyttöliittymästä lokiin kirjatulla asiatunnisteella vaiheen nimi `Hakeminen`, asian tila `Arkistoitu` ja kummankin liitteen kymmenen vuoden säilytysaika. Siilon ja Louhin pakettikokojen sekä aikarajojen sopivuus todelliselle vastaanottajalle arvioidaan kohdeympäristössä.

Ulkoisten Dynasty-testien HTTP-loki sisältää pyynnön menetelmän, osoitteen, vastauskoodin, sisältötyypin ja rajatun virhevastauksen (enintään 16 KiB). Tunnukset peitetään. Onnistuneen tunnistepyynnön vastausrunkoa tai lähetettyjä asiakirjoja ei tulosteta. Turun testiasiakas käyttää HTTP/1.1:tä testivälityspalvelimen vuoksi. CodeBuild lukee Turun ja UEF:n asiakastunnukset ja salaisuudet SSM Parameter Storesta. [Ulkoisten testien yhteinen asiakas ja tarkistukset][ulkoiset] · [Testiyhteyksien asetukset][ulkoinenprofiili]

### Vertailuaineistojen alkuperä ja päivitys

**SÄHKE.** Viisi XML-tiedostoa on tallennettu lähdekoodiversion `c76d6d293c50bec7880be8e6eb998c2c1002aa4f` rakentajilla `SahkeMetadataBuilder` ja `SahkePakettiBuilder`. Tämä on `SahkePerson`-muutosta edeltävä versio. `SynchronousArkistointiLegacyRegressionTest` määrittää syötteen. Opinto-oikeus on 4101, asiakirjatunnisteet alkavat luvusta 5101 ja tavut tulevat tiedostosta `fixtures/valid.pdf`. Nimet sisältävät suomalaisia ja ruotsalaisia merkkejä. Kellon päivä on 31.12.2024 ja tarkastus- ja hyväksymispäivät eroavat toisistaan. Asetukset tulevat metodista `ArkistointiTestData.createApplicationProperties()`.

Jos vertailuaineiston alkuperä pitää toistaa, käännä mainitun version kaksi rakentajaa väliaikaisesti omilla testiluokkanimillä käyttäen saman tietomallin seitsemää alkuperäistä kutsuargumenttia. Käytä testin syötettä ja kiinnitettyä päivää. Poimi ZIP-tiedostosta `sahke.xml`. Erillisenä tuotettu XML ja paketin XML olivat kaikissa viidessä tapauksessa samat. Testi vertaa XML-rakennetta, attribuutteja, elementtien järjestystä ja sisältöä sekä paketin nimeä, tiedostoluetteloa ja PDF-tavuja. Sisennys ja ZIP-aikaleimat saavat poiketa. [Vertailutiedostot][vertailu] · [SÄHKE-yhteensopivuustesti][sahketesti]

**Dynasty.** Tiedostot ovat hakemistossa `dynasty/` muodossa `{turku|uef}-{valmistuminen|koejakso}-{el|ehl|yek}.json`. Vertailun pohjana ovat Turun 25.5.2026 ja UEF:n 18.11.2026 kenttämääritystaulukot sekä asiakkaan esimerkkipyynnöt. Testin syöte tulee tiedoston `DynastyTestData.kt` määrityksistä `dynastySubmission` ja `dynastyTestProperties`. Hyväksymispäivä on 31.10.2026 ja toimituspäivä 19.11.2026 Suomen ajassa. Skeematunnisteet ja asetusteksti ovat testiarvoja. `DynastyMetadataGoldenTest` vertaa `DynastyMetadataMapper.plan`-tulosta odotettuihin kenttiin ja taulukoiden järjestykseen. `tosTitles` antaa asiakirjojen TOS-nimikkeet toimitusjärjestyksessä. Moniosaisen HTTP-pyynnön testaa erikseen `DynastyDeliveryIT`. Asiakkaan hyväksyessä muutoksen päivitä ensin vertailutiedosto ja sen jälkeen toteutus. [Dynastyn vertailutiedostot][dynastyaineisto] · [Metatietojen vertailutesti][dynastyvertailutesti]

## Lähdekartta

| Etsittävä kohta | Tiedostot ja hakemistot |
| --- | --- |
| Hyväksynnän käynnistävä rajapinta ja palvelut | [Vastuuhenkilön rajapinnat][rajapinnat], [valmistumisen palvelut][valmpalvelut] ja [koejakson palvelut][koepalvelut]. Valmistumisessa kutsuketju alkaa luokasta `VastuuhenkiloValmistumispyyntoResource`. Koejaksossa arkistoinnin käynnistävät koulutussopimuksen ja vastuuhenkilön arvion palvelut. |
| Työn luonti, asiakirjat ja toimitus | [Arkistointipalvelut][palvelut]. Hakemisto `job/creation` sisältää työn luonnin, `job/document` kopioinnin ja eheystarkistukset, `job/payload` hyväksymishetken tietosisällön, `job/delivery` sovittimen sopimuksen ja `job/processing` tilat, lukituksen, uusinnan ja seurannan. Samassa palvelupaketissa ovat myös synkroninen välittäjä sekä `siilo`-, `louhi`-, `sahke`-, `dynasty`-, `http`- ja `logging`-hakemistot. |
| Tietomalli ja piilotettujen kopioiden käsittely | [Työn tietomalli][malli], [työn tietokantahaut][haut], [Asiakirja][asiakirja], [asiakirjojen haut][asiakirjahaut], [asiakirjapalvelu][asiakirjapalvelu] ja [Liquibase-migraatioluettelo][migraatiot]. [Dynasty-vaiheiden migraatio][dynastymigraatio] määrittelee erillisen vaihekirjanpidon. |
| Asetukset ja ajastus | [Sovelluksen asetusmalli][asetusmalli], [arkistoinnin asetusluokat][asetusluokat], [Spring-profiilit][spring], [testiprofiilit][testiprofiilit], [Gradle-riippuvuudet][gradle] ja [ajastinkirjaston versio][versiot]. |
| Käyttöliittymässä näkyvä arkistointi | `arkistoitava` välittyy [valmistumisen][valmdto] ja [koejakson][koedto] vastauksissa. [Valmistumisen yhteinen lomakelogiikka][lomake], [valmistumisen hyväksyntänäkymä][valmnakyma], [YEK-näkymä][yeknakyma], [koejakson arvion näkymä][koenakyma], [käyttöliittymän tyypit][uityypit] ja [suomenkieliset viestit][kaannokset] sisältävät käyttöliittymän osuuden. |
| Testiaineistot, suoritus ja siivous | [Palvelutestit][palvelutestit], [ulkoiset arkistointitestit][ulkoiset], [vertailuaineistot][vertailu], [Cypress-skenaariot][skenaariot], [testikannan tehtävät][testitehtavat], [kertakäyttöisen ympäristön asetukset][kertakaytto], [konttien käynnistys][kontit], [paikalliset komennot][komennot] ja [jatkuvan integraation työnkulku][tyonkulku]. |
| Ylläpito ja muutoshistoria | [Ylläpidon SQL-skriptit][yllapito] ja [muutosloki][historia]. Muutoslokista löytyvät aiemmat Siilo-, Louhi- ja Dynasty-muutokset sekä jonon käyttöönoton vaiheet. |

Yksittäiset maininnat voi paikantaa projektin juuresta näillä vain lukevilla hauilla. Ensimmäinen hakee sekä suomen- että englanninkieliset sanavartalot ja ajastimen tunnukset kaikista versionhallinnan tekstitiedostoista ja näyttää rivinumerot. Toinen löytää myös tiedostot, joiden nimessä tai hakemistopolussa arkistointi mainitaan. Laaja sanavartalo `archiv` osuu myös esimerkiksi pakettien purkamista koskeviin riveihin.

```sh
git grep -niIE 'arkisto|archiv|siilo|louhi|dynasty|sähke|sahke|db[-_.]scheduler|scheduled_tasks'
git ls-files | rg -i 'arkisto|archiv|siilo|louhi|dynasty|sähke|sahke|db[-_.]?scheduler'
```

[asetukset]: ../src/main/resources/config/application.yml
[dev]: ../src/main/resources/config/application-dev.yml
[replica]: ../src/main/resources/config/application-replica.yml
[prod]: ../src/main/resources/config/application-prod.yml
[migraatiot]: ../src/main/resources/config/liquibase/master.xml
[tyomigraatio]: ../src/main/resources/config/liquibase/changelog/20260905090000_added_async_arkistointi_job.xml
[kopiomigraatio]: ../src/main/resources/config/liquibase/changelog/20261018090000_archive_document_snapshots.xml
[dynastymigraatio]: ../src/main/resources/config/liquibase/changelog/20261101090000_added_arkistointi_dynasty_step.xml
[kayttajamigraatio]: ../src/main/resources/config/liquibase/changelog/20261107090000_added_arkistointi_job_requested_by_user_id.xml
[asetusmalli]: ../src/main/kotlin/fi/elsapalvelu/elsa/config/ApplicationProperties.kt
[asetusluokat]: ../src/main/kotlin/fi/elsapalvelu/elsa/config/arkistointi
[reititys]: ../src/main/kotlin/fi/elsapalvelu/elsa/config/arkistointi/ArkistointiConfigurationProvider.kt
[ajastin]: ../src/main/kotlin/fi/elsapalvelu/elsa/config/arkistointi/ArkistointiDbSchedulerConfiguration.kt
[dynastyasetus]: ../src/main/kotlin/fi/elsapalvelu/elsa/config/arkistointi/DynastyConfiguration.kt
[malli]: ../src/main/kotlin/fi/elsapalvelu/elsa/domain/arkistointi
[haut]: ../src/main/kotlin/fi/elsapalvelu/elsa/repository/arkistointi
[asiakirja]: ../src/main/kotlin/fi/elsapalvelu/elsa/domain/kayttaja/Asiakirja.kt
[asiakirjahaut]: ../src/main/kotlin/fi/elsapalvelu/elsa/repository/kayttaja/AsiakirjaRepository.kt
[mittarit]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/metrics/ArkistointiMetricsService.kt
[sahkemalli]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/dto/arkistointi
[koedto]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/dto/koejakso/KoejaksonVastuuhenkilonArvioDTO.kt
[valmdto]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/dto/valmistuminen/ValmistumispyyntoDTO.kt
[virheet]: ../src/main/kotlin/fi/elsapalvelu/elsa/web/rest/errors/BadRequestExceptionAdvice.kt
[rajapinnat]: ../src/main/kotlin/fi/elsapalvelu/elsa/web/rest/vastuuhenkilo
[viimeistely]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/impl/valmistuminen/ValmistumispyynnonViimeistelyService.kt
[todistus]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/impl/valmistuminen/ValmistuminenArkistointiAsiakirjat.kt
[valmpalvelut]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/impl/valmistuminen
[koepalvelut]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/impl/koejakso
[asiakirjapalvelu]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/impl/kayttaja/AsiakirjaServiceImpl.kt
[profiilit]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/arkistointi/dynasty/DynastyArchiveProfile.kt
[dynastysovitin]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/arkistointi/dynasty/DynastyArkistointiAdapter.kt
[dynastymuunnos]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/arkistointi/dynasty/metadata/DynastyMetadataMapper.kt
[dynastyasiakas]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/arkistointi/dynasty/DynastyClient.kt
[vaiheet]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/arkistointi/dynasty/DynastyStepLedger.kt
[tos]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/arkistointi/dynasty/DynastyTosLookup.kt
[sahke]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/arkistointi/sahke
[siilo]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/arkistointi/siilo
[louhi]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/arkistointi/louhi
[http]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/arkistointi/http
[koejakso]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/arkistointi/koejakso/KoejaksoArkistointiService.kt
[avaimet]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/arkistointi/job/creation/ArkistointiJobKey.kt
[jonotus]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/arkistointi/job/creation/ArkistointiJobEnqueuer.kt
[luonti]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/arkistointi/job/creation/ArkistointiJobCreatorImpl.kt
[sisalto]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/arkistointi/job/payload
[luettelo]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/arkistointi/job/document/ArkistointiManifestValidator.kt
[lataaja]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/arkistointi/job/document/ArkistointiAsiakirjaLoaderImpl.kt
[toimitus]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/arkistointi/job/delivery
[kasittelija]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/arkistointi/job/processing/ArkistointiJobProcessorImpl.kt
[tila]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/arkistointi/job/processing/ArkistointiJobStateService.kt
[virhekasittelija]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/arkistointi/job/processing/ArkistointiJobFailureHandler.kt
[uusinta]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/arkistointi/job/processing/ArkistointiRetryPolicy.kt
[seuranta]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/arkistointi/job/processing/ArkistointiJobObserver.kt
[ilmoitukset]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/arkistointi/job/processing/ArkistointiAlertMessage.kt
[lokit]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/arkistointi/job/processing/ArkistointiJobLogContext.kt
[reititystesti]: ../src/test/kotlin/fi/elsapalvelu/elsa/config/arkistointi/AsyncArchiveEnvironmentConfigurationTest.kt
[asetustestit]: ../src/test/kotlin/fi/elsapalvelu/elsa/config/arkistointi
[kantatestit]: ../src/test/kotlin/fi/elsapalvelu/elsa/repository/arkistointi
[ulkoiset]: ../src/test/kotlin/fi/elsapalvelu/elsa/externalintegration/arkistointi
[valmistumistestit]: ../src/test/kotlin/fi/elsapalvelu/elsa/service/arkistointi/valmistuminen
[koejaksotestit]: ../src/test/kotlin/fi/elsapalvelu/elsa/service/arkistointi/koejakso
[kasittelytestit]: ../src/test/kotlin/fi/elsapalvelu/elsa/service/arkistointi/job
[siilotesti]: ../src/test/kotlin/fi/elsapalvelu/elsa/service/arkistointi/siilo/HelsinkiAsyncApprovalIT.kt
[louhitesti]: ../src/test/kotlin/fi/elsapalvelu/elsa/service/arkistointi/louhi/TampereLouhiTransferIT.kt
[tamperetesti]: ../src/test/kotlin/fi/elsapalvelu/elsa/service/arkistointi/louhi/TampereAsyncApprovalIT.kt
[dynastytestit]: ../src/test/kotlin/fi/elsapalvelu/elsa/service/arkistointi/dynasty
[uusintatesti]: ../src/test/kotlin/fi/elsapalvelu/elsa/service/arkistointi/job/processing/ArchiveRetryScriptIT.kt
[ratkaisutesti]: ../src/test/kotlin/fi/elsapalvelu/elsa/service/arkistointi/dynasty/DynastyResolveStepIT.kt
[spring]: ../src/main/resources/config
[testiprofiilit]: ../src/test/resources/config
[ulkoinenprofiili]: ../src/test/resources/config/application-external-integration.yml
[vertailu]: ../src/test/resources/fixtures/arkistointi
[yllapito]: ../ops/arkistointi
[ratkaisu]: ../ops/arkistointi/dynasty-resolve-step.sql
[uusintaskripti]: ../ops/arkistointi/retry-job.sql
[codebuild]: ../buildspec.yml
[e2e]: ../e2e/README.md
[pdfkokeet]: ../e2e/cypress/e2e/pdf-text/README.md
[cypressapu]: ../e2e/cypress/support/async-archive.ts
[cypresskanta]: ../e2e/cypress/plugins/db-tasks/async-archive.ts
[cypresssiivous]: ../e2e/cypress/plugins/db-tasks/archive-cleanup.ts
[skenaariot]: ../e2e/cypress/e2e
[testitehtavat]: ../e2e/cypress/plugins/db-tasks
[kertakaytto]: ../infra/application-e2e.yml
[kontit]: ../infra/docker-compose-cicd.yml
[komennot]: ../Justfile
[tyonkulku]: ../.github/workflows/e2e.yml
[historia]: ../CHANGELOG.md
[gradle]: ../build.gradle
[versiot]: ../gradle.properties
[virhetesti]: ../frontend/tests/unit/archiveApprovalErrors.spec.ts
[lomake]: ../frontend/src/mixins/valmistumispyynto.ts
[valmnakyma]: ../frontend/src/views/valmistumispyynnot/vastuuhenkilo/valmistumispyynnon-hyvaksynta.vue
[yeknakyma]: ../frontend/src/views/valmistumispyynnot-yek/vastuuhenkilo/valmistumispyynnon-hyvaksynta-yek.vue
[koenakyma]: ../frontend/src/views/koejakso/vastuuhenkilo/vastuuhenkilon-arvio-vastuuhenkilo.vue
[uityypit]: ../frontend/src/types/index.ts
[kaannokset]: ../frontend/src/locales/fi.json
[palvelut]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/arkistointi
[palvelutestit]: ../src/test/kotlin/fi/elsapalvelu/elsa/service/arkistointi
[sahketesti]: ../src/test/kotlin/fi/elsapalvelu/elsa/service/arkistointi/SynchronousArkistointiLegacyRegressionTest.kt
[dynastyaineisto]: ../src/test/resources/fixtures/arkistointi/dynasty
[dynastyvertailutesti]: ../src/test/kotlin/fi/elsapalvelu/elsa/service/arkistointi/dynasty/DynastyMetadataGoldenTest.kt
