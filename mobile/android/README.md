# Android

Aplicativo Android nativo. O uso atual dispensa login e banco de dados online.

## Compilacao e publicacao

Use o wrapper incluido (`gradlew.bat` no Windows, `./gradlew` nos demais sistemas),
Gradle 8.13, AGP 8.11.1 e JDK 17 ou compativel. O projeto usa compile/target API 36
e continua com minSdk 24. Os modelos permanecem iguais; LiteRT Interpreter 1.4.2,
ONNX Runtime 1.23.2 e CameraX 1.4.2 fornecem os binarios nativos atualizados.

`./gradlew :app:assembleDebug` gera o APK de teste; `./gradlew :app:bundleRelease`
gera o AAB. Sem configurar a chave de upload da equipe, o AAB permanece **sem
assinatura**, nao pronto para enviar a loja. Nao versionar chaves ou senhas.
Para usar uma chave ja criada e guardada pela equipe, configure apenas no ambiente
local/CI: `BIOVISION_UPLOAD_KEYSTORE` (caminho absoluto),
`BIOVISION_UPLOAD_STORE_PASSWORD`, `BIOVISION_UPLOAD_KEY_ALIAS` e
`BIOVISION_UPLOAD_KEY_PASSWORD`. Com o caminho presente, `bundleRelease` utiliza
essa chave; valores ausentes ou chave incorreta causam falha de assinatura,
nao uso silencioso da chave debug. Nenhuma chave de producao foi gerada pela ferramenta.
As demais pendencias de publicacao ficam em `../../politicas/app/Publicacao/prontidao.json`.
Os termos e avisos embarcados usam a pasta `../../politicas`; ela faz parte do projeto
e precisa acompanhar o codigo Android no GitHub e nas compilacoes, assim como `../../LICENSE`.

O codigo/contribuicoes originais da equipe usam GPL-3.0-only; a consulta offline em
Licencas e creditos inclui o texto integral e o aviso de escopo. Isso nao relicencia
YOLO (AGPL/alternativa), pesos BirdNET (CC BY-NC-SA) ou o acervo. A compatibilidade
da distribuicao completa continua pendente. Consulte o README da raiz para forks,
pull requests, autoria e disponibilizacao de fontes.

## Importar foto ou video

Em Modelos > Camera ID > Escolher arquivo, o seletor aceita imagens e videos.
Videos importados devem ter ate 15 segundos; arquivos maiores, vazios ou videos
ilegiveis sao recusados antes da analise. A copia temporaria e feita fora da thread
da interface. Fotos usam o classificador de imagens; videos usam o mesmo fluxo
YOLO, processamento em segundo plano, notificacoes, resultados e salvamento local
dos videos gravados. Nao ha novo modelo nem envio para servidor.

## Arquitetura do App

Modelos alterna visualmente entre Reconhecimento (verde) e AIR (azul) por uma
revelacao circular iniciada no botao de troca. Um circulo preenche a tela e um
segundo circulo remove a camada colorida, revelando o novo modo sem fade global.
O estado permanece ao alternar as
abas; o botao de retorno restaura os controles de reconhecimento. AIR conta
Humanos, Bovinos ou Equinos com YOLO11n incluido no APK. Camera, importacao
de video e atalho central pedem primeiro uma categoria. Resultados oferecem
contagem, foto/video com caixas, recorte e salvamento local/exportacao. Videos
tem limite de 15 s; contagem de individuos por rastreamento e uma estimativa.
Salvos e catalogo continuam acessiveis, sem criar descobertas de especies no AIR.

O projeto segue a arquitetura **Single Activity**, o padrão recomendado para aplicativos modernos desenvolvidos com **Jetpack Compose**.

Neste modelo, a `MainActivity` hospeda as telas Compose, como Splash, nome local, Inicio, Modelos e Configuracoes.

**Benefícios:**
*   **Rapidez e Leveza:** Navegação mais eficiente sem o overhead de criar novas Activities.
*   **Modularidade:** O projeto é dividido em dezenas de pequenos arquivos e funções reutilizáveis.
*   **Consistência:** Facilita o gerenciamento de estado e tema em todo o app.

## Organizacao atual

