package fi.elsapalvelu.elsa.service.mapper.suoritteet

import fi.elsapalvelu.elsa.domain.suoritteet.Suoritemerkinta
import fi.elsapalvelu.elsa.service.RichTextHtmlSanitizer
import fi.elsapalvelu.elsa.service.dto.suoritteet.SuoritemerkintaDTO
import org.mapstruct.AfterMapping
import org.mapstruct.Mapper
import org.mapstruct.Mapping
import org.mapstruct.MappingTarget
import org.mapstruct.Mappings
import org.mapstruct.ReportingPolicy

import fi.elsapalvelu.elsa.service.mapper.EntityMapper
import fi.elsapalvelu.elsa.service.mapper.arviointi.ArviointiasteikkoMapper
import fi.elsapalvelu.elsa.service.mapper.tyoskentely.TyoskentelyjaksoMapper
@Mapper(
    componentModel = "spring",
    uses = [
        SuoriteMapper::class,
        TyoskentelyjaksoMapper::class,
        ArviointiasteikkoMapper::class
    ],
    unmappedTargetPolicy = ReportingPolicy.IGNORE
)
interface SuoritemerkintaMapper :
    EntityMapper<SuoritemerkintaDTO, Suoritemerkinta> {

    @Mappings(
        Mapping(source = "suorite.id", target = "suoriteId"),
        Mapping(source = "tyoskentelyjakso.id", target = "tyoskentelyjaksoId")
    )
    override fun toDto(entity: Suoritemerkinta): SuoritemerkintaDTO

    @AfterMapping
    fun sanitizeLisatiedot(@MappingTarget dto: SuoritemerkintaDTO) {
        dto.lisatiedot = RichTextHtmlSanitizer.sanitize(dto.lisatiedot)
            ?.takeIf(RichTextHtmlSanitizer::hasText)
    }

    @Mappings(
        Mapping(source = "suoriteId", target = "suorite"),
        Mapping(source = "tyoskentelyjaksoId", target = "tyoskentelyjakso")
    )
    override fun toEntity(dto: SuoritemerkintaDTO): Suoritemerkinta

    fun fromId(id: Long?) = id?.let {
        val suoritemerkinta = Suoritemerkinta()
        suoritemerkinta.id = id
        suoritemerkinta
    }
}
