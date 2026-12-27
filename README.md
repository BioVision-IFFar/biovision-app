# BioVision App

Aplicativo Android nativo para reconhecer especies por foto, video e audio no proprio aparelho, desenvolvido pela Equipe BioVision para contribuir para a ciencia.

## Uso atual

Ao abrir, a tela inicial permanece visivel por dois segundos. Na primeira abertura, o usuario informa um nome local. Depois, o app abre diretamente na tela inicial; a engrenagem em Modelos permite alterar esse nome.

As fotos e gravacoes salvas ficam no armazenamento privado do aparelho sob a arvore centralizada `biovision/` (`files/`, `models/` e `catalogo/`), com configuracoes, descobertas, historico, notificacoes e metadados de midias protegidos em repouso por criptografia autenticada AES-256-GCM (Android Keystore) e backup/restauracao offline `.bvbackup` em Configuracoes ([mobile/android/README-armazenamento-e-backup.md](mobile/android/README-armazenamento-e-backup.md)). O app nao exige conta nem acessa o banco MySQL.

Em **Configuracoes > Catalogo e contribuicoes**, o app tambem oferece os fluxos **Adicionar imagem** e **Reportar imagem** sobre todo o catalogo (inclusive especies sem foto), com remocao de EXIF/GPS, selecao explicita de licenca (sem presumir CC0), revisao manual obrigatoria e backend configuravel via Cloudflare Workers + R2 ([docs/contribuicoes-e-revisao-imagens.md](docs/contribuicoes-e-revisao-imagens.md)). Enquanto `BIOVISION_CONTRIBUTIONS_API_URL` nao estiver configurado na compilacao, o app informa explicitamente que o servidor de recebimento ainda nao esta ativo e nao simula envios.

O catalogo Room/SQLite de 876 especies e o BirdNET estao incluidos no APK. Os modelos de imagens e videos para reconhecer especies sao baixados por Cloudflare. As imagens de referencia das especies tambem usam Cloudflare e podem exigir internet quando ainda nao estiverem no cache. As fotos capturadas pelo usuario sao salvas localmente ao tocar em Salvar.

### BioVision AIR

Na primeira entrada no AIR, um tutorial curto apresenta as categorias, o modelo YOLO11n da Ultralytics/COCO, o processamento no aparelho e a contagem estimada. Tambem mostra como salvar e baixar a midia anotada e continuar em segundo plano. Ao concluir ou fechar, o app registra localmente que o tutorial foi visto e nao o repete nas proximas aberturas; limpar os dados do app reinicia essa preferencia. O mesmo tutorial aparece antes da primeira contagem iniciada por compartilhamento Android.

O AIR conta Humanos, Bovinos ou Equinos (uma categoria por analise), com YOLO11n COCO incluido no APK, sem download e sem drone. Capturar abre primeiro a selecao da categoria e depois a mesma camera de fotos/videos, com limite de 30 segundos somente no AIR. Importar arquivo permite selecionar uma foto ou um video de ate 30 segundos. Os demais modelos continuam com limite de 15 segundos. Resultados mostram caixas, IDs no video, recorte de uma deteccao e quantidade; zero deteccoes e um resultado valido, nao uma especie inventada.

Fotos sao contadas apos NMS. Videos sao amostrados a 5 quadros/s, com rastreamento local por IoU/centro e movimento, confirmacao em duas observacoes e tolerancia de 1,5 s sem deteccao. A contagem e uma estimativa: oclusoes, saidas e reentradas, movimento brusco e objetos pequenos podem causar erros. Nao ha reidentificacao biometrica nem garantia de individuos unicos. O Media3 gera MP4 com caixas interpoladas entre amostras, preservando o audio quando compativel. Nao e reconhecimento cientifico de especies.

Salvar guarda a midia anotada e resumo JSON em Consultar salvo > Midias, sem acrescentar descobertas ao catalogo. Mais opcoes > Baixar com marcacoes exporta o JPG/MP4 pelo seletor de arquivos Android. A imagem salva e a imagem anotada mostrada no resultado; a miniatura usa o recorte real da deteccao.

Fotos e videos AIR usam a mesma tela de carregamento dos demais modelos, com a logo branca e pontos animados. Continuar em segundo plano fecha somente a tela: a contagem segue em um Worker com notificacao de progresso e resultado. Entrada, resumo e midias anotadas ficam no historico privado do dispositivo, inclusive ao reabrir o app; tocar na notificacao abre a contagem para salvar/exportar. O painel separa Modelos e BioVision AIR em abas. Apagar uma tarefa ativa cancela a analise e remove seus arquivos; midias ja salvas separadamente permanecem. Forcar parada do app ou restricoes de bateria do Android podem interromper/adiar tarefas; nao e processamento em servidor.

