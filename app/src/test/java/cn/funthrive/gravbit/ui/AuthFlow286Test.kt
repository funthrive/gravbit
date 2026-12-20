package cn.funthrive.gravbit.ui

import cn.funthrive.gravbit.R
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * #285/#286：注册一页一项步骤生成、会员页单行、分享短文案、找回手机号契约。
 */
class AuthFlow286Test {

    // ---- #286② 注册步骤序列（按 config 动态） ----

    @Test
    fun `steps production config phone required email optional no invite`() {
        val steps = registerSteps(
            inviteRequired = false,
            phoneOn = true, phoneRequired = true,
            emailOn = true, emailRequired = false,
        )
        assertEquals(listOf(RegStep.Phone, RegStep.PhoneCode, RegStep.Password), steps)
    }

    @Test
    fun `steps invite required comes first`() {
        val steps = registerSteps(
            inviteRequired = true,
            phoneOn = true, phoneRequired = true,
            emailOn = false, emailRequired = false,
        )
        assertEquals(listOf(RegStep.Invite, RegStep.Phone, RegStep.PhoneCode, RegStep.Password), steps)
    }

    @Test
    fun `steps email only config uses email path`() {
        val steps = registerSteps(
            inviteRequired = false,
            phoneOn = false, phoneRequired = false,
            emailOn = true, emailRequired = true,
        )
        assertEquals(listOf(RegStep.Email, RegStep.EmailCode, RegStep.Password), steps)
    }

    @Test
    fun `steps both required keeps both method pairs`() {
        val steps = registerSteps(
            inviteRequired = false,
            phoneOn = true, phoneRequired = true,
            emailOn = true, emailRequired = true,
        )
        assertEquals(
            listOf(RegStep.Phone, RegStep.PhoneCode, RegStep.Email, RegStep.EmailCode, RegStep.Password),
            steps,
        )
    }

    @Test
    fun `steps all optional prefers phone as main path`() {
        val steps = registerSteps(
            inviteRequired = false,
            phoneOn = true, phoneRequired = false,
            emailOn = true, emailRequired = false,
        )
        assertEquals(listOf(RegStep.Phone, RegStep.PhoneCode, RegStep.Password), steps)
    }

    @Test
    fun `steps all optional phone off falls back to email`() {
        val steps = registerSteps(
            inviteRequired = false,
            phoneOn = false, phoneRequired = false,
            emailOn = true, emailRequired = false,
        )
        assertEquals(listOf(RegStep.Email, RegStep.EmailCode, RegStep.Password), steps)
    }

    @Test
    fun `steps always end with password`() {
        for (phoneOn in listOf(true, false)) {
            for (emailOn in listOf(true, false)) {
                val steps = registerSteps(false, phoneOn, false, emailOn, false)
                assertEquals("last step must be Password", RegStep.Password, steps.last())
                assertTrue(steps.isNotEmpty())
            }
        }
    }

    // ---- #286① 会员页顶部单行（原三行语义重复收为一行） ----

    @Test
    fun `member header line three states`() {
        assertEquals("已开通 · 至 2026-12-25", memberHeaderLine(true, "2026-12-25T00:00:00Z"))
        assertEquals("已开通", memberHeaderLine(true, null))
        assertEquals("已开通", memberHeaderLine(true, ""))
        assertEquals("未开通", memberHeaderLine(false, "2026-12-25T00:00:00Z"))
        assertEquals("未开通", memberHeaderLine(false, null))
    }

    // ---- #291 邀请文案定版（属主最终版，web #290 同文案） ----

    @Test
    fun `invite share text matches owner final copy`() {
        val t = inviteShareText(invitationStrings(Locale.CHINA), "https://chatbot.funthrive.cn/register?ref=abc", "2.75")
        assertEquals(
            "我在用 Gravbit 的 AI 对话服务，快来一起体验吧。通过我的链接注册，立得 ￥2.75 体验金（新用户限一次）。\n" +
                "https://chatbot.funthrive.cn/register?ref=abc",
            t,
        )
    }

