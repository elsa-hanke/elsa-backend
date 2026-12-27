package fi.elsapalvelu.elsa.service.impl.kayttaja

import fi.elsapalvelu.elsa.domain.kayttaja.Authority
import fi.elsapalvelu.elsa.domain.kayttaja.ErikoistuvaLaakari
import fi.elsapalvelu.elsa.domain.kayttaja.Kayttaja
import fi.elsapalvelu.elsa.domain.kayttaja.Kouluttajavaltuutus
import fi.elsapalvelu.elsa.domain.kayttaja.Opintooikeus
import fi.elsapalvelu.elsa.domain.kayttaja.User
import fi.elsapalvelu.elsa.repository.kayttaja.ErikoistuvaLaakariRepository
import fi.elsapalvelu.elsa.repository.kayttaja.KayttajaRepository
import fi.elsapalvelu.elsa.repository.kayttaja.KouluttajavaltuutusRepository
import fi.elsapalvelu.elsa.security.ERIKOISTUVA_LAAKARI
import fi.elsapalvelu.elsa.service.dto.kayttaja.KayttajaDTO
import fi.elsapalvelu.elsa.service.dto.kayttaja.KouluttajavaltuutusDTO
import fi.elsapalvelu.elsa.service.kayttaja.MailService
import fi.elsapalvelu.elsa.service.mapper.kayttaja.KouluttajavaltuutusMapper
import fi.elsapalvelu.elsa.web.rest.errors.BadRequestAlertException
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.springframework.security.access.AccessDeniedException
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Optional

@ExtendWith(MockitoExtension::class)
class KouluttajavaltuutusServiceImplTest {

    @Mock
    private lateinit var kouluttajavaltuutusRepository: KouluttajavaltuutusRepository

    @Mock
    private lateinit var kouluttajavaltuutusMapper: KouluttajavaltuutusMapper

    @Mock
    private lateinit var erikoistuvaLaakariRepository: ErikoistuvaLaakariRepository

    @Mock
    private lateinit var kayttajaRepository: KayttajaRepository

    @Mock
    private lateinit var mailService: MailService

    private val fixedInstant = Instant.parse("2026-01-15T10:00:00Z")
    private val fixedClock = Clock.fixed(fixedInstant, ZoneOffset.UTC)

    private fun palvelu() = KouluttajavaltuutusServiceImpl(
        kouluttajavaltuutusRepository, kouluttajavaltuutusMapper, erikoistuvaLaakariRepository,
        kayttajaRepository, mailService, fixedClock
    )

    private fun erikoistuvaWithOpintooikeus(opintooikeusId: Long): ErikoistuvaLaakari {
        val opintooikeus = Opintooikeus(id = opintooikeusId, kaytossa = true)
        return ErikoistuvaLaakari(
            kayttaja = Kayttaja(),
            aktiivinenOpintooikeus = opintooikeusId,
            opintooikeudet = mutableSetOf(opintooikeus)
        )
    }

    @Test
    fun `adding authorization does nothing when authorized user does not exist`() {
        whenever(kayttajaRepository.findById(123L)).thenReturn(Optional.empty())

        palvelu().lisaaValtuutus("erikoistuva-user", 123L)

        verify(kouluttajavaltuutusRepository, never()).save(any())
        verifyNoInteractions(kouluttajavaltuutusMapper, erikoistuvaLaakariRepository, mailService)
    }

    @Test
    fun `creating authorization for user without kouluttaja or vastuuhenkilo role is rejected`() {
        val dto = KouluttajavaltuutusDTO(
            paattymispaiva = LocalDate.of(2026, 6, 30),
            valtuutettu = KayttajaDTO(id = 7L)
        )
        whenever(kouluttajavaltuutusMapper.toEntity(dto)).thenReturn(Kouluttajavaltuutus())
        whenever(erikoistuvaLaakariRepository.findOneByKayttajaUserId("user-1"))
            .thenReturn(erikoistuvaWithOpintooikeus(1L))
        whenever(kayttajaRepository.findById(7L)).thenReturn(
            Optional.of(
                Kayttaja(
                    id = 7L,
                    user = User(id = "erikoistuva-2", authorities = mutableSetOf(Authority(name = ERIKOISTUVA_LAAKARI)))
                )
            )
        )

        assertThatThrownBy { palvelu().save("user-1", dto, true) }
            .isInstanceOf(BadRequestAlertException::class.java)
            .extracting("errorKey").isEqualTo("dataillegal.valtuutettu-ei-ole-kouluttaja")

        verifyNoInteractions(kouluttajavaltuutusRepository, mailService)
    }

    @Test
    fun `creating authorization for nonexistent user is rejected`() {
        val dto = KouluttajavaltuutusDTO(
            paattymispaiva = LocalDate.of(2026, 6, 30),
            valtuutettu = KayttajaDTO(id = 404L)
        )
        whenever(kouluttajavaltuutusMapper.toEntity(dto)).thenReturn(Kouluttajavaltuutus())
        whenever(erikoistuvaLaakariRepository.findOneByKayttajaUserId("user-1"))
            .thenReturn(erikoistuvaWithOpintooikeus(1L))
        whenever(kayttajaRepository.findById(404L)).thenReturn(Optional.empty())

        assertThatThrownBy { palvelu().save("user-1", dto, true) }
            .isInstanceOf(BadRequestAlertException::class.java)

        verifyNoInteractions(kouluttajavaltuutusRepository, mailService)
    }

