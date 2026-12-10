package fi.elsapalvelu.elsa.cleanup

import fi.elsapalvelu.elsa.domain.kayttaja.Opintooikeus
import fi.elsapalvelu.elsa.repository.kayttaja.OpintooikeusRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.kotlin.any
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.context.annotation.AnnotationConfigApplicationContext
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.jdbc.datasource.DataSourceTransactionManager
import org.springframework.transaction.annotation.EnableTransactionManagement
import org.springframework.transaction.support.TransactionSynchronizationManager
import java.sql.Connection
import java.time.LocalDate
import java.util.Optional
import javax.sql.DataSource

class OpintooikeusCleanupTransactionTest {
    @Test
    fun `batch cleanup uses a separate writable transaction for each right`() {
        context().use { context ->
            val repository = context.getBean(OpintooikeusRepository::class.java)
            val connections = connections(context)
            whenever(repository.findOpintooikeusIdsPastViewingPeriodByMoreThanOneMonth(2)).thenAnswer {
                assertThat(TransactionSynchronizationManager.isCurrentTransactionReadOnly()).isTrue()
                listOf(1L, 2L)
            }
            listOf(1L, 2L).forEach { id ->
                whenever(repository.findById(id)).thenAnswer {
                    assertThat(TransactionSynchronizationManager.isCurrentTransactionReadOnly()).isFalse()
                    Optional.of(Opintooikeus(id = id, viimeinenKatselupaiva = LocalDate.now().minusMonths(2)))
                }
            }
            doAnswer {
                assertThat(TransactionSynchronizationManager.isCurrentTransactionReadOnly()).isFalse()
                val right = it.getArgument<Opintooikeus>(0)
                assertThat(right.isCleared).isTrue()
                right
            }.whenever(repository).save(any<Opintooikeus>())

            context.getBean(OpintooikeusCleanupOrchestrator::class.java).clearExpiredOpintooikeusContent(2)

            assertThat(connections).hasSize(3)
            connections.forEach { verify(it).commit() }
        }
    }

    @Test
    fun `a later cleanup failure rolls back only its own right`() {
        context().use { context ->
            val repository = context.getBean(OpintooikeusRepository::class.java)
            val connections = connections(context)
            whenever(repository.findOpintooikeusIdsPastViewingPeriodByMoreThanOneMonth(2)).thenReturn(listOf(1L, 2L))
            listOf(1L, 2L).forEach { id ->
                whenever(repository.findById(id)).thenReturn(
                    Optional.of(Opintooikeus(id = id, viimeinenKatselupaiva = LocalDate.now().minusMonths(2)))
                )
            }
            doAnswer {
                if (it.getArgument<Opintooikeus>(0).id == 2L) error("Cleanup failed")
                it.getArgument<Opintooikeus>(0)
            }.whenever(repository).save(any<Opintooikeus>())

            assertThrows<IllegalStateException> {
                context.getBean(OpintooikeusCleanupOrchestrator::class.java).clearExpiredOpintooikeusContent(2)
            }

            assertThat(connections).hasSize(3)
            verify(connections[1]).commit()
            verify(connections[2]).rollback()
            verify(connections[0]).rollback()
        }
    }

    private fun context() = AnnotationConfigApplicationContext(
        TransactionConfig::class.java, OpintooikeusCleanupOrchestrator::class.java,
        OpintooikeusCleanupService::class.java, OpintooikeusCleanupTransactionService::class.java
    )

    private fun connections(context: AnnotationConfigApplicationContext): MutableList<Connection> {
        val connections = mutableListOf<Connection>()
        whenever(context.getBean(DataSource::class.java).connection).thenAnswer {
            mock<Connection>().also { connections.add(it) }
        }
        return connections
    }

    @Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement
    class TransactionConfig {
        @Bean fun dataSource(): DataSource = mock()
        @Bean fun transactionManager(dataSource: DataSource) = DataSourceTransactionManager(dataSource)
        @Bean fun repository(): OpintooikeusRepository = mock()
        @Bean fun doctorCleanupService(): ErikoistuvaLaakariCleanupService = mock()
        @Bean fun planCleanup(): KoulutusSuunnitelmaCleanupService = mock()
        @Bean fun performanceCleanup(): OpintosuorituksetCleanupService = mock()
        @Bean fun theoryCleanup(): TeoriakoulutusCleanupService = mock()
        @Bean fun workCleanup(): TyoskentelyjaksoCleanupService = mock()
    }
}
