package cn.funthrive.gravbit.net

import org.json.JSONObject

/** Provider adapter for the shared chat UI. Account-only actions are unavailable here. */
@Suppress("UNUSED_PARAMETER")
object Api {
    sealed class Result<out T> {
        data class Ok<T>(val data: T) : Result<T>()
        data class Err(val status: Int, val code: String, val message: String) : Result<Nothing>()
    }

    data class Me(val id: String, val email: String, val avatarUrl: String?)
    data class MembershipStatus(
        val active: Boolean,
        val plan: String?,
        val expiresAt: String?,
    )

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

    private fun unavailable(): Result.Err = Result.Err(0, "LOCAL_ONLY", "Account services are unavailable in local mode.")
    fun balance(): Result<Balance> = unavailable()
    fun membershipStatus(): Result<MembershipStatus> = unavailable()
    fun deleteMyData(): Result<Unit> = unavailable()
    fun deleteAccountQuote(): Result<DeleteQuote> = unavailable()
    fun deleteMyAccount(): Result<Unit> = unavailable()

    data class FileContent(val bytes: ByteArray, val mime: String?)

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

    fun splitFile(
        file: java.io.File,
        filename: String,
        mime: String,
        onProgress: ((Long) -> Unit)? = null,
        onRetry: ((Int) -> Unit)? = null,
        onUploadComplete: (() -> Unit)? = null,
    ): Result<SplitResult> {
        return Result.Err(0, "BYOK_UNSUPPORTED", "Cloud splitting is not available in the standalone app. Try a smaller supported file. / 独立版不调用云端分片，请尝试较小的支持文件。")
    }
    fun uploadDocumentFile(
        file: java.io.File,
        filename: String,
        mime: String,
        purpose: String,
        onProgress: ((Long) -> Unit)? = null,
        onUploadComplete: (() -> Unit)? = null,
    ): Result<String> {
        val key = cn.funthrive.gravbit.data.ByokStore.activeRequestKey()
        if (key == null) {
            return Result.Err(401, "BYOK_NO_KEY", "Save a DeepSeek API key to upload. / 请先保存 DeepSeek API Key。")
        }
        val base = cn.funthrive.gravbit.data.ByokStore.OFFICIAL_BASE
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
                "x-api-key" to key,
            ),
            readTimeoutMs = 120_000,
            onProgress = onProgress,
            onUploadComplete = onUploadComplete,
        )
        if (resp.status != 200) {
            val safe = cn.funthrive.gravbit.data.byokProviderFailure(resp.status)
            return Result.Err(resp.status, safe.code, safe.message)
        }
        return try {
            val id = JSONObject(resp.text()).getString("id")
            Result.Ok(id)
        } catch (e: Exception) {
            Result.Err(resp.status, "BAD_RESPONSE", "DeepSeek returned an invalid response. / DeepSeek 返回了无效响应。")
        }
    }

    fun uploadLocalOnlyFile(file: java.io.File, filename: String, mime: String, onProgress: ((Long) -> Unit)? = null): Result<String> {
        return Result.Err(0, "BYOK_UNSUPPORTED", "This file was not uploaded. Choose a supported document. / 此文件未上传，请选用支持的文档。")
    }

    fun fileContent(fileId: String): Result<FileContent> =
        Result.Err(0, "BYOK_LOCAL_COPY_MISSING", "Original is not on this device. / 此设备没有原件。")

    fun uploadImage(bytes: ByteArray, filename: String, mime: String): Result<String> {
        val key = cn.funthrive.gravbit.data.ByokStore.activeRequestKey()
        if (key == null) {
            return Result.Err(401, "BYOK_NO_KEY", "Save a DeepSeek API key to upload. / 请先保存 DeepSeek API Key。")
        }
        val base = cn.funthrive.gravbit.data.ByokStore.OFFICIAL_BASE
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
                "x-api-key" to key,
            ),
            readTimeoutMs = 120_000,
        )
        if (resp.status != 200) {
            val safe = cn.funthrive.gravbit.data.byokProviderFailure(resp.status)
            return Result.Err(resp.status, safe.code, safe.message)
        }
        return try {
            Result.Ok(JSONObject(resp.text()).getString("id"))
        } catch (e: Exception) {
            Result.Err(resp.status, "BAD_RESPONSE", "DeepSeek returned an invalid response. / DeepSeek 返回了无效响应。")
        }
    }

}