    @Test
    fun `updating another users authorization throws AccessDeniedException without modifying entity`() {
        val originalEndDate = LocalDate.of(2026, 3, 1)
        val originalModified = Instant.parse("2025-12-01T08:00:00Z")
        val newEndDate = LocalDate.of(2026, 12, 31)
        val dto = KouluttajavaltuutusDTO(id = 42L, paattymispaiva = newEndDate)
        val existing = Kouluttajavaltuutus(
            id = 42L,
            alkamispaiva = LocalDate.of(2025, 9, 1),
            paattymispaiva = originalEndDate,
            valtuutuksenLuontiaika = originalModified,
            valtuutuksenMuokkausaika = originalModified,
            valtuuttajaOpintooikeus = Opintooikeus(id = 2L)
        )

        whenever(kouluttajavaltuutusMapper.toEntity(dto)).thenReturn(Kouluttajavaltuutus(id = 42L, paattymispaiva = newEndDate))
        whenever(erikoistuvaLaakariRepository.findOneByKayttajaUserId("attacker-user"))
            .thenReturn(erikoistuvaWithOpintooikeus(1L))
        whenever(kouluttajavaltuutusRepository.findById(42L)).thenReturn(Optional.of(existing))

        assertThatThrownBy { palvelu().save("attacker-user", dto) }
            .isInstanceOf(AccessDeniedException::class.java)

        assertThat(existing.paattymispaiva).isEqualTo(originalEndDate)
        assertThat(existing.valtuutuksenMuokkausaika).isEqualTo(originalModified)
        verify(kouluttajavaltuutusRepository, never()).save(any())
        verify(kouluttajavaltuutusMapper, never()).toDto(any<Kouluttajavaltuutus>())
        verifyNoInteractions(mailService)
    }

    @Test
    fun `updating nonexistent authorization throws AccessDeniedException`() {
        val dto = KouluttajavaltuutusDTO(id = 99L, paattymispaiva = LocalDate.of(2026, 12, 31))

        whenever(kouluttajavaltuutusMapper.toEntity(dto)).thenReturn(Kouluttajavaltuutus(id = 99L, paattymispaiva = dto.paattymispaiva))
        whenever(erikoistuvaLaakariRepository.findOneByKayttajaUserId("user-1"))
            .thenReturn(erikoistuvaWithOpintooikeus(1L))
        whenever(kouluttajavaltuutusRepository.findById(99L)).thenReturn(Optional.empty())

        assertThatThrownBy { palvelu().save("user-1", dto) }
            .isInstanceOf(AccessDeniedException::class.java)

        verify(kouluttajavaltuutusRepository, never()).save(any())
        verify(kouluttajavaltuutusMapper, never()).toDto(any<Kouluttajavaltuutus>())
        verifyNoInteractions(mailService)
    }

    @Test
    fun `updating authorization without active opintooikeus throws AccessDeniedException`() {
        val dto = KouluttajavaltuutusDTO(id = 42L, paattymispaiva = LocalDate.of(2026, 12, 31))

        whenever(kouluttajavaltuutusMapper.toEntity(dto)).thenReturn(Kouluttajavaltuutus(id = 42L, paattymispaiva = dto.paattymispaiva))
        whenever(erikoistuvaLaakariRepository.findOneByKayttajaUserId("user-without-oo")).thenReturn(null)

        assertThatThrownBy { palvelu().save("user-without-oo", dto) }
            .isInstanceOf(AccessDeniedException::class.java)

        verifyNoInteractions(kouluttajavaltuutusRepository, mailService)
        verify(kouluttajavaltuutusMapper, never()).toDto(any<Kouluttajavaltuutus>())
    }

    @Test
    fun `updating own authorization persists new end date and returns dto`() {
        val newEndDate = LocalDate.of(2026, 6, 30)
        val dto = KouluttajavaltuutusDTO(id = 42L, paattymispaiva = newEndDate)
        val expectedDto = KouluttajavaltuutusDTO(id = 42L, paattymispaiva = newEndDate)
        val existing = Kouluttajavaltuutus(
            id = 42L,
            alkamispaiva = LocalDate.of(2025, 9, 1),
            paattymispaiva = LocalDate.of(2026, 3, 1),
            valtuutuksenLuontiaika = Instant.parse("2025-12-01T08:00:00Z"),
            valtuutuksenMuokkausaika = Instant.parse("2025-12-01T08:00:00Z"),
            valtuuttajaOpintooikeus = Opintooikeus(id = 1L)
        )

        whenever(kouluttajavaltuutusMapper.toEntity(dto)).thenReturn(Kouluttajavaltuutus(id = 42L, paattymispaiva = newEndDate))
        whenever(erikoistuvaLaakariRepository.findOneByKayttajaUserId("owner-user"))
            .thenReturn(erikoistuvaWithOpintooikeus(1L))
        whenever(kouluttajavaltuutusRepository.findById(42L)).thenReturn(Optional.of(existing))
        whenever(kouluttajavaltuutusRepository.save(existing)).thenReturn(existing)
        whenever(kouluttajavaltuutusMapper.toDto(existing)).thenReturn(expectedDto)

        val result = palvelu().save("owner-user", dto)

        assertThat(result).isEqualTo(expectedDto)
        assertThat(existing.paattymispaiva).isEqualTo(newEndDate)
        assertThat(existing.valtuutuksenMuokkausaika).isEqualTo(fixedInstant)
        verify(kouluttajavaltuutusRepository).save(existing)
        verifyNoInteractions(mailService)
    }
}