```text
app/src/main/java/br/edu/iffar/biovision
|-- data/
|   `-- local/            Catalogo Room, fotos, audios e historico
|-- navigation/           Rotas Compose
`-- ui/
    |-- auth/splash/
    |-- settings/          Nome local e configuracoes
    |-- home/
    |-- recognition/
    |-- species/
    |-- audio/
    `-- photo/
```

## Catalogo de especies integrado

O catalogo de especies esta integrado como um banco local Room/SQLite pre-carregado. Ele e copiado para o armazenamento privado do aplicativo na primeira abertura e pode ser consultado sem internet.

```text
app/src/main
|-- assets/
|   `-- databases/
|       `-- biovision_species.db       Banco Room pre-carregado (~9,14 MB)
|-- java/br/edu/iffar/biovision/
|   |-- BioVisionApplication.kt        Ponto unico de acesso aos repositorios
|   `-- data/local/species/
|       |-- BioVisionDatabase.kt       Configuracao Room e createFromAsset
|       |-- SpeciesEntity.kt           Colunas da tabela especie
|       |-- SpeciesDao.kt               Busca, contagem e consulta por nome
|       `-- SpeciesRepository.kt        Camada usada pelas ViewModels
```

O banco possui 876 especies, descricoes de habitat, morfologia, reproducao, conservacao e classificacao taxonomica. Ele tambem possui os caminhos das imagens de especie, habitat, morfologia, reino, filo, classe e ordem. As imagens continuam no Cloudflare e nao ficam embutidas no APK.

## Registros locais, criptografia e contribuicoes

Os dados locais sao organizados sob `filesDir/biovision/` (`files/`, `models/` e `catalogo/`), com configuracoes, descobertas, historico, notificacoes e metadados de midias protegidos em repouso via AES-256-GCM (Android Keystore) e backup offline `.bvbackup` com suporte a Mesclar/Substituir em Configuracoes. Consulte os detalhes completos em [README-armazenamento-e-backup.md](README-armazenamento-e-backup.md).

Para compilar com o endpoint opcional de **Adicionar imagem** e **Reportar imagem** (Cloudflare Worker), informe `-PBIOVISION_CONTRIBUTIONS_API_URL=https://seu-worker.workers.dev` (ou a variavel de ambiente equivalente). Sem essa configuracao, o app exibe aviso claro e nao simula envios; detalhes de deploy e revisao estao em [../../docs/contribuicoes-e-revisao-imagens.md](../../docs/contribuicoes-e-revisao-imagens.md).

As fotos de referencia do catalogo nao fazem parte do APK: seus caminhos estao no SQLite, e a imagem e obtida do Cloudflare quando necessario (com sobreposicao somente para contribuicoes aprovadas pela equipe).

Para acessar o catalogo em uma ViewModel:

```kotlin
val repository = (application as BioVisionApplication).speciesRepository
```

Prefira acessar o repositorio pela ViewModel e nunca abrir o banco diretamente dentro de uma tela Compose.

## Aba com todas as especies

Sim, sera simples criar essa aba. A tela podera:

1. Observar `repository.allSpecies` para listar as especies.
2. Usar `repository.search(texto)` para pesquisa local por nome cientifico ou nome popular.
3. Montar a URL da imagem usando o caminho salvo no banco.

Os registros atualmente guardam caminhos relativos, por exemplo:

```text
/especies886/Especie/Aburria_jacutinga.jfif
```

No aplicativo, basta definir uma base configuravel para o Cloudflare:

```kotlin
object SpeciesMedia {
    private const val BASE_URL = "https://biovision-images.pedrohenriquetoazza.workers.dev"

    fun imageUrl(path: String?): String? = path
        ?.trim()
        ?.trimStart('/')
        ?.takeIf { it.isNotEmpty() }
        ?.let { "$BASE_URL/$it" }
}
```

Depois, uma tela Compose podera carregar a imagem com Coil ou Glide. Como a URL e formada a partir do caminho do banco, trocar o dominio do Cloudflare no futuro nao exige alterar as 876 especies.

## Modelos no aparelho

Os arquivos `.pt` e `.ckpt` do projeto sao modelos de treinamento/servidor e nao devem ser copiados diretamente para `assets`. Antes disso, cada modelo precisa ser exportado para um formato suportado no Android, como TFLite, ONNX Runtime, NCNN ou ExecuTorch.

