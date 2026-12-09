package com.lamsa.agent.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * The approved design tokens (DESIGN LOCK) — the single source of every colour in the active theme.
 * Screens never declare a literal [Color]; they read the palette through [pu].
 */
object LamsaColors {
    val BackgroundDark = Color(0xFF0E0D1A)
    val BackgroundLight = Color(0xFFF6F5FB)
    val CardDark = Color(0xFF181629)
    val CardLight = Color(0xFFFFFFFF)
    val LineDark = Color(0xFF2A2745)
    val LineLight = Color(0xFFE4E1F0)
    val TextDark = Color(0xFFECEAF7)
    val TextLight = Color(0xFF1B1930)
    val TextSecondaryDark = Color(0xFFA19DBE)
    val TextSecondaryLight = Color(0xFF67647F)
    val PrimaryDark = Color(0xFF9A8CFF)
    val PrimaryLight = Color(0xFF5B4BDB)
    val PrimarySoftDark = Color(0x299A8CFF)
    val PrimarySoftLight = Color(0xFFECE9FD)
    val SuccessDark = Color(0xFF4FD1A5)
    val SuccessLight = Color(0xFF0F7F5E)
    val SkyCardBgDark = Color(0xFF0B2A3A)
    val SkyCardBgLight = Color(0xFFE1F5FE)
    val SkyCardTextDark = Color(0xFFB3E5FC)
    val SkyCardTextLight = Color(0xFF01579B)
    val SkyCardLineDark = Color(0xFF1F5675)
    val SkyCardLineLight = Color(0xFF81D4FA)
    val DangerDark = Color(0xFFFF7A90)
    val DangerLight = Color(0xFFC2334D)

    /** The content colour on a filled primary control. */
    val OnPrimaryDark = BackgroundDark
    val OnPrimaryLight = Color(0xFFFFFFFF)
}

/** The approved light palette. */
val LightPu = PuColors(
    dark = false,
    bg = LamsaColors.BackgroundLight,
    surface = LamsaColors.CardLight,
    line = LamsaColors.LineLight,
    lineSoft = Color(0xFFEFEDF8),
    inputBorder = Color(0xFFDAD7EA),
    text = LamsaColors.TextLight,
    textSub = LamsaColors.TextSecondaryLight,
    text2 = Color(0xFF3A3752),
    bubble = Color(0xFFEFEDF8),
    primary = LamsaColors.PrimaryLight,
    onPrimary = LamsaColors.OnPrimaryLight,
    accent = LamsaColors.PrimaryLight,
    accentText = Color(0xFF4A3AC4),
    accentSoft = LamsaColors.PrimarySoftLight,
    accentBorder = Color(0xFFC7C0F5),
    danger = LamsaColors.DangerLight,
    dangerSoft = Color(0xFFFBE9EC),
    dangerBorder = Color(0xFFEFBFC8),
    money = Color(0xFF8A5A00),
    moneySoft = Color(0xFFFBF3DF),
    moneyBorder = Color(0xFFEDD9A8),
    secure = LamsaColors.SuccessLight,
    secureSoft = Color(0xFFDDF3EB),
    secureBorder = Color(0xFFB3DFCF),
    success = LamsaColors.SuccessLight,
    sunken = Color(0xFFF0EEF9),
    chip = Color(0xFFF4F2FC),
    segmentBg = Color(0xFFEFEDF8),
    segmentOn = Color(0xFFFFFFFF),
    switchOff = Color(0xFFCFCBE4),
    radioOff = Color(0xFF9C98B8),
    scrim = Color(0x520E0D1A),
    glow = LamsaColors.PrimaryLight,
    agentDot = Color(0xFF7A6BE4),
    liveBg = LamsaColors.SkyCardBgLight,
    liveBorder = LamsaColors.SkyCardLineLight,
    liveText = LamsaColors.SkyCardTextLight,
    memory = LamsaColors.PrimaryLight,
    memorySoft = LamsaColors.PrimarySoftLight,
    memoryText = LamsaColors.TextLight,
    guessBg = Color(0xFFF6F4FE),
)

/** The approved dark palette. */
val DarkPu = PuColors(
    dark = true,
    bg = LamsaColors.BackgroundDark,
    surface = LamsaColors.CardDark,
    line = LamsaColors.LineDark,
    lineSoft = Color(0xFF231F3B),
    inputBorder = LamsaColors.LineDark,
    text = LamsaColors.TextDark,
    textSub = LamsaColors.TextSecondaryDark,
    text2 = Color(0xFFCFCAE6),
    bubble = Color(0xFF231F3B),
    primary = LamsaColors.PrimaryDark,
    onPrimary = LamsaColors.OnPrimaryDark,
    accent = LamsaColors.PrimaryDark,
    accentText = Color(0xFFC9BFFF),
    accentSoft = LamsaColors.PrimarySoftDark,
    accentBorder = Color(0xFF6F61E8),
    danger = LamsaColors.DangerDark,
    dangerSoft = Color(0xFF3A1B25),
    dangerBorder = Color(0xFF6B2A3C),
    money = Color(0xFFF2C464),
    moneySoft = Color(0xFF3A2F14),
    moneyBorder = Color(0xFF6B551E),
    secure = LamsaColors.SuccessDark,
    secureSoft = Color(0xFF14332B),
    secureBorder = Color(0xFF235244),
    success = LamsaColors.SuccessDark,
    sunken = Color(0xFF120F22),
    chip = Color(0xFF1E1A33),
    segmentBg = Color(0xFF120F22),
    segmentOn = LamsaColors.PrimaryDark,
    switchOff = LamsaColors.LineDark,
    radioOff = Color(0xFF4A4470),
    scrim = Color(0xA60E0D1A),
    glow = LamsaColors.PrimaryDark,
    agentDot = Color(0xFFB9ADFF),
    liveBg = LamsaColors.SkyCardBgDark,
    liveBorder = LamsaColors.SkyCardLineDark,
    liveText = LamsaColors.SkyCardTextDark,
    memory = Color(0xFFC9BFFF),
    memorySoft = Color(0xFF231F3B),
    memoryText = LamsaColors.TextDark,
    guessBg = Color(0xFF1E1A33),
)
