package io.karelisio.wenn.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import io.karelisio.wenn.R

// Polices variables embarquées (res/font, licence OFL dans assets/licenses) :
// Quicksand, ronde, pour les titres ; Nunito, douce et lisible, pour le texte.
private val weights = listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold)

private fun variableFamily(resId: Int) = FontFamily(
    weights.map { weight ->
        Font(resId, weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))
    },
)

val Quicksand = variableFamily(R.font.quicksand)
val Nunito = variableFamily(R.font.nunito)

private val base = Typography()

private fun TextStyle.title(weight: FontWeight = FontWeight.Bold) = copy(fontFamily = Quicksand, fontWeight = weight)
private fun TextStyle.body(weight: FontWeight? = null) = copy(fontFamily = Nunito, fontWeight = weight ?: fontWeight)

val WennTypography = Typography(
    displayLarge = base.displayLarge.title(),
    displayMedium = base.displayMedium.title(),
    displaySmall = base.displaySmall.title(),
    headlineLarge = base.headlineLarge.title(),
    headlineMedium = base.headlineMedium.title(),
    headlineSmall = base.headlineSmall.title(),
    titleLarge = base.titleLarge.title(),
    titleMedium = base.titleMedium.title(),
    titleSmall = base.titleSmall.title(),
    bodyLarge = base.bodyLarge.body(),
    bodyMedium = base.bodyMedium.body(),
    bodySmall = base.bodySmall.body(),
    labelLarge = base.labelLarge.body(FontWeight.SemiBold),
    labelMedium = base.labelMedium.body(FontWeight.SemiBold),
    labelSmall = base.labelSmall.body(FontWeight.SemiBold),
)
