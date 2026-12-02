package fi.elsapalvelu.elsa.service.impl.koejakso

import fi.elsapalvelu.elsa.config.ApplicationProperties
import fi.elsapalvelu.elsa.domain.kayttaja.Asiakirja
import fi.elsapalvelu.elsa.domain.kayttaja.Authority
import fi.elsapalvelu.elsa.domain.kayttaja.ErikoistuvaLaakari
import fi.elsapalvelu.elsa.domain.kayttaja.Kayttaja
import fi.elsapalvelu.elsa.domain.kayttaja.Opintooikeus
import fi.elsapalvelu.elsa.domain.kayttaja.User
import fi.elsapalvelu.elsa.domain.koejakso.KoejaksonVastuuhenkilonArvio
import fi.elsapalvelu.elsa.domain.perustiedot.Yliopisto
import fi.elsapalvelu.elsa.domain.perustiedot.YliopistoEnum
import fi.elsapalvelu.elsa.repository.kayttaja.AsiakirjaRepository
import fi.elsapalvelu.elsa.repository.kayttaja.KayttajaRepository
import fi.elsapalvelu.elsa.repository.kayttaja.OpintooikeusRepository
import fi.elsapalvelu.elsa.repository.koejakso.KoejaksonVastuuhenkilonArvioRepository
import fi.elsapalvelu.elsa.security.OPINTOHALLINNON_VIRKAILIJA
import fi.elsapalvelu.elsa.service.koejakso.KoejaksonKasittelurooli
import fi.elsapalvelu.elsa.service.koejakso.KoejaksonKasittelurooli.ERIKOISTUVA
import fi.elsapalvelu.elsa.service.koejakso.KoejaksonKasittelurooli.VASTUUHENKILO
import fi.elsapalvelu.elsa.service.koejakso.KoejaksonKasittelurooli.VIRKAILIJA
import fi.elsapalvelu.elsa.service.arkistointi.koejakso.KoejaksoArkistointiService
import fi.elsapalvelu.elsa.service.dto.kayttaja.AsiakirjaDTO
import fi.elsapalvelu.elsa.service.dto.koejakso.KoejaksonAloituskeskusteluDTO
import fi.elsapalvelu.elsa.service.dto.koejakso.KoejaksonVastuuhenkilonArvioDTO
import fi.elsapalvelu.elsa.service.koejakso.KoejaksonAloituskeskusteluService
import fi.elsapalvelu.elsa.service.mapper.kayttaja.AsiakirjaMapper
import fi.elsapalvelu.elsa.service.mapper.koejakso.KoejaksonVastuuhenkilonArvioMapper
import fi.elsapalvelu.elsa.web.rest.errors.BadRequestAlertException
import java.time.LocalDate
import java.util.Optional
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.MethodSource
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.springframework.security.access.AccessDeniedException
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.saml2.provider.service.authentication.Saml2Authentication
import kotlin.test.assertFailsWith

class VastuuhenkilonArvionPaivamaaratTest {
    private val arviot = mock<KoejaksonVastuuhenkilonArvioRepository>()
    private val arvioMapper = mock<KoejaksonVastuuhenkilonArvioMapper>()
    private val opintooikeudet = mock<OpintooikeusRepository>()
    private val kayttajat = mock<KayttajaRepository>()
    private val asiakirjat = mock<AsiakirjaRepository>()
    private val asiakirjaMapper = mock<AsiakirjaMapper>()
    private val arkistointi = mock<KoejaksoArkistointiService>()
    private val aloituskeskustelut = mock<KoejaksonAloituskeskusteluService>()
    private val yliopisto = Yliopisto(id = 7L, nimi = YliopistoEnum.TURUN_YLIOPISTO)
    private val erikoistuja = ErikoistuvaLaakari(id = 5L, kayttaja = Kayttaja(id = 6L, user = User(id = "erikoistuja")))
    private val virkailija = Kayttaja(
        id = 2L,
        user = User(id = "virkailija", authorities = mutableSetOf(Authority(OPINTOHALLINNON_VIRKAILIJA))),
        yliopistot = mutableSetOf(yliopisto)
    )
    private val vastuuhenkilo = Kayttaja(id = 3L, user = User(id = "vastuuhenkilo"))
    private val aiempiPaiva: LocalDate = LocalDate.of(2019, 1, 1)
    private val lomake = KoejaksonVastuuhenkilonArvioDTO(id = 1L)
    private val muutokset = KoejaksonVastuuhenkilonArvio(id = 1L)
    private val liiteDto = AsiakirjaDTO(nimi = "todistus.pdf")
    private val liite = Asiakirja(nimi = "todistus.pdf")

