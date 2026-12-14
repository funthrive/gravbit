package cn.funthrive.gravbit.net

import org.json.JSONObject

/** 账户接口（/api/v1 前缀 + 注册表单过渡端点） */
// 注意：Kotlin 块注释可嵌套，注释文案里不能出现 "/*"（如 "/api/v1/*" 会开一个嵌套注释吞掉整个文件）
object Api {

    /** 11 位大陆手机号（#285：找回/重置 identifier 分支判定用） */
    internal val PHONE_RE = Regex("""^1[3-9]\d{9}$""")

    sealed class Result<out T> {
        data class Ok<T>(val data: T) : Result<T>()
        data class Err(val status: Int, val code: String, val message: String) : Result<Nothing>()
    }

    data class Me(
        val id: String,
        val email: String,
        val role: String,
        val balanceMicro: Long,
        val createdAt: String,
        val nickname: String,
        val avatarUrl: String,
        val payRef: String = "",
        val phone: String = "",
        val emailVerified: Boolean = false,
        /** #156：服务端 UID 展示号；普通账号为 null/空。 */
        val uidNo: String = "",
    )

    /** 侧栏展示名（属主定案）：nickname 优先，缺省邮箱前缀 */
    fun displayName(me: Me?): String = when {
        me == null -> ""
        me.nickname.isNotBlank() -> me.nickname
        me.phone.isNotBlank() -> me.phone
        else -> me.email.substringBefore('@')
    }

    // —— #184 会员展示（gate #181；先展示不接支付） ——
    data class MembershipPrice(val priceMicro: Long, val priceDisplay: String)
    data class MembershipBenefit(val id: String, val title: String, val desc: String)

    /** #198：结构化计费项权益（仅 enabled 项；normal/member_display 为 gate 实时计算的展示文本）。 */
    data class MembershipPerk(
        val item: String,
        val title: String,
        val normalDisplay: String,
        val memberDisplay: String,
    )
    data class MembershipPlans(
        val enabled: Boolean,
        val name: String,
        val monthly: MembershipPrice?,
        val annualPrice: MembershipPrice?,
        val annualMonthlyEquivalent: String,
        val benefits: List<MembershipBenefit>,
        val perks: List<MembershipPerk>,
        val notes: String,
    )
    data class MembershipStatus(
        val active: Boolean,
        val plan: String?,
        val expiresAt: String?,
    )

    private fun parseMembershipPrice(o: JSONObject?): MembershipPrice? {
        if (o == null) return null
        val display = o.optString("price_display").trim()
        val amount = o.optLong("price_micro", 0L)
        if (display.isBlank() || amount <= 0L) return null
        return MembershipPrice(
            priceMicro = amount,
            priceDisplay = display,
        )
    }

