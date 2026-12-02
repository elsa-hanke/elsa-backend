package fi.elsapalvelu.elsa.web.rest.vastuuhenkilo

import fi.elsapalvelu.elsa.required

import fi.elsapalvelu.elsa.web.rest.toFileDownloadResponse
import fi.elsapalvelu.elsa.service.kayttaja.UserService
import java.security.Principal
import fi.elsapalvelu.elsa.service.*
import fi.elsapalvelu.elsa.service.koejakso.*
import fi.elsapalvelu.elsa.service.tyoskentely.*
import fi.elsapalvelu.elsa.service.arviointi.*
import fi.elsapalvelu.elsa.service.suoritteet.*
import fi.elsapalvelu.elsa.service.koulutus.*
import fi.elsapalvelu.elsa.service.seuranta.*
import fi.elsapalvelu.elsa.service.valmistuminen.*
import fi.elsapalvelu.elsa.service.kayttaja.*
import fi.elsapalvelu.elsa.service.perustiedot.*
import fi.elsapalvelu.elsa.service.dto.*
import fi.elsapalvelu.elsa.service.dto.koejakso.*
import fi.elsapalvelu.elsa.service.dto.tyoskentely.*
import fi.elsapalvelu.elsa.service.dto.arviointi.*
import fi.elsapalvelu.elsa.service.dto.suoritteet.*
import fi.elsapalvelu.elsa.service.dto.koulutus.*
import fi.elsapalvelu.elsa.service.dto.seuranta.*
import fi.elsapalvelu.elsa.service.dto.valmistuminen.*
import fi.elsapalvelu.elsa.service.dto.kayttaja.*
import fi.elsapalvelu.elsa.service.dto.perustiedot.*
import fi.elsapalvelu.elsa.web.rest.ENTITY_KOEJAKSON_SOPIMUS
import fi.elsapalvelu.elsa.web.rest.errors.BadRequestAlertException
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.access.AccessDeniedException
import org.springframework.web.bind.annotation.*
import tech.jhipster.web.util.ResponseUtil

private const val ENTITY_KOEJAKSON_VASTUUHENKILON_ARVIO = "koejakson_vastuuhenkilon_arvio"