`ml/image-classifier/export_air.py` reproduz o ONNX float32 estatico 640x640 (aproximadamente 10 MB). Origem, versao e SHA-256 estao em `assets/models/air/provenance.json`. Os pesos YOLO continuam sob as condicoes do fornecedor (AGPL-3.0/alternativa comercial); Media3 conserva Apache-2.0. Nao alterar essas licencas para GPL propria.

Testes locais: `AirTrackerTest` e `AirDecoderTest` verificam contagem/IDs e NMS. `AirPipelineTest` verifica inferencia real e pixels das caixas no MP4, e `AirResultScreenTest` verifica o resultado renderizado. Depois de instalar os APKs de debug e testes num emulador proprio, prepare as tres fotos com `scripts/prepare_air_tests.ps1 -EmulatorSerial emulator-5554`. As fotos externas ficam somente em `tmp/`, nao no APK; bovino: Keith Weller/USDA, imagem K5176-3 em dominio publico; equinos: COCO128/000000000049; pessoas: fixture oficial Ultralytics `bus.jpg`. O script nunca seleciona um smartphone fisico.

### Compartilhamento Android

No menu Compartilhar de outro aplicativo, o BioVision recebe um arquivo por vez (`ACTION_SEND`, `image/*`, `video/*` ou `audio/*`) por URI `content://` com permissao de leitura. Fotos e videos abrem uma escolha de modelo: Reconhecer foto/video ou Contagem de Especimes. Na contagem, a categoria e selecionada antes da analise. Os limites continuam sendo 15 segundos no reconhecimento e 30 segundos no AIR; arquivos maiores sao recusados, nao cortados silenciosamente. Na primeira abertura, o compartilhamento aguarda o cadastro local e a leitura dos termos.

Audio compartilhado vai diretamente para o BirdNET, sem usar o microfone. O decodificador do Android le o arquivo e o Media3 reamostra para PCM mono de 48 kHz, em janelas de tres segundos. MP3, WAV, AAC/M4A, OGG e FLAC dependem dos codecs disponiveis no aparelho; arquivos vazios, inacessiveis ou incompativeis exibem erro. O resultado pode ser ouvido e salvo localmente como WAV. Importar nao envia midias a servidores nem acrescenta permissao ampla para ler a galeria.

`SharedMediaTest` verifica o registro no menu Android, roteamento de URIs e leitura de WAV/MP3; `SharedMediaNavigationTest` verifica as escolhas e resultados nas telas. Para preparar os testes nativos, use `scripts/prepare_share_tests.ps1 -EmulatorSerial emulator-5554`. O pequeno MP3 de teste vem do repositorio oficial AndroidX Media (tag 1.5.1, `bear-id3.mp3`), fica em `tmp/` e nao e distribuido no APK.

## Politicas e publicacao

A documentacao de privacidade, autoria, fotos e tecnologias externas esta unificada em [politicas/README.md](politicas/README.md), separando app e Site. A fonte unica dos termos exibidos no Android e [politicas/app/POLITICA.md](politicas/app/POLITICA.md); os assets `legal/terms_{pt,en,es}.md` sao gerados na compilacao e as versoes HTML publicas ficam em [politicas/app/Publicacao/politica-publica/](politicas/app/Publicacao/politica-publica/) ([pt.html](politicas/app/Publicacao/politica-publica/pt.html), [en.html](politicas/app/Publicacao/politica-publica/en.html), [es.html](politicas/app/Publicacao/politica-publica/es.html)). O texto publico cobre Politica de Privacidade, Termos de Uso, Politica de Imagens/Licencas/Creditos (diferenciando fotos proprias, CC0, Dominio Publico e CC BY), Politica de Remocao de Conteudo (Notice & Takedown via `biovision.iffar@gmail.com`), Limitacoes da Identificacao por IA (imagem, video, audio e BioVision AIR) e Servicos Externos/Infraestrutura (Cloudflare Workers/R2, localizacao/Geocoder e fontes referenciais).

A equipe escolheu **GNU GPL versao 3, somente essa versao (`GPL-3.0-only`)**, em 3 de outubro de 2026, exclusivamente para seu codigo-fonte e suas contribuicoes originais sobre as quais detem direitos. Consulte [LICENSE](LICENSE) e o escopo em [politicas/app/POLITICA.md](politicas/app/POLITICA.md). Copyright (C) 2026 Equipe BioVision; preserve tambem os avisos e creditos individuais existentes. O software e fornecido sem garantia, nos termos da GPL.

Essa escolha **nao relicencia** materiais de terceiros: YOLO conserva `AGPL-3.0`/alternativa do fornecedor; pesos BirdNET conservam `CC BY-NC-SA 4.0`; bibliotecas, fotografias, diagramas, textos e pesos pre-treinados mantem suas proprias condicoes. A equipe declara `GPL-3.0-only` para suas contribuicoes originais nos modelos BioVision, sem conceder direitos sobre materiais de terceiros. A proveniencia do treinamento e dos pesos exatos ainda precisa de verificacao.

