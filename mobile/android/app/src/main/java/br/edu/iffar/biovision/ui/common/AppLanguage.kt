package br.edu.iffar.biovision.ui.common

enum class AppLanguage(val code: String, val displayName: String, val flag: String) {
    PORTUGUESE("pt", "Português", "🇧🇷"),
    ENGLISH("en", "English", "🇺🇸"),
    SPANISH("es", "Español", "🇪🇸");

    companion object {
        fun fromCode(code: String?): AppLanguage =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: PORTUGUESE
    }
}

object OnboardingStrings {
    fun welcomePrefix(lang: AppLanguage): String = when (lang) {
        AppLanguage.PORTUGUESE -> "Conheça &\nIdentifique todas as\nespécies do "
        AppLanguage.ENGLISH -> "Explore &\nIdentify all the\nspecies of "
        AppLanguage.SPANISH -> "Conoce e\nIdentifica todas las\nespecies de "
    }

    fun proceedButton(lang: AppLanguage): String = when (lang) {
        AppLanguage.PORTUGUESE -> "Prosseguir"
        AppLanguage.ENGLISH -> "Proceed"
        AppLanguage.SPANISH -> "Continuar"
    }

    fun repositoryButton(lang: AppLanguage): String = when (lang) {
        AppLanguage.PORTUGUESE -> "Repositório"
        AppLanguage.ENGLISH -> "Repository"
        AppLanguage.SPANISH -> "Repositorio"
    }

    fun photoCredit(lang: AppLanguage): String = when (lang) {
        AppLanguage.PORTUGUESE -> "Foto: Bonnie Kittle • Unsplash"
        AppLanguage.ENGLISH -> "Photo: Bonnie Kittle • Unsplash"
        AppLanguage.SPANISH -> "Foto: Bonnie Kittle • Unsplash"
    }

    fun namePromptLine1(lang: AppLanguage): String = when (lang) {
        AppLanguage.PORTUGUESE -> "Como podemos"
        AppLanguage.ENGLISH -> "What should we"
        AppLanguage.SPANISH -> "¿Cómo podemos"
    }

    fun namePromptLine2(lang: AppLanguage): String = when (lang) {
        AppLanguage.PORTUGUESE -> "chamar você?"
        AppLanguage.ENGLISH -> "call you?"
        AppLanguage.SPANISH -> "llamarte?"
    }

    fun namePrompt(lang: AppLanguage): String = "${namePromptLine1(lang)} ${namePromptLine2(lang)}"

    fun nameLabel(lang: AppLanguage): String = when (lang) {
        AppLanguage.PORTUGUESE -> "Seu nome"
        AppLanguage.ENGLISH -> "Your name"
        AppLanguage.SPANISH -> "Tu nombre"
    }

    fun languagePrompt(lang: AppLanguage): String = when (lang) {
        AppLanguage.PORTUGUESE -> "Selecione o idioma"
        AppLanguage.ENGLISH -> "Select language"
        AppLanguage.SPANISH -> "Selecciona el idioma"
    }

    fun continueButton(lang: AppLanguage): String = when (lang) {
        AppLanguage.PORTUGUESE -> "Continuar"
        AppLanguage.ENGLISH -> "Continue"
        AppLanguage.SPANISH -> "Continuar"
    }

    fun termsTitle(lang: AppLanguage): String = when (lang) {
        AppLanguage.PORTUGUESE -> "Normas e Termos de Uso"
        AppLanguage.ENGLISH -> "Rules and Terms of Use"
        AppLanguage.SPANISH -> "Normas y Términos de Uso"
    }

    fun termsSubtitle(lang: AppLanguage): String = when (lang) {
        AppLanguage.PORTUGUESE -> "BioVision • Instituto Federal Farroupilha (IFFar)"
        AppLanguage.ENGLISH -> "BioVision • Instituto Federal Farroupilha (IFFar)"
        AppLanguage.SPANISH -> "BioVision • Instituto Federal Farroupilha (IFFar)"
    }

    fun scrollPrompt(lang: AppLanguage): String = when (lang) {
        AppLanguage.PORTUGUESE -> "Role até o final para continuar ↓"
        AppLanguage.ENGLISH -> "Scroll to the bottom to continue ↓"
        AppLanguage.SPANISH -> "Desplázate hasta el final para continuar ↓"
    }

