package fi.elsapalvelu.elsa.service.mapper.valmistuminen

import fi.elsapalvelu.elsa.domain.valmistuminen.Valmistumispyynto
import fi.elsapalvelu.elsa.service.RichTextHtmlSanitizer
import fi.elsapalvelu.elsa.service.dto.valmistuminen.ValmistumispyyntoDTO
import org.mapstruct.AfterMapping
import org.mapstruct.Mapper
import org.mapstruct.Mapping
import org.mapstruct.MappingTarget
import org.mapstruct.Mappings
import org.mapstruct.ReportingPolicy

import fi.elsapalvelu.elsa.service.mapper.EntityMapper
import fi.elsapalvelu.elsa.service.mapper.kayttaja.ErikoistuvaLaakariMapper
import fi.elsapalvelu.elsa.service.mapper.kayttaja.KayttajaMapper
import fi.elsapalvelu.elsa.service.mapper.kayttaja.OpintooikeusMapper
import fi.elsapalvelu.elsa.service.mapper.kayttaja.UserMapper
@Mapper(
    componentModel = "spring",
    uses = [
        OpintooikeusMapper::class,
        ErikoistuvaLaakariMapper::class,
        KayttajaMapper::class,
        UserMapper::class
    ], unmappedTargetPolicy = ReportingPolicy.IGNORE
)
interface ValmistumispyyntoMapper : EntityMapper<ValmistumispyyntoDTO, Valmistumispyynto> {

    @Mappings(
        Mapping(source = "opintooikeus.erikoistuvaLaakari.kayttaja.nimi", target = "erikoistujanNimi"),
        Mapping(source = "opintooikeus.erikoistuvaLaakari.kayttaja.user.avatar", target = "erikoistujanAvatar"),
        Mapping(source = "opintooikeus.opiskelijatunnus", target = "erikoistujanOpiskelijatunnus"),
        Mapping(source = "opintooikeus.erikoistuvaLaakari.syntymaaika", target = "erikoistujanSyntymaaika"),
        Mapping(source = "opintooikeus.yliopisto.nimi", target = "erikoistujanYliopisto"),
        Mapping(source = "opintooikeus.erikoisala.nimi", target = "erikoistujanErikoisala"),
        Mapping(
            source = "opintooikeus.erikoistuvaLaakari.laillistamispaiva",
            target = "erikoistujanLaillistamispaiva"
        ),
        Mapping(
            source = "opintooikeus.erikoistuvaLaakari.laillistamistodistus.data",
            target = "erikoistujanLaillistamistodistus"
        ),
        Mapping(
            source = "opintooikeus.erikoistuvaLaakari.laillistamispaivanLiitetiedostonNimi",
            target = "erikoistujanLaillistamistodistusNimi"
        ),
        Mapping(
            source = "opintooikeus.erikoistuvaLaakari.laillistamispaivanLiitetiedostonTyyppi",
            target = "erikoistujanLaillistamistodistusTyyppi"
        ),
        Mapping(source = "opintooikeus.asetus.nimi", target = "erikoistujanAsetus"),
        Mapping(source = "opintooikeus.id", target = "opintooikeusId"),
        Mapping(source = "opintooikeus.opintooikeudenMyontamispaiva", target = "opintooikeudenMyontamispaiva"),
        Mapping(target = "vastuuhenkiloOsaamisenArvioijaNimi", source = "vastuuhenkiloOsaamisenArvioija.nimi"),
        Mapping(target = "vastuuhenkiloOsaamisenArvioijaNimike", source = "vastuuhenkiloOsaamisenArvioija.nimike"),
        Mapping(target = "virkailijaNimi", source = "virkailija.nimi"),
        Mapping(target = "vastuuhenkiloHyvaksyjaNimi", source = "vastuuhenkiloHyvaksyja.nimi"),
        Mapping(target = "vastuuhenkiloHyvaksyjaNimike", source = "vastuuhenkiloHyvaksyja.nimike"),
        Mapping(target = "yhteenvetoAsiakirjaId", source = "yhteenvetoAsiakirja.id"),
        Mapping(target = "liitteetAsiakirjaId", source = "liitteetAsiakirja.id"),
        Mapping(target = "erikoistujanTiedotAsiakirjaId", source = "erikoistujanTiedotAsiakirja.id")
    )
    override fun toDto(entity: Valmistumispyynto): ValmistumispyyntoDTO

    @AfterMapping
    fun sanitizeRichText(@MappingTarget dto: ValmistumispyyntoDTO) {
        dto.selvitysVanhentuneistaSuorituksista = RichTextHtmlSanitizer.sanitize(dto.selvitysVanhentuneistaSuorituksista)
            ?.takeIf(RichTextHtmlSanitizer::hasText)
    }
}
