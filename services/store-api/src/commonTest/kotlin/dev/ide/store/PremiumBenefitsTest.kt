package dev.ide.store

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PremiumBenefitsTest {

    private val now = "2026-12-13T12:00:00Z"

    private fun grant(
        key: String,
        startsAt: String = "2026-01-01T00:00:00Z",
        expiresAt: String? = null,
        revokedAt: String? = null,
    ) = PublisherEntitlement(
        id = "grant-$key",
        featureKey = key,
        grantSource = "admin",
        startsAt = startsAt,
        expiresAt = expiresAt,
        revokedAt = revokedAt,
    )

    @Test
    fun verifiedAccountHoldsCoreBundleWithoutGrants() {
        assertTrue(PremiumBenefits.hasBenefit(emptyList(), verified = true, "ad_free", now))
        assertTrue(PremiumBenefits.hasBenefit(emptyList(), verified = true, "ai_points_bonus", now))
        assertTrue(PremiumBenefits.hasBenefit(emptyList(), verified = true, "priority_review", now))
    }

    @Test
    fun verifiedAccountDoesNotAutomaticallyHoldNonCoreBenefits() {
        assertFalse(PremiumBenefits.hasBenefit(emptyList(), verified = true, "team_management", now))
        assertFalse(PremiumBenefits.hasBenefit(emptyList(), verified = true, "developer_api", now))
        assertFalse(PremiumBenefits.hasBenefit(emptyList(), verified = true, "github_sync", now))
    }

    @Test
    fun unverifiedAccountHoldsNothingWithoutGrants() {
        assertFalse(PremiumBenefits.hasBenefit(emptyList(), verified = false, "ad_free", now))
        assertEquals(emptyList(), PremiumBenefits.activeKeys(emptyList(), verified = false, now))
    }

    @Test
    fun activeGrantHoldsBenefitForUnverifiedAccount() {
        val grants = listOf(grant("team_management"))
        assertTrue(PremiumBenefits.hasBenefit(grants, verified = false, "team_management", now))
    }

    @Test
    fun revokedExpiredAndFutureGrantsDoNotHold() {
        assertFalse(
            PremiumBenefits.hasBenefit(
                listOf(grant("ad_free", revokedAt = "2026-06-01T00:00:00Z")),
                verified = false, "ad_free", now,
            ),
        )
        assertFalse(
            PremiumBenefits.hasBenefit(
                listOf(grant("ad_free", expiresAt = "2026-12-01T00:00:00Z")),
                verified = false, "ad_free", now,
            ),
        )
        assertFalse(
            PremiumBenefits.hasBenefit(
                listOf(grant("ad_free", startsAt = "2027-01-01T00:00:00Z")),
                verified = false, "ad_free", now,
            ),
        )
    }

    @Test
    fun activeKeysFollowCatalogueOrder() {
        val grants = listOf(grant("github_sync"), grant("advanced_analytics"))
        assertEquals(
            listOf("ad_free", "ai_points_bonus", "premium_profile"),
            PremiumBenefits.activeKeys(grants, verified = true, now).take(3),
        )
        val active = PremiumBenefits.activeKeys(grants, verified = true, now)
        assertTrue(active.indexOf("advanced_analytics") < active.indexOf("github_sync"))
    }

    @Test
    fun humanizeNeverShowsRawSnakeCase() {
        assertEquals("Ai points bonus", PremiumBenefits.humanize("ai_points_bonus"))
        assertEquals("Ad free", PremiumBenefits.humanize("ad_free"))
        assertEquals("x", PremiumBenefits.humanize("x"))
    }
}