    fun confirmTermsButton(lang: AppLanguage): String = when (lang) {
        AppLanguage.PORTUGUESE -> "Li e Concordo com os Termos"
        AppLanguage.ENGLISH -> "I have read and agree to the Terms"
        AppLanguage.SPANISH -> "He leído y acepto los Términos"
    }

    fun tutorialTitle(lang: AppLanguage, step: Int): String = when (step) {
        1 -> when (lang) {
            AppLanguage.PORTUGUESE -> "Reconhecimento por Imagem e Vídeo"
            AppLanguage.ENGLISH -> "Image and Video Recognition"
            AppLanguage.SPANISH -> "Reconocimiento por Imagen y Video"
        }
        2 -> when (lang) {
            AppLanguage.PORTUGUESE -> "BioVision Sound (Áudio)"
            AppLanguage.ENGLISH -> "BioVision Sound (Audio)"
            AppLanguage.SPANISH -> "BioVision Sound (Audio)"
        }
        else -> when (lang) {
            AppLanguage.PORTUGUESE -> "Catálogo e Registros Locais"
            AppLanguage.ENGLISH -> "Offline Catalog & Sightings"
            AppLanguage.SPANISH -> "Catálogo y Registros Locales"
        }
    }

    fun tutorialDescription(lang: AppLanguage, step: Int): String = when (step) {
        1 -> when (lang) {
            AppLanguage.PORTUGUESE -> "Em Modelos, baixe Reconhecer Imagens e Reconhecer Vídeos. Tire uma foto ou grave até 15 segundos. A análise acontece no aparelho e pode levar algum tempo; nos vídeos, você pode continuar em segundo plano e abrir o resultado em Notificações."
            AppLanguage.ENGLISH -> "In Models, download image and video recognition. Take a photo or record up to 15 seconds. Analysis runs on your device and can take some time. For videos, continue in the background and open the result in Notifications."
            AppLanguage.SPANISH -> "En Modelos, descarga el reconocimiento de imágenes y videos. Toma una foto o graba hasta 15 segundos. El análisis se realiza en el dispositivo y puede tardar; los videos pueden continuar en segundo plano y abrirse desde Notificaciones."
        }
        2 -> when (lang) {
            AppLanguage.PORTUGUESE -> "Abra o reconhecimento de som e permita o microfone. O espectrograma mostra o som ao vivo; o BirdNET sugere espécies. Pause para ouvir a gravação e salve os registros que quiser manter."
            AppLanguage.ENGLISH -> "Open sound recognition and allow the microphone. The spectrogram displays live sound while BirdNET suggests species. Pause to listen to the recording and save records you want to keep."
            AppLanguage.SPANISH -> "Abre el reconocimiento de sonido y permite el micrófono. El espectrograma muestra el sonido en vivo; BirdNET sugiere especies. Pausa para escuchar la grabación y guarda los registros que quieras conservar."
        }
        else -> when (lang) {
            AppLanguage.PORTUGUESE -> "Consulte o catálogo e filtre suas descobertas por local ou data. Os textos e registros ficam no aparelho; imagens do catálogo podem precisar de internet. Consulte suas mídias em Ver salvos. Não há backup em nuvem."
            AppLanguage.ENGLISH -> "Browse the catalog and filter discoveries by place or date. Text and records stay on your device; catalog images may need internet. Find your media in saved records. There is no cloud backup."
            AppLanguage.SPANISH -> "Consulta el catálogo y filtra tus descubrimientos por lugar o fecha. Los textos y registros quedan en el dispositivo; las imágenes pueden necesitar internet. Consulta tus medios guardados. No hay respaldo en la nube."
        }
    }

    fun tutorialSkip(lang: AppLanguage): String = when (lang) {
        AppLanguage.PORTUGUESE -> "Pular"
        AppLanguage.ENGLISH -> "Skip"
        AppLanguage.SPANISH -> "Saltar"
    }

    fun tutorialNext(lang: AppLanguage): String = when (lang) {
        AppLanguage.PORTUGUESE -> "Próximo"
        AppLanguage.ENGLISH -> "Next"
        AppLanguage.SPANISH -> "Siguiente"
    }

    fun tutorialFinish(lang: AppLanguage): String = when (lang) {
        AppLanguage.PORTUGUESE -> "Começar a Explorar"
        AppLanguage.ENGLISH -> "Get Started"
        AppLanguage.SPANISH -> "Comenzar"
    }
}
