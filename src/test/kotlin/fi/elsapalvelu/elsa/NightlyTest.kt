package fi.elsapalvelu.elsa

import org.junit.jupiter.api.Tag

/**
 * Runs the test only in the nightly pipeline (`./gradlew nightlyTests`), not on every commit.
 * Use for tests that are slow or create data in external systems.
 */
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
@Tag(NIGHTLY_TEST_TAG)
annotation class NightlyTest

const val NIGHTLY_TEST_TAG = "nightly"