```text
app/src/main/assets/models/
|-- birdnet/
|   |-- acoustic_model_v2.4_fp32.tflite  Modelo BirdNET (~49,33 MB)
|   `-- species_labels.txt               6.522 rotulos (~0,26 MB)
`-- species/
    `-- class_index_corrigido.json       Indice dos rotulos
```

Os modelos de imagem e video atuais sao baixados do Cloudflare, nao embutidos
no APK: `filesDir/models/biovision_species.onnx` (~210 MiB) e
`filesDir/models/yolo11x.onnx` (~217 MiB). Os caminhos e URLs estao em
`data/local/model/ModelDownloadManager.kt`. O AIR usa um modelo separado,
`assets/models/air/yolo11n.onnx` (~10 MB), incluido no APK e sem download.
Consulte `provenance.json` nessa pasta e `ml/image-classifier/export_air.py`.

O BirdNET ja esta incluido no aplicativo. Os caminhos oficiais ficam em `data/local/audio/BirdNetAssets.kt`; o modelo pode ser aberto por `AssetFileDescriptor` e os rotulos podem ser lidos localmente. O `.tflite` fica sem compressao no APK para permitir o mapeamento eficiente pelo TensorFlow Lite.

O reconhecimento de foto e local: `ImageSpeciesRecognizer.kt` usa o ONNX baixado
em `filesDir/models/` e os rotulos de `assets/models/species/`. Ele classifica a
imagem inteira, portanto devolve apenas uma especie por foto. O YOLO baixado e
utilizado no video; o plano de deteccao multipla em fotos abaixo ainda nao e uma
funcao implementada. O arquivo FP16 antigo so e aceito como fallback de legado,
nao e o modelo atual distribuido.

O fluxo atual e:

```text
Foto/audio -> modelo local -> resultado -> arquivo e metadados locais ao salvar
```

O aplicativo atual nao envia reconhecimentos ao servidor.

## Foto com mais de um animal: plano YOLO

O modo rapido de fotos podera reconhecer varios animais sem enviar a imagem ao servidor. Para isso, o YOLO sera usado como **detector**, enquanto o classificador de especies existente continuara sendo usado para dar o nome cientifico de cada animal.

```text
Foto capturada
    |
    v
YOLO local detecta os animais e retorna caixas (bounding boxes)
    |
    v
Cada caixa e recortada da foto original, com uma pequena margem
    |
    v
ImageSpeciesRecognizer classifica cada recorte entre as especies BioVision
    |
    v
Tela mostra uma lista de animais reconhecidos e permite salvar todos
```

O YOLO nao substitui o modelo atual. Um detector generico sabe que uma area contem um passaro ou outro animal, mas nao conhece automaticamente as 876 especies do catalogo. O classificador ONNX existente e quem transforma cada recorte em uma especie como `Ramphastos toco`.

### Regras do resultado

- O detector deve manter apenas caixas de animais com confianca configuravel e aplicar NMS para nao repetir a mesma deteccao.
- Para uma unica foto, o app limita inicialmente a cinco animais e classifica cada recorte em sequencia para proteger bateria e memoria.
- A classificacao abaixo de 20% e descartada como nao reconhecida.
- Entre 20% e 39%, a especie aparece com aviso para conferencia.
- A partir de 40%, aparece sem aviso de baixa confianca.
- O armazenamento atual ja aceita uma lista de `PhotoRecognition` no arquivo JSON da foto; a adaptacao sera trocar a lista de um item pela lista retornada pelo detector.

### Arquivos previstos

```text
app/src/main/
|-- assets/models/detection/
|   `-- yolo_animals_v1.tflite           YOLO leve, convertido e validado
|-- java/.../data/local/image/
|   |-- YoloAnimalDetector.kt             Executa YOLO e aplica NMS
|   |-- ImageCropper.kt                   Recorta as caixas para 384 x 384
|   `-- ImageSpeciesRecognizer.kt         Classificador de especies atual
`-- java/.../ui/recognition/
    `-- ImageRecognitionViewModel.kt      Coordena varias deteccoes e salvamento
