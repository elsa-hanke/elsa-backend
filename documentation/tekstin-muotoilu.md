# Tekstin muotoilu

ELSA tukee tekstin muotoilua 21 aiemmin pelkkää tekstiä käyttäneessä kentässä (ELSAINSI-69). Kenttiin tallennettu muotoilu näkyy muokkauslomakkeilla, katselunäkymissä ja niissä PDF-asiakirjoissa, joihin kenttien sisältö kuuluu. Liquibase muuntaa vanhat tekstit HTML-muotoon käyttöönoton yhteydessä.

[Kentät](#kentät) · [Muokkaus ja tallennus](#muokkaus-ja-tallennus) · [PDF-asiakirjat](#pdf-asiakirjat) · [Tietomigraatio](#tietomigraatio) · [Käyttöönotto](#käyttöönotto) · [Palautus](#palautus) · [Testaus](#testaus) · [Lähdekartta](#lähdekartta)

## Kentät

| Näkymä | Kenttä | Tietokantasarake |
| --- | --- | --- |
| Koulutussuunnitelma → Koulutusjakso | Muut osaamistavoitteet | `koulutusjakso.muut_osaamistavoitteet` |
| Päivittäiset merkinnät | Ajatuksia opitusta ja sen soveltamisesta | `paivakirjamerkinta.reflektio` |
| Suoritemerkinnät | Lisätiedot | `suoritemerkinta.lisatiedot` |
| Henkilökohtainen koulutussuunnitelma | Opiskelu- ja työhistoria | `koulutussuunnitelma.opiskelu_ja_tyohistoria` |
| Henkilökohtainen koulutussuunnitelma | Vahvuudet | `koulutussuunnitelma.vahvuudet` |
| Henkilökohtainen koulutussuunnitelma | Tulevaisuuden visiointi | `koulutussuunnitelma.tulevaisuuden_visiointi` |
| Henkilökohtainen koulutussuunnitelma | Osaamisen kartuttaminen | `koulutussuunnitelma.osaamisen_kartuttaminen` |
| Henkilökohtainen koulutussuunnitelma | Elämänkenttä | `koulutussuunnitelma.elamankentta` |
| Henkilökohtainen koulutussuunnitelma | Motivaatiokirje | `koulutussuunnitelma.motivaatiokirje` |
| Koejakso → Aloituskeskustelu | Koejakson osaamistavoitteet omalla erikoisalalla | `koejakson_aloituskeskustelu.koejakson_osaamistavoitteet` |
| Arviointipyynnöt → Kouluttajan arviointi | Sanallinen kokonaisarviointi | `suoritusarviointi.sanallinen_arviointi` |
| Arviointipyynnöt → Itsearviointi | Sanallinen kokonaisarviointi | `suoritusarviointi.sanallinen_itsearviointi` |
| Seurantakeskustelut | Kouluttajan arviointi jaksosta, erikoistujan etenemisestä ja seurantakeskustelusta | `seurantajakso.kouluttajan_arvio` |
| Seurantakeskustelut | Erikoisalan työskentelyvalmiudet | `seurantajakso.erikoisalan_tyoskentelyvalmiudet` |
| Seurantakeskustelut | Jatkotoimet ja raportointi | `seurantajakso.jatkotoimet_ja_raportointi` |
| Seurantakeskustelut | Oma arviointi seurantajaksolta | `seurantajakso.oma_arviointi` |
| Seurantakeskustelut | Lisähuomioita | `seurantajakso.lisahuomioita` |
| Seurantakeskustelut | Seuraavan jakson tavoitteet | `seurantajakso.seuraavan_jakson_tavoitteet` |
| Koejakso → Väliarviointi | Vahvuudet | `koejakson_valiarviointi.vahvuudet` |
| Koejakso → Väliarviointi | Kehittämistoimenpiteet | `koejakson_valiarviointi.kehittamistoimenpiteet` |
| Valmistumispyyntö ja YEK-valmistumispyyntö | Selvitys vanhentuneiden suoritusten hyväksymisen perusteista | `valmistumispyynto.selvitys_vanhentuneista_suorituksista` |

Virkailijan yhteenveto toimi asiakkaan määrittelyssä esimerkkinä ELSAssa jo käytössä olleista muotoilutyökaluista. Se ei sisälly taulukon kenttiin. Valmistumispyynnön perustelukenttää käytetään, kun vanhentuneet suoritukset edellyttävät selvitystä. [Kenttäkohtaiset SQL-tiedostot][muunnokset] · [Käyttöliittymän tekstit][kaannokset]

## Muokkaus ja tallennus

```mermaid
flowchart LR
    E[TinyMCE-editori] --> T[Palvelimen HTML-suodatus ja kentän validointi]
    T --> K[(Tietokannan nykyinen sarake)]
    K --> L[Palvelimen HTML-suodatus luettaessa]
    L --> E
    L --> N[RichTextContent-katselunäkymä]
    L --> P[PDF-malli]
```

Kentissä käytetään yhteistä `ElsaTextEditor`-komponenttia asetuksella `restricted-rich-text`. Työkalurivi tarjoaa muun muassa lihavoinnin, kappale- ja otsikkotyylit, numeroidut luettelot, luettelomerkit, linkit, taulukot ja lähdekoodinäkymän. Sallittuja ovat myös esimerkiksi kursivointi ja rivinvaihdot. Katselunäkymissä `RichTextContent` suodattaa HTML:n ennen näyttämistä. Päivittäisten merkintöjen listalla reflektio näytetään tekstiesikatseluna, jossa kappaleisiin ja luettelokohtiin lisätään erottavat välit. [Editori][editori] · [Käyttöliittymän HTML-suodatus][suodatus-ui] · [Katselukomponentti][katselu] · [Päivittäisten merkintöjen lista][merkinnat]

Palvelin vastaavasti suodattaa HTML:n kirjoitus- ja lukupoluilla. Sallittujen elementtien joukossa ovat kappaleet, `br`, otsikot `h2`–`h4`, tekstin korostukset, luettelot, lainaukset, linkit ja taulukon rakenne. Linkkien sallitut protokollat ovat HTTP, HTTPS ja mailto. Myös suhteelliset osoitteet ovat sallittuja. Elementtien sallittuja attribuutteja ovat esimerkiksi linkin `href` ja taulukkosolun `colspan`. Skriptit, tapahtumankäsittelijät, kuvat, upotukset ja käyttäjän lisäämät tyylimääritykset suodatetaan pois. HTML tallennetaan nykyiseen sarakkeeseen ja välitetään samoissa DTO-kentissä kuin aiempi teksti. [Palvelimen HTML-suodatus][suodatus-palvelin] · [Yhteiset suodatuksen testitapaukset][testiaineisto]

**Pakolliset kentät.** Pakolliseen kenttään tarvitaan näkyvää tekstiä. Esimerkiksi tyhjän editorin arvo `<p><br></p>` hylätään. Käyttöliittymä tarkistaa suodatetun sisällön yhteisellä `hasRichTextContent`-funktiolla. Erikoistujan suoritusarvioinnin päivityksessä HTML-arvo, josta ei jää suodatuksen jälkeen näkyvää tekstiä (esimerkiksi `<p><br></p>`), palauttaa HTTP 400:n ja virhekoodin `error.dataillegal.sanallinen-arviointi-pakollinen`. Jos `sanallinenItsearviointi` puuttuu, on `null` tai on tyhjä merkkijono, palvelin käsittelee pyynnön arviointipyynnön muokkauksena. Tyhjä seurantajakson oma arviointi palauttaa virhekoodin `error.dataillegal.oma-arviointi-pakollinen`. Kouluttajan keskeneräisen suoritusarvioinnin voi tallentaa ilman sanallista arviota. Tyhjä valinnainen sisältö tallennetaan yleensä arvona `null`. [Suoritusarvioinnin palvelu][arviointipalvelu] · [Seurantajakson palvelu][seurantapalvelu] · [Virhevastausten käsittely][virheet]

Erikoistujan suoritusarviointien API-suodatin `sanallinenArviointi.equals` vertaa hakuehtoa tallennettuun HTML-arvoon. Esimerkiksi `Hyvä` ja `<p>Hyvä</p>` ovat suodattimessa eri arvoja. Käyttöliittymä ei käytä tätä suodatinta. [Suoritusarviointien haku][arviointihaku]

## PDF-asiakirjat

* **Koulutussuunnitelma ja osaaminen** näyttää henkilökohtaisen koulutussuunnitelman kuusi kenttää, päiväkirjan reflektion, suoritemerkinnän lisätiedot, suoritus- ja itsearvioinnin tekstit sekä seurantajakson kuusi kenttää ja siihen liitettyjen koulutusjaksojen muut osaamistavoitteet. [PDF-palvelu][osaamispdf] · [PDF-mallit][osaamismallit]
* **Valmistumisen yhteenveto** näyttää vanhentuneiden suoritusten perustelut, kun ne kuuluvat asiakirjaan. Sama koskee YEK-yhteenvetoa. [Valmistumisen yhteenveto][yhteenveto] · [YEK-yhteenveto][yekyhteenveto]

Thymeleafin `th:utext` sijoittaa suodatetun HTML:n PDF-malliin niin, että luettelot, taulukot ja muut muotoilut päätyvät asiakirjaan. Mallit käyttävät tulostukseen sopivaa CSS:ää. Esimerkiksi koulutussuunnitelman taulukkosoluissa on reunaviivat ja sisämarginaalit, jotta vierekkäisten solujen tekstit erottuvat. Jo luodut ja tallennetut PDF-tiedostot säilyvät sellaisinaan. [Koulutussuunnitelman PDF-malli][suunnitelmapdf] · [PDF-tuotannon regressiotesti][pdftesti]

**PDF-fonttien merkkituki.** `PdfTextFieldValidator` arvioi HTML-kentästä puretun tekstin. Esimerkiksi `&lt;` tarkistetaan merkkinä `<`. Aiemmin tallennettu fontilta puuttuva merkki voi edelleen estää yksittäisen PDF:n luonnin. Virhekoodi on `error.dataillegal.pdf-tiedostossa-tukemattomia-merkkeja`. Vastauksessa on kenttä ja tukemattomat merkit sekä lähteen tunniste ja päivämäärä silloin, kun ne ovat tiedossa. Korjaa tällainen arvo lähdetiedoissa ennen uutta PDF:n luontiyritystä. [PDF-kenttien tarkistus][pdfvalidointi] · [Virhevastausten käsittely][virheet]

## Tietomigraatio

Liquibase-muutos `20261218090000` suoritetaan PostgreSQL:ssä sovelluksen käynnistyessä. Muutos sisältää yhteisen tukiskriptin ja 21 kenttäkohtaista SQL-skriptiä samassa transaktiossa. Kohdetauluihin otetaan kirjoittajien kanssa ristiriidassa oleva `SHARE ROW EXCLUSIVE` -lukko transaktion ajaksi. Jos muunnos epäonnistuu ennen vahvistusta, koko muutos peruuntuu. Aiemmat erilliset Liquibase-muutokset kuuluvat omiin transaktioihinsa. [Liquibase-muutos][migraatio] · [PostgreSQL:n lukitustavat][pg-lukot]

| Lähtöarvo | Muunnos |
| --- | --- |
| `NULL`, tyhjä merkkijono tai pelkkiä tyhjämerkkejä | Säilytetään, kun skriptin tyhjyystarkistus tunnistaa arvon tyhjäksi. |
| Tavallinen teksti | Muunnetaan HTML-kappaleeksi. Tekstin `&`, `<` ja `>` muutetaan entiteeteiksi. Rivinvaihdot ja tyhjät rivit muunnetaan HTML-rivinvaihdoiksi. |
| Ennalta tarkistettu erikoistapaus | Kenttäkohtainen sääntö voi korjata luettelomerkin, sisennyksen tai vanhan kopiointivirheen. Tarkistettu taulukkorakenne voidaan muodostaa HTML-taulukoksi. Osa säännöistä kohdistuu tiettyyn riviin ja tarkistaa myös alkuperäisen tekstin tai merkin esiintymät. |
| Tarkistettujen sääntöjen ulkopuolinen arvo | Yleinen muunnos säilyttää merkit tekstinä, mukaan lukien HTML:ää muistuttava teksti. Se säilyttää rivinvaihdot, välit ja jo tehdyt kenttäkohtaiset korjaukset. Jokainen jäljellä oleva sarkain korvataan neljällä välilyönnillä. Sarakkeiden kohdistus voi muuttua. Arvo merkitään tilalla `fallback:…`. |

Yleinen muunnos tunnistaa myös NEL-, U+2028- ja U+2029-rivinerottimet. Muut erikoismerkit jäävät yleisessä muunnoksessa talteen. Kenttäkohtainen korjaus voi muuttaa esimerkiksi yksittäisen vanhan Word-luettelomerkin. Uudet, ennakkoon tuntemattomat kirjoitusasut voivat päätyä yleiseen muunnokseen. Muotoiluero voi näkyä yksittäisessä tekstissä. Käynnistys voi keskeytyä, jos PostgreSQL palauttaa virheen tai yleinen muunnos tuottaa odottamatta `NULL`-arvon muunnettavalle tekstille. [Yleinen muunnos][tuki] · [Kenttäkohtaiset säännöt][muunnokset]

Jokaisesta muutetusta kenttäarvosta tallennetaan alkuperäinen ja muunnettu arvo tauluun `rich_text_migration_backup`. Avain on `table_name`, `column_name` ja `row_id`. Lisäksi tallennetaan `status` ja `migrated_at`. Historiatauluihin ei tehdä vastaavaa massamuunnosta. Aiemmat testikäytössä suoritetut kenttäkohtaiset muutokset tunnistetaan `databasechangelog`-taulusta tunnisteen ja tiedostonimen perusteella. Niiden sarakkeet ohitetaan, joten niistä ei synny uutta kopiota tähän tauluun. [Varmuuskopion rakenne ja aiempien muutosten tunnistus][tuki]

## Käyttöönotto

1. **Harjoittele tuoreella dev-replikalla.** Tallenna alla kuvatun tarkistusskriptin tulos ennen käynnistystä. Käytä harjoitukseen kopiota, jossa aiempia kenttäkohtaisia muutoksia ei ole ajettu. `replica`-profiilissa Liquibase on oletuksena pois käytöstä. Hyväksytyssä kirjoittavassa harjoituksessa ota se käyttöön vain kyseiselle käynnistykselle asetuksilla `SPRING_LIQUIBASE_ENABLED=true` ja `SPRING_LIQUIBASE_CONTEXTS=prod`. Pidä yhteys dev-replikaan ja tarkista kohde ennen käynnistystä. [Replikan asetukset][replica] · [Replikan käynnistyskomennot][komennot]
2. **Tarkista migraation tulos.** Etsi käynnistyslokista muutoksen `20261218090000` onnistuminen ja kesto. Tarkista myös koko käynnistysaika ja mahdolliset yleisen muunnoksen ilmoitukset. Aja tarkistusskripti uudelleen ennen sovelluksella tehtäviä muokkauksia ja vertaa varmuuskopioitujen arvojen määriä lähtötilanteeseen. Tarkista uudet `fallback:`-tapaukset katselunäkymässä ja tarvittaessa PDF:ssä.
3. **Varaa tuotannossa huoltokatko ja varmista palautuspiste.** Nykyinen CI julkaisee huoltosivun ennen backendin päivitystä ja odottaa ECS-palvelun vakautta ennen uuden frontendin julkaisua. Auki jäänyt käyttöliittymä voi vielä lähettää vanhan version käsittelemiä pyyntöjä. Jos vanhan version kirjoitukset pitää sulkea kokonaan pois, varmista niiden päättyminen ennen migraation käynnistämistä. Käyttöönotto ei sisällä automaattista API-sulkua ALB:ssä. [Tuotannon julkaisu][julkaisu]
4. **Tarkista ECS:n käynnistysvara.** CI asettaa tuotannon kontille `startPeriod=300` sekuntia. ECS-palvelun tavoiteasetus on `health_check_grace_period_seconds=600` sekuntia infrastruktuurirepossa. Tarkista käytössä oleva arvo AWS:stä ennen julkaisua. Ajat kuluvat rinnakkain, ja PostgreSQL:n mahdolliset aikarajat vaikuttavat erikseen. [Tuotannon CI-asetukset][julkaisu] · [AWS:n ECS-palveluasetus][ecs]

Aiemmassa dev-replikan harjoituksessa muuntui **224 970 kenttäarvoa**. Varmuuskopion muunnetut arvot täsmäsivät päivitettyihin arvoihin, ja neljä yleisen muunnoksen tapausta tarkistettiin käyttöliittymässä. Muutos kesti noin **3 min 40 s** ja backendin koko käynnistys noin **4 min 02 s**. Ajat kuvaavat kyseistä harjoitusta SSM-tunnelin kautta.

Aja [tarkistusskripti][tarkistus] ennen migraatiota ja uudelleen heti sen jälkeen. Käytä kohdetietokantaan yhdistettyä `psql`-asiakasta ja suorita komento repon juuresta.

```sh
psql -X -f ops/rich-text/verify-migration.sql
```

Skripti käyttää vain luku -transaktiota eikä tulosta kenttien sisältöä. Ennen migraatiota se näyttää `nonblank_current`-lähtömäärän ja tiedon aiemmasta kenttäkohtaisesta muutoksesta jokaiselle 21 sarakkeelle. Migraation jälkeen tulkitse tulos näin.

* Vertaa `backed_up`-määrää lähtömäärään. Jos `legacy_changeset_applied` on tosi, koottu migraatio ohitti kentän. Sen arvoja ei odoteta varmuuskopioon.
* `mismatched` laskee varmuuskopioidut arvot, jotka poikkeavat nykyisestä tallennetusta arvosta. `missing_rows` laskee varmuuskopiot, joiden kohderivi puuttuu. `nonblank_without_backup` laskee nykyiset ei-tyhjät arvot ilman varmuuskopiota. Heti onnistuneen migraation jälkeen odota kaikille kolmelle nollaa, kun aiempia kenttäkohtaisia muutoksia ei ole ajettu eikä kohdetietoihin ole kirjoitettu ajon jälkeen.
* Lopuksi skripti listaa `fallback:`-tapaukset taulun, sarakkeen, rivitunnisteen ja tilan perusteella.

## Palautus

Jos migraatiotransaktio keskeytyy, tarkista virhe, muutoksen tila ja tietokannan tila ennen uutta yritystä. Jos muutos ehti vahvistua ja vanha sovellusversio pitää palauttaa, pelkkä vanhan version käynnistäminen voi näyttää HTML-tunnisteet tekstinä. [Liquibase-muutos][migraatio]

Sovelluksen ollessa pysäytettynä `restore-plain-text.sql` lukitsee taulut ja vertaa palautettavia kenttiä varmuuskopioon. Jos arvot täsmäävät ja aiemmin tyhjiin kenttiin ei ole tullut tekstiä, skripti palauttaa alkuperäiset arvot. Onnistunut palautus poistaa myös tämän muutoksen merkinnän `databasechangelog`-taulusta ja migraation varmuuskopiotaulun, jotta uudempi versio voi muuntaa tekstit seuraavalla käynnistyksellä. Skripti ei luo uudelleen poistettuja sovellusrivejä. Jos jokin sarake ohitettiin aiemman kenttäkohtaisen migraation vuoksi, sen varmuuskopiosta puuttuvat ei-tyhjät arvot keskeyttävät palautuksen myös silloin, kun arvoja ei ole muokattu migraation jälkeen. [Palautusskripti][palautus]

Jos käyttö jatkui ja kohdekenttiä on muokattu, skripti keskeyttää palautuksen ennen kirjoituksia. Selvitä silloin, korjataanko uutta versiota vai palautetaanko julkaisuhetkeä edeltävä tietokantakopio. Koko kannan palautuksessa pitää huomioida myös julkaisun jälkeen muualle tallennetut tiedot. Varmuuskopiotaulu sisältää henkilötietoja. Käytä sovittua säilytysaikaa ja poista taulu `drop-backup.sql`-skriptillä, kun tarkistukset ovat valmiit ja taulua ei enää tarvita palautukseen. [Palautusskripti][palautus] · [Varmuuskopion poisto][siivous]

Tuotannon migraatio ja sen SQL-tiedostot säilyvät versionhallinnassa myös julkaisun jälkeen. Myöhemmät tietokantakorjaukset tehdään uudella Liquibase-muutoksella. Kenttäkohtaiset testien XML-tiedostot ovat `src/test/resources`-hakemistossa ja viittaavat samoihin SQL-tiedostoihin kuin tuotannon koottu muutos. [Tuotannon muutoslista][muutoslista] · [Migraatiotestien muutoslistat][testimuutokset]

## Testaus

| Taso | Mitä tarkistetaan |
| --- | --- |
| Käyttöliittymän yksikkötestit | Sallittu muotoilu, HTML-suodatus ja näkyvän tekstin tarkistus. Tyhjä kappale, rivinvaihto ja pelkkä tyhjämerkki eivät täytä pakollisuutta. |
| Palvelin ja rajapinnat | HTML:n tallennus ja lukeminen, PDF-merkkien tarkistus sekä pakollisten kenttien HTTP 400 -vastaukset. Suoritusarvioinnin testeissä tarkistetaan myös, että hylätty päivitys ei muuta tietokannan arvoa. |
| PostgreSQL-migraatio | Kenttäkohtaiset rivinvaihdot, välit, luettelomerkit ja taulukot. Yhteiset testit tarkistavat myös yleisen muunnoksen, varmuuskopion, aiempien muutosten tunnistamisen ja palautuksen. |
| PDF ja työnkulut | PDF-testeissä käytetään oikeita malleja ja tarkistetaan muun muassa tekstin sisältö ja taulukon solujen väli. Cypress tarkistaa eri roolien työnkulkuja. Henkilökohtaisen koulutussuunnitelman skenaario tarkistaa muotoilun editorissa, tallennusvastauksessa ja uudelleen avattaessa. Valmistumispyynnön skenaario tarkistaa perustelun myös ladatusta yhteenvedosta. |

[Käyttöliittymän testit][uitestit] · [Palvelimen testit][palvelintestit] · [Rajapintatestit][kouluttajatesti] · [Itsearvioinnin rajapintatesti][itsearviointitesti] · [Migraatiotestit][migraatiotestit] · [PDF-testit][pdftesti] · [Koulutussuunnitelman Cypress-testi][cypress-suunnitelma] · [Valmistumispyynnön Cypress-testi][cypress-valmistuminen]

Manuaaliseen tarkistukseen riittää uusi esimerkkiteksti ja muutama aiemmin tallennettu teksti. Tarkista yksi vanha monirivinen arvo myös tallentamatta sitä editorissa. Lisää uuteen esimerkkiin otsikko, lihavointi, numeroitu luettelo, linkki ja kahden sarakkeen taulukko. Tarkista tallennettu sisältö katselunäkymässä ja hyväksynnässä muodostuvassa PDF:ssä. Tarkista vanhentuneiden suoritusten perustelu sekä tavallisen että YEK-valmistumispyynnön tapauksessa, kun selvitys vaaditaan.

## Lähdekartta

| Etsittävä kohta | Tiedostot ja hakemistot |
| --- | --- |
| Editorin asetukset ja näkymien HTML-käsittely | [ElsaTextEditor][editori], [käyttöliittymän HTML-suodatus ja tekstin tarkistus][suodatus-ui], [RichTextContent][katselu] ja [lomakkeet][lomakkeet]. |
| Tallennus ja lukeminen palvelimella | [RichTextHtmlSanitizer][suodatus-palvelin], [palvelut][palvelut] ja [DTO-muuntimet][muuntimet]. |
| PDF-asiakirjat | [Valmistumisen PDF-palvelut][pdfpalvelut], [Koulutussuunnitelma ja osaaminen -mallit][osaamismallit] sekä [tavallinen][yhteenveto] ja [YEK-yhteenvetomalli][yekyhteenveto]. |
| Migraatio ja palautus | [Tuotannon Liquibase-muutos][migraatio], [yhteinen tukiskripti][tuki], [kenttäkohtaiset SQL-tiedostot][muunnokset] ja [ylläpidon SQL-skriptit][yllapito]. |
| Julkaisu ja automatisoitu testaus | [Replikaprofiili][replica], [julkaisun työnkulku][julkaisu], [migraatiotestit][migraatiotestit] ja [Cypress-työnkulku][cypress-ci]. |

[editori]: ../frontend/src/components/text-editor/text-editor.vue
[suodatus-ui]: ../frontend/src/utils/richText.ts
[katselu]: ../frontend/src/components/rich-text-content/rich-text-content.vue
[merkinnat]: ../frontend/src/views/paivittaiset-merkinnat/paivittaiset-merkinnat.vue
[lomakkeet]: ../frontend/src/forms
[kaannokset]: ../frontend/src/locales/fi.json
[suodatus-palvelin]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/RichTextHtmlSanitizer.kt
[arviointipalvelu]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/impl/arviointi/SuoritusarviointiServiceImpl.kt
[seurantapalvelu]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/impl/seuranta/SeurantajaksoServiceImpl.kt
[palvelut]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/impl
[muuntimet]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/mapper
[virheet]: ../src/main/kotlin/fi/elsapalvelu/elsa/web/rest/errors/BadRequestExceptionAdvice.kt
[pdfvalidointi]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/PdfTextFieldValidator.kt
[pdfpalvelut]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/impl/valmistuminen/pdf
[osaamispdf]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/impl/valmistuminen/pdf/ValmistumispyynnonErikoistujanTiedotPdfService.kt
[osaamismallit]: ../src/main/resources/templates/pdf/erikoistujantiedot
[suunnitelmapdf]: ../src/main/resources/templates/pdf/erikoistujantiedot/koulutussuunnitelma.html
[yhteenveto]: ../src/main/resources/templates/pdf/valmistumisenyhteenveto.html
[yekyhteenveto]: ../src/main/resources/templates/pdf/valmistumisenyhteenveto_yek.html
[muutoslista]: ../src/main/resources/config/liquibase/master.xml
[migraatio]: ../src/main/resources/config/liquibase/changelog/20261218090000_migrate_rich_text_fields_to_html.xml
[tuki]: ../src/main/resources/config/liquibase/sql/rich_text_migration_support.sql
[muunnokset]: ../src/main/resources/config/liquibase/sql
[pg-lukot]: https://www.postgresql.org/docs/16/explicit-locking.html
[yllapito]: ../ops/rich-text
[palautus]: ../ops/rich-text/restore-plain-text.sql
[siivous]: ../ops/rich-text/drop-backup.sql
[replica]: ../src/main/resources/config/application-replica.yml
[komennot]: ../Justfile
[julkaisu]: ../.github/workflows/ci.yml
[ecs]: https://docs.aws.amazon.com/AmazonECS/latest/APIReference/API_UpdateService.html#AmazonECS-UpdateService-request-healthCheckGracePeriodSeconds
[testiaineisto]: ../src/test/resources/security/rich-text-cases.json
[uitestit]: ../frontend/tests/unit/richText.spec.ts
[palvelintestit]: ../src/test/kotlin/fi/elsapalvelu/elsa/service/richtext
[kouluttajatesti]: ../src/test/kotlin/fi/elsapalvelu/elsa/web/rest/kouluttaja/KouluttajaSuoritusarviointiResourceIT.kt
[itsearviointitesti]: ../src/test/kotlin/fi/elsapalvelu/elsa/web/rest/erikoistuvalaakari/ErikoistuvaLaakariSuoritusarviointiResourceIT.kt
[migraatiotestit]: ../src/test/kotlin/fi/elsapalvelu/elsa/config/richtext
[testimuutokset]: ../src/test/resources/config/liquibase/rich-text
[pdftesti]: ../src/test/kotlin/fi/elsapalvelu/elsa/service/pdf/PdfRealTemplateGenerationTest.kt
[cypress-suunnitelma]: ../e2e/cypress/e2e/koulutussuunnitelma/koulutussuunnitelma.cy.ts
[cypress-valmistuminen]: ../e2e/cypress/e2e/valmistumispyynto/valmistumispyynto.cy.ts
[cypress-ci]: ../.github/workflows/e2e.yml
[tarkistus]: ../ops/rich-text/verify-migration.sql
[arviointihaku]: ../src/main/kotlin/fi/elsapalvelu/elsa/service/arviointi/SuoritusarviointiQueryService.kt
