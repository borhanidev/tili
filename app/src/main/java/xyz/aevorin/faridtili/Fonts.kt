package xyz.aevorin.faridtili

import android.content.Context
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily
import android.os.Build

// The web app's stack: Inter for Latin, Noto Sans Bengali for Bangla, then sans-serif.
object Fonts {
    private val cache = mutableMapOf<Boolean, Typeface>()

    const val CSS = "@font-face{font-family:Inter;src:url(inter_regular.ttf)}" +
        "@font-face{font-family:Inter;font-weight:bold;src:url(inter_semibold.ttf)}" +
        "@font-face{font-family:'Noto Sans Bengali';src:url(bengali_regular.ttf)}" +
        "@font-face{font-family:'Noto Sans Bengali';font-weight:bold;src:url(bengali_semibold.ttf)}"

    fun get(context: Context, bold: Boolean): Typeface = cache.getOrPut(bold) {
        val weight = if (bold) "semibold" else "regular"
        if (Build.VERSION.SDK_INT >= 29) {
            fun family(name: String) = FontFamily.Builder(
                Font.Builder(context.assets, "fonts/${name}_$weight.ttf").build()).build()
            Typeface.CustomFallbackBuilder(family("inter"))
                .addCustomFallback(family("bengali"))
                .setSystemFallback("sans-serif")
                .build()
        } else {
            // Older Android has no custom fallback list; Bangla uses the phone's own Bengali font.
            Typeface.createFromAsset(context.assets, "fonts/inter_$weight.ttf")
        }
    }
}
