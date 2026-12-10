package fi.elsapalvelu.elsa.cleanup

import fi.elsapalvelu.elsa.domain.kayttaja.Asiakirja
import fi.elsapalvelu.elsa.domain.koulutus.Koulutussuunnitelma
import fi.elsapalvelu.elsa.repository.koulutus.KoulutussuunnitelmaRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions

class KoulutusSuunnitelmaCleanupServiceImplTest {

    private val asiakirjaCleanupService = mock<AsiakirjaCleanupService>()
    private val koulutussuunnitelmaRepository = mock<KoulutussuunnitelmaRepository>()
    private val koulutusSuunnitelmaCleanupService: KoulutusSuunnitelmaCleanupService = KoulutusSuunnitelmaCleanupServiceImpl(
        asiakirjaCleanupService = asiakirjaCleanupService,
        koulutussuunnitelmaRepository = koulutussuunnitelmaRepository
    )

    @Test
    fun clearKoulutusSuunnitelma() {

        val koulutussuunnitelma = mockKoulutusSuunnitelma()
        koulutussuunnitelma.koulutussuunnitelmaAsiakirja = null
        koulutussuunnitelma.motivaatiokirjeAsiakirja = null
        koulutusSuunnitelmaCleanupService.clearKoulutusSuunnitelma(koulutussuunnitelma)

        assertThat(koulutussuunnitelma.elamankentta).isEqualTo("")
        assertThat(koulutussuunnitelma.motivaatiokirje).isEqualTo("")
        assertThat(koulutussuunnitelma.opiskeluJaTyohistoria).isEqualTo("")
        assertThat(koulutussuunnitelma.osaamisenKartuttaminen).isEqualTo("")
        assertThat(koulutussuunnitelma.tulevaisuudenVisiointi).isEqualTo("")
        assertThat(koulutussuunnitelma.vahvuudet).isEqualTo("")
        verifyNoInteractions(asiakirjaCleanupService)
    }

    @Test
    fun clearKoulutusSuunnitelmaWithAsiakirja() {
        val koulutussuunnitelma = mockKoulutusSuunnitelma()
        koulutusSuunnitelmaCleanupService.clearKoulutusSuunnitelma(koulutussuunnitelma)

        assertThat(koulutussuunnitelma.elamankentta).isEqualTo("")
        assertThat(koulutussuunnitelma.motivaatiokirje).isEqualTo("")
        assertThat(koulutussuunnitelma.opiskeluJaTyohistoria).isEqualTo("")
        assertThat(koulutussuunnitelma.osaamisenKartuttaminen).isEqualTo("")
        assertThat(koulutussuunnitelma.tulevaisuudenVisiointi).isEqualTo("")
        assertThat(koulutussuunnitelma.vahvuudet).isEqualTo("")
        verify(asiakirjaCleanupService).cleanAsiakirjaContent(koulutussuunnitelma.koulutussuunnitelmaAsiakirja)
        verify(asiakirjaCleanupService).cleanAsiakirjaContent(koulutussuunnitelma.motivaatiokirjeAsiakirja)
    }

    private fun mockKoulutusSuunnitelma(): Koulutussuunnitelma {
        return Koulutussuunnitelma(
            id = 1L,
            elamankentta = "test-elamankentta",
            motivaatiokirje = "test-motivaatiokirje",
            opiskeluJaTyohistoria = "test-opiskeluJaTyohistoria",
            osaamisenKartuttaminen = "test-osaamisenKartuttaminen",
            tulevaisuudenVisiointi = "test-tulevaisuudenVisiointi",
            vahvuudet = "test-vahvuudet",
            koulutussuunnitelmaAsiakirja = Asiakirja(),
            motivaatiokirjeAsiakirja = Asiakirja(),
        )
    }

}
