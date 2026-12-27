package br.edu.iffar.biovision.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.edu.iffar.biovision.R
import br.edu.iffar.biovision.data.local.LocalUserSettings
import br.edu.iffar.biovision.ui.common.AppLanguage
import br.edu.iffar.biovision.ui.common.OnboardingStrings

@Composable
fun LocalNameScreen(onContinue: () -> Unit) {
    val context = LocalContext.current
    val userSettings = remember { LocalUserSettings(context) }
    var selectedLanguage by remember { mutableStateOf(AppLanguage.fromCode(userSettings.language())) }
    var name by remember { mutableStateOf(userSettings.name().orEmpty()) }
    val valid = name.trim().isNotEmpty()

    val saveAndProceed = {
        if (valid) {
            userSettings.saveName(name)
            userSettings.saveLanguage(selectedLanguage.code)
            onContinue()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF121411))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Logotipo no topo esquerdo (Tucano + IFFar BIOVISION)
            Image(
                painter = painterResource(id = R.drawable.biovision_semfundo),
                contentDescription = "IFFar BIOVISION",
                modifier = Modifier
                    .height(54.dp)
                    .padding(vertical = 4.dp)
            )

            Spacer(modifier = Modifier.height(28.dp))

            // Titulo com 2 linhas e cores diferentes (Branco e Verde)
            Text(
                text = OnboardingStrings.namePromptLine1(selectedLanguage),
                color = Color.White,
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 38.sp
            )
            Text(
                text = OnboardingStrings.namePromptLine2(selectedLanguage),
                color = Color(0xFF4EFA79),
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 38.sp
            )

            Spacer(modifier = Modifier.height(30.dp))

            // Campo de texto estilizado com icone de pessoa
            OutlinedTextField(
                value = name,
                onValueChange = { if (it.length <= 50) name = it },
                placeholder = {
                    Text(
                        text = OnboardingStrings.nameLabel(selectedLanguage),
                        color = Color(0xFF6B756E),
                        fontSize = 16.sp
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Person,
                        contentDescription = null,
                        tint = if (valid) Color(0xFF4EFA79) else Color(0xFF8E9991),
                        modifier = Modifier.size(24.dp)
                    )
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { saveAndProceed() }),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedContainerColor = Color(0xFF0C100D),
                    unfocusedContainerColor = Color(0xFF0C100D),
                    focusedBorderColor = Color(0xFF4EFA79),
                    unfocusedBorderColor = Color(0xFF1E3A26),
                    cursorColor = Color(0xFF4EFA79)
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(30.dp))

            // Seção de idioma
            Text(
                text = OnboardingStrings.languagePrompt(selectedLanguage),
                color = Color(0xFFDFE6E1),
                fontSize = 15.sp,
                fontWeight = FontWeight.Normal
            )

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AppLanguage.entries.forEach { lang ->
                    val isSelected = lang == selectedLanguage
                    val borderColor = if (isSelected) Color(0xFF4EFA79) else Color(0xFF222B25)
                    val bgColor = if (isSelected) Color(0xFF0D1E13) else Color(0xFF0E1210)
                    val textColor = if (isSelected) Color(0xFF4EFA79) else Color(0xFFDFE6E1)

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(54.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(bgColor)
                            .border(if (isSelected) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(12.dp))
                            .clickable {
                                selectedLanguage = lang
                                userSettings.saveLanguage(lang.code)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = lang.displayName,
                            color = textColor,
                            fontSize = 14.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                        )
                    }
                }
            }
        }

        // Botão Continuar
        Button(
            onClick = saveAndProceed,
            enabled = valid,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            shape = RoundedCornerShape(16.dp),
            border = if (!valid) BorderStroke(1.dp, Color(0xFF1E3A26)) else null,
            colors = ButtonDefaults.buttonColors(
                containerColor = Color(0xFF3DD368),
                contentColor = Color.Black,
                disabledContainerColor = Color(0xFF14241A),
                disabledContentColor = Color(0xFF5E6D62)
            )
        ) {
            Text(
                text = OnboardingStrings.continueButton(selectedLanguage),
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            )
        }
    }
}
