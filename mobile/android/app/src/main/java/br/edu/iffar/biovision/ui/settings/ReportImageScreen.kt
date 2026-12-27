package br.edu.iffar.biovision.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ImageNotSupported
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.edu.iffar.biovision.BioVisionApplication
import br.edu.iffar.biovision.BuildConfig
import br.edu.iffar.biovision.data.local.PhotoCreditCatalog
import br.edu.iffar.biovision.data.local.contributions.CatalogImageCandidate
import br.edu.iffar.biovision.data.local.contributions.ContributionApiResult
import br.edu.iffar.biovision.data.local.contributions.ContributionValidator
import br.edu.iffar.biovision.data.local.contributions.ImageReportDraft
import br.edu.iffar.biovision.data.local.contributions.ImageReportReason
import br.edu.iffar.biovision.data.local.contributions.SubmissionRecord
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val ReportBg = Color(0xFF121411)
private val ReportSurface = Color(0xFF1F2321)
private val ReportBorder = Color(0xFF3A403C)
private val ReportAccent = Color(0xFF8BEA52)
private val ReportMuted = Color(0xFF9EA5A0)
private val ReportWarnBg = Color(0xFF2B2618)
private val ReportWarnFg = Color(0xFFFFD87A)
private val ReportErrorBg = Color(0xFF2E1A1A)
private val ReportErrorFg = Color(0xFFFFA29B)
private val ReportSuccessBg = Color(0xFF182A1E)
private val ReportSuccessFg = Color(0xFF9AEB7C)

private data class ReportBanner(
    val title: String,
    val message: String,
    val isError: Boolean = false,
    val isWarning: Boolean = false
)

