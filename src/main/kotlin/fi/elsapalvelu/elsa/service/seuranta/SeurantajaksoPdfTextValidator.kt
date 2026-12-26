package fi.elsapalvelu.elsa.service.seuranta

import fi.elsapalvelu.elsa.service.PdfTextFieldValidator
import fi.elsapalvelu.elsa.service.dto.seuranta.SeurantajaksoDTO
import org.springframework.stereotype.Component

@Component
class SeurantajaksoPdfTextValidator(
    private val pdfTextFieldValidator: PdfTextFieldValidator
) {
    fun validateErikoistujanKentat(seurantajakso: SeurantajaksoDTO) {
        validate(
            seurantajakso,
            fields = listOf(
                "yhteiset-merkinnat-keskustelusta-ja-jatkosuunnitelmista" to
                    seurantajakso.seurantakeskustelunYhteisetMerkinnat
            ),
            htmlFields = listOf(
                "oma-arviointi-seurantajaksolta" to seurantajakso.omaArviointi,
                "lisahuomioita" to seurantajakso.lisahuomioita,
                "seuraavan-jakson-tavoitteet" to seurantajakso.seuraavanJaksonTavoitteet
            )
        )
    }

    fun validateKouluttajanKentat(seurantajakso: SeurantajaksoDTO) {
        validate(
            seurantajakso,
            fields = listOf("huolenaiheet" to seurantajakso.huolenaiheet),
            htmlFields = listOf(
                "lahikouluttajan-arviointi-jaksosta" to seurantajakso.kouluttajanArvio,
                "erikoisalan-tyoskentelyvalmiudet" to seurantajakso.erikoisalanTyoskentelyvalmiudet,
                "jatkotoimet-ja-raportointi" to seurantajakso.jatkotoimetJaRaportointi
            )
        )
    }

    fun validateKaikkiKentat(seurantajakso: SeurantajaksoDTO) {
        validateErikoistujanKentat(seurantajakso)
        validateKouluttajanKentat(seurantajakso)
    }

    private fun validate(
        seurantajakso: SeurantajaksoDTO,
        fields: List<Pair<String, String?>>,
        htmlFields: List<Pair<String, String?>> = emptyList()
    ) {
        pdfTextFieldValidator.validate(
            fields = fields,
            htmlFields = htmlFields,
            pdfSource = PDF_SOURCE,
            sourceId = seurantajakso.id,
            sourceDate = seurantajakso.alkamispaiva,
            seurantajaksoId = seurantajakso.id,
            seurantajaksoStartDate = seurantajakso.alkamispaiva
        )
    }

    private companion object {
        const val PDF_SOURCE = "seurantajakso"
    }
}
