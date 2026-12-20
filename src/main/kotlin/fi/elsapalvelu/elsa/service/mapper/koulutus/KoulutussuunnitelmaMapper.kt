package fi.elsapalvelu.elsa.service.mapper.koulutus

import fi.elsapalvelu.elsa.domain.koulutus.Koulutussuunnitelma
import fi.elsapalvelu.elsa.service.RichTextHtmlSanitizer
import fi.elsapalvelu.elsa.service.dto.koulutus.KoulutussuunnitelmaDTO
import org.mapstruct.*

import fi.elsapalvelu.elsa.service.mapper.EntityMapper
import fi.elsapalvelu.elsa.service.mapper.kayttaja.AsiakirjaMapper
import fi.elsapalvelu.elsa.service.mapper.kayttaja.OpintooikeusMapper
@Mapper(
    componentModel = "spring",
    uses = [
        OpintooikeusMapper::class,
        AsiakirjaMapper::class
    ],
    unmappedTargetPolicy = ReportingPolicy.IGNORE
)
interface KoulutussuunnitelmaMapper :
    EntityMapper<KoulutussuunnitelmaDTO, Koulutussuunnitelma> {

    @Mappings(
        Mapping(
            source = "koulutussuunnitelmaAsiakirja",
            target = "koulutussuunnitelmaAsiakirja"
        ),
        Mapping(source = "motivaatiokirjeAsiakirja", target = "motivaatiokirjeAsiakirja")
    )
    override fun toDto(entity: Koulutussuunnitelma): KoulutussuunnitelmaDTO

    @AfterMapping
    fun sanitizeRichTextFields(@MappingTarget dto: KoulutussuunnitelmaDTO) {
        dto.opiskeluJaTyohistoria = RichTextHtmlSanitizer.sanitize(dto.opiskeluJaTyohistoria)
            ?.takeIf(RichTextHtmlSanitizer::hasText)
        dto.vahvuudet = RichTextHtmlSanitizer.sanitize(dto.vahvuudet)
            ?.takeIf(RichTextHtmlSanitizer::hasText)
        dto.tulevaisuudenVisiointi = RichTextHtmlSanitizer.sanitize(dto.tulevaisuudenVisiointi)
            ?.takeIf(RichTextHtmlSanitizer::hasText)
        dto.osaamisenKartuttaminen = RichTextHtmlSanitizer.sanitize(dto.osaamisenKartuttaminen)
            ?.takeIf(RichTextHtmlSanitizer::hasText)
        dto.elamankentta = RichTextHtmlSanitizer.sanitize(dto.elamankentta)
            ?.takeIf(RichTextHtmlSanitizer::hasText)
        dto.motivaatiokirje = RichTextHtmlSanitizer.sanitize(dto.motivaatiokirje)
            ?.takeIf(RichTextHtmlSanitizer::hasText)
    }

    @Mappings(
        Mapping(target = "koulutusjaksot", ignore = true)
    )
    override fun toEntity(dto: KoulutussuunnitelmaDTO): Koulutussuunnitelma

    @Named("id")
    @BeanMapping(ignoreByDefault = true)
    @Mappings(
        Mapping(target = "id", source = "id")
    )
    fun toDtoId(koulutussuunnitelma: Koulutussuunnitelma): KoulutussuunnitelmaDTO
}
