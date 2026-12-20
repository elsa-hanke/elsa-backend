package fi.elsapalvelu.elsa.service.mapper.seuranta

import fi.elsapalvelu.elsa.domain.seuranta.Seurantajakso
import fi.elsapalvelu.elsa.service.RichTextHtmlSanitizer
import fi.elsapalvelu.elsa.service.dto.seuranta.SeurantajaksoDTO
import org.mapstruct.AfterMapping
import org.mapstruct.Mapper
import org.mapstruct.Mapping
import org.mapstruct.MappingTarget
import org.mapstruct.Mappings
import org.mapstruct.ReportingPolicy

import fi.elsapalvelu.elsa.service.mapper.EntityMapper
import fi.elsapalvelu.elsa.service.mapper.kayttaja.KayttajaMapper
import fi.elsapalvelu.elsa.service.mapper.koulutus.KoulutusjaksoMapper

@Mapper(
    componentModel = "spring",
    uses = [KayttajaMapper::class, KoulutusjaksoMapper::class],
    unmappedTargetPolicy = ReportingPolicy.IGNORE
)
interface SeurantajaksoMapper :
    EntityMapper<SeurantajaksoDTO, Seurantajakso> {

    @Mappings(
        Mapping(
            source = "opintooikeus.erikoistuvaLaakari.kayttaja.nimi",
            target = "erikoistuvanNimi"
        ),
        Mapping(source = "opintooikeus.erikoisala.nimi", target = "erikoistuvanErikoisalaNimi"),
        Mapping(source = "opintooikeus.opiskelijatunnus", target = "erikoistuvanOpiskelijatunnus"),
        Mapping(source = "opintooikeus.yliopisto.nimi", target = "erikoistuvanYliopistoNimi"),
        Mapping(source = "opintooikeus.id", target = "opintooikeusId")
    )
    override fun toDto(entity: Seurantajakso): SeurantajaksoDTO

    @AfterMapping
    fun sanitizeRichText(@MappingTarget dto: SeurantajaksoDTO) {
        // Optional fields hide blank HTML; null in the required ones still means the step has not been done.
        dto.omaArviointi = RichTextHtmlSanitizer.sanitize(dto.omaArviointi)
        dto.lisahuomioita = RichTextHtmlSanitizer.sanitize(dto.lisahuomioita)
            ?.takeIf(RichTextHtmlSanitizer::hasText)
        dto.seuraavanJaksonTavoitteet = RichTextHtmlSanitizer.sanitize(dto.seuraavanJaksonTavoitteet)
            ?.takeIf(RichTextHtmlSanitizer::hasText)
        dto.kouluttajanArvio = RichTextHtmlSanitizer.sanitize(dto.kouluttajanArvio)
        dto.erikoisalanTyoskentelyvalmiudet = RichTextHtmlSanitizer.sanitize(dto.erikoisalanTyoskentelyvalmiudet)
            ?.takeIf(RichTextHtmlSanitizer::hasText)
        dto.jatkotoimetJaRaportointi = RichTextHtmlSanitizer.sanitize(dto.jatkotoimetJaRaportointi)
            ?.takeIf(RichTextHtmlSanitizer::hasText)
    }

    // The service assigns sanitized rich text after checking the caller's role.
    @Mapping(target = "omaArviointi", ignore = true)
    @Mapping(target = "lisahuomioita", ignore = true)
    @Mapping(target = "seuraavanJaksonTavoitteet", ignore = true)
    @Mapping(target = "kouluttajanArvio", ignore = true)
    @Mapping(target = "erikoisalanTyoskentelyvalmiudet", ignore = true)
    @Mapping(target = "jatkotoimetJaRaportointi", ignore = true)
    override fun toEntity(dto: SeurantajaksoDTO): Seurantajakso

    fun fromId(id: Long?) = id?.let {
        val seurantajakso = Seurantajakso()
        seurantajakso.id = id
        seurantajakso
    }
}