    @AfterEach
    fun tyhjennaKirjautuminen() = SecurityContextHolder.clearContext()

    @ParameterizedTest
    @MethodSource("paivamaaratapaukset")
    fun `arvion luonti asettaa erikoistujan ja liitteen paivamaarat kellosta`(aika: KoejaksonPaivamaaratapaus) {
        valmisteleArvio()

        luoPalvelu(aika).create(lomake, 11L, setOf(liiteDto))

        assertThat(muutokset.erikoistuvanKuittausaika).isEqualTo(aika.paiva)
        assertThat(liite.lisattypvm).isEqualTo(aika.paikallinenAika())
        assertThat(liite.koejaksonVastuuhenkilonArvio).isSameAs(muutokset)
        verify(arviot).save(muutokset)
    }

    @ParameterizedTest
    @MethodSource("paivamaaratapaukset")
    fun `uudelleenlahetys paivittaa erikoistujan ja uuden liitteen paivamaarat`(aika: KoejaksonPaivamaaratapaus) {
        val arvio = valmisteleArvio()

        luoPalvelu(aika).update(lomake, "erikoistuja", ERIKOISTUVA, setOf(liiteDto), null)

        assertThat(arvio.erikoistuvanKuittausaika).isEqualTo(aika.paiva)
        assertThat(liite.lisattypvm).isEqualTo(aika.paikallinenAika())
        assertThat(liite.koejaksonVastuuhenkilonArvio).isSameAs(arvio)
    }

    @ParameterizedTest
    @MethodSource("paivamaaratapaukset")
    fun `virkailijan hyvaksynta kayttaa kellon paivaa ja sailyttaa erikoistujan kuittauksen`(aika: KoejaksonPaivamaaratapaus) {
        val arvio = valmisteleArvio()

        luoPalvelu(aika).update(lomake, "virkailija", VIRKAILIJA, null, null)

        assertThat(arvio.virkailijanKuittausaika).isEqualTo(aika.paiva)
        assertThat(arvio.erikoistuvanKuittausaika).isEqualTo(aiempiPaiva)
        assertThat(arvio.virkailijaHyvaksynyt).isTrue()
    }

    @Test
    fun `saman yliopiston kayttaja tarvitsee virkailijan roolin arvion tallentamiseen`() {
        val arvio = valmisteleArvio().apply {
            virkailijaHyvaksynyt = false
            virkailijanKuittausaika = null
        }
        val kayttaja = Kayttaja(user = User(id = "ulkopuolinen"), yliopistot = mutableSetOf(yliopisto))
        whenever(kayttajat.findOneByUserId("ulkopuolinen")).thenReturn(Optional.of(kayttaja))

        assertFailsWith<AccessDeniedException> {
            luoPalvelu(paivamaaratapaukset().first()).update(lomake, "ulkopuolinen", VIRKAILIJA, null, null)
        }

        assertThat(arvio.virkailijaHyvaksynyt).isFalse()
        assertThat(arvio.virkailijanKuittausaika).isNull()
        verify(arviot, never()).save(any<KoejaksonVastuuhenkilonArvio>())
        verifyNoInteractions(arvioMapper, asiakirjat)
    }

    @ParameterizedTest
    @EnumSource(value = KoejaksonKasittelurooli::class, names = ["ERIKOISTUVA", "VASTUUHENKILO"])
    fun `ulkopuolinen ei saa muokata arviota`(rooli: KoejaksonKasittelurooli) {
        valmisteleArvio()

        assertFailsWith<AccessDeniedException> {
            luoPalvelu(paivamaaratapaukset().first()).update(lomake, "ulkopuolinen", rooli, null, null)
        }

        verify(arviot, never()).save(any<KoejaksonVastuuhenkilonArvio>())
        verifyNoInteractions(arvioMapper, asiakirjat)
    }

