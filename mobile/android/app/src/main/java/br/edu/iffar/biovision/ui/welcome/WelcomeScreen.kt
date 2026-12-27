package br.edu.iffar.biovision.ui.welcome

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.edu.iffar.biovision.R
import br.edu.iffar.biovision.data.local.LocalUserSettings
import br.edu.iffar.biovision.ui.common.AppLanguage
import br.edu.iffar.biovision.ui.common.OnboardingStrings

@Composable
fun WelcomeScreen(
    onProceed: () -> Unit
) {
    val context = LocalContext.current
    val userSettings = remember { LocalUserSettings(context) }
    val currentLang = remember { AppLanguage.fromCode(userSettings.language()) }

    val handleOpenRepository = {
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com"))
            context.startActivity(intent)
        }
    }

    // Cores oficiais da bandeira do Rio Grande do Sul e base #121411
    val baseDark = Color(0xFF121411)
    val rsRed = Color(0xFFEA3B3B)
    val rsYellow = Color(0xFFFFD600)
    val rsGreen = Color(0xFF38E54D)
    val rsWhite = Color.White

    val welcomeAnnotatedText = remember(currentLang) {
        buildAnnotatedString {
            withStyle(SpanStyle(color = rsWhite)) {
                append(OnboardingStrings.welcomePrefix(currentLang))
            }
            withStyle(SpanStyle(color = rsRed)) {
                append("Rio\n")
            }
            withStyle(SpanStyle(color = rsYellow)) {
                append("Grande")
            }
            withStyle(SpanStyle(color = rsWhite)) {
                append(" do ")
            }
            withStyle(SpanStyle(color = rsGreen)) {
                append("Sul.")
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(baseDark)
    ) {
        // Foto do tucano em tela cheia (Foto por Bonnie Kittle no Unsplash)
        Image(
            painter = painterResource(id = R.drawable.welcome_toucan),
            contentDescription = "Toucan background - Photo by Bonnie Kittle on Unsplash",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        // Overlay com degradê usando a tonalidade exata #121411
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to baseDark.copy(alpha = 0.65f),
                            0.20f to Color.Transparent,
                            0.48f to baseDark.copy(alpha = 0.30f),
                            0.72f to baseDark.copy(alpha = 0.85f),
                            1.0f to baseDark.copy(alpha = 0.98f)
                        )
                    )
                )
        )

        // Interface do usuário
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Topo da tela: Crédito da fotografia conforme solicitado
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                horizontalArrangement = Arrangement.Start,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = OnboardingStrings.photoCredit(currentLang),
                    color = Color.White.copy(alpha = 0.65f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            // Bloco posicionado mais para cima: Logo + Texto Estilizado RS + Botões
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 28.dp)
            ) {
                // Logotipo com silhueta do tucano e BIO VISION
                Image(
                    painter = painterResource(id = R.drawable.biovision_toucan_white),
                    contentDescription = "BioVision Logo",
                    modifier = Modifier
                        .size(56.dp)
                        .alpha(0.85f),
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.CenterStart
                )

                Spacer(modifier = Modifier.height(14.dp))

                // Texto: "Conheça & Identifique todas as espécies do Rio Grande do Sul."
                // com "Rio" em Vermelho, "Grande" em Amarelo e "Sul" em Verde
                Text(
                    text = welcomeAnnotatedText,
                    fontSize = 27.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 35.sp
                )

                Spacer(modifier = Modifier.height(28.dp))

                // Botões Prosseguir e Repositório
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Botão 1: Prosseguir (Fundo branco sólido, texto preto em negrito)
                    Button(
                        onClick = onProceed,
                        modifier = Modifier
                            .height(52.dp)
                            .weight(1f),
                        shape = RoundedCornerShape(26.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = Color.Black
                        )
                    ) {
                        Text(
                            text = OnboardingStrings.proceedButton(currentLang),
                            color = Color.Black,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // Botão 2: Repositório (Fundo translúcido com contorno branco fino)
                    OutlinedButton(
                        onClick = { handleOpenRepository() },
                        modifier = Modifier
                            .height(52.dp)
                            .weight(1f),
                        shape = RoundedCornerShape(26.dp),
                        border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.85f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = Color(0x33121411),
                            contentColor = Color.White
                        )
                    ) {
                        Text(
                            text = OnboardingStrings.repositoryButton(currentLang),
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}
