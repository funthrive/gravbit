package cn.funthrive.gravbit.data

object FirstRun {

    private const val SHARE_IMPORT_KEY = "share_import_tutorial_done"

    private fun prefs(ctx: android.content.Context) =
        ctx.getSharedPreferences("gravbit_onboarding", android.content.Context.MODE_PRIVATE)

    fun shareImportTutorialDone(ctx: android.content.Context): Boolean =
        prefs(ctx).getBoolean(SHARE_IMPORT_KEY, false)

    fun markShareImportTutorialDone(ctx: android.content.Context) {
        prefs(ctx).edit().putBoolean(SHARE_IMPORT_KEY, true).apply()
    }
}
