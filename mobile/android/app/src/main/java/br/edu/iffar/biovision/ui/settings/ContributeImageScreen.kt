package br.edu.iffar.biovision.ui.settings

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.edu.iffar.biovision.BioVisionApplication
import br.edu.iffar.biovision.BuildConfig
import br.edu.iffar.biovision.data.local.contributions.CatalogImageSlot
import br.edu.iffar.biovision.data.local.contributions.ContributionApiResult
import br.edu.iffar.biovision.data.local.contributions.ContributionDraft
import br.edu.iffar.biovision.data.local.contributions.ContributionLicenseOption
import br.edu.iffar.biovision.data.local.contributions.ContributionValidator
import br.edu.iffar.biovision.data.local.contributions.ImageSanitizer
import br.edu.iffar.biovision.data.local.contributions.PreparedContributionImage
import br.edu.iffar.biovision.data.local.contributions.SubmissionRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val BgColor = Color(0xFF121411)
private val SurfaceColor = Color(0xFF1F2321)
private val BorderColor = Color(0xFF3A403C)
private val AccentColor = Color(0xFF8BEA52)
private val MutedColor = Color(0xFF9EA5A0)
private val WarnBg = Color(0xFF2B2618)
private val WarnFg = Color(0xFFFFD87A)
private val ErrorBg = Color(0xFF2E1A1A)
private val ErrorFg = Color(0xFFFFA29B)
private val SuccessBg = Color(0xFF182A1E)
private val SuccessFg = Color(0xFF9AEB7C)

private data class FeedbackBanner(
    val title: String,
    val message: String,
    val tone: BannerTone
)

