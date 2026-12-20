package fi.elsapalvelu.elsa.web.rest.erikoistuvalaakari

import fi.elsapalvelu.elsa.service.RichTextHtmlSanitizer
import fi.elsapalvelu.elsa.required

import fi.elsapalvelu.elsa.service.kayttaja.UserService
import java.time.LocalDate
import org.springframework.web.bind.annotation.RequestParam
import java.security.Principal
import fi.elsapalvelu.elsa.service.kayttaja.OpintooikeusService
import fi.elsapalvelu.elsa.service.seuranta.SeurantajaksoService
import fi.elsapalvelu.elsa.service.dto.seuranta.SeurantajaksoDTO
import fi.elsapalvelu.elsa.service.dto.seuranta.SeurantajaksonTiedotDTO
import fi.elsapalvelu.elsa.web.rest.errors.BadRequestAlertException
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*
import org.springframework.web.server.ResponseStatusException
import java.net.URI
import java.util.*
import jakarta.validation.Valid

private const val ENTITY_NAME = "seurantajakso"

@RestController
@PreAuthorize("!hasRole('ERIKOISTUVA_LAAKARI_IMPERSONATED_VIRKAILIJA')")
@RequestMapping("/api/erikoistuva-laakari/seurantakeskustelut")
class ErikoistuvaLaakariSeurantakeskustelutResource(
    private val userService: UserService,
    private val seurantajaksoService: SeurantajaksoService,
    private val opintooikeusService: OpintooikeusService
) {

    @GetMapping("/seurantajaksot")
    fun getSeurantajaksot(principal: Principal?): ResponseEntity<List<SeurantajaksoDTO>> {
        val user = userService.getAuthenticatedUser(principal)
        val opintooikeusId = opintooikeusService.findOneIdByKaytossaAndErikoistuvaLaakariKayttajaUserId(user.id.required())
        return ResponseEntity.ok(
            seurantajaksoService.findByOpintooikeusId(opintooikeusId)
        )
    }

    @GetMapping("/seurantajakso/{id}")
    fun getSeurantajakso(
        @PathVariable id: Long,
        principal: Principal?
    ): ResponseEntity<SeurantajaksoDTO> {
        val user = userService.getAuthenticatedUser(principal)
        val opintooikeusId = opintooikeusService.findOneIdByKaytossaAndErikoistuvaLaakariKayttajaUserId(user.id.required())
        return seurantajaksoService.findOne(id, opintooikeusId)?.let {
            ResponseEntity.ok(it)
        } ?: throw ResponseStatusException(HttpStatus.NOT_FOUND)
    }

    @GetMapping("/seurantajaksontiedot")
    fun getSeurantajaksonTiedot(
        principal: Principal?,
        @RequestParam alkamispaiva: LocalDate,
        @RequestParam paattymispaiva: LocalDate,
        @RequestParam koulutusjaksot: List<Long>
    ): ResponseEntity<SeurantajaksonTiedotDTO> {
        val user = userService.getAuthenticatedUser(principal)
        val opintooikeusId = opintooikeusService.findOneIdByKaytossaAndErikoistuvaLaakariKayttajaUserId(user.id.required())
        return ResponseEntity.ok(
            seurantajaksoService.findSeurantajaksonTiedot(
                opintooikeusId,
                alkamispaiva,
                paattymispaiva,
                koulutusjaksot
            )
        )
    }

    @PostMapping("/seurantajakso")
    fun createSeurantajakso(
        @Valid @RequestBody seurantajaksoDTO: SeurantajaksoDTO,
        principal: Principal?
    ): ResponseEntity<SeurantajaksoDTO> {
        val user = userService.getAuthenticatedUser(principal)
        val opintooikeusId = opintooikeusService.findOneIdByKaytossaAndErikoistuvaLaakariKayttajaUserId(user.id.required())
        validateNewSeurantajaksoDTO(seurantajaksoDTO)

        return seurantajaksoService.create(seurantajaksoDTO, opintooikeusId)?.let {
            ResponseEntity
                .created(URI("/api/seurantakeskustelut/seurantajakso/${it.id}"))
                .body(it)
        } ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST)
    }

    @PutMapping("/seurantajakso/{id}")
    fun updateSeurantajakso(
        @PathVariable(value = "id", required = false) id: Long,
        @Valid @RequestBody seurantajaksoDTO: SeurantajaksoDTO,
        principal: Principal?
    ): ResponseEntity<SeurantajaksoDTO> {
        val user = userService.getAuthenticatedUser(principal)
        val opintooikeusId = opintooikeusService.findOneIdByKaytossaAndErikoistuvaLaakariKayttajaUserId(user.id.required())

        if (seurantajaksoDTO.id == null) {
            throw BadRequestAlertException(
                "Virheellinen id",
                ErikoistuvaLaakariKoulutusjaksoResource.ENTITY_NAME, "idnull"
            )
        }

        if (!Objects.equals(id, seurantajaksoDTO.id)) {
            throw BadRequestAlertException(
                "Virheellinen id",
                ErikoistuvaLaakariKoulutusjaksoResource.ENTITY_NAME, "idinvalid"
            )
        }

        val seurantajakso = seurantajaksoService.findOne(id, opintooikeusId)
            ?: throw BadRequestAlertException(
                "Seurantajaksoa ei löydy",
                ErikoistuvaLaakariKoulutusjaksoResource.ENTITY_NAME, "idnotfound"
            )

        if (seurantajakso.hyvaksytty == true) {
            throw BadRequestAlertException(
                "Hyväksyttyä seurantajaksoa ei saa päivittää",
                ErikoistuvaLaakariKoulutusjaksoResource.ENTITY_NAME,
                "dataillegal.hyvaksyttya-seurantajaksoa-ei-saa-paivittaa"
            )
        }

        if (seurantajakso.seurantakeskustelunYhteisetMerkinnat != null && seurantajakso.korjausehdotus == null) {
            throw BadRequestAlertException(
                "Yhteiset merkinnät kirjattua seurantajaksoa ei saa päivittää, ellei seurantajakso ole palautettu",
                ErikoistuvaLaakariKoulutusjaksoResource.ENTITY_NAME,
                "dataillegal.yhteiset-merkinnat-kirjattua-seurantajaksoa-ei-saa-paivittaa"
            )
        }

        val result = seurantajaksoService.update(seurantajaksoDTO, user.id.required())
        return ResponseEntity.ok(result)
    }

    @DeleteMapping("/seurantajakso/{id}")
    fun deleteSeurantajakso(
        @PathVariable id: Long,
        principal: Principal?
    ): ResponseEntity<Unit> {
        val user = userService.getAuthenticatedUser(principal)
        val opintooikeusId = opintooikeusService.findOneIdByKaytossaAndErikoistuvaLaakariKayttajaUserId(user.id.required())

        val seurantajakso = seurantajaksoService.findOne(id, opintooikeusId)

        if (seurantajakso?.seurantakeskustelunYhteisetMerkinnat != null) {
            throw BadRequestAlertException(
                "Keskustelut käytyä seurantajaksoa ei saa poistaa",
                ErikoistuvaLaakariKoulutusjaksoResource.ENTITY_NAME,
                "dataillegal.arvioitua-tai-keskustelut-merkittya-seurantajaksoa-ei-saa-poistaa"
            )
        }
        seurantajaksoService.delete(id, opintooikeusId)
        return ResponseEntity.noContent().build()
    }

    private fun validateNewSeurantajaksoDTO(seurantajaksoDTO: SeurantajaksoDTO) {
        if (seurantajaksoDTO.id != null) {
            throw BadRequestAlertException(
                "Uusi seurantajakso ei saa sisältää ID:tä",
                ENTITY_NAME,
                "idexists"
            )
        }
        if (seurantajaksoDTO.edistyminenTavoitteidenMukaista != null) {
            throw BadRequestAlertException(
                "Uusi seurantajakso ei saa sisältää edistymistä tavoitteiden mukaan. Kouluttaja määrittelee sen.",
                ENTITY_NAME,
                "dataillegal.uusi-seurantajakso-ei-saa-sisaltaa-edistymistä-tavoitteiden-mukaisesti"
            )
        }
        if (seurantajaksoDTO.huolenaiheet != null) {
            throw BadRequestAlertException(
                "Uusi seurantajakso ei saa sisältää huolenaiheita. Kouluttaja määrittelee sen.",
                ENTITY_NAME,
                "dataillegal.uusi-seurantajakso-ei-saa-sisaltaa-huolenaiheita"
            )
        }
        if (RichTextHtmlSanitizer.hasText(seurantajaksoDTO.kouluttajanArvio)) {
            throw BadRequestAlertException(
                "Uusi seurantajakso ei saa sisältää kouluttajan arviota. Kouluttaja määrittelee sen.",
                ENTITY_NAME,
                "dataillegal.uusi-seurantajakso-ei-saa-sisaltaa-kouluttajan-arviota"
            )
        }
        if (RichTextHtmlSanitizer.hasText(seurantajaksoDTO.erikoisalanTyoskentelyvalmiudet)) {
            throw BadRequestAlertException(
                "Uusi seurantajakso ei saa sisältää erikoisalan työskentelyvalmiuksia. Kouluttaja määrittelee ne.",
                ENTITY_NAME,
                "dataillegal.uusi-seurantajakso-ei-saa-sisaltaa-erikoisalan-tyoskentelyvalmiuksia"
            )
        }
        if (RichTextHtmlSanitizer.hasText(seurantajaksoDTO.jatkotoimetJaRaportointi)) {
            throw BadRequestAlertException(
                "Uusi seurantajakso ei saa sisältää jatkotoimia. Kouluttaja määrittelee sen.",
                ENTITY_NAME,
                "dataillegal.uusi-seurantajakso-ei-saa-sisaltaa-jatkotoimia"
            )
        }
        if (seurantajaksoDTO.hyvaksytty != null) {
            throw BadRequestAlertException(
                "Uusi seurantajakso ei saa hyväksyntää.",
                ENTITY_NAME,
                "dataillegal.uusi-seurantajakso-ei-saa-sisaltaa-hyvaksyntaa"
            )
        }
    }
}