    @Test
    fun `erikoistuva ei voi lisata liitetta lopullisesti hyvaksyttyyn arvioon`() {
        val arvio = valmisteleArvio().apply {
            virkailijaHyvaksynyt = false
            vastuuhenkiloHyvaksynyt = true
        }

        assertFailsWith<BadRequestAlertException> {
            luoPalvelu(paivamaaratapaukset().first()).update(lomake, "erikoistuja", ERIKOISTUVA, setOf(liiteDto), null)
        }

        assertThat(arvio.asiakirjat).isEmpty()
        verify(arviot, never()).save(any<KoejaksonVastuuhenkilonArvio>())
        verifyNoInteractions(arvioMapper, asiakirjaMapper, asiakirjat)
    }

    @Test
    fun `virkailijan kuittaus ei tee vastuuhenkilon lopullista hyvaksyntaa`() {
        val arvio = valmisteleArvio().apply { virkailijaHyvaksynyt = false }
        whenever(kayttajat.findOneByAuthoritiesYliopistoErikoisalaAndVastuuhenkilonTehtavatyyppi(any(), anyOrNull(), anyOrNull(), any()))
            .thenReturn(virkailija)

        luoPalvelu(paivamaaratapaukset().first()).update(lomake, "virkailija", VIRKAILIJA, null, null)

        assertThat(arvio.virkailijaHyvaksynyt).isTrue()
        assertThat(arvio.vastuuhenkiloHyvaksynyt).isFalse()
        verifyNoInteractions(asiakirjat)
    }

    @ParameterizedTest
    @MethodSource("ratkaisutapaukset")
    fun `vastuuhenkilon ratkaisu ja pdf kayttavat kellon paivaa myos hylattaessa`(tapaus: Ratkaisutapaus) {
        val arvio = valmisteleArvio()
        muutokset.koejaksoHyvaksytty = tapaus.hyvaksytty

        luoPalvelu(tapaus.aika).update(lomake, "vastuuhenkilo", VASTUUHENKILO, null, null)

        assertThat(arvio.vastuuhenkilonKuittausaika).isEqualTo(tapaus.aika.paiva)
        assertThat(arvio.koejaksoHyvaksytty).isEqualTo(tapaus.hyvaksytty)
        assertThat(arvio.virkailijanKuittausaika).isEqualTo(aiempiPaiva)
        val asiakirja = argumentCaptor<Asiakirja>()
        verify(asiakirjat).save(asiakirja.capture())
        assertThat(asiakirja.firstValue.nimi).isEqualTo("koejakson_vastuuhenkilon_arvio_${tapaus.aika.tiedostonPaiva}.pdf")
        assertThat(asiakirja.firstValue.lisattypvm).isEqualTo(tapaus.aika.paikallinenAika())
        verify(arkistointi).archive(arvio, asiakirja.firstValue)
    }

    @ParameterizedTest
    @MethodSource("palautustapaukset")
    fun `palautus tyhjentaa aiemmat kuittauspaivat luomatta pdf tiedostoa`(tapaus: Palautustapaus) {
        val arvio = valmisteleArvio()
        if (tapaus.kasittelija == "virkailija") muutokset.virkailijanKorjausehdotus = "Korjaa tiedot"
        else muutokset.vastuuhenkilonKorjausehdotus = "Korjaa tiedot"

        luoPalvelu(tapaus.aika).update(lomake, tapaus.kasittelija, tapaus.rooli, null, null)

        assertThat(arvio.erikoistuvanKuittausaika).isNull()
        assertThat(arvio.virkailijanKuittausaika).isNull()
        assertThat(arvio.vastuuhenkilonKuittausaika).isNull()
        verifyNoInteractions(asiakirjat)
    }