@RestController
@RequestMapping("/api/vastuuhenkilo")
class VastuuhenkiloKoejaksoResource(
    private val userService: UserService,
    private val koejaksonKoulutussopimusService: KoejaksonKoulutussopimusService,
    private val koejaksonAloituskeskusteluService: KoejaksonAloituskeskusteluService,
    private val koejaksonValiarviointiService: KoejaksonValiarviointiService,
    private val koejaksonKehittamistoimenpiteetService: KoejaksonKehittamistoimenpiteetService,
    private val koejaksonLoppukeskusteluService: KoejaksonLoppukeskusteluService,
    private val koejaksonVaiheetService: KoejaksonVaiheetService,
    private val koejaksonVastuuhenkilonArvioService: KoejaksonVastuuhenkilonArvioService,
    private val asiakirjaService: AsiakirjaService
) {

    @GetMapping("/koejaksot")
    fun getKoejaksot(principal: Principal?): ResponseEntity<List<KoejaksonVaiheDTO>> {
        val user = userService.getAuthenticatedUser(principal)
        val koejaksonVaiheet =
            koejaksonVaiheetService.findAllByVastuuhenkiloKayttajaUserId(user.id.required())
        return ResponseEntity.ok(koejaksonVaiheet)
    }

    @GetMapping("/koejakso/koulutussopimus/{id}")
    fun getKoulutussopimus(
        @PathVariable id: Long,
        principal: Principal?
    ): ResponseEntity<KoejaksonKoulutussopimusDTO> {
        val user = userService.getAuthenticatedUser(principal)
        val koulutussopimusDTO =
            koejaksonKoulutussopimusService.findOneByIdAndVastuuhenkiloKayttajaUserId(id, user.id.required())
        return ResponseUtil.wrapOrNotFound(koulutussopimusDTO)
    }

    @GetMapping("/koejakso/aloituskeskustelu/{id}")
    fun getAloituskeskustelu(
        @PathVariable id: Long,
        principal: Principal?
    ): ResponseEntity<KoejaksonAloituskeskusteluDTO> {
        val user = userService.getAuthenticatedUser(principal)
        val aloituskeskusteluDTO =
            koejaksonAloituskeskusteluService.findOneByIdHyvaksyttyAndBelongsToVastuuhenkilo(
                id,
                user.id.required()
            )
        return ResponseUtil.wrapOrNotFound(aloituskeskusteluDTO)
    }

    @GetMapping("/koejakso/valiarviointi/{id}")
    fun getValiarviointi(
        @PathVariable id: Long,
        principal: Principal?
    ): ResponseEntity<KoejaksonValiarviointiDTO> {
        val user = userService.getAuthenticatedUser(principal)
        val valiarviointiDTO =
            koejaksonValiarviointiService.findOneByIdHyvaksyttyAndBelongsToVastuuhenkilo(
                id,
                user.id.required()
            )
        return ResponseUtil.wrapOrNotFound(valiarviointiDTO)
    }

    @GetMapping("/koejakso/kehittamistoimenpiteet/{id}")
    fun getKehittamistoimenpiteet(
        @PathVariable id: Long,
        principal: Principal?
    ): ResponseEntity<KoejaksonKehittamistoimenpiteetDTO> {
        val user = userService.getAuthenticatedUser(principal)
        val kehittamistoimenpiteetDTO =
            koejaksonKehittamistoimenpiteetService.findOneByIdHyvaksyttyAndBelongsToVastuuhenkilo(
                id,
                user.id.required()
            )
        return ResponseUtil.wrapOrNotFound(kehittamistoimenpiteetDTO)
    }

    @GetMapping("/koejakso/loppukeskustelu/{id}")
    fun getLoppukeskustelu(
        @PathVariable id: Long,
        principal: Principal?
    ): ResponseEntity<KoejaksonLoppukeskusteluDTO> {
        val user = userService.getAuthenticatedUser(principal)
        val loppukeskusteluDTO =
            koejaksonLoppukeskusteluService.findOneByIdHyvaksyttyAndBelongsToVastuuhenkilo(
                id,
                user.id.required()
            )
        return ResponseUtil.wrapOrNotFound(loppukeskusteluDTO)
    }

    @PutMapping("/koejakso/koulutussopimus")
    fun updateKoulutussopimus(
        @Valid @RequestBody koulutussopimusDTO: KoejaksonKoulutussopimusDTO,
        principal: Principal?
    ): ResponseEntity<KoejaksonKoulutussopimusDTO> {
        if (koulutussopimusDTO.id == null) {
            throw BadRequestAlertException("Virheellinen id", ENTITY_KOEJAKSON_SOPIMUS, "idnull")
        }

        val user = userService.getAuthenticatedUser(principal)

        val koulutussopimus = koejaksonKoulutussopimusService
            .findOneByIdAndVastuuhenkiloKayttajaUserId(koulutussopimusDTO.id.required(), user.id.required())
            .orElseThrow { AccessDeniedException("Ei oikeutta muokata koulutussopimusta.") }

        if (koulutussopimus.lahetetty != true) {
            throw BadRequestAlertException(
                "Vastuuhenkilö ei saa muokata sopimusta, jos erikoistuva ei ole lähettänyt sitä",
                ENTITY_KOEJAKSON_SOPIMUS,
                "dataillegal.vastuuhenkilo-ei-saa-muokata-sopimusta-jos-erikoistuva-ei-ole-lahettanyt-sita"
            )
        }

        if (koulutussopimus.kouluttajat?.any { it.sopimusHyvaksytty == false } == true) {
            throw BadRequestAlertException(
                "Vastuuhenkilö ei saa muokata sopimusta, jos kouluttajat eivät ole hyväksyneet sitä",
                ENTITY_KOEJAKSON_SOPIMUS,
                "dataillegal.vastuuhenkilo-ei-saa-muokata-sopimusta-jos-kouluttajat-eivat-ole-hyvaksyneet-sita"
            )
        }

        val result =
            koejaksonKoulutussopimusService.update(koulutussopimusDTO, user.id.required(), KoejaksonKasittelurooli.VASTUUHENKILO)
        return ResponseEntity.ok(result)
    }

    @GetMapping("/koejakso/vastuuhenkilonarvio/{id}")
    fun getVastuuhenkilonArvio(
        @PathVariable id: Long,
        principal: Principal?
    ): ResponseEntity<KoejaksonVastuuhenkilonArvioDTO> {
        val user = userService.getAuthenticatedUser(principal)
        val vastuuhenkilonArvioDTO =
            koejaksonVastuuhenkilonArvioService.findOneByIdAndVastuuhenkiloUserId(id, user.id.required())
        return ResponseUtil.wrapOrNotFound(vastuuhenkilonArvioDTO)
    }

    @GetMapping("/koejakso/vastuuhenkilonarvio/{id}/tyoskentelyjakso-liite/{asiakirjaId}")
    fun getVastuuhenkilonArvioTyoskentelyjaksoLiite(
        @PathVariable id: Long,
        @PathVariable asiakirjaId: Long,
        principal: Principal?
    ): ResponseEntity<ByteArray> {
        val user = userService.getAuthenticatedUser(principal)
        val asiakirja = koejaksonVastuuhenkilonArvioService.findTyoskentelyjaksoLiiteForVastuuhenkilo(
            id, asiakirjaId, user.id.required()
        ) ?: return ResponseEntity.status(HttpStatus.FORBIDDEN).build()

        return asiakirja.asiakirjaData?.fileInputStream
            ?.toFileDownloadResponse(asiakirja.nimi.orEmpty(), asiakirja.tyyppi.orEmpty())
            ?: ResponseEntity.notFound().build()
    }

    @GetMapping("/koejakso/vastuuhenkilonarvio/{id}/liite/{asiakirjaId}")
    fun getVastuuhenkilonArvioLiite(
        @PathVariable id: Long,
        @PathVariable asiakirjaId: Long,
        principal: Principal?
    ): ResponseEntity<ByteArray> {
        val user = userService.getAuthenticatedUser(principal)
        return koejaksonVastuuhenkilonArvioService.findOneByIdAndVastuuhenkiloUserId(id, user.id.required())
            .orElse(null)
            ?.asiakirjat?.firstOrNull { asiakirja -> asiakirja.id == asiakirjaId }
            ?.let { asiakirja ->
                asiakirjaService.findById(asiakirja.id.required())
                    ?.asiakirjaData?.fileInputStream
                    ?.toFileDownloadResponse(asiakirja.nimi.orEmpty(), asiakirja.tyyppi.orEmpty())
            }
            ?: ResponseEntity.notFound().build()
    }

    @PutMapping("/koejakso/vastuuhenkilonarvio")
    fun updateVastuuhenkilonArvio(
        @Valid @RequestBody vastuuhenkilonArvioDTO: KoejaksonVastuuhenkilonArvioDTO,
        principal: Principal?
    ): ResponseEntity<KoejaksonVastuuhenkilonArvioDTO> {
        if (vastuuhenkilonArvioDTO.id == null) {
            throw BadRequestAlertException(
                "Virheellinen id",
                ENTITY_KOEJAKSON_VASTUUHENKILON_ARVIO,
                "idnull"
            )
        }

        val user = userService.getAuthenticatedUser(principal)

        val vastuuhenkilonArvio =
            koejaksonVastuuhenkilonArvioService.findOneByIdAndVastuuhenkiloUserId(
                vastuuhenkilonArvioDTO.id.required(),
                user.id.required()
            )

        if (!vastuuhenkilonArvio.isPresent) {
            throw BadRequestAlertException(
                "Koejakson vastuuhenkilön arviota ei löydy.",
                ENTITY_KOEJAKSON_VASTUUHENKILON_ARVIO,
                "dataillegal.koejakson-vastuuhenkilon-arviota-ei-loydy"
            )
        }

        if (vastuuhenkilonArvio.get().vastuuhenkilo?.sopimusHyvaksytty == true) {
            throw BadRequestAlertException(
                "Hyväksyttyä arviointia ei saa muokata.",
                ENTITY_KOEJAKSON_VASTUUHENKILON_ARVIO,
                "dataillegal.hyvaksyttya-arviointia-ei-saa-muokata"
            )
        }

        val result = koejaksonVastuuhenkilonArvioService.update(vastuuhenkilonArvioDTO, user.id.required(), KoejaksonKasittelurooli.VASTUUHENKILO)
        return ResponseEntity.ok(result)
    }
}
