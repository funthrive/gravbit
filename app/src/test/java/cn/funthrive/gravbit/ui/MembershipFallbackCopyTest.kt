package cn.funthrive.gravbit.ui

import cn.funthrive.gravbit.net.Api
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MembershipFallbackCopyTest {

    @Test
    fun `missing configuration displays no guessed benefits or prices`() {
        assertTrue(buildBenefitRows(null).isEmpty())
    }

    @Test
    fun `empty server benefits preserve only server perks`() {
        val plans = Api.MembershipPlans(
            enabled = true,
            name = "Gravbit 会员",
            monthly = Api.MembershipPrice(6_000_000, "6.00"),
            annualPrice = Api.MembershipPrice(45_000_000, "45.00"),
            annualMonthlyEquivalent = "3.75",
            benefits = emptyList(),
            perks = listOf(Api.MembershipPerk("daily_grant", "每日临时余额", "￥0.18", "￥0.18")),
            notes = "",
        )

        assertEquals(listOf("每日临时余额"), buildBenefitRows(plans).map { it.title })
        assertTrue(buildBenefitRows(plans.copy(perks = emptyList())).isEmpty())
    }
}
