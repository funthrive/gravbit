package cn.funthrive.gravbit.data

/** R14：首次使用导入教程标记（本地偏好，不随账号同步） */
object FirstRun {

    private const val KEY = "import_tutorial_done"
    private const val SHARE_IMPORT_KEY = "share_import_tutorial_done"

    private fun prefs(ctx: android.content.Context) =
        ctx.getSharedPreferences("gravbit_onboarding", android.content.Context.MODE_PRIVATE)

    fun importTutorialDone(ctx: android.content.Context): Boolean =
        prefs(ctx).getBoolean(KEY, false)

    fun markImportTutorialDone(ctx: android.content.Context) {
        prefs(ctx).edit().putBoolean(KEY, true).apply()
    }

    fun shareImportTutorialDone(ctx: android.content.Context): Boolean =
        prefs(ctx).getBoolean(SHARE_IMPORT_KEY, false)

    fun markShareImportTutorialDone(ctx: android.content.Context) {
        prefs(ctx).edit().putBoolean(SHARE_IMPORT_KEY, true).apply()
    }
}