    /** 缺少价格的档位暂停下单，其余档位按服务端配置展示。 */
    fun membershipPlans(): Result<MembershipPlans> {
        val resp = Http.requestJson("/api/v1/membership/plans")
        if (resp.status != 200) {
            val (code, msg) = Http.errorBody(resp)
            return Result.Err(resp.status, code, msg)
        }
        return try {
            val o = JSONObject(resp.text())
            val annual = o.optJSONObject("annual")
            val benefits = ArrayList<MembershipBenefit>()
            o.optJSONArray("benefits")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val b = arr.optJSONObject(i) ?: continue
                    val title = b.optString("title").trim()
                    if (title.isBlank()) continue
                    benefits.add(MembershipBenefit(b.optString("id"), title, b.optString("desc")))
                }
            }
            // #198：结构化 perks（仅 enabled 项由 gate 下发；缺字段/畸形逐行跳过，不整体失败）
            val perks = ArrayList<MembershipPerk>()
            o.optJSONArray("perks")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val p = arr.optJSONObject(i) ?: continue
                    val item = p.optString("item")
                    if (item == "daily_grant" && p.optLong("grant_tokens", 0L) <= 0L) continue
                    val title = p.optString("title").trim()
                    if (title.isBlank()) continue
                    perks.add(
                        MembershipPerk(
                            item = item,
                            title = title,
                            normalDisplay = p.optString("normal_display").trim(),
                            memberDisplay = p.optString("member_display").trim(),
                        ),
                    )
                }
            }
            Result.Ok(
                MembershipPlans(
                    enabled = o.optBoolean("enabled"),
                    name = o.optString("name").trim().ifBlank { "Gravbit 会员" },
                    monthly = parseMembershipPrice(o.optJSONObject("monthly")),
                    annualPrice = parseMembershipPrice(annual),
                    annualMonthlyEquivalent = annual?.optString("monthly_equivalent_display")?.trim().orEmpty(),
                    benefits = benefits,
                    perks = perks,
                    notes = o.optString("notes"),
                ),
            )
        } catch (e: Exception) {
            Result.Err(resp.status, "BAD_RESPONSE", e.message ?: "响应解析失败")
        }
    }

    /** GET /api/v1/me/membership；失败按未开通处理。 */
    fun membershipStatus(): Result<MembershipStatus> {
        val resp = Http.requestJson("/api/v1/me/membership")
        if (resp.status != 200) {
            val (code, msg) = Http.errorBody(resp)
            return Result.Err(resp.status, code, msg)
        }
        return try {
            val o = JSONObject(resp.text())
            val planObj = o.optJSONObject("plan")
            val plan = when {
                o.isNull("plan") -> null
                planObj != null -> planObj.optString("name").ifBlank { null }
                else -> o.optString("plan").ifBlank { null }
            }
            Result.Ok(
                MembershipStatus(
                    active = o.optBoolean("active", false),
                    plan = plan,
                    expiresAt = if (o.isNull("expires_at")) null else o.optString("expires_at").ifBlank { null },
                ),
            )
        } catch (e: Exception) {
            Result.Err(resp.status, "BAD_RESPONSE", e.message ?: "响应解析失败")
        }
    }

    /** #218：会员购买下单（channel 'page'|'wap'；返回支付宝收银台 pay_url）。 */
    data class MembershipOrder(val orderId: String, val plan: String, val payUrl: String)

    fun membershipOrder(plan: String, channel: String = "wap"): Result<MembershipOrder> {
        val body = org.json.JSONObject().put("plan", plan).put("channel", channel).toString()
        val resp = Http.requestJson("/api/v1/membership/order", "POST", body)
        if (resp.status != 200) {
            val (code, msg) = Http.errorBody(resp)
            return Result.Err(resp.status, code, msg)
        }
        return try {
            val o = JSONObject(resp.text())
            val orderId = o.optString("order_id").ifBlank {
                o.optJSONObject("order")?.optString("id") ?: ""
            }
            val payUrl = o.optString("pay_url").ifBlank { o.optString("payUrl") }
            if (orderId.isBlank() || payUrl.isBlank()) {
                return Result.Err(resp.status, "BAD_RESPONSE", "下单响应缺少订单信息")
            }
            Result.Ok(
                MembershipOrder(
                    orderId = orderId,
                    plan = o.optJSONObject("order")?.optString("plan") ?: plan,
                    payUrl = payUrl,
                ),
            )
        } catch (e: Exception) {
            Result.Err(resp.status, "BAD_RESPONSE", e.message ?: "响应解析失败")
        }
    }

    /** GET /api/v1/me：会话校验。401 → Err(401)（调用方据此回登录页） */
    fun me(sessionCookie: String? = null): Result<Me> {
        val resp = Http.request("/api/v1/me", sessionCookie = sessionCookie)
        if (resp.status == 401) return Result.Err(401, "UNAUTHORIZED", "未登录")
        if (resp.status != 200) {
            val (code, msg) = Http.errorBody(resp)
            return Result.Err(resp.status, code, msg)
        }
        return try {
            val o = JSONObject(resp.text())
            Result.Ok(
                Me(
                    id = o.getString("id"),
                    email = if (o.isNull("email")) "" else o.optString("email", ""),
                    role = o.optString("role", "member"),
                    balanceMicro = o.optLong("balance_micro", 0L),
                    createdAt = o.optString("created_at", ""),
                    nickname = if (o.isNull("nickname")) "" else o.optString("nickname", ""),
                    avatarUrl = if (o.isNull("avatar_url")) "" else o.optString("avatar_url", ""),
                    payRef = o.optString("pay_ref", ""),
                    phone = if (o.isNull("phone")) "" else o.optString("phone", ""),
                    emailVerified = o.optBoolean("email_verified", false),
                    uidNo = if (o.isNull("uid_no")) "" else o.optString("uid_no", ""),
                )
            )
        } catch (e: Exception) {
            Result.Err(resp.status, "BAD_RESPONSE", e.message ?: "响应解析失败")
        }
    }

    /** POST /api/v1/auth/login {identifier,password}；identifier=邮箱或手机号；同时带 email 兼容旧端点 */
    fun login(identifier: String, password: String): Result<Unit> {
        val id = identifier.trim()
        val j = JSONObject().put("identifier", id).put("password", password)
        if (id.contains('@')) j.put("email", id)
        val body = j.toString()
        val resp = Http.requestJson("/api/v1/auth/login", "POST", body)
        return when {
            resp.status == 200 -> Result.Ok(Unit)
            else -> {
                val (code, msg) = Http.errorBody(resp)
                Result.Err(resp.status, code, msg.ifBlank { "邮箱或密码不正确" })
            }
        }
    }

    /** POST /api/v1/auth/logout：清服务端会话并下发清 Cookie */
    fun logout(sessionCookie: String? = null): Result<Unit> {
        val resp = Http.request(
            "/api/v1/auth/logout", "POST", bodyBytes = "{}".toByteArray(Charsets.UTF_8),
            contentType = "application/json; charset=utf-8", sessionCookie = sessionCookie,
        )
        return if (resp.status == 200) Result.Ok(Unit)
        else Result.Err(resp.status, "UNKNOWN", "HTTP ${resp.status}")
    }

    /**
     * POST /api/v1/auth/send-code {channel,email?|phone?,purpose,invite_code?}：
     * 返回冷却秒数；phone 不返码。
     */
    fun sendCode(
        channel: String,
        email: String?,
        phone: String?,
        purpose: String,
        inviteCode: String? = null,
    ): Result<Int> {
        val j = JSONObject().put("channel", channel).put("purpose", purpose)
        if (!email.isNullOrBlank()) j.put("email", email.trim())
        if (!phone.isNullOrBlank()) j.put("phone", phone.trim())
        if (!inviteCode.isNullOrBlank()) j.put("invite_code", inviteCode.trim())
        val body = j.toString()
        val resp = Http.requestJson("/api/v1/auth/send-code", "POST", body)
        return when {
            resp.status == 200 -> {
                val cooldown = try {
                    JSONObject(resp.text()).optInt("cooldown", 60)
                } catch (_: Exception) {
                    60
                }
                Result.Ok(cooldown)
            }
            else -> {
                val (code, msg) = Http.errorBody(resp)
                Result.Err(resp.status, code, msg.ifBlank { "发送失败，请稍后重试" })
            }
        }
    }

    /** 旧调用位兼容：默认 email 通道。 */
    fun sendCode(email: String, purpose: String, inviteCode: String? = null): Result<Int> =
        sendCode("email", email, null, purpose, inviteCode)

    /**
     * POST /api/v1/auth/register：统一认证 JSON 注册。
     * 按配置只带实际使用的字段；成功 Set-Cookie 自动保存。
     */
    fun registerJson(
        email: String?,
        emailCode: String?,
        phone: String?,
        phoneCode: String?,
        qqTicket: String?,
        password: String,
        inviteCode: String?,
        age14: Boolean = true,
    ): Result<Unit> {
        val j = JSONObject().put("password", password)
        if (!email.isNullOrBlank()) j.put("email", email.trim())
        if (!emailCode.isNullOrBlank()) j.put("email_code", emailCode.trim())
        if (!phone.isNullOrBlank()) j.put("phone", phone.trim())
        if (!phoneCode.isNullOrBlank()) j.put("phone_code", phoneCode.trim())
        if (!qqTicket.isNullOrBlank()) j.put("qq_ticket", qqTicket.trim())
        if (!inviteCode.isNullOrBlank()) j.put("invite_code", inviteCode.trim())
        j.put("age14", age14)
        val resp = Http.requestJson("/api/v1/auth/register", "POST", j.toString())
        return if (resp.status in 200..299) Result.Ok(Unit)
        else {
            val (code, msg) = Http.errorBody(resp)
            Result.Err(resp.status, code, msg.ifBlank { "注册失败，请稍后重试" })
        }
    }

    /**
     * 注册（过渡：CONTRACT §2 表单端点 POST /register，302=成功；JSON 端点就绪后切换）。
     * 失败返回服务端 HTML 错误文案（.msg 提取）；成功 Set-Cookie 已自动保存。
     */
    fun registerForm(inviteCode: String?, email: String, emailCode: String, password: String): Result<Unit> {
        val form = buildMap {
            if (!inviteCode.isNullOrBlank()) put("invite_code", inviteCode.trim())
            put("email", email.trim())
            put("email_code", emailCode.trim())
            put("password", password)
        }
        val resp = Http.requestForm("/register", form)
        return when {
            resp.status == 302 -> Result.Ok(Unit)
            resp.status == 200 -> {
                val msg = Http.htmlMsg(resp.text())
                Result.Err(200, "BAD_REQUEST", msg ?: "注册失败，请检查后重试")
            }
            else -> {
                val (code, msg) = Http.errorBody(resp)
                Result.Err(resp.status, code, msg.ifBlank { "注册失败，请稍后重试" })
            }
        }
    }

    /** POST /api/v1/auth/reset {email,code,password} */
    fun reset(email: String, code: String, password: String): Result<Unit> =
        resetIdentifier(email, code, password)

    /**
     * #285：POST /api/v1/auth/reset——identifier 邮箱或手机号（gate #284 手机分支：
     * {phone,code,password}；不枚举=未注册/码错统一「验证码不正确」）。
     */
    fun resetIdentifier(identifier: String, code: String, password: String): Result<Unit> {
        val id = identifier.trim()
        val phone = isPhoneIdentifier(id)
        val body = JSONObject()
            .put(if (phone) "phone" else "email", if (phone) id else id.lowercase())
            .put("code", code.trim())
            .put("password", password)
            .toString()
        val resp = Http.requestJson("/api/v1/auth/reset", "POST", body)
        return when {
            resp.status == 200 -> Result.Ok(Unit)
            else -> {
                val (code2, msg) = Http.errorBody(resp)
                Result.Err(resp.status, code2, msg.ifBlank { "重置失败，请检查验证码" })
            }
        }
    }

    /** #285：identifier 是否手机号（手机号→phone 字段；邮箱→email 小写；分支判定供单测）。 */
    internal fun isPhoneIdentifier(identifier: String): Boolean = PHONE_RE.matches(identifier.trim())

    /**
     * #285：POST /api/v1/auth/reset/phone/code {phone}（gate #284；purpose=reset_phone 独立；
     * 不枚举=未注册同样成功语义）；返回冷却秒。
     */
    fun sendPhoneResetCode(phone: String): Result<Int> {
        val body = JSONObject().put("phone", phone.trim()).toString()
        val resp = Http.requestJson("/api/v1/auth/reset/phone/code", "POST", body)
        return when {
            resp.status == 200 -> Result.Ok(
                try {
                    JSONObject(resp.text()).optInt("cooldown", 60)
                } catch (_: Exception) {
                    60
                },
            )
            else -> {
                val (code, msg) = Http.errorBody(resp)
                Result.Err(resp.status, code, msg.ifBlank { "发送失败，请稍后重试" })
            }
        }
    }

    data class Balance(
        val balanceMicro: Long,
        val balanceDisplay: String,
        val todayCostDisplay: String,
        val totalCostDisplay: String,
        val tokensTodayDisplay: String?,
        val tokensTotalDisplay: String?,
        // #342：每日赠送的 Flash Token 余量及其到期时间（epoch 毫秒）。
        val tempFlashTokens: Long,
        val tempExpiresMs: Long,
    )

    /** POST /api/v1/me/email/send-code {email}：登录用户绑定邮箱验证码。 */
    fun sendBindEmailCode(email: String): Result<Int> {
        val body = JSONObject().put("email", email.trim()).toString()
        val resp = Http.requestJson("/api/v1/me/email/send-code", "POST", body)
        if (resp.status != 200) {
            val (code, msg) = Http.errorBody(resp)
            return Result.Err(resp.status, code, msg)
        }
        return try {
            val o = JSONObject(resp.text())
            Result.Ok(o.optInt("cooldown", 60))
        } catch (e: Exception) {
            Result.Err(resp.status, "BAD_RESPONSE", e.message ?: "响应解析失败")
        }
    }

    /** POST /api/v1/me/email/bind {email,code}：绑定/更换邮箱；成功返回新邮箱。 */
    fun bindEmail(email: String, code: String): Result<String> {
        val body = JSONObject()
            .put("email", email.trim())
            .put("code", code.trim())
            .toString()
        val resp = Http.requestJson("/api/v1/me/email/bind", "POST", body)
        if (resp.status != 200) {
            val (c, msg) = Http.errorBody(resp)
            return Result.Err(resp.status, c, msg)
        }
        return try {
            val o = JSONObject(resp.text())
            Result.Ok(o.optString("email", email.trim()))
        } catch (e: Exception) {
            Result.Err(resp.status, "BAD_RESPONSE", e.message ?: "响应解析失败")
        }
    }

    /** GET /api/v1/me/balance：展示一律用服务端 display 串，不本地换算 */
    fun balance(): Result<Balance> {
        val resp = Http.requestJson("/api/v1/me/balance")
        if (resp.status == 401) return Result.Err(401, "UNAUTHORIZED", "请先登录")
        if (resp.status != 200) {
            val (code, msg) = Http.errorBody(resp)
            return Result.Err(resp.status, code, msg)
        }
        return try {
            val o = JSONObject(resp.text())
            Result.Ok(
                Balance(
                    balanceMicro = o.optLong("balance_micro", 0L),
                    balanceDisplay = o.optString("balance_display", "—"),
                    todayCostDisplay = o.optString("today_cost_display", "—"),
                    totalCostDisplay = o.optString("total_cost_display", "—"),
                    tokensTodayDisplay = o.optString("tokens_today_display", "").ifBlank { null },
                    tokensTotalDisplay = o.optString("tokens_total_display", "").ifBlank { null },
                    tempFlashTokens = o.optLong("temp_flash_tokens", 0L),
                    tempExpiresMs = when (val v = o.opt("temp_expires_at")) {
                        is Number -> v.toLong()
                        is String -> v.trim().toLongOrNull()
                            ?: cn.funthrive.gravbit.chat.Archive.parseIso(v.trim())
                        else -> 0L
                    },
                )
            )
        } catch (e: Exception) {
            Result.Err(resp.status, "BAD_RESPONSE", e.message ?: "响应解析失败")
        }
    }

    /** #204：GET /api/v1/me/usage——最近用量行（gate 上限 500 行），统计页本地聚合。 */
    data class UsageRow(
        val at: String,
        val model: String,
        val tokensTotal: Long,
        val tokensDisplay: String,
        val costMicro: Long,
        val costDisplay: String,
        val peak: Boolean,
        val client: String,
        val grantTokens: Long = 0L,
    )

    fun usageRows(): Result<List<UsageRow>> {
        val resp = Http.requestJson("/api/v1/me/usage")
        if (resp.status != 200) {
            val (code, msg) = Http.errorBody(resp)
            return Result.Err(resp.status, code, msg)
        }
        return try {
            val arr = JSONObject(resp.text()).optJSONArray("rows") ?: org.json.JSONArray()
            val list = ArrayList<UsageRow>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                list.add(
                    UsageRow(
                        at = o.optString("at"),
                        model = o.optString("model"),
                        tokensTotal = o.optLong("tokens_total", 0L),
                        tokensDisplay = o.optString("tokens_display", "—"),
                        costMicro = o.optLong("cost_micro", 0L),
                        costDisplay = o.optString("cost_display", "—"),
                        peak = o.optInt("peak", 0) == 1,
                        client = o.optString("client"),
                        grantTokens = o.optLong("grant_tokens", 0L),
                    ),
                )
            }
            Result.Ok(list)
        } catch (e: Exception) {
            Result.Err(resp.status, "BAD_RESPONSE", e.message ?: "响应解析失败")
        }
    }

    /**
     * 邀请好友（平台模式）：
     * GET  返回当前有效链接；无链接时服务端以空 url 或 404 表示。
     * POST 建链/复用当前链接。
     * 使用服务端展示金额，累计奖励和单次规则分别读取。
     */
    data class Invite(
        val url: String,
        val invitedCount: Int,
        val rewardMicro: Long,
        val rewardDisplay: String,
        val unlimited: Boolean,
        val validCount: Int = -1,
        val pendingCount: Int = -1,
        val maxInvites: Int = -1,
        val cappedCount: Int = -1,
        val signupBonusDisplay: String = "",
        val inviterRewardDisplay: String = "",
    )

    /** 兼容 live `{link:{...}}` 与旧顶层 `{url,...}` 两种形状。 */
    private fun inviteFrom(raw: JSONObject): Invite {
        val o = raw.optJSONObject("link") ?: raw
        return Invite(
            url = o.optString("url", "").trim(),
            invitedCount = o.optInt("invited_count", o.optInt("used_count", 0)),
            rewardMicro = o.optLong("reward_micro", 0L),
            rewardDisplay = o.optString("reward_display", "").trim(),
            unlimited = o.optBoolean("unlimited", false),
            validCount = if (o.has("valid_count")) o.optInt("valid_count") else -1,
            pendingCount = if (o.has("pending_count")) o.optInt("pending_count") else -1,
            maxInvites = o.optInt("max_invites", -1),
            cappedCount = if (o.has("capped_count")) o.optInt("capped_count") else -1,
            signupBonusDisplay = o.optString("signup_bonus_display", "").trim(),
            inviterRewardDisplay = o.optString("inviter_reward_display", "").trim(),
        )
    }

    private fun inviteResult(resp: Http.Resp): Result<Invite> {
        if (resp.status in 200..299) {
            return try {
                Result.Ok(inviteFrom(JSONObject(resp.text())))
            } catch (e: Exception) {
                Result.Err(resp.status, "BAD_RESPONSE", e.message ?: "邀请信息解析失败")
            }
        }
        if (resp.status == 404) return Result.Ok(Invite("", 0, 0L, "", false))
        if (resp.status == 0) return Result.Err(0, "NETWORK", "网络不可用，请稍后重试")
        if (resp.status == 401) return Result.Err(401, "UNAUTHORIZED", "登录状态已失效")
        val (code, msg) = Http.errorBody(resp)
        return Result.Err(resp.status, code, msg.ifBlank { "邀请链接获取失败，请重试" })
    }

    /** 本地自测：live {link:{...}}、旧顶层、link:null 三种形状解析。 */
    internal fun selftestInviteParse(): String {
        val live = inviteFrom(
            JSONObject(
                """{"link":{"url":"https://chatbot.gravbit.invalid/register?invite=ABC","invited_count":2,"reward_micro":2000000,"reward_display":"2.00","unlimited":true}}""",
            ),
        )
        val legacy = inviteFrom(
            JSONObject("""{"url":"https://chatbot.gravbit.invalid/register?invite=OLD","used_count":1,"reward_micro":1000000,"reward_display":"1.00"}"""),
        )
        val none = inviteFrom(JSONObject("""{"link":null}"""))
        val ok = live.url.endsWith("ABC") && live.invitedCount == 2 && live.rewardDisplay == "2.00" && live.unlimited &&
            legacy.invitedCount == 1 && legacy.rewardDisplay == "1.00" && !legacy.unlimited &&
            none.url.isBlank() && none.invitedCount == 0
        return (if (ok) "PASS" else "FAIL") +
            " live=${live.invitedCount}/${live.rewardDisplay}/${live.unlimited}" +
            " legacy=${legacy.invitedCount}/${legacy.rewardDisplay}" +
            " none=${none.url.ifBlank { "empty" }}"
    }

    /** GET /api/v1/me/invite：当前有效链接/统计；无链接返回空 url（404 亦视为空） */
    fun invite(): Result<Invite> = inviteResult(Http.requestJson("/api/v1/me/invite"))

    /** POST /api/v1/me/invite：建链/复用；返回同一结构 */
    fun createInvite(): Result<Invite> =
        inviteResult(Http.requestJson("/api/v1/me/invite", "POST", "{}"))

    /* ── 支付宝支付：App 走手机网站支付（wap），不再使用电脑 page 收银台 ── */

    data class AppConfig(
        val alipayPage: Boolean,
        val presetsMicro: List<Long>,
        val minMicro: Long,
        val maxMicro: Long,
        val alipayWap: Boolean = false,
        val backupPayUrl: String? = null,
    )

    /** GET /api/v1/config：alipay_page / alipay_wap 兼容布尔/对象/字符串三种下发形态 */
    fun config(): Result<AppConfig> {
        val resp = Http.requestJson("/api/v1/config")
        if (resp.status != 200) {
            val (code, msg) = Http.errorBody(resp)
            return Result.Err(resp.status, code, msg)
        }
        return try {
            val o = JSONObject(resp.text())
            fun flag(v: Any?): Boolean = when (v) {
                is Boolean -> v
                is Number -> v.toInt() != 0
                is String -> v.equals("true", true) || v.equals("available", true) || v.equals("enabled", true)
                is JSONObject -> v.optBoolean("enabled", false) ||
                    v.optString("status").equals("available", true)
                else -> false
            }
            val ap = o.opt("alipay_page")
            var enabled = flag(ap)
            if (!enabled) enabled = o.optBoolean("alipay_page_enabled", false)
            val aw = o.opt("alipay_wap")
            var wapEnabled = flag(aw)
            if (!wapEnabled) wapEnabled = o.optBoolean("alipay_wap_enabled", false)
            val apObj = ap as? JSONObject
            val awObj = aw as? JSONObject
            val presets = parseMicroArray(awObj, o) ?: parseMicroArray(apObj, o) ?: emptyList()
            val min = (awObj?.optLong("min_micro", 0L) ?: 0L).takeIf { it > 0 }
                ?: (apObj?.optLong("min_micro", 0L) ?: 0L).takeIf { it > 0 }
                ?: o.optLong("alipay_wap_min_micro", 0L).takeIf { it > 0 }
                ?: o.optLong("alipay_page_min_micro", 0L).takeIf { it > 0 }
                ?: o.optLong("alipay_min_micro", 0L).takeIf { it > 0 }
                ?: 0L
            val max = (awObj?.optLong("max_micro", 0L) ?: 0L).takeIf { it > 0 }
                ?: (apObj?.optLong("max_micro", 0L) ?: 0L).takeIf { it > 0 }
                ?: o.optLong("alipay_wap_max_micro", 0L).takeIf { it > 0 }
                ?: o.optLong("alipay_page_max_micro", 0L).takeIf { it > 0 }
                ?: o.optLong("alipay_max_micro", 0L).takeIf { it > 0 }
                ?: 0L
            val validRange = min > 0 && max >= min
            val backupUrl = runCatching { java.net.URI(o.optString("alipay_backup_url")) }.getOrNull()
                ?.takeIf { it.scheme == "https" && it.host == "qr.alipay.com" && it.userInfo == null &&
                    (it.port == -1 || it.port == 443) && !it.path.isNullOrBlank() && it.path != "/" }
            Result.Ok(AppConfig(enabled && validRange, presets.filter { it in min..max }, min, max,
                wapEnabled && validRange, backupUrl?.toString()))
        } catch (e: Exception) {
            Result.Err(resp.status, "BAD_RESPONSE", e.message ?: "响应解析失败")
        }
    }

    private fun parseMicroArray(primary: JSONObject?, fallback: JSONObject): List<Long>? {
        val keys = listOf("presets_micro", "amounts_micro", "preset_amounts_micro")
        for (src in listOfNotNull(primary, fallback)) {
            for (k in keys) {
                val a = src.optJSONArray(k) ?: continue
                val out = ArrayList<Long>()
                for (i in 0 until a.length()) {
                    val v = a.optLong(i, 0L)
                    if (v > 0) out.add(v)
                }
                return out.distinct()
            }
        }
        return null
    }

    data class PayOrder(val id: String, val status: String, val payUrl: String)

    /** POST /api/v1/recharge/alipay/wap {amount_micro}：手机网站支付，返回支付宝 App 可打开的 payUrl */
    fun createAlipayWap(amountMicro: Long): Result<PayOrder> =
        createAlipayOrder("/api/v1/recharge/alipay/wap", amountMicro)

    /** 兼容旧调用位；新 App 流程只使用 createAlipayWap。 */
    fun createAlipayPage(amountMicro: Long): Result<PayOrder> =
        createAlipayOrder("/api/v1/recharge/alipay/page", amountMicro)

    /** #133 手填支付宝订单号（账单详情里的“订单号”trade_no）查询并入账 */
    fun claimAlipayTrade(tradeNo: String): Result<String> {
        val body = JSONObject().put("trade_no", tradeNo.trim()).toString()
        val resp = Http.requestJson("/api/v1/recharge/alipay/claim", "POST", body)
        if (resp.status != 200) {
            val (code, msg) = Http.errorBody(resp)
            return Result.Err(resp.status, code, msg)
        }
        return try {
            val o = JSONObject(resp.text())
            // 兼容顶层 amount_display 与服务端 order.amount_display（#133 实际返回）
            val amount = o.optString("amount_display", "").ifBlank {
                o.optJSONObject("order")?.optString("amount_display", "") ?: ""
            }
            Result.Ok(amount)
        } catch (e: Exception) {
            Result.Err(resp.status, "BAD_RESPONSE", e.message ?: "入账响应异常")
        }
    }

    private fun createAlipayOrder(path: String, amountMicro: Long): Result<PayOrder> {
        val body = JSONObject().put("amount_micro", amountMicro).toString()
        val resp = Http.requestJson(path, "POST", body)
        if (resp.status != 200 && resp.status != 201 && resp.status != 202) {
            val (code, msg) = Http.errorBody(resp)
            return Result.Err(resp.status, code, msg)
        }
        return try {
            val o = JSONObject(resp.text())
            val ord = o.optJSONObject("order")
            val id = firstString(o, "id", "order_id", "out_trade_no")
                ?: ord?.let { firstString(it, "id", "order_id", "out_trade_no") }
                ?: ""
            val url = firstString(o, "pay_url", "payUrl", "url", "checkout_url")
                ?: ord?.let { firstString(it, "pay_url", "payUrl", "url") }
                ?: ""
            val status = firstString(o, "status") ?: ord?.let { firstString(it, "status") } ?: "pending"
            if (url.isBlank()) {
                Result.Err(resp.status, "NO_PAY_URL", "服务端未返回支付链接")
            } else {
                Result.Ok(PayOrder(id, status, absoluteUrl(url)))
            }
        } catch (e: Exception) {
            Result.Err(resp.status, "BAD_RESPONSE", e.message ?: "响应解析失败")
        }
    }

    data class RechargeOrder(
        val id: String,
        val status: String,
        val amountMicro: Long,
        val channel: String,
        val payUrl: String,
    )

    /** GET /api/v1/recharge/orders：返回后轮询用（复用既有订单列表端点） */
    fun rechargeOrders(): Result<List<RechargeOrder>> {
        val resp = Http.requestJson("/api/v1/recharge/orders")
        if (resp.status != 200) {
            val (code, msg) = Http.errorBody(resp)
            return Result.Err(resp.status, code, msg)
        }
        return try {
            val root = JSONObject(resp.text())
            val a = root.optJSONArray("orders") ?: org.json.JSONArray()
            val list = ArrayList<RechargeOrder>(a.length())
            for (i in 0 until a.length()) {
                val o = a.optJSONObject(i) ?: continue
                list.add(
                    RechargeOrder(
                        id = o.optString("id", ""),
                        status = o.optString("status", ""),
                        amountMicro = o.optLong("amount_micro", 0L),
                        channel = o.optString("channel", ""),
                        payUrl = absoluteUrl(o.optString("pay_url", o.optString("payUrl", ""))),
                    )
                )
            }
            Result.Ok(list)
        } catch (e: Exception) {
            Result.Err(resp.status, "BAD_RESPONSE", e.message ?: "响应解析失败")
        }
    }

    private fun firstString(o: JSONObject, vararg keys: String): String? {
        for (k in keys) {
            val v = o.opt(k)
            if (v is String && v.isNotBlank()) return v
        }
        return null
    }

    private fun absoluteUrl(u: String): String {
        if (u.isBlank()) return ""
        if (u.startsWith("http://") || u.startsWith("https://")) return u
        return Http.BASE + if (u.startsWith("/")) u else "/$u"
    }

    /** POST /api/v1/redeem {code}：返回新余额 display；错误码由调用方映射文案 */
    fun redeem(code: String): Result<String> {
        val body = JSONObject().put("code", code.trim()).toString()
        val resp = Http.requestJson("/api/v1/redeem", "POST", body)
        if (resp.status == 200) {
            return try {
                Result.Ok(JSONObject(resp.text()).optString("balance_display", ""))
            } catch (_: Exception) {
                Result.Ok("")
            }
        }
        val (code2, msg) = Http.errorBody(resp)
        return Result.Err(resp.status, code2, msg)
    }

    data class RedeemRecord(
        val amountDisplay: String,
        val note: String,
        val createdAt: String,
        val kind: String = "",
        val grantTokens: Long = 0L,
    )
    /** GET /api/v1/redeem/history：倒序最近记录 */
    fun redeemHistory(): Result<List<RedeemRecord>> {
        val resp = Http.requestJson("/api/v1/redeem/history")
        if (resp.status != 200) {
            val (code, msg) = Http.errorBody(resp)
            return Result.Err(resp.status, code, msg)
        }
        return try {
            val items = JSONObject(resp.text()).optJSONArray("items") ?: org.json.JSONArray()
            val list = ArrayList<RedeemRecord>(items.length())
            for (i in 0 until items.length()) {
                val o = items.optJSONObject(i) ?: continue
                list.add(
                    RedeemRecord(
                        amountDisplay = o.optString("amount_display", "—"),
                        note = o.optString("note", ""),
                        createdAt = o.optString("created_at", ""),
                        kind = o.optString("kind", ""),
                        grantTokens = o.optLong("grant_tokens", 0L),
                    )
                )
            }
            Result.Ok(list)
        } catch (e: Exception) {
            Result.Err(resp.status, "BAD_RESPONSE", e.message ?: "响应解析失败")
        }
    }

    /** GET /api/v1/privacy/notice：字段宽松（notice/text/content） */
    fun privacyNotice(): Result<String> {
        val resp = Http.requestJson("/api/v1/privacy/notice")
        if (resp.status != 200) {
            val (code, msg) = Http.errorBody(resp)
            return Result.Err(resp.status, code, msg)
        }
        return try {
            val o = JSONObject(resp.text())
            Result.Ok(o.optString("notice", o.optString("text", o.optString("content", ""))))
        } catch (e: Exception) {
            Result.Err(resp.status, "BAD_RESPONSE", e.message ?: "响应解析失败")
        }
    }

    /** POST /api/v1/privacy/delete-my-data：始终允许；成功后本地会话库一并清 */
    fun deleteMyData(): Result<Unit> {
        val resp = Http.requestJson("/api/v1/privacy/delete-my-data", "POST", JSONObject().put("confirm", "DELETE").toString())
        return if (resp.status == 200) Result.Ok(Unit)
        else {
            val (code, msg) = Http.errorBody(resp)
            Result.Err(resp.status, code, msg.ifBlank { "操作失败，请稍后重试" })
        }
    }

    /**
     * #304 注销退款报价（GET /api/v1/privacy/delete-account-quote）。
     * 注销时清除赠送余额与 Flash Token，充值余额按订单原路退款。
     * 会员退款按会员期间发放的 Flash Token 扣减。存在 blockers 时不得提交注销。
     */
    data class DeleteQuote(
        val ok: Boolean,
        val blockers: List<String>,
        val giftClearMicro: Long,
        val tempClearFlashTokens: Long,
        val rechargeRefundMicro: Long,
        val membershipRefundMicro: Long,
        val membershipTempDeductMicro: Long,
        val totalRefundMicro: Long,
        val giftClearDisplay: String,
        val rechargeRefundDisplay: String,
        val membershipRefundDisplay: String,
        val membershipTempDeductDisplay: String,
        val totalRefundDisplay: String,
    )

    fun deleteAccountQuote(): Result<DeleteQuote> {
        val resp = Http.requestJson("/api/v1/privacy/delete-account-quote")
        if (resp.status != 200) {
            val (code, msg) = Http.errorBody(resp)
            return Result.Err(resp.status, code, msg.ifBlank { "无法获取注销报价" })
        }
        return try {
            Result.Ok(parseDeleteQuoteResponse(resp.text()))
        } catch (e: Exception) {
            Result.Err(resp.status, "BAD_RESPONSE", e.message ?: "响应解析失败")
        }
    }

    internal fun parseDeleteQuoteResponse(text: String): DeleteQuote {
        val o = JSONObject(text)
        // 报价决定是否可注销，不能把缺失字段默认成零余额。
        if (o.opt("ok") !is Boolean) throw IllegalArgumentException("missing quote status")
        val arr = o.getJSONArray("blockers")
        val blockers = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val value = arr.get(i)
            if (value !is String || value.isBlank()) throw IllegalArgumentException("invalid blocker")
            blockers.add(value)
        }
        val ok = o.getBoolean("ok")
        if (ok != blockers.isEmpty()) throw IllegalArgumentException("inconsistent quote status")
        val amountNames = listOf("gift_clear", "temp_clear", "recharge_refund", "membership_refund", "membership_temp_deduct", "total_refund")
        for (name in amountNames) {
            val value = o.get(name + "_micro")
            val amount = if (value is Number) value.toString().toLongOrNull() else null
            val display = o.get(name + "_display")
            if (amount == null || amount < 0 || display !is String ||
                !Regex("^[0-9]+\\.[0-9]{2,4}$").matches(display)) {
                throw IllegalArgumentException("invalid quote amount")
            }
            val displayMicro = display.toBigDecimal().movePointRight(6)
            if (displayMicro.subtract(java.math.BigDecimal.valueOf(amount)).abs() > java.math.BigDecimal.valueOf(50)) {
                throw IllegalArgumentException("quote display does not match amount")
            }
        }
        val recharge = o.getLong("recharge_refund_micro")
        val membership = o.getLong("membership_refund_micro")
        val total = o.getLong("total_refund_micro")
        if (total < recharge || total - recharge != membership) throw IllegalArgumentException("inconsistent quote total")
        return DeleteQuote(
            ok = ok,
            blockers = blockers,
            giftClearMicro = o.getLong("gift_clear_micro"),
            tempClearFlashTokens = o.optLong("temp_clear_flash_tokens", 0L),
            rechargeRefundMicro = o.getLong("recharge_refund_micro"),
            membershipRefundMicro = o.getLong("membership_refund_micro"),
            membershipTempDeductMicro = o.getLong("membership_temp_deduct_micro"),
            totalRefundMicro = o.getLong("total_refund_micro"),
            giftClearDisplay = o.getString("gift_clear_display"),
            rechargeRefundDisplay = o.getString("recharge_refund_display"),
            membershipRefundDisplay = o.getString("membership_refund_display"),
            membershipTempDeductDisplay = o.getString("membership_temp_deduct_display"),
            totalRefundDisplay = o.getString("total_refund_display"),
        )
    }

    /** POST /api/v1/privacy/delete-my-account：需 confirm=DELETE；余额无需清零（#304 起） */
    fun deleteMyAccount(): Result<Unit> {
        val resp = Http.requestJson("/api/v1/privacy/delete-my-account", "POST", JSONObject().put("confirm", "DELETE").toString())
        return if (resp.status == 200) {
            try {
                if (JSONObject(resp.text()).opt("ok") != true) throw IllegalArgumentException("missing success confirmation")
                Result.Ok(Unit)
            } catch (_: Exception) {
                Result.Err(200, "BAD_RESPONSE", "注销结果未确认，请重新登录或稍后查询")
            }
        }
        else {
            val (code, msg) = Http.errorBody(resp)
            Result.Err(resp.status, code, msg.ifBlank { "操作失败，请稍后重试" })
        }
    }


    /** POST /api/v1/me/nickname {nickname} 2-20 字符 */
    fun setNickname(nickname: String): Result<Unit> {
        val body = JSONObject().put("nickname", nickname.trim()).toString()
        val resp = Http.requestJson("/api/v1/me/nickname", "POST", body)
        return if (resp.status == 200) Result.Ok(Unit)
        else {
            val (code, msg) = Http.errorBody(resp)
            Result.Err(resp.status, code, msg.ifBlank { "昵称设置失败" })
        }
    }

    /** POST /api/v1/me/avatar：裸字节（≤5MB，客户端先压 ≤256px）；成功后刷新缓存与 me */
    fun uploadAvatar(bytes: ByteArray): Result<Unit> {
        val resp = Http.request(
            "/api/v1/me/avatar", "POST",
            bodyBytes = bytes,
            contentType = "application/octet-stream",
            readTimeoutMs = 30_000,
        )
        return if (resp.status == 200) Result.Ok(Unit)
        else {
            val (code, msg) = Http.errorBody(resp)
            Result.Err(resp.status, code, msg.ifBlank { "头像上传失败" })
        }
    }

    data class FileContent(val bytes: ByteArray, val mime: String?)

    /** 通用附件上传：purpose 必须排在 file 之前；图片不调用本方法（无 purpose）。 */
    fun uploadDocument(bytes: ByteArray, filename: String, mime: String, purpose: String): Result<String> {
        val base = if (cn.funthrive.gravbit.data.ByokStore.isByok && cn.funthrive.gravbit.data.ByokStore.hasKey)
            cn.funthrive.gravbit.data.ByokStore.OFFICIAL_BASE else Http.BASE
        val boundary = "----gravbit" + System.nanoTime()
        val crlf = "\r\n"
        val bos = java.io.ByteArrayOutputStream()
        bos.write(("--$boundary$crlf" +
            "Content-Disposition: form-data; name=\"purpose\"$crlf$crlf" +
            purpose + crlf).toByteArray(Charsets.UTF_8))
        bos.write(("--$boundary$crlf" +
            "Content-Disposition: form-data; name=\"file\"; filename=\"$filename\"$crlf" +
            "Content-Type: $mime$crlf$crlf").toByteArray(Charsets.UTF_8))
        bos.write(bytes)
        bos.write(("$crlf--$boundary--$crlf").toByteArray(Charsets.UTF_8))
        val resp = Http.requestFull(
            "$base/anthropic/v1/files", "POST",
            bodyBytes = bos.toByteArray(),
            contentType = "multipart/form-data; boundary=$boundary",
            extraHeaders = mapOf(
                "anthropic-beta" to "files-api-2025-04-14",
                "x-api-key" to if (base.contains("deepseek.com")) cn.funthrive.gravbit.data.ByokStore.key() else Http.PLACEHOLDER_KEY,
            ),
            readTimeoutMs = 120_000,
            useCookie = !base.contains("deepseek.com"),
        )
        if (resp.status != 200) {
            val (code, msg) = Http.errorBody(resp)
            return Result.Err(resp.status, code, msg.ifBlank { "附件上传失败" })
        }
        return try {
            val id = JSONObject(resp.text()).getString("id")
            android.util.Log.d("GravbitAtt", "uploadDocument id=$id purpose=$purpose name=$filename mime=$mime bytes=${bytes.size}")
            Result.Ok(id)
        } catch (e: Exception) {
            Result.Err(resp.status, "BAD_RESPONSE", e.message ?: "")
        }
    }

    /** #180：/api/v1/files/split 返回的一片文档。 */
    data class SplitPart(
        val fileId: String,
        val filename: String,
        val sizeBytes: Long,
        val pages: Int,
    )

    data class SplitResult(
        val jobId: String,
        val count: Int,
        val feeMicro: Long,
        val priceDisplay: String,
        val parts: List<SplitPart>,
    )

    /**
     * #180：大文件自动拆分。multipart 只传 file（Cookie 鉴权）。
     * 解析不预扣；费用由服务端在 parts 返回后展示，实际发送时按次扣。
     */
    fun splitFile(
        file: java.io.File,
        filename: String,
        mime: String,
        onProgress: ((Long) -> Unit)? = null,
        onRetry: ((Int) -> Unit)? = null,
        onUploadComplete: (() -> Unit)? = null,
    ): Result<SplitResult> {
        val boundary = "----gravbit" + System.nanoTime()
        val crlf = "\r\n"
        val header = ("--$boundary$crlf" +
            "Content-Disposition: form-data; name=\"file\"; filename=\"$filename\"$crlf" +
            "Content-Type: $mime$crlf$crlf").toByteArray(Charsets.UTF_8)
        val footer = ("$crlf--$boundary--$crlf").toByteArray(Charsets.UTF_8)
        // #259：网络类失败（UnknownHost/IOException → status=0）自动重试一次，指数退避 1.5s 起步；
        // 429/4xx 业务错误（有响应）不重试。重试仍失败按原错误映射展示。
        var attempt = 0
        var resp = Http.Resp(0, ByteArray(0), null)
        while (true) {
            resp = Http.requestMultipartFile(
                Http.BASE + "/api/v1/files/split", header, file, footer,
                "multipart/form-data; boundary=$boundary",
                readTimeoutMs = 600_000,
                onProgress = onProgress,
                onUploadComplete = onUploadComplete,
            )
            if (resp.status == 0 && attempt == 0) {
                attempt++
                android.util.Log.d("GravbitSplit", "network fail -> retry attempt=$attempt filename=$filename")
                onRetry?.invoke(attempt)
                try { Thread.sleep(1500L * attempt) } catch (_: InterruptedException) { }
                continue
            }
            break
        }
        if (resp.status !in 200..299) {
            val (code, msg) = Http.errorBody(resp)
            return Result.Err(resp.status, code, msg.ifBlank { "拆分失败" })
        }
        return try {
            val o = JSONObject(resp.text())
            val arr = o.optJSONArray("parts") ?: org.json.JSONArray()
            val parts = ArrayList<SplitPart>()
            for (i in 0 until arr.length()) {
                val p = arr.optJSONObject(i) ?: continue
                val fid = p.optString("file_id").trim()
                if (fid.isBlank()) continue
                parts.add(
                    SplitPart(
                        fileId = fid,
                        filename = p.optString("filename").ifBlank { "$filename · 第${i + 1}片" },
                        sizeBytes = p.optLong("size_bytes", 0L),
                        pages = p.optInt("pages", 0),
                    ),
                )
            }
            if (parts.isEmpty()) {
                Result.Err(resp.status, "BAD_RESPONSE", "拆分结果为空")
            } else {
                val feeMicro = o.optLong("fee_micro", 0L)
                val rawPrice = o.optString("price_display").trim()
                val priceDisplay = when {
                    rawPrice.isEmpty() -> if (feeMicro > 0L) {
                        "¥" + String.format(java.util.Locale.US, "%.2f", feeMicro / 1_000_000.0)
                    } else ""
                    rawPrice.startsWith("¥") || rawPrice.startsWith("￥") -> rawPrice
                    else -> "¥$rawPrice"
                }
                val r = SplitResult(
                    jobId = o.optString("job_id"),
                    count = o.optInt("count", parts.size),
                    feeMicro = feeMicro,
                    priceDisplay = priceDisplay,
                    parts = parts,
                )
                android.util.Log.d(
                    "GravbitAtt",
                    "splitFile ok job=${r.jobId} count=${r.count} fee_micro=${r.feeMicro} price=${r.priceDisplay} bytes=${file.length()}",
                )
                Result.Ok(r)
            }
        } catch (e: Exception) {
            Result.Err(resp.status, "BAD_RESPONSE", e.message ?: "")
        }
    }

    /** 通用附件上传（文件流式，不把整份 49MiB 复制进内存）。 */
    fun uploadDocumentFile(
        file: java.io.File,
        filename: String,
        mime: String,
        purpose: String,
        onProgress: ((Long) -> Unit)? = null,
        onUploadComplete: (() -> Unit)? = null,
    ): Result<String> {
        val base = if (cn.funthrive.gravbit.data.ByokStore.isByok && cn.funthrive.gravbit.data.ByokStore.hasKey)
            cn.funthrive.gravbit.data.ByokStore.OFFICIAL_BASE else Http.BASE
        val boundary = "----gravbit" + System.nanoTime()
        val crlf = "\r\n"
        val header = ("--$boundary$crlf" +
            "Content-Disposition: form-data; name=\"purpose\"$crlf$crlf" +
            purpose + crlf +
            "--$boundary$crlf" +
            "Content-Disposition: form-data; name=\"file\"; filename=\"$filename\"$crlf" +
            "Content-Type: $mime$crlf$crlf").toByteArray(Charsets.UTF_8)
        val footer = ("$crlf--$boundary--$crlf").toByteArray(Charsets.UTF_8)
        val resp = Http.requestMultipartFile(
            "$base/anthropic/v1/files", header, file, footer,
            "multipart/form-data; boundary=$boundary",
            extraHeaders = mapOf(
                "anthropic-beta" to "files-api-2025-04-14",
                "x-api-key" to if (base.contains("deepseek.com")) cn.funthrive.gravbit.data.ByokStore.key() else Http.PLACEHOLDER_KEY,
            ),
            readTimeoutMs = 120_000,
            useCookie = !base.contains("deepseek.com"),
            onProgress = onProgress,
            onUploadComplete = onUploadComplete,
        )
        if (resp.status != 200) {
            val (code, msg) = Http.errorBody(resp)
            return Result.Err(resp.status, code, msg.ifBlank { "附件上传失败" })
        }
        return try {
            val id = JSONObject(resp.text()).getString("id")
            android.util.Log.d("GravbitAtt", "uploadDocument id=$id purpose=$purpose name=$filename mime=$mime bytes=${file.length()}")
            Result.Ok(id)
        } catch (e: Exception) {
            Result.Err(resp.status, "BAD_RESPONSE", e.message ?: "")
        }
    }


    /** POST /api/v1/files/local：zip/无后缀等仅存储附件，不进模型。 */
    fun uploadLocalOnly(bytes: ByteArray, filename: String, mime: String): Result<String> {
        if (cn.funthrive.gravbit.data.ByokStore.isByok) return Result.Err(0, "BYOK_UNSUPPORTED", "自带 Key 模式不支持仅存储附件")
        val boundary = "----gravbit" + System.nanoTime()
        val crlf = "\r\n"
        val bos = java.io.ByteArrayOutputStream()
        bos.write(("--$boundary$crlf" +
            "Content-Disposition: form-data; name=\"file\"; filename=\"$filename\"$crlf" +
            "Content-Type: $mime$crlf$crlf").toByteArray(Charsets.UTF_8))
        bos.write(bytes)
        bos.write(("$crlf--$boundary--$crlf").toByteArray(Charsets.UTF_8))
        val resp = Http.request(
            "/api/v1/files/local", "POST",
            bodyBytes = bos.toByteArray(),
            contentType = "multipart/form-data; boundary=$boundary",
            readTimeoutMs = 120_000,
        )
        if (resp.status !in 200..299) {
            val (code, msg) = Http.errorBody(resp)
            return Result.Err(resp.status, code, msg.ifBlank { "仅存储附件上传失败" })
        }
        return try {
            val o = JSONObject(resp.text())
            val id = o.optString("id").ifBlank {
                o.optString("file_id").ifBlank { o.optJSONObject("file")?.optString("id").orEmpty() }
            }
            if (id.isBlank()) Result.Err(resp.status, "BAD_RESPONSE", "服务端未返回附件 id")
            else {
                android.util.Log.d("GravbitAtt", "uploadLocalOnly id=$id name=$filename mime=$mime bytes=${bytes.size}")
                Result.Ok(id)
            }
        } catch (e: Exception) {
            Result.Err(resp.status, "BAD_RESPONSE", e.message ?: "")
        }
    }

    /** POST /api/v1/files/local（文件流式，仅存储附件）。 */
    fun uploadLocalOnlyFile(file: java.io.File, filename: String, mime: String, onProgress: ((Long) -> Unit)? = null): Result<String> {
        if (cn.funthrive.gravbit.data.ByokStore.isByok) return Result.Err(0, "BYOK_UNSUPPORTED", "自带 Key 模式不支持仅存储附件")
        val boundary = "----gravbit" + System.nanoTime()
        val crlf = "\r\n"
        val header = ("--$boundary$crlf" +
            "Content-Disposition: form-data; name=\"file\"; filename=\"$filename\"$crlf" +
            "Content-Type: $mime$crlf$crlf").toByteArray(Charsets.UTF_8)
        val footer = ("$crlf--$boundary--$crlf").toByteArray(Charsets.UTF_8)
        val resp = Http.requestMultipartFile(
            Http.BASE + "/api/v1/files/local", header, file, footer,
            "multipart/form-data; boundary=$boundary",
            readTimeoutMs = 120_000,
            onProgress = onProgress,
        )
        if (resp.status !in 200..299) {
            val (code, msg) = Http.errorBody(resp)
            return Result.Err(resp.status, code, msg.ifBlank { "仅存储附件上传失败" })
        }
        return try {
            val o = JSONObject(resp.text())
            val id = o.optString("id").ifBlank {
                o.optString("file_id").ifBlank { o.optJSONObject("file")?.optString("id").orEmpty() }
            }
            if (id.isBlank()) Result.Err(resp.status, "BAD_RESPONSE", "服务端未返回附件 id")
            else {
                android.util.Log.d("GravbitAtt", "uploadLocalOnly id=$id name=$filename mime=$mime bytes=${file.length()}")
                Result.Ok(id)
            }
        } catch (e: Exception) {
            Result.Err(resp.status, "BAD_RESPONSE", e.message ?: "")
        }
    }

    /** GET /api/v1/files/:id/content：登录+归属，字节流（图片 inline/文档 attachment）。 */
    fun fileContent(fileId: String): Result<FileContent> {
        val resp = Http.request(
            "/api/v1/files/" + java.net.URLEncoder.encode(fileId, "UTF-8") + "/content",
            readTimeoutMs = 120_000,
        )
        if (resp.status !in 200..299) {
            val (code, msg) = Http.errorBody(resp)
            return Result.Err(resp.status, code, msg.ifBlank { "附件下载失败" })
        }
        if (resp.body.isEmpty()) return Result.Err(resp.status, "EMPTY", "附件内容为空")
        return Result.Ok(FileContent(resp.body, resp.contentType?.substringBefore(';')?.trim()))
    }

    /** POST /anthropic/v1/files 图片上传（multipart，purpose 不传=图片；beta 头必带）。
     *  平台=gate 转发；BYOK=官方直连本地 Key（§5.3）。返回 file_id。 */
    fun uploadImage(bytes: ByteArray, filename: String, mime: String): Result<String> {
        val base = if (cn.funthrive.gravbit.data.ByokStore.isByok && cn.funthrive.gravbit.data.ByokStore.hasKey)
            cn.funthrive.gravbit.data.ByokStore.OFFICIAL_BASE else Http.BASE
        val boundary = "----gravbit" + System.nanoTime()
        val crlf = "\r\n"
        val bos = java.io.ByteArrayOutputStream()
        val partHead = "--$boundary$crlf" +
            "Content-Disposition: form-data; name=\"file\"; filename=\"$filename\"$crlf" +
            "Content-Type: $mime$crlf$crlf"
        bos.write(partHead.toByteArray(Charsets.UTF_8))
        bos.write(bytes)
        bos.write(("$crlf--$boundary--$crlf").toByteArray(Charsets.UTF_8))
        val resp = Http.requestFull(
            "$base/anthropic/v1/files", "POST",
            bodyBytes = bos.toByteArray(),
            contentType = "multipart/form-data; boundary=$boundary",
            extraHeaders = mapOf(
                "anthropic-beta" to "files-api-2025-04-14",
                "x-api-key" to if (base.contains("deepseek.com")) cn.funthrive.gravbit.data.ByokStore.key() else Http.PLACEHOLDER_KEY,
            ),
            readTimeoutMs = 120_000,
            useCookie = !base.contains("deepseek.com"),
        )
        if (resp.status != 200) {
            val (code, msg) = Http.errorBody(resp)
            return Result.Err(resp.status, code, msg.ifBlank { "附件上传失败" })
        }
        return try {
            Result.Ok(JSONObject(resp.text()).getString("id"))
        } catch (e: Exception) {
            Result.Err(resp.status, "BAD_RESPONSE", e.message ?: "")
        }
    }

}
