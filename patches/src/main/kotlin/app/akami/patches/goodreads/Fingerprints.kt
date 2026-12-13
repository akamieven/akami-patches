package app.akami.patches.goodreads

import app.morphe.patcher.Fingerprint

/**
 * Goodreads' Application class. Runs very early, so it is the place
 * where the extension registers its activity lifecycle callbacks.
 */
object AttachBaseContextFingerprint : Fingerprint(
    definingClass = "Lcom/goodreads/kindle/application/MyApplication;",
    name = "attachBaseContext",
    returnType = "V",
    parameters = listOf("Landroid/content/Context;")
)

/**
 * The fragment of Goodreads' own Settings screen. The extension adds
 * the "Akami's settings" row to the view this method returns.
 */
object SettingsViewFingerprint : Fingerprint(
    definingClass = "Lcom/goodreads/kindle/ui/fragments/SettingsAndSupportFragment;",
    name = "onCreateView"
)