    @Test
    fun `invite share text bans old copy and carries new phrases`() {
        val t = inviteShareText(invitationStrings(Locale.CHINA), "https://x?ref=abc", "4.00")
        assertFalse("旧首句禁入", t.contains("邀请你一起用"))
        assertFalse("旧奖励句禁入", t.contains("你完成首次对话后，我也得"))
        assertFalse("不可提现禁入", t.contains("提现"))
        assertTrue("新句·快来一起体验吧", t.contains("快来一起体验吧"))
        assertTrue("新句·新用户限一次", t.contains("新用户限一次"))
        assertTrue("新句·体验金", t.contains("体验金"))
        assertTrue(t.contains("￥4 体验金"))
    }

    @Test
    fun `invite share omits the offer when the bonus is absent or disabled`() {
        val url = "https://x?ref=abc"
        for (amount in listOf(null, "", "0.00", "-2.00", "null")) {
            val text = inviteShareText(invitationStrings(Locale.CHINA), url, amount)
            assertFalse(text.contains("体验金"))
            assertTrue(text.endsWith("\n$url"))
        }
    }

    @Test
    fun invitationUsesEnglishResourcesWithoutChangingLinkOrCredit() {
        val url = "https://x.example/register?ref=offline-fixture"
        val text = inviteShareText(invitationStrings(Locale.US), url, "2.75")
        assertTrue(text.startsWith("I use Gravbit for AI chat."))
        assertTrue(text.contains("2.75"))
        assertTrue(text.contains("once per new user"))
        assertTrue(text.endsWith("\n$url"))
        assertFalse(inviteShareText(invitationStrings(Locale.US), url, "0").contains("trial credit"))
    }

    private fun invitationStrings(locale: Locale): InterfaceStrings {
        val qualifier = if (locale.language == "zh") "values-zh" else "values"
        val relative = "src/main/res/$qualifier/ui_export_strings.xml"
        val source = listOf(File(relative), File("app/$relative")).first { it.isFile }
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(source)
        val segments = document.getElementsByTagName("string")
        val strings = (0 until segments.length).associate { index ->
            val element = segments.item(index) as org.w3c.dom.Element
            element.getAttribute("name") to element.textContent
        }
        val names = mapOf(
            R.string.export_ui_invite_existing_text to "export_ui_invite_existing_text",
            R.string.export_ui_invite_share_credit to "export_ui_invite_share_credit",
        )
        return InterfaceStrings { id, params ->
            String.format(locale, strings.getValue(names.getValue(id)), *params)
        }
    }

    // ---- #285 找回：手机/邮箱 identifier 分支 ----

    @Test
    fun `reset identifier branch phone vs email`() {
        assertTrue(cn.funthrive.gravbit.net.Api.isPhoneIdentifier("13800005678"))
        assertTrue(cn.funthrive.gravbit.net.Api.isPhoneIdentifier(" 13800005678 "))
        assertFalse("email must route to email branch", cn.funthrive.gravbit.net.Api.isPhoneIdentifier("User@Example.COM"))
        assertFalse(cn.funthrive.gravbit.net.Api.isPhoneIdentifier("12300005678"))
    }

    @Test
    fun `phone re matches mainland numbers only`() {
        assertTrue(cn.funthrive.gravbit.net.Api.PHONE_RE.matches("13800005678"))
        assertTrue(cn.funthrive.gravbit.net.Api.PHONE_RE.matches(" 19912345678 ".trim()))
        assertFalse(cn.funthrive.gravbit.net.Api.PHONE_RE.matches("12300005678"))
        assertFalse(cn.funthrive.gravbit.net.Api.PHONE_RE.matches("1380000567"))
        assertFalse(cn.funthrive.gravbit.net.Api.PHONE_RE.matches("user@example.com"))
    }
}
