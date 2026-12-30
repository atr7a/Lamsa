package com.lamsa.agent.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Authentic vector brand marks and tinted glass badges for Accounts, Providers, Built-in Tools, and MCP servers.
 */
object BrandIcons {

    private fun filled(name: String, vararg paths: String): ImageVector {
        val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        for (d in paths) {
            b.addPath(
                pathData = addPathNodes(d),
                fill = SolidColor(Color.Black),
                stroke = null,
            )
        }
        return b.build()
    }

    private fun stroke(name: String, width: Float = 2f, vararg paths: String): ImageVector {
        val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        for (d in paths) {
            b.addPath(
                pathData = addPathNodes(d),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = width,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
        return b.build()
    }

    val GoogleMark by lazy { filled("brand_google", "M12.48 10.92v3.28h7.84c-.24 1.84 -.853 3.187 -1.787 4.133 -1.147 1.147 -2.933 2.4 -6.053 2.4 -4.827 0 -8.6 -3.893 -8.6 -8.72s3.773 -8.72 8.6 -8.72c2.6 0 4.507 1.027 5.907 2.347l2.307 -2.307C18.747 1.44 16.133 0 12.48 0 5.867 0 .307 5.387 .307 12s5.56 12 12.173 12c3.573 0 6.267 -1.173 8.373 -3.36 2.16 -2.16 2.84 -5.213 2.84 -7.667 0 -.76 -.053 -1.467 -.173 -2.053H12.48z") }

    val GitHubMark by lazy { filled("brand_github", "M12 .297c-6.63 0 -12 5.373 -12 12 0 5.303 3.438 9.8 8.205 11.385 .6 .113 .82 -.258 .82 -.577 0 -.285 -.01 -1.04 -.015 -2.04 -3.338 .724 -4.042 -1.61 -4.042 -1.61C4.422 18.07 3.633 17.7 3.633 17.7c-1.087 -.744 .084 -.729 .084 -.729 1.205 .084 1.838 1.236 1.838 1.236 1.07 1.835 2.809 1.305 3.495 .998 .108 -.776 .417 -1.305 .76 -1.605 -2.665 -.3 -5.466 -1.332 -5.466 -5.93 0 -1.31 .465 -2.38 1.235 -3.22 -.135 -.303 -.54 -1.523 .105 -3.176 0 0 1.005 -.322 3.3 1.23 .96 -.267 1.98 -.399 3 -.405 1.02 .006 2.04 .138 3 .405 2.28 -1.552 3.285 -1.23 3.285 -1.23 .645 1.653 .24 2.873 .12 3.176 .765 .84 1.23 1.91 1.23 3.22 0 4.61 -2.805 5.625 -5.475 5.92 .42 .36 .81 1.096 .81 2.22 0 1.606 -.015 2.896 -.015 3.286 0 .315 .21 .69 .825 .57C20.565 22.092 24 17.592 24 12.297c0 -6.627 -5.373 -12 -12 -12") }

    val NotionMark by lazy { filled("brand_notion", "M4.459 4.208c.746 .606 1.026 .56 2.428 .466l13.215 -.793c.28 0 .047 -.28 -.046 -.326L17.86 1.968c-.42 -.326 -.981 -.7 -2.055 -.607L3.01 2.295c-.466 .046 -.56 .28 -.374 .466zm.793 3.08v13.904c0 .747 .373 1.027 1.214 .98l14.523 -.84c.841 -.046 .935 -.56 .935 -1.167V6.354c0 -.606 -.233 -.933 -.748 -.887l-15.177 .887c-.56 .047 -.747 .327 -.747 .933zm14.337 .745c.093 .42 0 .84 -.42 .888l-.7 .14v10.264c-.608 .327 -1.168 .514 -1.635 .514 -.748 0 -.935 -.234 -1.495 -.933l-4.577 -7.186v6.952L12.21 19s0 .84 -1.168 .84l-3.222 .186c-.093 -.186 0 -.653 .327 -.746l.84 -.233V9.854L7.822 9.76c-.094 -.42 .14 -1.026 .793 -1.073l3.456 -.233 4.764 7.279v-6.44l-1.215 -.139c-.093 -.514 .28 -.887 .747 -.933zM1.936 1.035l13.31 -.98c1.634 -.14 2.055 -.047 3.082 .7l4.249 2.986c.7 .513 .934 .653 .934 1.213v16.378c0 1.026 -.373 1.634 -1.68 1.726l-15.458 .934c-.98 .047 -1.448 -.093 -1.962 -.747l-3.129 -4.06c-.56 -.747 -.793 -1.306 -.793 -1.96V2.667c0 -.839 .374 -1.54 1.447 -1.632z") }

    val VercelMark by lazy { filled("brand_vercel", "M24 22.525H0l12 -21.05 12 21.05z") }

    val SupabaseMark by lazy { filled("brand_supabase", "M11.9 1.036c-.015 -.986 -1.26 -1.41 -1.874 -.637L.764 12.05C-.33 13.427 .65 15.455 2.409 15.455h9.579l.113 7.51c.014 .985 1.259 1.408 1.873 .636l9.262 -11.653c1.093 -1.375 .113 -3.403 -1.645 -3.403h-9.642z") }

    val LinearMark by lazy { filled("brand_linear", "M2.886 4.18A11.982 11.982 0 0 1 11.99 0C18.624 0 24 5.376 24 12.009c0 3.64 -1.62 6.903 -4.18 9.105L2.887 4.18ZM1.817 5.626l16.556 16.556c-.524 .33 -1.075 .62 -1.65 .866L.951 7.277c.247 -.575 .537 -1.126 .866 -1.65ZM.322 9.163l14.515 14.515c-.71 .172 -1.443 .282 -2.195 .322L0 11.358a12 12 0 0 1 .322 -2.195Zm-.17 4.862 9.823 9.824a12.02 12.02 0 0 1 -9.824 -9.824Z") }

    val FigmaMark by lazy { filled("brand_figma", "M15.852 8.981h-4.588V0h4.588c2.476 0 4.49 2.014 4.49 4.49s-2.014 4.491 -4.49 4.491zM12.735 7.51h3.117c1.665 0 3.019 -1.355 3.019 -3.019s-1.355 -3.019 -3.019 -3.019h-3.117V7.51zm0 1.471H8.148c-2.476 0 -4.49 -2.014 -4.49 -4.49S5.672 0 8.148 0h4.588v8.981zm-4.587 -7.51c-1.665 0 -3.019 1.355 -3.019 3.019s1.354 3.02 3.019 3.02h3.117V1.471H8.148zm4.587 15.019H8.148c-2.476 0 -4.49 -2.014 -4.49 -4.49s2.014 -4.49 4.49 -4.49h4.588v8.98zM8.148 8.981c-1.665 0 -3.019 1.355 -3.019 3.019s1.355 3.019 3.019 3.019h3.117V8.981H8.148zM8.172 24c-2.489 0 -4.515 -2.014 -4.515 -4.49s2.014 -4.49 4.49 -4.49h4.588v4.441c0 2.503 -2.047 4.539 -4.563 4.539zm-.024 -7.51a3.023 3.023 0 0 0 -3.019 3.019c0 1.665 1.365 3.019 3.044 3.019 1.705 0 3.093 -1.376 3.093 -3.068v-2.97H8.148zm7.704 0h-.098c-2.476 0 -4.49 -2.014 -4.49 -4.49s2.014 -4.49 4.49 -4.49h.098c2.476 0 4.49 2.014 4.49 4.49s-2.014 4.49 -4.49 4.49zm-.097 -7.509c-1.665 0 -3.019 1.355 -3.019 3.019s1.355 3.019 3.019 3.019h.098c1.665 0 3.019 -1.355 3.019 -3.019s-1.355 -3.019 -3.019 -3.019h-.098z") }

    val CloudflareMark by lazy { filled("brand_cloudflare", "M16.5088 16.8447c.1475 -.5068 .0908 -.9707 -.1553 -1.3154 -.2246 -.3164 -.6045 -.499 -1.0615 -.5205l-8.6592 -.1123a.1559 .1559 0 0 1 -.1333 -.0713c-.0283 -.042 -.0351 -.0986 -.021 -.1553 .0278 -.084 .1123 -.1484 .2036 -.1562l8.7359 -.1123c1.0351 -.0489 2.1601 -.8868 2.5537 -1.9136l.499 -1.3013c.0215 -.0561 .0293 -.1128 .0147 -.168 -.5625 -2.5463 -2.835 -4.4453 -5.5499 -4.4453 -2.5039 0 -4.6284 1.6177 -5.3876 3.8614 -.4927 -.3658 -1.1187 -.5625 -1.794 -.499 -1.2026 .119 -2.1665 1.083 -2.2861 2.2856 -.0283 .31 -.0069 .6128 .0635 .894C1.5683 13.171 0 14.7754 0 16.752c0 .1748 .0142 .3515 .0352 .5273 .0141 .083 .0844 .1475 .1689 .1475h15.9814c.0909 0 .1758 -.0645 .2032 -.1553l.12 -.4268zm2.7568 -5.5634c-.0771 0 -.1611 0 -.2383 .0112 -.0566 0 -.1054 .0415 -.127 .0976l-.3378 1.1744c-.1475 .5068 -.0918 .9707 .1543 1.3164 .2256 .3164 .6055 .498 1.0625 .5195l1.8437 .1133c.0557 0 .1055 .0263 .1329 .0703 .0283 .043 .0351 .1074 .0214 .1562 -.0283 .084 -.1132 .1485 -.204 .1553l-1.921 .1123c-1.041 .0488 -2.1582 .8867 -2.5527 1.914l-.1406 .3585c-.0283 .0713 .0215 .1416 .0986 .1416h6.5977c.0771 0 .1474 -.0489 .169 -.126 .1122 -.4082 .1757 -.837 .1757 -1.2803 0 -2.6025 -2.125 -4.727 -4.7344 -4.727") }

    val SentryMark by lazy { filled("brand_sentry", "M13.91 2.505c-.873 -1.448 -2.972 -1.448 -3.844 0L6.904 7.92a15.478 15.478 0 0 1 8.53 12.811h-2.221A13.301 13.301 0 0 0 5.784 9.814l-2.926 5.06a7.65 7.65 0 0 1 4.435 5.848H2.194a.365 .365 0 0 1 -.298 -.534l1.413 -2.402a5.16 5.16 0 0 0 -1.614 -.913L.296 19.275a2.182 2.182 0 0 0 .812 2.999 2.24 2.24 0 0 0 1.086 .288h6.983a9.322 9.322 0 0 0 -3.845 -8.318l1.11 -1.922a11.47 11.47 0 0 1 4.95 10.24h5.915a17.242 17.242 0 0 0 -7.885 -15.28l2.244 -3.845a.37 .37 0 0 1 .504 -.13c.255 .14 9.75 16.708 9.928 16.9a.365 .365 0 0 1 -.327 .543h-2.287c.029 .612 .029 1.223 0 1.831h2.297a2.206 2.206 0 0 0 1.922 -3.31z") }

    val StripeMark by lazy { filled("brand_stripe", "M13.976 9.15c-2.172 -.806 -3.356 -1.426 -3.356 -2.409 0 -.831 .683 -1.305 1.901 -1.305 2.227 0 4.515 .858 6.09 1.631l.89 -5.494C18.252 .975 15.697 0 12.165 0 9.667 0 7.589 .654 6.104 1.872 4.56 3.147 3.757 4.992 3.757 7.218c0 4.039 2.467 5.76 6.476 7.219 2.585 .92 3.445 1.574 3.445 2.583 0 .98 -.84 1.545 -2.354 1.545 -1.875 0 -4.965 -.921 -6.99 -2.109l-.9 5.555C5.175 22.99 8.385 24 11.714 24c2.641 0 4.843 -.624 6.328 -1.813 1.664 -1.305 2.525 -3.236 2.525 -5.732 0 -4.128 -2.524 -5.851 -6.594 -7.305h.003z") }

    val SlackMark by lazy { filled("brand_slack", "M5.042 15.165a2.528 2.528 0 0 1 -2.52 2.523A2.528 2.528 0 0 1 0 15.165a2.527 2.527 0 0 1 2.522 -2.52h2.52v2.52zM6.313 15.165a2.527 2.527 0 0 1 2.521 -2.52 2.527 2.527 0 0 1 2.521 2.52v6.313A2.528 2.528 0 0 1 8.834 24a2.528 2.528 0 0 1 -2.521 -2.522v-6.313zM8.834 5.042a2.528 2.528 0 0 1 -2.521 -2.52A2.528 2.528 0 0 1 8.834 0a2.528 2.528 0 0 1 2.521 2.522v2.52H8.834zM8.834 6.313a2.528 2.528 0 0 1 2.521 2.521 2.528 2.528 0 0 1 -2.521 2.521H2.522A2.528 2.528 0 0 1 0 8.834a2.528 2.528 0 0 1 2.522 -2.521h6.312zM18.956 8.834a2.528 2.528 0 0 1 2.522 -2.521A2.528 2.528 0 0 1 24 8.834a2.528 2.528 0 0 1 -2.522 2.521h-2.522V8.834zM17.688 8.834a2.528 2.528 0 0 1 -2.523 2.521 2.527 2.527 0 0 1 -2.52 -2.521V2.522A2.527 2.527 0 0 1 15.165 0a2.528 2.528 0 0 1 2.523 2.522v6.312zM15.165 18.956a2.528 2.528 0 0 1 2.523 2.522A2.528 2.528 0 0 1 15.165 24a2.527 2.527 0 0 1 -2.52 -2.522v-2.522h2.52zM15.165 17.688a2.527 2.527 0 0 1 -2.52 -2.523 2.526 2.526 0 0 1 2.52 -2.52h6.313A2.527 2.527 0 0 1 24 15.165a2.528 2.528 0 0 1 -2.522 2.523h-6.313z") }

    val DatabaseMark by lazy {
        stroke(
            "brand_db",
            2f,
            "M12 4c4.4 0 8 1.3 8 3s-3.6 3-8 3-8-1.3-8-3 3.6-3 8-3Z",
            "M4 7v5c0 1.7 3.6 3 8 3s8-1.3 8-3V7",
            "M4 12v5c0 1.7 3.6 3 8 3s8-1.3 8-3v-5",
        )
    }

    val DockerMark by lazy { filled("brand_docker", "M13.983 11.078h2.119a.186 .186 0 0 0 .186 -.185V9.006a.186 .186 0 0 0 -.186 -.186h-2.119a.185 .185 0 0 0 -.185 .185v1.888c0 .102 .083 .185 .185 .185m-2.954 -5.43h2.118a.186 .186 0 0 0 .186 -.186V3.574a.186 .186 0 0 0 -.186 -.185h-2.118a.185 .185 0 0 0 -.185 .185v1.888c0 .102 .082 .185 .185 .185m0 2.716h2.118a.187 .187 0 0 0 .186 -.186V6.29a.186 .186 0 0 0 -.186 -.185h-2.118a.185 .185 0 0 0 -.185 .185v1.887c0 .102 .082 .185 .185 .186m-2.93 0h2.12a.186 .186 0 0 0 .184 -.186V6.29a.185 .185 0 0 0 -.185 -.185H8.1a.185 .185 0 0 0 -.185 .185v1.887c0 .102 .083 .185 .185 .186m-2.964 0h2.119a.186 .186 0 0 0 .185 -.186V6.29a.185 .185 0 0 0 -.185 -.185H5.136a.186 .186 0 0 0 -.186 .185v1.887c0 .102 .084 .185 .186 .186m5.893 2.715h2.118a.186 .186 0 0 0 .186 -.185V9.006a.186 .186 0 0 0 -.186 -.186h-2.118a.185 .185 0 0 0 -.185 .185v1.888c0 .102 .082 .185 .185 .185m-2.93 0h2.12a.185 .185 0 0 0 .184 -.185V9.006a.185 .185 0 0 0 -.184 -.186h-2.12a.185 .185 0 0 0 -.184 .185v1.888c0 .102 .083 .185 .185 .185m-2.964 0h2.119a.185 .185 0 0 0 .185 -.185V9.006a.185 .185 0 0 0 -.184 -.186h-2.12a.186 .186 0 0 0 -.186 .186v1.887c0 .102 .084 .185 .186 .185m-2.92 0h2.12a.185 .185 0 0 0 .184 -.185V9.006a.185 .185 0 0 0 -.184 -.186h-2.12a.185 .185 0 0 0 -.184 .185v1.888c0 .102 .082 .185 .185 .185M23.763 9.89c-.065 -.051 -.672 -.51 -1.954 -.51 -.338 .001 -.676 .03 -1.01 .087 -.248 -1.7 -1.653 -2.53 -1.716 -2.566l-.344 -.199 -.226 .327c-.284 .438 -.49 .922 -.612 1.43 -.23 .97 -.09 1.882 .403 2.661 -.595 .332 -1.55 .413 -1.744 .42H.751a.751 .751 0 0 0 -.75 .748 11.376 11.376 0 0 0 .692 4.062c.545 1.428 1.355 2.48 2.41 3.124 1.18 .723 3.1 1.137 5.275 1.137 .983 .003 1.963 -.086 2.93 -.266a12.248 12.248 0 0 0 3.823 -1.389c.98 -.567 1.86 -1.288 2.61 -2.136 1.252 -1.418 1.998 -2.997 2.553 -4.4h.221c1.372 0 2.215 -.549 2.68 -1.009 .309 -.293 .55 -.65 .707 -1.046l.098 -.288Z") }

    val AtlassianMark by lazy { filled("brand_atlassian", "M7.12 11.084a.683 .683 0 0 0 -1.16 .126L.075 22.974a.703 .703 0 0 0 .63 1.018h8.19a.678 .678 0 0 0 .63 -.39c1.767 -3.65 .696 -9.203 -2.406 -12.52zM11.434 .386a15.515 15.515 0 0 0 -.906 15.317l3.95 7.9a.703 .703 0 0 0 .628 .388h8.19a.703 .703 0 0 0 .63 -1.017L12.63 .38a.664 .664 0 0 0 -1.196 .006z") }

    val OpenAiMark by lazy { filled("brand_openai", "M22.2819 9.8211a5.9847 5.9847 0 0 0 -.5157 -4.9108 6.0462 6.0462 0 0 0 -6.5098 -2.9A6.0651 6.0651 0 0 0 4.9807 4.1818a5.9847 5.9847 0 0 0 -3.9977 2.9 6.0462 6.0462 0 0 0 .7427 7.0966 5.98 5.98 0 0 0 .511 4.9107 6.051 6.051 0 0 0 6.5146 2.9001A5.9847 5.9847 0 0 0 13.2599 24a6.0557 6.0557 0 0 0 5.7718 -4.2058 5.9894 5.9894 0 0 0 3.9977 -2.9001 6.0557 6.0557 0 0 0 -.7475 -7.0729zm-9.022 12.6081a4.4755 4.4755 0 0 1 -2.8764 -1.0408l.1419 -.0804 4.7783 -2.7582a.7948 .7948 0 0 0 .3927 -.6813v-6.7369l2.02 1.1686a.071 .071 0 0 1 .038 .052v5.5826a4.504 4.504 0 0 1 -4.4945 4.4944zm-9.6607 -4.1254a4.4708 4.4708 0 0 1 -.5346 -3.0137l.142 .0852 4.783 2.7582a.7712 .7712 0 0 0 .7806 0l5.8428 -3.3685v2.3324a.0804 .0804 0 0 1 -.0332 .0615L9.74 19.9502a4.4992 4.4992 0 0 1 -6.1408 -1.6464zM2.3408 7.8956a4.485 4.485 0 0 1 2.3655 -1.9728V11.6a.7664 .7664 0 0 0 .3879 .6765l5.8144 3.3543 -2.0201 1.1685a.0757 .0757 0 0 1 -.071 0l-4.8303 -2.7865A4.504 4.504 0 0 1 2.3408 7.872zm16.5963 3.8558L13.1038 8.364 15.1192 7.2a.0757 .0757 0 0 1 .071 0l4.8303 2.7913a4.4944 4.4944 0 0 1 -.6765 8.1042v-5.6772a.79 .79 0 0 0 -.407 -.667zm2.0107 -3.0231l-.142 -.0852 -4.7735 -2.7818a.7759 .7759 0 0 0 -.7854 0L9.409 9.2297V6.8974a.0662 .0662 0 0 1 .0284 -.0615l4.8303 -2.7866a4.4992 4.4992 0 0 1 6.6802 4.66zM8.3065 12.863l-2.02 -1.1638a.0804 .0804 0 0 1 -.038 -.0567V6.0742a4.4992 4.4992 0 0 1 7.3757 -3.4537l-.142 .0805L8.704 5.459a.7948 .7948 0 0 0 -.3927 .6813zm1.0976 -2.3654l2.602 -1.4998 2.6069 1.4998v2.9994l-2.5974 1.4997 -2.6067 -1.4997Z") }

    val AnthropicMark by lazy { filled("brand_anthropic", "M17.3041 3.541h-3.6718l6.696 16.918H24Zm-10.6082 0L0 20.459h3.7442l1.3693 -3.5527h7.0052l1.3693 3.5528h3.7442L10.5363 3.5409Zm-.3712 10.2232 2.2914 -5.9456 2.2914 5.9456Z") }

    val AwsMark by lazy {
        stroke(
            "brand_aws",
            2f,
            "M5 14.5c4 3 10 3 14 0",
            "M17 13.5l2.2 1-.6 2.3",
            "M6 10l2-4 2 4M6.6 8.8h2.8M12 6l1.5 4 1.5-4 1.5 4L18 6",
        )
    }

    val MicrosoftMark by lazy {
        filled(
            "brand_microsoft",
            "M3 3h8.5v8.5H3ZM12.5 3H21v8.5h-8.5ZM3 12.5h8.5V21H3ZM12.5 12.5H21V21h-8.5Z",
        )
    }

    val BookDocsMark by lazy {
        stroke(
            "brand_docs",
            2f,
            "M4 5.5A2.5 2.5 0 0 1 6.5 3H20v17H6.5A2.5 2.5 0 0 1 4 17.5Z",
            "M4 17.5A2.5 2.5 0 0 1 6.5 15H20",
            "M9 7h7M9 11h5",
        )
    }

    val CompassMark by lazy {
        stroke(
            "brand_compass",
            2f,
            "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18Z",
            "m15.5 8.5-2.2 5.2-5.3 2.3 2.2-5.2Z",
        )
    }

    val FlameMark by lazy {
        stroke(
            "brand_flame",
            2f,
            "M12 3c.5 3.5-3 5.5-3 9a3 3 0 0 0 6 0c0-1.8-.8-3.2-1.5-4.5 2.2 1.2 4.5 3.6 4.5 7A6 6 0 1 1 6 14.5c0-3.8 2.5-6.5 6-11.5Z",
        )
    }

    val DownloadMark by lazy {
        stroke(
            "brand_download",
            2.1f,
            "M12 4v11M7.5 11.5 12 16l4.5-4.5M5 20h14",
        )
    }

    val GlobeMark by lazy {
        stroke(
            "brand_globe",
            1.9f,
            "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18Z",
            "M3 12h18",
            "M12 3a14 14 0 0 1 0 18M12 3a14 14 0 0 0 0 18",
        )
    }

    val PlayMark by lazy {
        filled("brand_play", "M7 5.5v13l11-6.5Z")
    }

    val BrowserMark by lazy {
        stroke(
            "brand_browser",
            2f,
            "M3 6a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2Z",
            "M3 9h18",
            "M7 6.5h.01M10 6.5h.01",
        )
    }

    val PayPalMark by lazy { filled("brand_paypal", "M7.016 19.198h-4.2a.562 .562 0 0 1 -.555 -.65L5.093 .584A.692 .692 0 0 1 5.776 0h7.222c3.417 0 5.904 2.488 5.846 5.5 -.006 .25 -.027 .5 -.066 .747A6.794 6.794 0 0 1 12.071 12H8.743a.69 .69 0 0 0 -.682 .583l-.325 2.056 -.013 .083 -.692 4.39 -.015 .087zM19.79 6.142c-.01 .087 -.01 .175 -.023 .261a7.76 7.76 0 0 1 -7.695 6.598H9.007l-.283 1.795 -.013 .083 -.692 4.39 -.134 .843 -.014 .088H6.86l-.497 3.15a.562 .562 0 0 0 .555 .65h3.612c.34 0 .63 -.249 .683 -.585l.952 -6.031a.692 .692 0 0 1 .683 -.584h2.126a6.793 6.793 0 0 0 6.707 -5.752c.306 -1.95 -.466 -3.744 -1.89 -4.906z") }

    val GeminiMark by lazy { filled("brand_googlegemini", "M11.04 19.32Q12 21.51 12 24q0 -2.49 .93 -4.68 .96 -2.19 2.58 -3.81t3.81 -2.55Q21.51 12 24 12q-2.49 0 -4.68 -.93a12.3 12.3 0 0 1 -3.81 -2.58 12.3 12.3 0 0 1 -2.58 -3.81Q12 2.49 12 0q0 2.49 -.96 4.68 -.93 2.19 -2.55 3.81a12.3 12.3 0 0 1 -3.81 2.58Q2.49 12 0 12q2.49 0 4.68 .96 2.19 .93 3.81 2.55t2.55 3.81") }

    val XMark by lazy { filled("brand_x", "M18.901 1.153h3.68l-8.04 9.19L24 22.846h-7.406l-5.8 -7.584 -6.638 7.584H.474l8.6 -9.83L0 1.154h7.594l5.243 6.932ZM17.61 20.644h2.039L6.486 3.24H4.298Z") }

    data class Spec(val icon: ImageVector, val tint: Color, val bgTint: Color)

    fun resolve(key: String): Spec? {
        val k = key.trim().lowercase()
        return when {
            k == "google" || k.contains("google_drive") || k.contains("gmail") ->
                Spec(GoogleMark, Color(0xFF60A5FA), Color(0xFF4285F4).copy(alpha = 0.16f))
            k == "notion" || k.contains("notion") ->
                Spec(NotionMark, Color(0xFFF3F4F6), Color(0xFFFFFFFF).copy(alpha = 0.10f))
            k == "github" || k.contains("github") || k == "host_git" ->
                Spec(GitHubMark, Color(0xFFF3F4F6), Color(0xFFFFFFFF).copy(alpha = 0.11f))
            k.contains("vercel") ->
                Spec(VercelMark, Color(0xFFFFFFFF), Color(0xFFFFFFFF).copy(alpha = 0.12f))
            k.contains("supabase") ->
                Spec(SupabaseMark, Color(0xFF3ECF8E), Color(0xFF3ECF8E).copy(alpha = 0.16f))
            k.contains("linear") ->
                Spec(LinearMark, Color(0xFF818CF8), Color(0xFF5E6AD2).copy(alpha = 0.18f))
            k.contains("figma") ->
                Spec(FigmaMark, Color(0xFFA259FF), Color(0xFFA259FF).copy(alpha = 0.18f))
            k.contains("sentry") ->
                Spec(SentryMark, Color(0xFFFF6B57), Color(0xFFFB4226).copy(alpha = 0.16f))
            k.contains("paypal") ->
                Spec(PayPalMark, Color(0xFF38BDF8), Color(0xFF009CDE).copy(alpha = 0.16f))
            k.contains("stripe") ->
                Spec(StripeMark, Color(0xFF818CF8), Color(0xFF635BFF).copy(alpha = 0.18f))
            k.contains("cloudflare") ->
                Spec(CloudflareMark, Color(0xFFF59E0B), Color(0xFFF38020).copy(alpha = 0.16f))
            k.contains("slack") ->
                Spec(SlackMark, Color(0xFFF43F5E), Color(0xFFE01E5A).copy(alpha = 0.16f))
            k.contains("docker") ->
                Spec(DockerMark, Color(0xFF38BDF8), Color(0xFF2496ED).copy(alpha = 0.16f))
            k.contains("neon") || k.contains("postgres") || k.contains("prisma") ->
                Spec(DatabaseMark, Color(0xFF34D399), Color(0xFF10B981).copy(alpha = 0.16f))
            k.contains("firebase") || k.contains("firecrawl") ->
                Spec(FlameMark, Color(0xFFFB923C), Color(0xFFF97316).copy(alpha = 0.16f))
            k.contains("atlassian") || k.contains("jira") ->
                Spec(AtlassianMark, Color(0xFF3B82F6), Color(0xFF2684FF).copy(alpha = 0.16f))
            k == "gemini" ->
                Spec(GeminiMark, Color(0xFF8AB4F8), Color(0xFF4285F4).copy(alpha = 0.16f))
            k == "grok" ->
                Spec(XMark, Color(0xFFF3F4F6), Color(0xFFFFFFFF).copy(alpha = 0.10f))
            k == "compatible" ->
                Spec(GlobeMark, Color(0xFF34D399), Color(0xFF10B981).copy(alpha = 0.16f))
            k.contains("openai") ->
                Spec(OpenAiMark, Color(0xFF10B981), Color(0xFF10A37F).copy(alpha = 0.16f))
            k.contains("claude") || k.contains("anthropic") ->
                Spec(AnthropicMark, Color(0xFFE58A68), Color(0xFFD97757).copy(alpha = 0.16f))
            k.contains("aws") ->
                Spec(AwsMark, Color(0xFFFBBF24), Color(0xFFFF9900).copy(alpha = 0.16f))
            k.contains("microsoft") ->
                Spec(MicrosoftMark, Color(0xFF38BDF8), Color(0xFF00A4EF).copy(alpha = 0.16f))
            k.contains("composio") ->
                Spec(PuIcons.Bolt, Color(0xFFC084FC), Color(0xFF8B5CF6).copy(alpha = 0.20f))
            k.contains("context7") || k.contains("svelte") || k.contains("astro") ->
                Spec(BookDocsMark, Color(0xFF60A5FA), Color(0xFF3B82F6).copy(alpha = 0.16f))
            k.contains("deepwiki") ->
                Spec(CompassMark, Color(0xFFFBBF24), Color(0xFFF59E0B).copy(alpha = 0.16f))
            k.contains("tavily") || k.contains("exa") || k.contains("brave") ->
                Spec(PuIcons.Search, Color(0xFF38BDF8), Color(0xFF0EA5E9).copy(alpha = 0.16f))
            k.contains("semgrep") ->
                Spec(PuIcons.Shield, Color(0xFF34D399), Color(0xFF10B981).copy(alpha = 0.16f))
            k.contains("playwright") ->
                Spec(BrowserMark, Color(0xFF4ADE80), Color(0xFF22C55E).copy(alpha = 0.16f))
            k.contains("youtube") || k == "local_videos_player" ->
                Spec(PlayMark, Color(0xFFF87171), Color(0xFFEF4444).copy(alpha = 0.16f))
            k == "local_dev_workbench" ->
                Spec(PuIcons.Terminal, Color(0xFFC084FC), Color(0xFF8B5CF6).copy(alpha = 0.18f))
            k == "local_documents" || k == "host_filesystem" ->
                Spec(PuIcons.File, Color(0xFF60A5FA), Color(0xFF3B82F6).copy(alpha = 0.16f))
            k == "local_media_downloader" ->
                Spec(DownloadMark, Color(0xFF34D399), Color(0xFF10B981).copy(alpha = 0.16f))
            k == "local_web_fetch" || k == "host_fetch" ->
                Spec(GlobeMark, Color(0xFF38BDF8), Color(0xFF0EA5E9).copy(alpha = 0.16f))
            k == "local_open_meteo" ->
                Spec(PuIcons.Sun, Color(0xFFFBBF24), Color(0xFFF59E0B).copy(alpha = 0.16f))
            k.contains("memory") || k.contains("thinking") ->
                Spec(PuIcons.Sparkle, Color(0xFFC084FC), Color(0xFFA855F7).copy(alpha = 0.18f))
            k.contains("time") ->
                Spec(PuIcons.Calendar, Color(0xFF93C5FD), Color(0xFF3B82F6).copy(alpha = 0.16f))
            else -> null
        }
    }
}

@Composable
fun BrandIconBadge(
    brandKey: String,
    fallbackGlyph: String,
    modifier: Modifier = Modifier,
    dim: Boolean = false,
    size: Dp = 40.dp,
) {
    val c = pu
    val spec = BrandIcons.resolve(brandKey)
    val shape = RoundedCornerShape(11.dp)
    val bg = when {
        dim -> c.bg
        spec != null -> spec.bgTint
        else -> c.bg
    }
    val border = if (spec != null && !dim) spec.tint.copy(alpha = 0.25f) else c.lineSoft
    Box(
        modifier
            .size(size)
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (spec != null) {
            Icon(
                imageVector = spec.icon,
                contentDescription = null,
                tint = when {
                    dim -> c.textSub
                    // White marks would vanish on the light theme.
                    !c.dark && spec.tint.luminance() > 0.8f -> c.text
                    else -> spec.tint
                },
                modifier = Modifier.size(size * 0.54f),
            )
        } else {
            Text(
                text = fallbackGlyph,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = if (dim) c.textSub else c.text,
            )
        }
    }
}
