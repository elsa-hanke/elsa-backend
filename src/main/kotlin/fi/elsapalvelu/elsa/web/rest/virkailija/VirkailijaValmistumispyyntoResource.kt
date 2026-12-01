package fi.elsapalvelu.elsa.web.rest.virkailija

import fi.elsapalvelu.elsa.required

import fi.elsapalvelu.elsa.web.rest.toFileDownloadResponse
import fi.elsapalvelu.elsa.service.kayttaja.UserService
import org.springframework.web.bind.annotation.RequestParam
import java.security.Principal
import fi.elsapalvelu.elsa.config.YEK_ERIKOISALA_ID
import fi.elsapalvelu.elsa.service.kayttaja.AsiakirjaService
import fi.elsapalvelu.elsa.service.kayttaja.KayttajaService
import fi.elsapalvelu.elsa.service.valmistuminen.ValmistumispyyntoService
import fi.elsapalvelu.elsa.service.criteria.NimiErikoisalaAndAvoinCriteria
import fi.elsapalvelu.elsa.service.dto.valmistuminen.ValmistumispyynnonTarkistusDTO
import fi.elsapalvelu.elsa.service.dto.valmistuminen.ValmistumispyynnonTarkistusUpdateDTO
import fi.elsapalvelu.elsa.service.dto.valmistuminen.ValmistumispyyntoListItemDTO
import fi.elsapalvelu.elsa.service.impl.valmistuminen.ValmistumispyynnonAsiakirjaService
import fi.elsapalvelu.elsa.web.rest.VALMISTUMISPYYNTO_ENTITY_NAME
import fi.elsapalvelu.elsa.web.rest.errors.BadRequestAlertException
import jakarta.validation.Valid
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.*
import org.springframework.web.multipart.MultipartFile


@RestController
@RequestMapping("/api/virkailija")
class VirkailijaValmistumispyyntoResource(
    private val userService: UserService,
    private val kayttajaService: KayttajaService,
    private val valmistumispyyntoService: ValmistumispyyntoService,
    private val valmistumispyynnonAsiakirjaService: ValmistumispyynnonAsiakirjaService,
    private val asiakirjaService: AsiakirjaService
) {
    @GetMapping("/valmistumispyynnot")
    fun getAllValmistumispyynnot(
        criteria: NimiErikoisalaAndAvoinCriteria, pageable: Pageable, principal: Principal?
    ): ResponseEntity<Page<ValmistumispyyntoListItemDTO>> {
        val user = userService.getAuthenticatedUser(principal)
        val valmistumispyynnot =
            valmistumispyyntoService.findAllForVirkailijaByCriteria(
                user.id.required(),
                criteria,
                criteria.erikoisalaId?.let { listOf(it.equals) }.orEmpty(),
                if (criteria.erikoisalaId?.equals == YEK_ERIKOISALA_ID) emptyList() else listOf(YEK_ERIKOISALA_ID),
                pageable
            )

        return ResponseEntity.ok(valmistumispyynnot)
    }

    @GetMapping("/valmistumispyynnon-tarkistus/{id}")
    fun getValmistumispyynnonTarkistus(
        @PathVariable id: Long,
        principal: Principal?
    ): ResponseEntity<ValmistumispyynnonTarkistusDTO> {
        val user = userService.getAuthenticatedUser(principal)
        val tarkistus =
            valmistumispyyntoService.findOneByIdAndVirkailijaUserId(id, user.id.required())

        return ResponseEntity.ok(tarkistus)
    }

    @PutMapping("/valmistumispyynnon-tarkistus/{id}")
    fun updateValmistumispyynnonTarkistus(
        @PathVariable(value = "id", required = true) id: Long,
        @Valid valmistumispyynnonTarkistusDTO: ValmistumispyynnonTarkistusUpdateDTO,
        @RequestParam(required = false) laillistamistodistus: MultipartFile?,
        principal: Principal?
    ): ResponseEntity<ValmistumispyynnonTarkistusDTO> {
        val user = userService.getAuthenticatedUser(principal)

        if (!valmistumispyyntoService.onkoAvoinVirkailija(user.id.required(), id)) {
            throw BadRequestAlertException(
                "Valmistumispyyntö ei ole muokattavissa.",
                VALMISTUMISPYYNTO_ENTITY_NAME,
                "dataillegal.valmistumispyynto-ei-ole-muokattavissa")
        }

        val tarkistus =
            valmistumispyyntoService.updateTarkistusByVirkailijaUserId(
                id,
                user.id.required(),
                valmistumispyynnonTarkistusDTO,
                laillistamistodistus
            )

        return ResponseEntity.ok(tarkistus)
    }

    @GetMapping("/valmistumispyynto/{valmistumispyyntoId}/asiakirja/{asiakirjaId}")
    fun getValmistumispyynnonAsiakirja(
        @PathVariable valmistumispyyntoId: Long,
        @PathVariable asiakirjaId: Long,
        principal: Principal?
    ): ResponseEntity<ByteArray> {
        val user = userService.getAuthenticatedUser(principal)
        val kayttaja = kayttajaService.findByUserId(user.id.required())
        val asiakirja = valmistumispyynnonAsiakirjaService.haeValmistumispyynnonAsiakirjaVirkailijalle(
            valmistumispyyntoId,
            kayttaja.orElse(null)?.yliopistot?.firstOrNull()?.id,
            asiakirjaId
        )

        return asiakirja?.asiakirjaData?.fileInputStream
            ?.toFileDownloadResponse(asiakirja.nimi.orEmpty(), asiakirja.tyyppi.orEmpty())
            ?: ResponseEntity.notFound().build()
    }

    @GetMapping("/valmistumispyynto/tyoskentelyjakso-liite/{id}")
    fun getValmistumispyyntoTyoskentelyjaksoLiite(
        @PathVariable id: Long,
        principal: Principal?
    ): ResponseEntity<ByteArray> {
        val user = userService.getAuthenticatedUser(principal)
        val kayttaja = kayttajaService.findByUserId(user.id.required())
        val asiakirja = asiakirjaService
            .findByIdAndYliopistoId(
                id,
                kayttaja.orElse(null)?.yliopistot?.map { it.id.required() })

        return asiakirja?.asiakirjaData?.fileInputStream
            ?.toFileDownloadResponse(asiakirja.nimi.orEmpty(), asiakirja.tyyppi.orEmpty())
            ?: ResponseEntity.notFound().build()
    }
}
