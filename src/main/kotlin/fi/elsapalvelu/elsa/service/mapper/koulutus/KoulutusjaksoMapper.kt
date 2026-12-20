package fi.elsapalvelu.elsa.service.mapper.koulutus

import fi.elsapalvelu.elsa.domain.koulutus.Koulutusjakso
import fi.elsapalvelu.elsa.service.dto.koulutus.KoulutusjaksoDTO
import fi.elsapalvelu.elsa.service.RichTextHtmlSanitizer
import org.mapstruct.AfterMapping
import org.mapstruct.Mapper
import org.mapstruct.Mapping
import org.mapstruct.MappingTarget
import org.mapstruct.Mappings
import org.mapstruct.ReportingPolicy

import fi.elsapalvelu.elsa.service.mapper.EntityMapper
import fi.elsapalvelu.elsa.service.mapper.arviointi.ArvioitavaKokonaisuusMapper
import fi.elsapalvelu.elsa.service.mapper.tyoskentely.TyoskentelyjaksoMapper
@Mapper(
    componentModel = "spring", uses = [
        TyoskentelyjaksoMapper::class,
        ArvioitavaKokonaisuusMapper::class,
        KoulutussuunnitelmaMapper::class
    ],
    unmappedTargetPolicy = ReportingPolicy.IGNORE
)
interface KoulutusjaksoMapper :
    EntityMapper<KoulutusjaksoDTO, Koulutusjakso> {

    @Mappings(
        Mapping(source = "tyoskentelyjaksot", target = "tyoskentelyjaksot", qualifiedByName = ["idSet"]),
        Mapping(source = "osaamistavoitteet", target = "osaamistavoitteet", qualifiedByName = ["idSet"]),
        Mapping(target = "koulutussuunnitelma", source = "koulutussuunnitelma", qualifiedByName = ["id"])
    )
    override fun toDto(entity: Koulutusjakso): KoulutusjaksoDTO

    @AfterMapping
    fun sanitizeMuutOsaamistavoitteet(@MappingTarget dto: KoulutusjaksoDTO) {
        dto.muutOsaamistavoitteet = RichTextHtmlSanitizer.sanitize(dto.muutOsaamistavoitteet)
            ?.takeIf(RichTextHtmlSanitizer::hasText)
    }
}
