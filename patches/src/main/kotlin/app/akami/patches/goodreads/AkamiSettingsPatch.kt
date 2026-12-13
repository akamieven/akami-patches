package app.akami.patches.goodreads

import app.akami.patches.goodreads.shared.Constants.COMPATIBILITY_GOODREADS
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.document
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import org.w3c.dom.Element

private const val EXTENSION_CLASS = "Lapp/akami/extension/goodreads/AkamiHooks;"
private const val SETTINGS_ACTIVITY = "app.akami.extension.goodreads.AkamiSettingsActivity"

@Suppress("unused")
val akamiSettingsPatch = patch(
    name = "Akami's settings",
    description = "Adds an \"Akami's settings\" screen to Goodreads' Settings. " +
        "It holds the switches for Akami's changes: a custom font file, full-quality " +
        "book covers, a cover download button with a save folder of your choice, and quick actions.",
    default = true
) {
    compatibleWith(COMPATIBILITY_GOODREADS)

    extendWith("extensions/goodreads.mpe")

    execute {
        // 1. Register the settings activity in the manifest.
        document("AndroidManifest.xml").use { doc ->
            val application = doc.getElementsByTagName("application").item(0) as Element

            val activity = doc.createElement("activity")
            activity.setAttribute("android:name", SETTINGS_ACTIVITY)
            activity.setAttribute("android:exported", "false")
            activity.setAttribute("android:label", "Akami's settings")
            activity.setAttribute("android:theme", "@android:style/Theme.DeviceDefault.NoActionBar")
            application.appendChild(activity)
        }

        // 2. Start the extension as early as possible (font and cover tools).
        AttachBaseContextFingerprint.method.addInstruction(
            0,
            "invoke-static { p0 }, $EXTENSION_CLASS->onAppAttach(Landroid/content/Context;)V"
        )

        // 3. Hand every view returned by the settings fragment to the extension,
        //    so it can add the "Akami's settings" row.
        val settingsMethod = SettingsViewFingerprint.method
        val returnIndices = settingsMethod.instructions
            .withIndex()
            .filter { it.value.opcode == Opcode.RETURN_OBJECT }
            .map { it.index }

        if (returnIndices.isEmpty()) {
            throw PatchException("Goodreads: no return instruction found in SettingsAndSupportFragment.onCreateView.")
        }

        // Insert from the last return to the first so earlier indices stay valid.
        for (index in returnIndices.asReversed()) {
            val register = (settingsMethod.instructions[index] as OneRegisterInstruction).registerA
            settingsMethod.addInstruction(
                index,
                "invoke-static/range { v$register .. v$register }, $EXTENSION_CLASS->onSettingsView(Landroid/view/View;)V"
            )
        }

        // 4. Book covers. setupBookImage(cover, url, title) first converts the URL to a
        //    "large" size; right after that conversion the extension may swap in the
        //    original-size URL and add its buttons next to the cover.
        val coverMethod = BookImageFingerprint.method
        val sizedIndex = coverMethod.instructions.indexOfFirst { it.opcode == Opcode.MOVE_RESULT_OBJECT }
        if (sizedIndex < 0) {
            throw PatchException("Goodreads: BookHeaderSection.setupBookImage has no size-conversion result.")
        }

        // Each instruction is inserted at the same index, so they end up in reverse order of insertion.
        coverMethod.addInstruction(
            sizedIndex + 1,
            "invoke-static { p1, p2, p3 }, $EXTENSION_CLASS->onBookCover(Landroid/widget/ImageView;Ljava/lang/String;Ljava/lang/String;)V"
        )
        coverMethod.addInstruction(
            sizedIndex + 1,
            "move-result-object p2"
        )
        coverMethod.addInstruction(
            sizedIndex + 1,
            "invoke-static { p1, p2 }, $EXTENSION_CLASS->coverUrl(Landroid/widget/ImageView;Ljava/lang/String;)Ljava/lang/String;"
        )
    }
}
