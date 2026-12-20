package fi.elsapalvelu.elsa.service.mapper.arviointi

import fi.elsapalvelu.elsa.domain.arviointi.Suoritusarviointi
import fi.elsapalvelu.elsa.service.RichTextHtmlSanitizer
import fi.elsapalvelu.elsa.service.dto.arviointi.SuoritusarviointiDTO
import org.mapstruct.AfterMapping
import org.mapstruct.Mapper
import org.mapstruct.Mapping
import org.mapstruct.MappingTarget
import org.mapstruct.Mappings
import org.mapstruct.ReportingPolicy

import fi.elsapalvelu.elsa.service.mapper.EntityMapper
import fi.elsapalvelu.elsa.service.mapper.kayttaja.AsiakirjaMapper
import fi.elsapalvelu.elsa.service.mapper.kayttaja.ErikoistuvaLaakariMapper
import fi.elsapalvelu.elsa.service.mapper.kayttaja.KayttajaMapper
import fi.elsapalvelu.elsa.service.mapper.tyoskentely.TyoskentelyjaksoMapper
@Mapper(
    componentModel = "spring",
    uses = [
        ErikoistuvaLaakariMapper::class,
        KayttajaMapper::class,
        ArvioitavaKokonaisuusMapper::class,
        TyoskentelyjaksoMapper::class,
        SuoritusarvioinninKommenttiMapper::class,
        ArviointityokaluMapper::class,
        AsiakirjaMapper::class,
        ArviointiasteikkoMapper::class,
        SuoritusarvioinninArvioitavaKokonaisuusMapper::class,
        SuoritusarvioinninArviointityokalunVastausMapper::class
    ],
    unmappedTargetPolicy = ReportingPolicy.IGNORE
)
interface SuoritusarviointiMapper :
    EntityMapper<SuoritusarviointiDTO, Suoritusarviointi> {

    @Mappings(
        Mapping(source = "arvioinninAntaja.id", target = "arvioinninAntajaId"),
        Mapping(source = "tyoskentelyjakso.id", target = "tyoskentelyjaksoId"),
        Mapping(
            source = "tyoskentelyjakso.opintooikeus.erikoistuvaLaakari.kayttaja",
            target = "arvioinninSaaja"
        )
    )
    override fun toDto(entity: Suoritusarviointi): SuoritusarviointiDTO

    @AfterMapping
    fun sanitizeAssessments(@MappingTarget dto: SuoritusarviointiDTO) {
        // Not converted to null: a null value means the assessment step has not been done.
        dto.sanallinenArviointi = RichTextHtmlSanitizer.sanitize(dto.sanallinenArviointi)
        dto.sanallinenItsearviointi = RichTextHtmlSanitizer.sanitize(dto.sanallinenItsearviointi)
    }

    @Mappings(
        Mapping(target = "kommentit", ignore = true),
        Mapping(source = "arvioinninAntajaId", target = "arvioinninAntaja"),
        Mapping(source = "tyoskentelyjaksoId", target = "tyoskentelyjakso")
    )
    override fun toEntity(dto: SuoritusarviointiDTO): Suoritusarviointi

    fun fromId(id: Long?) = id?.let {
        val suoritusarviointi = Suoritusarviointi()
        suoritusarviointi.id = id
        suoritusarviointi
    }
}
