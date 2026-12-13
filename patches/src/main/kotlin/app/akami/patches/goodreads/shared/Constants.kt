package app.akami.patches.goodreads.shared

import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility

object Constants {
    val COMPATIBILITY_GOODREADS = Compatibility(
        name = "Goodreads",
        packageName = "com.goodreads",
        // Goodreads is distributed as an APKM bundle on APKMirror.
        apkFileType = ApkFileType.APKM,
        appIconColor = 0x382110,
        targets = listOf(
            AppTarget(
                version = "2.78.0 Build 4"
            )
        )
    )
}
