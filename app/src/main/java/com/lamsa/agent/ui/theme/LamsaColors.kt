package com.lamsa.agent.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * The approved design tokens matching the Lamsa website (site-v3.css) in both Light and Dark Purple.
 * Screens never declare a literal [Color]; they read the palette through [pu].
 */
object LamsaColors {
    val BackgroundDark = Color(0xFF080513)
    val BackgroundLight = Color(0xFFFFFFFF)
    val CardDark = Color(0xFF140E26)
    val CardLight = Color(0xFFFFFFFF)
    val LineDark = Color(0xFF2D204C)
    val LineLight = Color(0xFFE4E4E9)
    val TextDark = Color(0xFFF7F2FF)
    val TextLight = Color(0xFF151026)
    val TextSecondaryDark = Color(0xFFB6A9D6)
    val TextSecondaryLight = Color(0xFF666270)
    val PrimaryDark = Color(0xFFA855F7)
    val PrimaryLight = Color(0xFF7829E8)
    val PrimarySoftDark = Color(0x2EA855F7)
    val PrimarySoftLight = Color(0xFFF4F4F6)
    val SuccessDark = Color(0xFF34D399)
    val SuccessLight = Color(0xFF059669)
    val SkyCardBgDark = Color(0xFF1A1231)
    val SkyCardBgLight = Color(0xFFF4F4F6)
    val SkyCardTextDark = Color(0xFFD8B4FE)
    val SkyCardTextLight = Color(0xFF151026)
    val SkyCardLineDark = Color(0xFF5B359A)
    val SkyCardLineLight = Color(0xFFD5D5DC)
    val DangerDark = Color(0xFFFF7A90)
    val DangerLight = Color(0xFFC2334D)

    /** The content colour on a filled primary control. */
    val OnPrimaryDark = Color(0xFFFFFFFF)
    val OnPrimaryLight = Color(0xFFFFFFFF)
}

/** Light palette — neutral paper and ink, with purple reserved for send, links and the live dot. */
val LightPu = PuColors(
    dark = false,
    bg = LamsaColors.BackgroundLight,
    surface = LamsaColors.CardLight,
    line = LamsaColors.LineLight,
    lineSoft = Color(0xFFEFEFF2),
    inputBorder = Color(0xFFD5D5DC),
    text = LamsaColors.TextLight,
    textSub = LamsaColors.TextSecondaryLight,
    text2 = Color(0xFF332F3A),
    bubble = Color(0xFFF4F4F6),
    primary = LamsaColors.TextLight,
    onPrimary = LamsaColors.OnPrimaryLight,
    accent = LamsaColors.TextLight,
    accentText = LamsaColors.TextLight,
    accentSoft = LamsaColors.PrimarySoftLight,
    accentBorder = Color(0xFFD5D5DC),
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
    sunken = Color(0xFFF4F4F6),
    chip = Color(0xFFF4F4F6),
    segmentBg = Color(0xFFF4F4F6),
    segmentOn = Color(0xFFFFFFFF),
    switchOff = Color(0xFFD5D5DC),
    radioOff = Color(0xFFD5D5DC),
    scrim = Color(0x52151026),
    glow = LamsaColors.TextLight,
    agentDot = LamsaColors.PrimaryLight,
    liveBg = LamsaColors.SkyCardBgLight,
    liveBorder = LamsaColors.SkyCardLineLight,
    liveText = LamsaColors.SkyCardTextLight,
    memory = LamsaColors.TextLight,
    memorySoft = LamsaColors.PrimarySoftLight,
    memoryText = LamsaColors.TextLight,
    guessBg = Color(0xFFF4F4F6),
    send = LamsaColors.PrimaryLight,
    link = LamsaColors.PrimaryLight,
)

/** Dark palette — deep cosmic purple-black surfaces with glowing neon-violet accents. */
val DarkPu = PuColors(
    dark = true,
    bg = LamsaColors.BackgroundDark,
    surface = LamsaColors.CardDark,
    line = LamsaColors.LineDark,
    lineSoft = Color(0xFF1F1538),
    inputBorder = Color(0xFF3E296B),
    text = LamsaColors.TextDark,
    textSub = LamsaColors.TextSecondaryDark,
    text2 = Color(0xFFDDD2F5),
    bubble = Color(0xFF221640),
    primary = LamsaColors.PrimaryDark,
    onPrimary = LamsaColors.OnPrimaryDark,
    accent = Color(0xFFC084FC),
    accentText = Color(0xFFD8B4FE),
    accentSoft = LamsaColors.PrimarySoftDark,
    accentBorder = Color(0x6BC084FC),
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
    sunken = Color(0xFF0F0A22),
    chip = Color(0xFF1A1231),
    segmentBg = Color(0xFF0F0A22),
    segmentOn = Color(0xFF7C3AED),
    switchOff = Color(0xFF2D204C),
    radioOff = Color(0xFF53417B),
    scrim = Color(0xB3080513),
    glow = LamsaColors.PrimaryDark,
    agentDot = Color(0xFFC084FC),
    liveBg = LamsaColors.SkyCardBgDark,
    liveBorder = LamsaColors.SkyCardLineDark,
    liveText = LamsaColors.SkyCardTextDark,
    memory = Color(0xFFC084FC),
    memorySoft = Color(0xFF221640),
    memoryText = LamsaColors.TextDark,
    guessBg = Color(0xFF1A1231),
)