private enum class BannerTone { INFO, WARNING, ERROR, SUCCESS }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ContributeImageScreen(
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as BioVisionApplication
    val scope = rememberCoroutineScope()

    val allSpecies by app.speciesRepository.allSpecies.collectAsState(initial = emptyList())
    val allSubmissions by app.contributionsStore.submissions.collectAsState()
    val approvedItems by app.contributionsStore.approvedItems.collectAsState()
    val lastSyncAt by app.contributionsStore.lastApprovedSyncAt.collectAsState()

    val contributionHistory = remember(allSubmissions) {
        allSubmissions.filter { it.kind == SubmissionRecord.KIND_CONTRIBUTION }
    }

    var selectedSpeciesName by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedSpecies = remember(allSpecies, selectedSpeciesName) {
        selectedSpeciesName?.let { name -> allSpecies.firstOrNull { it.scientificName == name } }
    }

    var selectedSlotKey by rememberSaveable { mutableStateOf(CatalogImageSlot.MAIN_PHOTO.key) }
    val selectedSlot = CatalogImageSlot.fromKey(selectedSlotKey) ?: CatalogImageSlot.MAIN_PHOTO

    var preparedImage by remember { mutableStateOf<PreparedContributionImage?>(null) }
    var imageProcessing by remember { mutableStateOf(false) }
    var imageError by remember { mutableStateOf<String?>(null) }

    var authorName by rememberSaveable { mutableStateOf("") }
    var authorSource by rememberSaveable { mutableStateOf("") }
    var imageTitle by rememberSaveable { mutableStateOf("") }
    // Nenhuma licença pré-selecionada — escolha explícita obrigatória.
    var selectedLicenseId by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedLicense = ContributionLicenseOption.fromId(selectedLicenseId)
    var declarationAccepted by rememberSaveable { mutableStateOf(false) }

    var submitting by remember { mutableStateOf(false) }
    var syncingManifest by remember { mutableStateOf(false) }
    var refreshingId by remember { mutableStateOf<String?>(null) }
    var feedback by remember { mutableStateOf<FeedbackBanner?>(null) }

    val previewBitmap = remember(preparedImage) {
        preparedImage?.bytes?.let { bytes ->
            runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }.getOrNull()
        }
    }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        imageProcessing = true
        imageError = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                ImageSanitizer.sanitizeFromUri(context, uri)
            }
            imageProcessing = false
            result.onSuccess { clean ->
                preparedImage = clean
                imageError = null
            }.onFailure { err ->
                preparedImage = null
                imageError = err.message ?: "Não foi possível validar a imagem selecionada."
            }
        }
    }

    val apiConfigured = app.contributionsApiClient.isConfigured

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BgColor)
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
                        text = "Adicionar imagem",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 22.sp
                    )
                    Text(
                        text = "Contribuição sujeita à revisão manual",
                        color = MutedColor,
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
                    StatusBannerCard(
                        FeedbackBanner(
                            title = "Envio remoto ainda não configurado",
                            message = "Esta compilação do aplicativo ainda não possui endereço HTTPS de contribuições configurado. " +
                                "Você pode preencher e validar os dados localmente, mas o envio real só ocorrerá quando o serviço estiver publicado.",
                            tone = BannerTone.WARNING
                        )
                    )
                }

                // 1. Espécie
                SectionLabel("1. ESPÉCIE DO CATÁLOGO")
                CatalogSpeciesPicker(
                    allSpecies = allSpecies,
                    approvedItems = approvedItems,
                    selectedSpecies = selectedSpecies,
                    onSelectSpecies = { selectedSpeciesName = it.scientificName },
                    allowWithoutPhotoFilter = true
                )

                // 2. Tipo da imagem
                SectionLabel("2. TIPO DE FOTO")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CatalogImageSlot.uploadableSlots().forEach { slot ->
                        FilterChip(
                            selected = selectedSlot == slot,
                            onClick = { selectedSlotKey = slot.key },
                            label = { Text(slot.label, fontSize = 13.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = SurfaceColor,
                                labelColor = Color.White,
                                selectedContainerColor = AccentColor,
                                selectedLabelColor = Color.Black
                            )
                        )
                    }
                }

                // 3. Arquivo de imagem + sanitização EXIF
                SectionLabel("3. IMAGEM (JPEG, PNG OU WEBP · ATÉ 10 MB)")
                Surface(
                    color = SurfaceColor,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, BorderColor),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (imageProcessing) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    color = AccentColor,
                                    strokeWidth = 2.dp
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    "Validando imagem e removendo metadados EXIF/GPS…",
                                    color = Color.White,
                                    fontSize = 13.sp
                                )
                            }
                        } else if (preparedImage != null && previewBitmap != null) {
                            val img = preparedImage!!
                            Image(
                                bitmap = previewBitmap,
                                contentDescription = "Prévia da imagem selecionada",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(210.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF0D120F))
                            )
                            Text(
                                text = "${img.width}×${img.height} px · ${formatSizeKbMb(img.bytes.size)} · ${img.mimeType}",
                                color = MutedColor,
                                fontSize = 12.sp
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(SuccessBg)
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Shield,
                                    contentDescription = null,
                                    tint = SuccessFg,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Metadados EXIF, câmera e coordenadas GPS foram removidos desta cópia antes do envio.",
                                    color = SuccessFg,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp
                                )
                            }
                        } else {
                            Text(
                                text = "Escolha uma imagem nítida do animal (mínimo 300×300 px). " +
                                    "O aplicativo remove automaticamente dados EXIF e localização GPS antes de enviar.",
                                color = MutedColor,
                                fontSize = 13.sp,
                                lineHeight = 18.sp
                            )
                        }

                        imageError?.let { err ->
                            Text(
                                text = err,
                                color = ErrorFg,
                                fontSize = 12.sp
                            )
                        }

                        OutlinedButton(
                            onClick = { imagePickerLauncher.launch("image/*") },
                            enabled = !imageProcessing && !submitting,
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { contentDescription = "Escolher imagem do dispositivo" },
                            border = BorderStroke(1.dp, AccentColor),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.AddPhotoAlternate,
                                contentDescription = null,
                                tint = AccentColor,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (preparedImage == null) "Escolher imagem" else "Trocar imagem",
                                color = AccentColor,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                // 4. Créditos da foto
                SectionLabel("4. CRÉDITOS DA FOTO")
                ContributionTextField(
                    value = authorName,
                    onValueChange = { if (it.length <= ContributionValidator.MAX_AUTHOR_NAME_LENGTH) authorName = it },
                    label = "Autor ou pseudônimo *",
                    placeholder = "Como o crédito deve aparecer no catálogo"
                )
                ContributionTextField(
                    value = authorSource,
                    onValueChange = { if (it.length <= ContributionValidator.MAX_SOURCE_LENGTH) authorSource = it },
                    label = "Fonte ou perfil (opcional)",
                    placeholder = "Ex.: https://inaturalist.org/..., @usuario ou acervo pessoal"
                )
                ContributionTextField(
                    value = imageTitle,
                    onValueChange = { if (it.length <= ContributionValidator.MAX_TITLE_LENGTH) imageTitle = it },
                    label = "Título ou legenda (opcional)",
                    placeholder = "Ex.: Indivíduo adulto empoleirado em mata de galeria"
                )

                // 5. Licença ou permissão explícita (SEM pré-seleção)
                SectionLabel("5. LICENÇA OU PERMISSÃO DE USO *")
                Text(
                    text = "Escolha explicitamente sob qual licença ou permissão você autoriza o uso desta foto. " +
                        "Nenhuma opção é pré-selecionada e o BioVision nunca presume domínio público (CC0).",
                    color = MutedColor,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ContributionLicenseOption.values().forEach { option ->
                        val isSelected = selectedLicense == option
                        Surface(
                            color = if (isSelected) Color(0xFF1F2B21) else SurfaceColor,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (isSelected) AccentColor else BorderColor),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(
                                    role = Role.RadioButton,
                                    onClickLabel = "Selecionar licença ${option.label}"
                                ) { selectedLicenseId = option.id }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                RadioButton(
                                    selected = isSelected,
                                    onClick = { selectedLicenseId = option.id },
                                    colors = RadioButtonDefaults.colors(
                                        selectedColor = AccentColor,
                                        unselectedColor = MutedColor
                                    )
                                )
                                Spacer(Modifier.width(6.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = option.label,
                                        color = Color.White,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = option.description,
                                        color = MutedColor,
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp
                                    )
                                }
                            }
                        }
                    }
                }

                // 6. Declaração explícita
                SectionLabel("6. DECLARAÇÃO DE AUTORIA OU AUTORIZAÇÃO *")
                Surface(
                    color = SurfaceColor,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, if (declarationAccepted) AccentColor else BorderColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(
                            role = Role.Checkbox,
                            onClickLabel = "Confirmar declaração de autoria ou autorização"
                        ) { declarationAccepted = !declarationAccepted }
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Checkbox(
                            checked = declarationAccepted,
                            onCheckedChange = { declarationAccepted = it },
                            colors = CheckboxDefaults.colors(
                                checkedColor = AccentColor,
                                uncheckedColor = MutedColor,
                                checkmarkColor = Color.Black
                            )
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = ContributionDraft.DEFAULT_DECLARATION_TEXT,
                            color = Color(0xFFDCE2DE),
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                feedback?.let { banner ->
                    StatusBannerCard(banner)
                }

                Button(
                    onClick = {
                        val draft = ContributionDraft(
                            speciesScientificName = selectedSpecies?.scientificName.orEmpty(),
                            speciesCommonNames = selectedSpecies?.nomes.orEmpty(),
                            imageSlot = selectedSlot,
                            authorName = authorName,
                            authorSource = authorSource,
                            imageTitle = imageTitle,
                            license = selectedLicense,
                            authorDeclarationAccepted = declarationAccepted,
                            appVersion = BuildConfig.VERSION_NAME
                        )
                        val errors = ContributionValidator.validateContribution(draft, preparedImage)
                        if (errors.isNotEmpty()) {
                            feedback = FeedbackBanner(
                                title = "Revise os dados antes de enviar",
                                message = errors.joinToString("\n• ", prefix = "• "),
                                tone = BannerTone.ERROR
                            )
                            return@Button
                        }
                        val img = preparedImage!!
                        submitting = true
                        feedback = null
                        scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                app.contributionsApiClient.submitContribution(draft, img)
                            }
                            submitting = false
                            when (result) {
                                is ContributionApiResult.Success -> {
                                    val resp = result.data
                                    val record = SubmissionRecord(
                                        id = resp.submissionId,
                                        kind = SubmissionRecord.KIND_CONTRIBUTION,
                                        speciesScientificName = draft.speciesScientificName,
                                        speciesCommonNames = draft.speciesCommonNames,
                                        imageSlot = draft.imageSlot.key,
                                        status = resp.status,
                                        summary = draft.imageTitle.ifBlank { draft.authorName.trim() },
                                        licenseId = draft.license!!.id,
                                        imageSha256 = resp.imageSha256.ifBlank { img.sha256 },
                                        submittedAt = resp.receivedAt,
                                        updatedAt = resp.receivedAt
                                    )
                                    withContext(Dispatchers.IO) {
                                        app.contributionsStore.recordSubmission(record)
                                    }
                                    // Limpa campos da imagem enviada mantendo histórico visível
                                    preparedImage = null
                                    imageTitle = ""
                                    declarationAccepted = false
                                    selectedLicenseId = null
                                    feedback = FeedbackBanner(
                                        title = "Envio recebido (pendente de revisão)",
                                        message = resp.message.ifBlank {
                                            "Protocolo ${resp.submissionId}. A imagem só será associada à espécie após revisão e aprovação manual."
                                        },
                                        tone = BannerTone.SUCCESS
                                    )
                                }
                                is ContributionApiResult.Unconfigured -> {
                                    feedback = FeedbackBanner(
                                        title = "Serviço não configurado",
                                        message = result.message,
                                        tone = BannerTone.WARNING
                                    )
                                }
                                is ContributionApiResult.Offline -> {
                                    feedback = FeedbackBanner(
                                        title = "Sem conexão",
                                        message = result.message,
                                        tone = BannerTone.ERROR
                                    )
                                }
                                is ContributionApiResult.RateLimited -> {
                                    val waitText = result.retryAfterSeconds?.let { " Tente novamente em ${it}s." }.orEmpty()
                                    feedback = FeedbackBanner(
                                        title = "Limite temporário atingido",
                                        message = result.message + waitText,
                                        tone = BannerTone.WARNING
                                    )
                                }
                                is ContributionApiResult.ValidationError -> {
                                    feedback = FeedbackBanner(
                                        title = "Dados recusados pelo servidor",
                                        message = result.message,
                                        tone = BannerTone.ERROR
                                    )
                                }
                                is ContributionApiResult.ServerError -> {
                                    feedback = FeedbackBanner(
                                        title = "Erro no servidor",
                                        message = result.message,
                                        tone = BannerTone.ERROR
                                    )
                                }
                            }
                        }
                    },
                    enabled = !submitting && !imageProcessing,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AccentColor,
                        contentColor = Color.Black,
                        disabledContainerColor = Color(0xFF394A35),
                        disabledContentColor = Color(0xFF9EA5A0)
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
                        Text("Enviar para revisão", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                }

                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = BorderColor)

                // Seção de histórico local + sincronização de aprovações
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        SectionLabel("SEUS ENVIOS E APROVAÇÕES")
                        Text(
                            text = if (lastSyncAt != null) {
                                "${approvedItems.size} foto(s) aprovada(s) · Última sinc.: $lastSyncAt"
                            } else {
                                "${approvedItems.size} foto(s) aprovada(s) no catálogo local"
                            },
                            color = MutedColor,
                            fontSize = 12.sp
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            syncingManifest = true
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    app.contributionsStore.syncApprovedManifest(app.contributionsApiClient)
                                }
                                syncingManifest = false
                                feedback = when (res) {
                                    is ContributionApiResult.Success -> FeedbackBanner(
                                        title = "Aprovações sincronizadas",
                                        message = "${res.data.items.size} contribuição(ões) aprovada(s) disponível(is) no catálogo.",
                                        tone = BannerTone.SUCCESS
                                    )
                                    is ContributionApiResult.Unconfigured -> FeedbackBanner(
                                        title = "Serviço não configurado",
                                        message = res.message,
                                        tone = BannerTone.WARNING
                                    )
                                    is ContributionApiResult.Offline -> FeedbackBanner(
                                        title = "Sem conexão",
                                        message = res.message,
                                        tone = BannerTone.ERROR
                                    )
                                    is ContributionApiResult.RateLimited -> FeedbackBanner(
                                        title = "Aguarde para sincronizar",
                                        message = res.message,
                                        tone = BannerTone.WARNING
                                    )
                                    is ContributionApiResult.ValidationError -> FeedbackBanner(
                                        title = "Erro de validação",
                                        message = res.message,
                                        tone = BannerTone.ERROR
                                    )
                                    is ContributionApiResult.ServerError -> FeedbackBanner(
                                        title = "Erro ao sincronizar",
                                        message = res.message,
                                        tone = BannerTone.ERROR
                                    )
                                }
                            }
                        },
                        enabled = !syncingManifest,
                        border = BorderStroke(1.dp, AccentColor),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        if (syncingManifest) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = AccentColor,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Sync,
                                contentDescription = "Sincronizar aprovações",
                                tint = AccentColor,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Text("Sincronizar", color = AccentColor, fontSize = 12.sp)
                    }
                }

                if (contributionHistory.isEmpty()) {
                    Text(
                        text = "Nenhuma contribuição enviada neste dispositivo ainda.",
                        color = MutedColor,
                        fontSize = 13.sp
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        contributionHistory.forEach { record ->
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
                                        if (res is ContributionApiResult.Success &&
                                            res.data.status == SubmissionRecord.STATUS_APPROVED
                                        ) {
                                            withContext(Dispatchers.IO) {
                                                app.contributionsStore.syncApprovedManifest(app.contributionsApiClient)
                                            }
                                        } else if (res !is ContributionApiResult.Success) {
                                            val errMsg = when (res) {
                                                is ContributionApiResult.Unconfigured -> res.message
                                                is ContributionApiResult.Offline -> res.message
                                                is ContributionApiResult.RateLimited -> res.message
                                                is ContributionApiResult.ValidationError -> res.message
                                                is ContributionApiResult.ServerError -> res.message
                                                is ContributionApiResult.Success -> ""
                                            }
                                            feedback = FeedbackBanner(
                                                title = "Não foi possível atualizar o status",
                                                message = errMsg,
                                                tone = BannerTone.WARNING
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
internal fun SectionLabel(text: String) {
    Text(
        text = text,
        color = AccentColor,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp
    )
}

@Composable
internal fun ContributionTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    singleLine: Boolean = true,
    minLines: Int = 1
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        singleLine = singleLine,
        minLines = minLines,
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Color.White,
            unfocusedTextColor = Color.White,
            focusedContainerColor = SurfaceColor,
            unfocusedContainerColor = SurfaceColor,
            focusedLabelColor = AccentColor,
            unfocusedLabelColor = MutedColor,
            focusedBorderColor = AccentColor,
            unfocusedBorderColor = BorderColor,
            focusedPlaceholderColor = MutedColor,
            unfocusedPlaceholderColor = MutedColor,
            cursorColor = AccentColor
        ),
        shape = RoundedCornerShape(10.dp)
    )
}

@Composable
internal fun SubmissionHistoryCard(
    record: SubmissionRecord,
    refreshing: Boolean,
    onRefreshStatus: () -> Unit
) {
    val slotLabel = CatalogImageSlot.fromKey(record.imageSlot)?.label ?: record.imageSlot
    Surface(
        color = SurfaceColor,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, BorderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = record.speciesScientificName,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontStyle = FontStyle.Italic,
                        fontSize = 14.sp
                    )
                    Text(
                        text = buildString {
                            append(slotLabel)
                            if (record.licenseId.isNotBlank()) {
                                append(" · ")
                                append(record.licenseId)
                            }
                            if (record.reasonId.isNotBlank()) {
                                append(" · ")
                                append(record.reasonId)
                            }
                        },
                        color = MutedColor,
                        fontSize = 12.sp
                    )
                }
                TextButton(
                    onClick = onRefreshStatus,
                    enabled = !refreshing
                ) {
                    if (refreshing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            color = AccentColor,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Atualizar status do envio ${record.id}",
                            tint = AccentColor,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Text("Status", color = AccentColor, fontSize = 12.sp)
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Situação: ${SubmissionRecord.localizedStatus(record.status)} · Protocolo ${record.id}",
                color = when (record.status.lowercase()) {
                    SubmissionRecord.STATUS_APPROVED, SubmissionRecord.STATUS_RESOLVED -> SuccessFg
                    SubmissionRecord.STATUS_REJECTED -> ErrorFg
                    else -> WarnFg
                },
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
            if (record.reviewNote.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Nota da revisão: ${record.reviewNote}",
                    color = Color(0xFFD6DCD8),
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
private fun StatusBannerCard(banner: FeedbackBanner) {
    val (bg, fg, icon) = when (banner.tone) {
        BannerTone.SUCCESS -> Triple(SuccessBg, SuccessFg, Icons.Default.CheckCircle)
        BannerTone.WARNING -> Triple(WarnBg, WarnFg, Icons.Default.CloudOff)
        BannerTone.ERROR -> Triple(ErrorBg, ErrorFg, Icons.Default.ErrorOutline)
        BannerTone.INFO -> Triple(SurfaceColor, Color.White, Icons.Default.Info)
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

private fun formatSizeKbMb(bytes: Int): String =
    if (bytes >= 1024 * 1024) {
        String.format(java.util.Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
    } else {
        "${bytes / 1024} KB"
    }
