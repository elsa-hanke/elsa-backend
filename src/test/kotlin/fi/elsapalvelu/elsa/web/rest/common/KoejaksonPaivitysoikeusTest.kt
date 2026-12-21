package fi.elsapalvelu.elsa.web.rest.common

import com.fasterxml.jackson.databind.ObjectMapper
import fi.elsapalvelu.elsa.service.dto.kayttaja.UserDTO
import fi.elsapalvelu.elsa.service.dto.koejakso.KoejaksonAloituskeskusteluDTO
import fi.elsapalvelu.elsa.service.dto.koejakso.KoejaksonKoulutussopimusDTO
import fi.elsapalvelu.elsa.service.dto.koejakso.KoejaksonVastuuhenkilonArvioDTO
import fi.elsapalvelu.elsa.service.kayttaja.FileValidationService
import fi.elsapalvelu.elsa.service.kayttaja.OpintooikeusService
import fi.elsapalvelu.elsa.service.kayttaja.UserService
import fi.elsapalvelu.elsa.service.koejakso.KoejaksonAloituskeskusteluService
import fi.elsapalvelu.elsa.service.koejakso.KoejaksonKoulutussopimusService
import fi.elsapalvelu.elsa.service.koejakso.KoejaksonVastuuhenkilonArvioService
import fi.elsapalvelu.elsa.web.rest.erikoistuvalaakari.ErikoistuvaLaakariKoejaksoResource
import fi.elsapalvelu.elsa.web.rest.kouluttaja.KouluttajaKoejaksoResource
import fi.elsapalvelu.elsa.web.rest.vastuuhenkilo.VastuuhenkiloKoejaksoResource
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever
import org.springframework.security.access.AccessDeniedException
import java.util.Optional
import kotlin.test.assertFailsWith

class KoejaksonPaivitysoikeusTest {
    private val kayttajaId = "kayttaja"
    private val kayttajat = mock<UserService>()
    private val opintooikeudet = mock<OpintooikeusService>()
    private val sopimukset = mock<KoejaksonKoulutussopimusService>()
    private val aloituskeskustelut = mock<KoejaksonAloituskeskusteluService>()
    private val arviot = mock<KoejaksonVastuuhenkilonArvioService>()
    private val liitteidenTarkistus = mock<FileValidationService>()
    private val objectMapper = ObjectMapper()
    private val erikoistuvanRajapinta = ErikoistuvaLaakariKoejaksoResource(
        kayttajat, sopimukset, aloituskeskustelut, mock(), mock(), mock(), arviot, mock(),
        mock(), mock(), mock(), mock(), opintooikeudet, liitteidenTarkistus, objectMapper
    )
    private val kouluttajanRajapinta = KouluttajaKoejaksoResource(
        kayttajat, sopimukset, aloituskeskustelut, mock(), mock(), mock(), mock(), KoejaksoResourceSupport()
    )
    private val vastuuhenkilonRajapinta = VastuuhenkiloKoejaksoResource(
        kayttajat, sopimukset, aloituskeskustelut, mock(), mock(), mock(), mock(), arviot, mock()
    )

    @BeforeEach
    fun asetaKayttaja() {
        whenever(kayttajat.getAuthenticatedUser(null)).thenReturn(UserDTO(id = kayttajaId))
        whenever(opintooikeudet.findOneIdByKaytossaAndErikoistuvaLaakariKayttajaUserId(kayttajaId)).thenReturn(10L)
    }

    @Test
    fun `erikoistuva voi muokata vain aktiivisen opintooikeuden sopimusta`() {
        whenever(sopimukset.findByOpintooikeusId(10L)).thenReturn(Optional.of(KoejaksonKoulutussopimusDTO(id = 1L)))

        assertFailsWith<AccessDeniedException> {
            erikoistuvanRajapinta.updateKoulutussopimus(KoejaksonKoulutussopimusDTO(id = 2L), null)
        }

        verify(sopimukset).findByOpintooikeusId(10L)
        verifyNoMoreInteractions(sopimukset)
    }

    @Test
    fun `erikoistuva voi muokata vain aktiivisen opintooikeuden aloituskeskustelua`() {
        whenever(aloituskeskustelut.findByOpintooikeusId(10L)).thenReturn(Optional.of(KoejaksonAloituskeskusteluDTO(id = 1L)))

        assertFailsWith<AccessDeniedException> {
            erikoistuvanRajapinta.updateAloituskeskustelu(KoejaksonAloituskeskusteluDTO(id = 2L), null)
        }

        verify(aloituskeskustelut).findByOpintooikeusId(10L)
        verifyNoMoreInteractions(aloituskeskustelut)
    }

    @Test
    fun `erikoistuvan arvion tunniste tarkistetaan ennen liitteiden kasittelya`() {
        whenever(arviot.findByOpintooikeusId(10L)).thenReturn(Optional.of(KoejaksonVastuuhenkilonArvioDTO(id = 1L)))

        val lomake = objectMapper.writeValueAsString(KoejaksonVastuuhenkilonArvioDTO(id = 2L))
        assertFailsWith<AccessDeniedException> {
            erikoistuvanRajapinta.updateVastuuhenkilonArvio(lomake, listOf(mock()), null, null)
        }

        verify(arviot).findByOpintooikeusId(10L)
        verifyNoMoreInteractions(arviot)
        verifyNoInteractions(liitteidenTarkistus)
    }

    @Test
    fun `kouluttaja voi muokata vain hanelle osoitettua sopimusta`() {
        whenever(sopimukset.findOneByIdAndKouluttajaKayttajaUserId(2L, kayttajaId)).thenReturn(Optional.empty())

        assertFailsWith<AccessDeniedException> {
            kouluttajanRajapinta.updateKoulutussopimus(KoejaksonKoulutussopimusDTO(id = 2L), null)
        }

        verify(sopimukset).findOneByIdAndKouluttajaKayttajaUserId(2L, kayttajaId)
        verifyNoMoreInteractions(sopimukset)
    }

    @Test
    fun `vastuuhenkilo voi muokata vain hanelle osoitettua sopimusta`() {
        whenever(sopimukset.findOneByIdAndVastuuhenkiloKayttajaUserId(2L, kayttajaId)).thenReturn(Optional.empty())

        assertFailsWith<AccessDeniedException> {
            vastuuhenkilonRajapinta.updateKoulutussopimus(KoejaksonKoulutussopimusDTO(id = 2L), null)
        }

        verify(sopimukset).findOneByIdAndVastuuhenkiloKayttajaUserId(2L, kayttajaId)
        verifyNoMoreInteractions(sopimukset)
    }
}
