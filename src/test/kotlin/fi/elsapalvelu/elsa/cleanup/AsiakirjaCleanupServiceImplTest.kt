package fi.elsapalvelu.elsa.cleanup

import org.junit.jupiter.api.Test

class AsiakirjaCleanupServiceImplTest {
    @Test
    fun cleanAsiakirjaContents() {
    }

    @Test
    fun cleanAsiakirjaContent() {

        val asiakirja = fi.elsapalvelu.elsa.domain.kayttaja.Asiakirja(
            id = 1L,
            nimi = "Test Document",
            asiakirjaData = fi.elsapalvelu.elsa.domain.kayttaja.AsiakirjaData(
                id = 1L,
                data = "Test Data".toByteArray()
            )
        )




    }

}