@Composable
fun ReportImageScreen(
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as BioVisionApplication
    val scope = rememberCoroutineScope()

    val allSpecies by app.speciesRepository.allSpecies.collectAsState(initial = emptyList())
    val allSubmissions by app.contributionsStore.submissions.collectAsState()
    val approvedItems by app.contributionsStore.approvedItems.collectAsState()

    val reportHistory = remember(allSubmissions) {
        allSubmissions.filter { it.kind == SubmissionRecord.KIND_REPORT }
    }

    var selectedSpeciesName by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedSpecies = remember(allSpecies, selectedSpeciesName) {
        selectedSpeciesName?.let { name -> allSpecies.firstOrNull { it.scientificName == name } }
    }

    val existingImages = remember(selectedSpecies, approvedItems) {
        selectedSpecies?.let { ContributionValidator.existingImagesFor(it, approvedItems) }.orEmpty()
    }

    var selectedImageUrl by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedCandidate: CatalogImageCandidate? = remember(existingImages, selectedImageUrl) {
        existingImages.firstOrNull { it.url == selectedImageUrl }
            ?: existingImages.singleOrNull()
    }

    var resolvedCreditSummary by remember { mutableStateOf("") }
    LaunchedEffect(selectedCandidate?.url) {
        val candidate = selectedCandidate
        if (candidate == null) {
            resolvedCreditSummary = ""
            return@LaunchedEffect
        }
        resolvedCreditSummary = withContext(Dispatchers.IO) {
            val entry = runCatching { PhotoCreditCatalog.lookup(context, candidate.url) }.getOrNull()
            buildString {
                val creditText = entry?.credit?.ifBlank { candidate.caption }.orEmpty().ifBlank { candidate.caption }
                if (creditText.isNotBlank()) append(creditText)
                if (!entry?.license.isNullOrBlank()) {
                    if (isNotEmpty()) append(" · ")
                    append(entry!!.license)
                }
            }.ifBlank { "Crédito não informado no inventário atual" }
        }
    }

    var selectedReasonId by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedReason = ImageReportReason.fromId(selectedReasonId)
    var description by rememberSaveable { mutableStateOf("") }
    var suggestedCorrection by rememberSaveable { mutableStateOf("") }

    var submitting by remember { mutableStateOf(false) }
    var refreshingId by remember { mutableStateOf<String?>(null) }
    var feedback by remember { mutableStateOf<ReportBanner?>(null) }

    val apiConfigured = app.contributionsApiClient.isConfigured

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ReportBg)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onNavigateBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Voltar",
                        tint = Color.White
                    )
                }
                Column(modifier = Modifier.padding(start = 8.dp)) {
                    Text(
                        text = "Reportar imagem",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 22.sp
                    )
                    Text(
                        text = "Correção de créditos, espécie ou pedido de remoção",
                        color = ReportMuted,
                        fontSize = 12.sp
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (!apiConfigured) {
                    ReportBannerCard(
                        ReportBanner(
                            title = "Envio remoto ainda não configurado",
                            message = "Esta compilação do aplicativo ainda não possui endereço HTTPS de contribuições configurado. " +
                                "Você pode revisar os campos localmente, mas o relato só será transmitido quando o serviço estiver publicado.",
                            isWarning = true
                        )
                    )
                }

                // 1. Espécie
                SectionLabel("1. ESPÉCIE DO CATÁLOGO")
                CatalogSpeciesPicker(
                    allSpecies = allSpecies,
                    approvedItems = approvedItems,
                    selectedSpecies = selectedSpecies,
                    onSelectSpecies = { species ->
                        selectedSpeciesName = species.scientificName
                        selectedImageUrl = null
                    },
                    allowWithoutPhotoFilter = false,
                    emptyHint = "Busque a espécie cuja imagem deseja reportar."
                )

                // 2. Imagens existentes da espécie
                SectionLabel("2. IMAGEM A REPORTAR")
                when {
                    selectedSpecies == null -> {
                        Text(
                            text = "Selecione primeiro uma espécie para visualizar as imagens associadas a ela.",
                            color = ReportMuted,
                            fontSize = 13.sp
                        )
                    }
                    existingImages.isEmpty() -> {
                        Surface(
                            color = ReportSurface,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, ReportBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ImageNotSupported,
                                    contentDescription = null,
                                    tint = ReportWarnFg
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = "Esta espécie ainda não possui imagens cadastradas no catálogo.",
                                    color = ReportMuted,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }
                    else -> {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            existingImages.forEach { candidate ->
                                val isSelected = selectedCandidate?.url == candidate.url
                                Surface(
                                    color = if (isSelected) Color(0xFF1F2B21) else ReportSurface,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, if (isSelected) ReportAccent else ReportBorder),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(
                                            role = Role.RadioButton,
                                            onClickLabel = "Selecionar imagem ${candidate.label}"
                                        ) { selectedImageUrl = candidate.url }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        AsyncImage(
                                            model = candidate.url,
                                            contentDescription = "Miniatura de ${candidate.label}",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(64.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(Color(0xFF0D120F))
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = candidate.label,
                                                color = Color.White,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 14.sp
                                            )
                                            if (candidate.isCommunityApproved) {
                                                Text(
                                                    text = "Contribuição comunitária aprovada",
                                                    color = ReportSuccessFg,
                                                    fontSize = 11.sp
                                                )
                                            }
                                            if (candidate.caption.isNotBlank()) {
                                                Text(
                                                    text = candidate.caption,
                                                    color = ReportMuted,
                                                    fontSize = 12.sp,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        RadioButton(
                                            selected = isSelected,
                                            onClick = { selectedImageUrl = candidate.url },
                                            colors = RadioButtonDefaults.colors(
                                                selectedColor = ReportAccent,
                                                unselectedColor = ReportMuted
                                            )
                                        )
                                    }
                                }
                            }
                            if (selectedCandidate != null && resolvedCreditSummary.isNotBlank()) {
                                Text(
                                    text = "Crédito atual registrado: $resolvedCreditSummary",
                                    color = ReportMuted,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp
                                )
                            }
                        }
                    }
                }

                // 3. Motivo
                SectionLabel("3. MOTIVO DO RELATO *")
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ImageReportReason.values().forEach { reason ->
                        val isSelected = selectedReason == reason
                        Surface(
                            color = if (isSelected) Color(0xFF1F2B21) else ReportSurface,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (isSelected) ReportAccent else ReportBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(
                                    role = Role.RadioButton,
                                    onClickLabel = "Selecionar motivo ${reason.label}"
                                ) { selectedReasonId = reason.id }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                RadioButton(
                                    selected = isSelected,
                                    onClick = { selectedReasonId = reason.id },
                                    colors = RadioButtonDefaults.colors(
                                        selectedColor = ReportAccent,
                                        unselectedColor = ReportMuted
                                    )
                                )
                                Spacer(Modifier.width(6.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = reason.label,
                                        color = Color.White,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = reason.description,
                                        color = ReportMuted,
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp
                                    )
                                }
                            }
                        }
                    }
                }

                // 4. Detalhes
                SectionLabel("4. DESCRIÇÃO E SUGESTÃO")
                ContributionTextField(
                    value = description,
                    onValueChange = { if (it.length <= ContributionValidator.MAX_REPORT_DESCRIPTION_LENGTH) description = it },
                    label = "Descreva o problema *",
                    placeholder = "Explique o erro de crédito, espécie ou motivo da remoção (mín. 10 caracteres)",
                    singleLine = false,
                    minLines = 3
                )
                ContributionTextField(
                    value = suggestedCorrection,
                    onValueChange = {
                        if (it.length <= ContributionValidator.MAX_SUGGESTED_CORRECTION_LENGTH) {
                            suggestedCorrection = it
                        }
                    },
                    label = "Fonte ou correção sugerida (opcional)",
                    placeholder = "Link da fonte original, nome correto do autor/espécie ou contato do titular",
                    singleLine = false,
                    minLines = 2
                )

                feedback?.let { banner ->
                    ReportBannerCard(banner)
                }

                Button(
                    onClick = {
                        val candidate = selectedCandidate
                        val draft = ImageReportDraft(
                            speciesScientificName = selectedSpecies?.scientificName.orEmpty(),
                            speciesCommonNames = selectedSpecies?.nomes.orEmpty(),
                            imageSlot = candidate?.slot ?: br.edu.iffar.biovision.data.local.contributions.CatalogImageSlot.MAIN_PHOTO,
                            imageUrl = candidate?.url.orEmpty(),
                            currentCredit = resolvedCreditSummary,
                            reason = selectedReason,
                            description = description,
                            suggestedCorrection = suggestedCorrection,
                            appVersion = BuildConfig.VERSION_NAME
                        )
                        val errors = ContributionValidator.validateReport(draft)
                        if (errors.isNotEmpty()) {
                            feedback = ReportBanner(
                                title = "Revise os campos do relato",
                                message = errors.joinToString("\n• ", prefix = "• "),
                                isError = true
                            )
                            return@Button
                        }
                        submitting = true
                        feedback = null
                        scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                app.contributionsApiClient.submitReport(draft)
                            }
                            submitting = false
                            when (result) {
                                is ContributionApiResult.Success -> {
                                    val resp = result.data
                                    val record = SubmissionRecord(
                                        id = resp.reportId,
                                        kind = SubmissionRecord.KIND_REPORT,
                                        speciesScientificName = draft.speciesScientificName,
                                        speciesCommonNames = draft.speciesCommonNames,
                                        imageSlot = draft.imageSlot.key,
                                        status = resp.status,
                                        summary = draft.reason!!.label,
                                        reasonId = draft.reason.id,
                                        submittedAt = resp.receivedAt,
                                        updatedAt = resp.receivedAt
                                    )
                                    withContext(Dispatchers.IO) {
                                        app.contributionsStore.recordSubmission(record)
                                    }
                                    description = ""
                                    suggestedCorrection = ""
                                    selectedReasonId = null
                                    feedback = ReportBanner(
                                        title = "Relato enviado para análise",
                                        message = resp.message.ifBlank {
                                            "Protocolo ${resp.reportId}. A equipe revisará a imagem e os créditos informados."
                                        }
                                    )
                                }
                                is ContributionApiResult.Unconfigured -> {
                                    feedback = ReportBanner(
                                        title = "Serviço não configurado",
                                        message = result.message,
                                        isWarning = true
                                    )
                                }
                                is ContributionApiResult.Offline -> {
                                    feedback = ReportBanner(
                                        title = "Sem conexão",
                                        message = result.message,
                                        isError = true
                                    )
                                }
                                is ContributionApiResult.RateLimited -> {
                                    feedback = ReportBanner(
                                        title = "Limite temporário atingido",
                                        message = result.message,
                                        isWarning = true
                                    )
                                }
                                is ContributionApiResult.ValidationError -> {
                                    feedback = ReportBanner(
                                        title = "Dados recusados pelo servidor",
                                        message = result.message,
                                        isError = true
                                    )
                                }
                                is ContributionApiResult.ServerError -> {
                                    feedback = ReportBanner(
                                        title = "Erro no servidor",
                                        message = result.message,
                                        isError = true
                                    )
                                }
                            }
                        }
                    },
                    enabled = !submitting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ReportAccent,
                        contentColor = Color.Black,
                        disabledContainerColor = Color(0xFF394A35),
                        disabledContentColor = ReportMuted
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    if (submitting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = Color.Black,
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("Enviando…", fontWeight = FontWeight.Bold)
                    } else {
                        Text("Enviar relato", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                }

                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = ReportBorder)

                SectionLabel("SEUS RELATOS ENVIADOS")
                if (reportHistory.isEmpty()) {
                    Text(
                        text = "Nenhum relato enviado neste dispositivo ainda.",
                        color = ReportMuted,
                        fontSize = 13.sp
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        reportHistory.forEach { record ->
                            SubmissionHistoryCard(
                                record = record,
                                refreshing = refreshingId == record.id,
                                onRefreshStatus = {
                                    refreshingId = record.id
                                    scope.launch {
                                        val res = withContext(Dispatchers.IO) {
                                            app.contributionsStore.refreshSubmissionStatus(
                                                app.contributionsApiClient,
                                                record.id
                                            )
                                        }
                                        refreshingId = null
                                        if (res !is ContributionApiResult.Success) {
                                            val errMsg = when (res) {
                                                is ContributionApiResult.Unconfigured -> res.message
                                                is ContributionApiResult.Offline -> res.message
                                                is ContributionApiResult.RateLimited -> res.message
                                                is ContributionApiResult.ValidationError -> res.message
                                                is ContributionApiResult.ServerError -> res.message
                                                is ContributionApiResult.Success -> ""
                                            }
                                            feedback = ReportBanner(
                                                title = "Não foi possível atualizar o status",
                                                message = errMsg,
                                                isWarning = true
                                            )
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportBannerCard(banner: ReportBanner) {
    val (bg, fg, icon) = when {
        banner.isError -> Triple(ReportErrorBg, ReportErrorFg, Icons.Default.ErrorOutline)
        banner.isWarning -> Triple(ReportWarnBg, ReportWarnFg, Icons.Default.CloudOff)
        else -> Triple(ReportSuccessBg, ReportSuccessFg, Icons.Default.CheckCircle)
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, fg.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = banner.title,
                    color = fg,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = banner.message,
                    color = fg.copy(alpha = 0.92f),
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
            }
        }
    }
}