```

O modelo do BioVision AIR so podera ser reutilizado neste fluxo depois de confirmar suas classes e seu formato de saida. Caso ele detecte objetos de video diferentes de animais ou nao retorne caixas compativeis, sera exportado ou treinado um YOLO proprio para fotos. A escolha recomendada para Android e um YOLO nano em INT8/TFLite: ele roda uma vez ao tocar em capturar, antes das classificacoes de especie, em vez de ficar analisando video continuamente.

## Pipeline de Reconhecimento em Video

O reconhecimento de video no aplicativo opera em um pipeline em duas etapas (Detector + Classificador Especialista):

```text
[ Vídeo Gravado ]
       │
       ▼ (Extrai quadros)
[ 1. YOLO11x (yolo11x.onnx) ]
   └── Detecta a localização: "Há uma ave (classe 14) nesta região do quadro"
   └── Descarta pessoas, carros e objetos que não sejam fauna (COCO 14 a 23)
       │
       ▼ (Recorta apenas o bicho detectado)
[ 2. BioVision Classifier (biovision_species.onnx) ]
   └── Examina os detalhes biológicos (penas, formato, coloração)
   └── Estima uma espécie entre os rótulos treinados, por exemplo Pseudoleistes guirahuro
       │
       ▼
[ 3. Banco de Dados Local (SQLite) ]
   └── Confere a classe taxonômica ("Aves")
   └── Vincula o nome popular: Chopim-do-brejo, foto de referência e confiança
```

## Audio ID local

O fluxo de identificacao sonora usa o BirdNET incluido em `assets/models/birdnet/`. O aplicativo captura o microfone em mono, 48 kHz, e usa uma janela de contexto de 3 segundos para o modelo enquanto continua gravando. A primeira tentativa ocorre apos aproximadamente 0,5 segundo com preenchimento da janela, e novas tentativas usam o audio mais recente a cada segundo. O espectro exibido na tela e calculado localmente a partir do audio capturado.

Durante a gravacao, o arquivo fica temporariamente em `cacheDir/audio_preview/`. Ao tocar em **Salvar**, ele e movido para o armazenamento privado do aplicativo, organizado por ano e mes:

```text
filesDir/accounts/<chave>/audio_records/AAAA/MM/biovision_*.wav
```

Esse audio nao e enviado ao servidor. A tela Consultar salvo mostra as gravacoes locais.

O visualizador agora e um espectrograma tempo x frequencia real: usa a FFT
JTransforms de 2048 amostras, janela Hann, sobreposicao de 50% e bandas de
0 a 12 kHz. O mapa mantem as ultimas 64 colunas e atualiza durante a captura.
Para validar o audio no computador, use `scripts/live_spectrogram.py`,
que usa SciPy STFT/ShortTimeFFT, sounddevice e Matplotlib.

## Entrada

O Splash dura dois segundos e abre Inicio se houver nome local; caso contrario,
abre a tela de nome. Nao ha login, conta remota nem sincronizacao com MySQL.

## Ultimas descobertas

Inicio mostra um album deslizavel com as tres especies mais recentes do historico
local. Cada imagem tem o nome cientifico e o icone de camera, audio ou video;
tocar abre os detalhes da especie. Os indicadores tambem permitem trocar a imagem.
Fotos usam a midia salva quando disponivel; audio usa a imagem do catalogo.
Se nao houver imagem ou ela falhar, aparece o simbolo discreto do BioVision.
O album nao cria registros, nao publica fotos e nao altera a inferencia dos modelos.

## Evidencias de publicacao

`../../politicas/app/Publicacao/validacao.json` registra a ultima compilacao validada:
34 testes unitarios e os ensaios instrumentados no emulador de 16 KB, incluindo
dois testes da interface de filtros do catalogo e quatro do album de descobertas.
A revisao de licenca de 2026-10-03 gerou/validou os documentos, mas a recompilacao
ficou bloqueada por dois erros existentes em SpeciesDetailScreen.kt; os novos testes
de licenca ainda nao foram executados. O antigo teste
de perfil `ProfileUpdateTest.kt`, que dependia de classes removidas, foi arquivado
em `tmp/pre-publicacao/historico/`; nao ha mais script para exclui-lo do build.
Os testes atuais rodam com o wrapper normal. O ensaio de inferencia usa entradas
sinteticas, nao mede acuracia.
As bibliotecas nativas passaram em ELF/ZIP e o AAB usa PAGE_ALIGNMENT_16K.
Isso nao substitui testes de todas as permissoes/sensores em aparelhos reais.
Politica publica exportada nao significa politica hospedada, e AAB gerado
sem chave nao significa pacote de producao pronto.