**Nao declarar o APK inteiro como exclusivamente GPL.** A secao 13 da GPLv3 permite combinar codigo GPLv3 e AGPLv3 sob as condicoes ali previstas, mas preserva as exigencias AGPL aplicaveis a combinacao. A integracao concreta do YOLO e a distribuicao do BirdNET precisam de revisao antes de publicar. O inventario e as pendencias de GitHub/Play Store estao em [politicas/app/Publicacao/prontidao.json](politicas/app/Publicacao/prontidao.json); credito ao autor nao substitui autorizacao das fotos.

## Como contribuir

O ponto de referencia oficial e a organizacao [BioVision-IFFar](https://github.com/BioVision-IFFar). Os nomes/links finais dos repositorios do app e do site devem ser confirmados pela equipe antes de uma publicacao; nao foram criados nem enviados por esta preparacao.

1. Abra uma issue no repositorio oficial correspondente para bugs, propostas ou mudancas maiores. Nao inclua senhas, midias pessoais ou coordenadas sensiveis.
2. Faca um fork, crie uma branch e desenvolva uma mudanca de escopo claro. Copias e forks sao permitidos conforme a GPL; colaborar no repo oficial e recomendado, nao obrigatorio.
3. Execute os testes e envie um pull request com resumo da mudanca, verificacao e capturas quando afetar a interface. A equipe revisa antes de incorporar.
4. Preserve autoria, avisos e licencas; identifique modificacoes nas versoes que distribuir e disponibilize o codigo correspondente conforme a GPL. Nao acrescente proibicao comercial ou de forks ao codigo GPL.
5. Envie somente contribuicoes que voce tem direito de licenciar sob GPL-3.0-only. Material de terceiros deve vir com origem, licenca e evidencia de compatibilidade; nao presumimos cessao de copyright por um pull request.

Uma versao modificada nao deve ser apresentada como publicacao oficial ou apoio da Equipe BioVision. Esta regra trata de identificacao e autoria, nao proibe modificar/copiar o codigo nem garante exclusividade de marca registrada.

## Estrutura

```text
mobile/android/                  App Kotlin e Jetpack Compose, assets e testes
cloudflare/contributions-worker/ Backend Cloudflare Worker + R2 para receber e revisar contribuicoes/relatos de imagens
ml/image-classifier/             Scripts de exportacao/conversao do classificador
scripts/                         Ferramentas de catalogo, pipeline CC0 (`cc0_pipeline/`), revisao de contribuicoes (`contributions_admin/`) e espectrograma
politicas/                       Politicas, inventarios, licencas e pendencias de publicacao
docs/                            Documentacao tecnica, telas, diretrizes Play Store e fluxo de contribuicoes/revisao
```

Abra `mobile/android` no Android Studio. Consulte tambem:
- [mobile/android/README.md](mobile/android/README.md) — banco, modelos e compilacao Android
- [mobile/android/README-armazenamento-e-backup.md](mobile/android/README-armazenamento-e-backup.md) — hierarquia `biovision/`, criptografia AES-256-GCM e `.bvbackup`
- [docs/contribuicoes-e-revisao-imagens.md](docs/contribuicoes-e-revisao-imagens.md) — configuracao do Worker, revisao de contribuicoes/relatos e sincronizacao de creditos
- [scripts/cc0_pipeline/README.md](scripts/cc0_pipeline/README.md) — pipeline automatizado de substituicao CC0 em staging

## Preparacao local, sem publicacao

Esta organizacao nao publica codigo, APK ou politicas no GitHub, em hospedagem
ou na Play Store. A API PHP abandonada e a documentacao antiga de perfil/feed/
pesquisa online foram preservadas em `tmp/pre-publicacao/historico/`, fora do
conjunto de publicacao. A ferramenta de espectrograma foi preservada em `scripts/`.
O teste de perfil que dependia de classes removidas foi arquivado; os testes atuais
podem ser executados sem o antigo script de exclusao.

Nao incluir caches, midias de teste, versoes antigas, `.env`, chaves, senhas,
`local.properties` ou comprovantes privados numa futura publicacao. `.gitignore`
exclui esses arquivos; conferir tambem o conjunto selecionado antes de enviar.
Os bancos e modelos usados pelo aplicativo nao foram removidos ou substituidos.

Para compilar/testar localmente, em `mobile/android`:

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest
```

Antes de uma publicacao efetiva, revisar as pendencias em
`politicas/app/Publicacao/prontidao.json`. A escolha de GPL-3.0-only para material
proprio nao resolve automaticamente os direitos das fotos, pesos e integracoes.
