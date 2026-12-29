package fi.elsapalvelu.elsa.web.rest

import fi.elsapalvelu.elsa.cleanup.OpintooikeusCleanupOrchestrator
import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Profile
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.*

/**
 * Local testing only: exists solely in the "replica" profile, never in dev or prod.
 * Elsewhere cleanup is triggered through the management port (8081).
 */
@Profile("replica")
@RestController
@RequestMapping("/private/api")
class CleanupResource(
    private val cleanupOrchestrator: OpintooikeusCleanupOrchestrator
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @GetMapping("/cleanup/{opintooikeusId}")
    fun cleanupByOpintooikeusId(@PathVariable opintooikeusId: Long): ResponseEntity<String> {
        // Clears the content of a single opintooikeus, if it is eligible for cleanup.
        try {
            cleanupOrchestrator.clearContent(opintooikeusId)
            return ResponseEntity.ok("Cleanup completed for opintooikeus with id: $opintooikeusId")
        } catch (exception: Exception) {
            log.error("Cleanup failed for opintooikeus with id: $opintooikeusId", exception)
            throw exception
        }
    }

    @GetMapping("/cleanup")
    fun cleanup(@RequestParam("size", defaultValue = "500") size: Int): ResponseEntity<String> {
        // Clears the content of at most [size] expired opintooikeus.
        try {
            cleanupOrchestrator.clearExpiredOpintooikeusContent(size)
            return ResponseEntity.ok("Cleanup completed for expired opintooikeus content")
        } catch (exception: Exception) {
            log.error("Cleanup failed for expired opintooikeus content", exception)
            throw exception
        }
    }


}
