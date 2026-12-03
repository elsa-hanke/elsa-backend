package fi.elsapalvelu.elsa

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import fi.elsapalvelu.elsa.config.ApplicationProperties
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.test.context.runner.ApplicationContextRunner

class ElsaBackendAppStartupTest {
    @Test
    fun `replica startup logs bound settings without requiring the application bean or Sisu services`() {
        val logger = LoggerFactory.getLogger(ElsaBackendApp::class.java) as Logger
        val appender = ListAppender<ILoggingEvent>()
        appender.start()
        logger.addAppender(appender)
        try {
            ApplicationContextRunner()
                .withInitializer(ConfigDataApplicationContextInitializer())
                .withPropertyValues(
                    "spring.config.location=file:src/main/resources/config/",
                    "spring.profiles.active=dev,replica"
                )
                .withUserConfiguration(PropertiesConfiguration::class.java)
                .run { context ->
                    ElsaBackendApp.completeStartup(context)

                    assertThat(appender.list.single().formattedMessage).contains(
                        "Background scheduling enabled: false",
                        "Study data integrations enabled: false"
                    )
                }
        } finally {
            logger.detachAppender(appender)
            appender.stop()
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    @EnableConfigurationProperties(ApplicationProperties::class)
    class PropertiesConfiguration
}