    private fun valmisteleArvio(): KoejaksonVastuuhenkilonArvio {
        val opintooikeus = Opintooikeus(id = 11L, erikoistuvaLaakari = erikoistuja, yliopisto = yliopisto)
        val arvio = KoejaksonVastuuhenkilonArvio(id = 1L, opintooikeus = opintooikeus,
            erikoistuvanKuittausaika = aiempiPaiva, virkailijanKuittausaika = aiempiPaiva, virkailijaHyvaksynyt = true)
        whenever(opintooikeudet.findById(11L)).thenReturn(Optional.of(opintooikeus))
        whenever(arviot.findById(1L)).thenReturn(Optional.of(arvio))
        whenever(arviot.save(any<KoejaksonVastuuhenkilonArvio>())).thenAnswer { it.arguments[0] }
        whenever(arvioMapper.toEntity(lomake)).thenReturn(muutokset)
        whenever(arvioMapper.toDto(any<KoejaksonVastuuhenkilonArvio>())).thenReturn(lomake)
        whenever(kayttajat.findOneByUserId("virkailija")).thenReturn(Optional.of(virkailija))
        whenever(kayttajat.findById(6L)).thenReturn(Optional.of(erikoistuja.kayttaja!!))
        whenever(kayttajat.findOneByAuthoritiesYliopistoErikoisalaAndVastuuhenkilonTehtavatyyppi(any(), anyOrNull(), anyOrNull(), any()))
            .thenReturn(vastuuhenkilo)
        whenever(asiakirjaMapper.toEntity(liiteDto)).thenReturn(liite)
        whenever(asiakirjat.save(any<Asiakirja>())).thenAnswer { it.arguments[0] }
        whenever(aloituskeskustelut.findByOpintooikeusId(11L)).thenReturn(Optional.of(
            KoejaksonAloituskeskusteluDTO(koejaksonAlkamispaiva = aiempiPaiva, koejaksonPaattymispaiva = aiempiPaiva.plusMonths(6))))
        SecurityContextHolder.getContext().authentication = mock<Saml2Authentication>()
        return arvio
    }

    private fun luoPalvelu(aika: KoejaksonPaivamaaratapaus) = KoejaksonVastuuhenkilonArvioServiceImpl(
        koejaksonVastuuhenkilonArvioRepository = arviot, koejaksonVastuuhenkilonArvioMapper = arvioMapper,
        mailService = mock(), kayttajaRepository = kayttajat, userRepository = mock(), opintooikeusRepository = opintooikeudet,
        tyoskentelyjaksoService = mock(), koejaksonAloituskeskusteluService = aloituskeskustelut,
        koejaksonValiarviointiService = mock(), koejaksonKehittamistoimenpiteetService = mock(), koejaksonLoppukeskusteluService = mock(),
        opintooikeusService = mock(), koulutussopimusRepository = mock(),
        asiakirjaRepository = asiakirjat, arkistointiConfigurationProvider = mock(), koejaksoArkistointiService = arkistointi,
        keskeytysaikaService = mock(), pdfService = mock(), asiakirjaMapper = asiakirjaMapper, applicationProperties = ApplicationProperties(),
        vastuuhenkilonArvioPdfTextValidator = mock(), clock = aika.kello()
    )

    data class Ratkaisutapaus(val aika: KoejaksonPaivamaaratapaus, val hyvaksytty: Boolean)
    data class Palautustapaus(val aika: KoejaksonPaivamaaratapaus, val kasittelija: String, val rooli: KoejaksonKasittelurooli)

    companion object {
        @JvmStatic
        fun paivamaaratapaukset(): List<KoejaksonPaivamaaratapaus> = KoejaksonPaivamaaratapaus.tapaukset()
        @JvmStatic
        fun ratkaisutapaukset(): List<Ratkaisutapaus> = paivamaaratapaukset().flatMap { aika ->
            listOf(false, true).map { Ratkaisutapaus(aika, it) }
        }
        @JvmStatic
        fun palautustapaukset(): List<Palautustapaus> = paivamaaratapaukset().flatMap { aika ->
            listOf(Palautustapaus(aika, "virkailija", VIRKAILIJA), Palautustapaus(aika, "vastuuhenkilo", VASTUUHENKILO))
        }
    }
}
