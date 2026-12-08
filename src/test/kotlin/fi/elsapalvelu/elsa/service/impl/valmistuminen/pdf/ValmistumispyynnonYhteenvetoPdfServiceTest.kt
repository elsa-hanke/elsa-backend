package fi.elsapalvelu.elsa.service.impl.valmistuminen.pdf

import fi.elsapalvelu.elsa.domain.kayttaja.Asiakirja
import fi.elsapalvelu.elsa.domain.kayttaja.Opintooikeus
import fi.elsapalvelu.elsa.domain.valmistuminen.Valmistumispyynto
import fi.elsapalvelu.elsa.service.dto.tyoskentely.TyoskentelyjaksotTilastotDTO
import fi.elsapalvelu.elsa.service.dto.tyoskentely.TyoskentelyjaksotTilastotKoulutustyypitDTO
import fi.elsapalvelu.elsa.service.dto.valmistuminen.ValmistumispyynnonTarkistusDTO
import fi.elsapalvelu.elsa.service.impl.valmistuminen.ValmistumispyynnonAsiakirjanTallennusService
import fi.elsapalvelu.elsa.service.tyoskentely.TyoskentelyjaksoService
import fi.elsapalvelu.elsa.service.valmistuminen.PdfService
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.thymeleaf.context.Context

class ValmistumispyynnonYhteenvetoPdfServiceTest {

    private val pdfService = mock<PdfService>()
    private val asiakirjanTallennusService = mock<ValmistumispyynnonAsiakirjanTallennusService>()
    private val tyoskentelyjaksoService = mock<TyoskentelyjaksoService>()
    private val service = ValmistumispyynnonYhteenvetoPdfService(
        pdfService,
        asiakirjanTallennusService,
        tyoskentelyjaksoService,
        teoriakoulutusService = mock(),
        arviointiasteikkoService = mock(),
        opintosuoritusService = mock(),
        arviointitietoService = mock()
    )

    @ParameterizedTest
    @CsvSource(
        "687.0, 1238.0, 2198.5, 1v 10kk 18pv, 3v 4kk 21pv, 6v 9pv",
        "540.0, 1231.0, 2044.5, 1v 5kk 23pv, 3v 4kk 14pv, 5v 7kk 7pv"
    )
    fun `summary uses the same rounding as the work accrual calculator`(
        yliopistosairaala: Double,
        yliopistosairaalanUlkopuolinen: Double,
        yhteensa: Double,
        odotettuYliopistosairaala: String,
        odotettuYliopistosairaalanUlkopuolinen: String,
        odotettuYhteensa: String
    ) {
        val opintooikeus = Opintooikeus(id = 1L)
        val valmistumispyynto = Valmistumispyynto(opintooikeus = opintooikeus)
        val tilastot = TyoskentelyjaksotTilastotDTO(
            tyoskentelyaikaYhteensa = yhteensa,
            arvioErikoistumiseenHyvaksyttavista = yhteensa,
            arvioPuuttuvastaKoulutuksesta = 0.0,
            koulutustyypit = TyoskentelyjaksotTilastotKoulutustyypitDTO(
                terveyskeskusVaadittuVahintaan = 0.0,
                terveyskeskusMaksimipituus = null,
                terveyskeskusSuoritettu = yhteensa - yliopistosairaala - yliopistosairaalanUlkopuolinen,
                yliopistosairaalaVaadittuVahintaan = 0.0,
                yliopistosairaalaSuoritettu = yliopistosairaala,
                yliopistosairaaloidenUlkopuolinenVaadittuVahintaan = 0.0,
                yliopistosairaaloidenUlkopuolinenMaksimipituus = null,
                yliopistosairaaloidenUlkopuolinenSuoritettu = yliopistosairaalanUlkopuolinen,
                yhteensaVaadittuVahintaan = 0.0,
                yhteensaSuoritettu = yhteensa
            )
        )
        whenever(tyoskentelyjaksoService.getTilastot(opintooikeus)).thenReturn(tilastot)
        whenever(asiakirjanTallennusService.tallenna(eq(valmistumispyynto), any(), any(), any()))
            .thenReturn(Asiakirja())

        service.luo(ValmistumispyynnonTarkistusDTO(), valmistumispyynto)

        val context = argumentCaptor<Context>()
        verify(pdfService).luoPdf(eq("pdf/valmistumisenyhteenveto.html"), context.capture(), any())
        assertThat(context.firstValue.getVariable("yliopistosairaalaSuoritettu")).isEqualTo(odotettuYliopistosairaala)
        assertThat(context.firstValue.getVariable("yliopistosairaaloidenUlkopuolinenSuoritettu"))
            .isEqualTo(odotettuYliopistosairaalanUlkopuolinen)
        assertThat(context.firstValue.getVariable("yhteensaSuoritettu")).isEqualTo(odotettuYhteensa)
    }
}
