package fi.elsapalvelu.elsa.scheduler

import fi.elsapalvelu.elsa.cleanup.OpintooikeusCleanupOrchestrator
import org.springframework.boot.actuate.endpoint.annotation.Endpoint
import org.springframework.boot.actuate.endpoint.annotation.Selector
import org.springframework.boot.actuate.endpoint.annotation.WriteOperation
import org.springframework.stereotype.Component

/**
 * Actuator endpoint for manually cleaning up a single opintooikeus from the bastion host.
 *
 * Available at: POST /management/cleanup/{opintooikeusId}  (port 8081, VPC-internal only)
 */
@Component
@Endpoint(id = "cleanup")
class CleanupEndpoint(
    private val orchestrator: OpintooikeusCleanupOrchestrator
) {
    @WriteOperation
    fun cleanup(@Selector opintooikeusId: Long) {
        orchestrator.clearContent(opintooikeusId)
    }
}
