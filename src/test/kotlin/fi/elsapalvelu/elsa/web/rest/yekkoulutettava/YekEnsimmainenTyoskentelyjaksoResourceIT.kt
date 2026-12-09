package fi.elsapalvelu.elsa.web.rest.yekkoulutettava

import com.fasterxml.jackson.databind.ObjectMapper
import fi.elsapalvelu.elsa.ElsaBackendApp
import fi.elsapalvelu.elsa.domain.kayttaja.Opintooikeus
import fi.elsapalvelu.elsa.domain.tyoskentely.Tyoskentelyjakso
import fi.elsapalvelu.elsa.repository.tyoskentely.TyoskentelyjaksoRepository
import fi.elsapalvelu.elsa.security.YEK_KOULUTETTAVA
import fi.elsapalvelu.elsa.security.testSamlPrincipal
import fi.elsapalvelu.elsa.service.mapper.tyoskentely.TyoskentelyjaksoMapper
import fi.elsapalvelu.elsa.web.rest.common.KayttajaResourceWithMockUserIT
import fi.elsapalvelu.elsa.web.rest.helpers.OpintooikeusHelper
import fi.elsapalvelu.elsa.web.rest.helpers.Testisuhteet
import fi.elsapalvelu.elsa.web.rest.helpers.YekKoulutettavaTyoskentelyjaksoHelper
import jakarta.persistence.EntityManager
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.saml2.provider.service.authentication.Saml2Authentication
import org.springframework.security.test.context.TestSecurityContextHolder
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate

private const val YEK_API = "/api/yek-koulutettava"

@AutoConfigureMockMvc
@SpringBootTest(classes = [ElsaBackendApp::class])
@Transactional
class YekEnsimmainenTyoskentelyjaksoResourceIT {

    @Autowired private lateinit var mockMvc: MockMvc
    @Autowired private lateinit var em: EntityManager
    @Autowired private lateinit var tyoskentelyjaksoRepository: TyoskentelyjaksoRepository
    @Autowired private lateinit var tyoskentelyjaksoMapper: TyoskentelyjaksoMapper
    @Autowired private lateinit var objectMapper: ObjectMapper

    private lateinit var opintooikeus: Opintooikeus

    @BeforeEach
    fun setup() {
        val user = KayttajaResourceWithMockUserIT.createEntity()
        em.persist(user)
        val erikoistuva = requireNotNull(Testisuhteet.opintooikeus(em, user).erikoistuvaLaakari)
        opintooikeus = OpintooikeusHelper.addOpintooikeusForYekKoulutettava(em, erikoistuva)
        OpintooikeusHelper.setOpintooikeusKaytossa(erikoistuva, opintooikeus)
        em.flush()
        TestSecurityContextHolder.getContext().authentication = Saml2Authentication(
            testSamlPrincipal(user.id, emptyMap()),
            "test",
            listOf(SimpleGrantedAuthority(YEK_KOULUTETTAVA))
        )
    }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun returnsEarliestStartDateEvenIfCreatedLater(firstPeriodLocked: Boolean) {
        createPeriod(LocalDate.of(2020, 3, 1))
        val firstPeriod = createPeriod(LocalDate.of(2020, 1, 1), firstPeriodLocked)

        mockMvc.perform(get("$YEK_API/ensimmainen-tyoskentelyjakso"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.id").value(firstPeriod.id))
            .andExpect(jsonPath("$.liitettyTerveyskeskuskoulutusjaksoon").value(firstPeriodLocked))
    }

    @Test
    fun usesLowestIdWhenStartDatesMatch() {
        val startDate = LocalDate.of(2020, 1, 1)
        val firstPeriod = createPeriod(startDate)
        createPeriod(startDate)

        mockMvc.perform(get("$YEK_API/ensimmainen-tyoskentelyjakso"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.id").value(firstPeriod.id))
    }

    @Test
    fun returnsEmptyBodyWithoutPeriods() {
        mockMvc.perform(get("$YEK_API/ensimmainen-tyoskentelyjakso"))
            .andExpect(status().isOk)
            .andExpect(content().string(""))
    }

    @Test
    fun rejectsUpdatingTheLockedFirstPeriod() {
        val firstPeriod = createPeriod(LocalDate.of(2020, 1, 1), locked = true)
        val periodJson = objectMapper.writeValueAsString(tyoskentelyjaksoMapper.toDto(firstPeriod))

        mockMvc.perform(put("$YEK_API/tyoskentelyjaksot").param("tyoskentelyjaksoJson", periodJson).with(csrf()))
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.message").value(
                "error.dataillegal.terveyskeskuskoulutusjaksoon-liitettya-tyoskentelyjaksoa-ei-voi-paivittaa"
            ))
    }

    private fun createPeriod(startDate: LocalDate, locked: Boolean = false): Tyoskentelyjakso {
        val period = YekKoulutettavaTyoskentelyjaksoHelper.createEntity(
            em,
            alkamispaiva = startDate,
            paattymispaiva = startDate.plusDays(29),
            opintooikeus = opintooikeus
        ).apply {
            liitettyTerveyskeskuskoulutusjaksoon = locked
        }
        return tyoskentelyjaksoRepository.saveAndFlush(period)
    }
}
