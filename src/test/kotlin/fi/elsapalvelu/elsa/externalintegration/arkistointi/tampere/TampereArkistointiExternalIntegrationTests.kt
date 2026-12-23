package fi.elsapalvelu.elsa.externalintegration.arkistointi.tampere

import fi.elsapalvelu.elsa.NightlyTest
import fi.elsapalvelu.elsa.config.Aikakonfiguraatio
import fi.elsapalvelu.elsa.config.ApplicationProperties
import fi.elsapalvelu.elsa.externalintegration.ExternalIntegrationTestSupport
import fi.elsapalvelu.elsa.config.arkistointi.ArkistointiConfigurationProvider
import fi.elsapalvelu.elsa.service.arkistointi.SynchronousArkistointiDispatcher
import fi.elsapalvelu.elsa.service.arkistointi.SynchronousArkistointiServiceImpl
import fi.elsapalvelu.elsa.service.arkistointi.ArkistointiTestData
import fi.elsapalvelu.elsa.service.arkistointi.ArkistointiTestScenario
import fi.elsapalvelu.elsa.service.arkistointi.louhi.LouhiArkistointiAdapter
import fi.elsapalvelu.elsa.service.arkistointi.louhi.TampereLouhiService
import fi.elsapalvelu.elsa.service.arkistointi.sahke.SahkeMetadataBuilder
import fi.elsapalvelu.elsa.service.arkistointi.sahke.SahkePakettiBuilder
import fi.elsapalvelu.elsa.service.arkistointi.siilo.HelsinkiSiiloService
import fi.elsapalvelu.elsa.service.arkistointi.siilo.SiiloArkistointiAdapter
import fi.elsapalvelu.elsa.service.impl.kayttaja.AlertPublisherServiceImpl
import fi.elsapalvelu.elsa.service.metrics.ArkistointiMetricsService
import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatCode
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.mockito.Mockito
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.SpringBootConfiguration
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.context.annotation.Profile
import org.springframework.test.context.ActiveProfiles
import java.nio.file.Paths
import java.util.stream.Stream

/**
 * Sends real SÄHKE2 packages through Tampere Louhi and verifies both remote destination routes:
 * Finished/ELSA and Finished/YEK.
 */
@NightlyTest
@SpringBootTest(classes = [TampereArkistointiExternalIntegrationTestApplication::class])
@ActiveProfiles("external-integration")
class TampereArkistointiExternalIntegrationTests : ExternalIntegrationTestSupport() {

    @Autowired
    private lateinit var arkistointiService: SynchronousArkistointiServiceImpl

    @ParameterizedTest(name = "{0}")
    @MethodSource("deliveryScenarios")
    fun shouldLahetaSahkeToLouhiWithoutErrors(scenario: ArkistointiTestScenario) {
        val input = ArkistointiTestData.createInput(scenario)
        val result = ArkistointiTestData.createPackage(arkistointiService, input)

        log.info(
            "Sending Tampere Louhi archive test: scenario={}, correlationId={}, zip={}",
            scenario.name,
            input.correlationId,
            result.zipFilePath
        )

        assertThatCode {
            arkistointiService.laheta(
                yliopisto = scenario.yliopisto,
                filePath = result.zipFilePath,
                caseType = scenario.caseType,
                yek = scenario.yek,
                caseId = input.caseId,
                erikoistujanNimi = "ELSA integraatiotesti ${input.correlationId}"
            )
        }
            .describedAs("Louhi delivery must succeed for ${scenario.name}")
            .doesNotThrowAnyException()

        assertThat(Paths.get(result.zipFilePath))
            .describedAs("Louhi delivery must delete the local temporary ZIP")
            .doesNotExist()
    }

    companion object {
        @JvmStatic
        fun deliveryScenarios(): Stream<ArkistointiTestScenario> =
            ArkistointiTestData.tampereDeliveryScenarios.stream()
    }
}

@SpringBootConfiguration
@Profile("external-integration")
@EnableConfigurationProperties(ApplicationProperties::class)
@Import(
    Aikakonfiguraatio::class,
    TampereLouhiService::class,
    LouhiArkistointiAdapter::class,
    SiiloArkistointiAdapter::class,
    ArkistointiConfigurationProvider::class,
    SahkeMetadataBuilder::class,
    SahkePakettiBuilder::class,
    SynchronousArkistointiDispatcher::class,
    SynchronousArkistointiServiceImpl::class,
    ArkistointiMetricsService::class,
    AlertPublisherServiceImpl::class
)
class TampereArkistointiExternalIntegrationTestApplication {

    @Bean
    fun helsinkiSiiloService(): HelsinkiSiiloService =
        Mockito.mock(HelsinkiSiiloService::class.java)

    @Bean
    fun meterRegistry(): MeterRegistry = SimpleMeterRegistry()
}
