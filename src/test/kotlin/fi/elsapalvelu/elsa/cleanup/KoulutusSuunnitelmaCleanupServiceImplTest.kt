package fi.elsapalvelu.elsa.cleanup

<<<<<<< HEAD
=======
import fi.elsapalvelu.elsa.domain.kayttaja.Asiakirja
>>>>>>> ff512ba0c9dcd582ed25b0693dbc2c1b7dba8028
import fi.elsapalvelu.elsa.domain.koulutus.Koulutussuunnitelma
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock
<<<<<<< HEAD
=======
import org.mockito.kotlin.verify
>>>>>>> ff512ba0c9dcd582ed25b0693dbc2c1b7dba8028
import org.mockito.kotlin.verifyNoInteractions

class KoulutusSuunnitelmaCleanupServiceImplTest {

    private val asiakirjaCleanupService = mock<AsiakirjaCleanupService>()
    private val koulutusSuunnitelmaCleanupService: KoulutusSuunnitelmaCleanupService = KoulutusSuunnitelmaCleanupServiceImpl(
        asiakirjaCleanupService = asiakirjaCleanupService
    )

    @Test
    fun clearKoulutusSuunnitelma() {

        val koulutussuunnitelma = mockKoulutusSuunnitelma()
<<<<<<< HEAD
=======
        koulutussuunnitelma.koulutussuunnitelmaAsiakirja = null
        koulutussuunnitelma.motivaatiokirjeAsiakirja = null
>>>>>>> ff512ba0c9dcd582ed25b0693dbc2c1b7dba8028
        koulutusSuunnitelmaCleanupService.clearKoulutusSuunnitelma(koulutussuunnitelma)

        assertThat(koulutussuunnitelma.elamankentta).isEqualTo("")
        assertThat(koulutussuunnitelma.motivaatiokirje).isEqualTo("")
        assertThat(koulutussuunnitelma.opiskeluJaTyohistoria).isEqualTo("")
        assertThat(koulutussuunnitelma.osaamisenKartuttaminen).isEqualTo("")
        assertThat(koulutussuunnitelma.tulevaisuudenVisiointi).isEqualTo("")
        assertThat(koulutussuunnitelma.vahvuudet).isEqualTo("")
        verifyNoInteractions(asiakirjaCleanupService)
    }

<<<<<<< HEAD
=======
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

>>>>>>> ff512ba0c9dcd582ed25b0693dbc2c1b7dba8028
    private fun mockKoulutusSuunnitelma(): Koulutussuunnitelma {
        return Koulutussuunnitelma(
            id = 1L,
            elamankentta = "test-elamankentta",
            motivaatiokirje = "test-motivaatiokirje",
            opiskeluJaTyohistoria = "test-opiskeluJaTyohistoria",
            osaamisenKartuttaminen = "test-osaamisenKartuttaminen",
            tulevaisuudenVisiointi = "test-tulevaisuudenVisiointi",
<<<<<<< HEAD
            vahvuudet = "test-vahvuudet"
=======
            vahvuudet = "test-vahvuudet",
            koulutussuunnitelmaAsiakirja = Asiakirja(),
            motivaatiokirjeAsiakirja = Asiakirja(),
>>>>>>> ff512ba0c9dcd582ed25b0693dbc2c1b7dba8028
        )
    }

}
