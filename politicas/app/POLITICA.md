<!-- public:pt:start -->
# Política de Privacidade e Termos de Uso
**BioVision Android | Equipe BioVision | Atualização: 3 de outubro de 2026**

## 1. Equipe, finalidade e Termos de Uso
O BioVision é um aplicativo educacional de identificação de biodiversidade. A Equipe BioVision desenvolve o projeto no contexto educacional do IFFar, Campus Frederico Westphalen, com o objetivo de contribuir para a ciência, a educação e a conservação.

Estes Termos de Uso e esta Política de Privacidade aplicam-se exclusivamente ao aplicativo Android local. Não cobrem o site nem antigos serviços de contas. Nesta versão não há login, perfil público, feed ou sincronização dos seus registros com um banco de dados online.

Ao utilizar o aplicativo, você concorda em usá-lo de forma lícita e responsável, utilizando apenas mídias sobre as quais possui direitos de uso e respeitando a privacidade de terceiros e a proteção da fauna. Você conserva todos os direitos que detém sobre suas próprias capturas e gravações; este documento não autoriza a Equipe BioVision a coletar ou reutilizar suas mídias em treinamentos ou pesquisas externas.

O código-fonte original da equipe e suas contribuições originais sobre as quais detém direitos são disponibilizados sob a licença **GNU GPL versão 3, somente essa versão (`GPL-3.0-only`)**, sem garantia, nos termos da seção 5 abaixo e do arquivo de licença incluído no aplicativo.

Mudanças nestes termos ou na política são distribuídas por meio de atualizações do aplicativo e da página pública correspondente. Quando o conteúdo mudar, um novo aceite local será solicitado no aparelho. Novas finalidades ou futuros recursos online exigem avaliação e aviso próprios; este aceite não autoriza mudanças futuras de finalidade.

## 2. Política de Privacidade: dados, permissões e armazenamento local
### Dados utilizados e processamento no dispositivo
O nome informado na abertura personaliza o aplicativo. Preferências, idioma, registro de aceite destes termos, descobertas, datas, resultados da IA, histórico de notificações e tarefas permanecem armazenados localmente no aparelho.

Fotos, vídeos e áudios capturados pela câmera/microfone ou importados pelo seletor de arquivos e pelo compartilhamento do Android podem ser copiados para a área privada do aplicativo para análise e salvamento. Os registros podem conter localização disponível e metadados da mídia (EXIF), como fabricante, câmera, exposição e data. Descobertas podem ser registradas automaticamente no histórico local após um reconhecimento, mesmo sem salvar a mídia. Análises de vídeo e contagens em segundo plano mantêm uma cópia local e o resultado da tarefa no aparelho.

Os modelos de reconhecimento executam integralmente no dispositivo. Nesta versão, o aplicativo não publica, não vende e não envia seus reconhecimentos ou mídias pessoais a servidores da equipe ou de pesquisa.

### Permissões e controle do usuário
- **Câmera:** captura de fotos e vídeos nas ferramentas do aplicativo.
- **Microfone:** gravação e identificação sonora durante o uso da ferramenta de áudio.
- **Localização:** associação opcional de lugar aos registros e organização das descobertas. Pode ser consultada durante o uso, antes de tocar em Salvar; não há solicitação de localização contínua em segundo plano.
- **Notificações:** progresso de downloads, conclusão de análises em segundo plano e alertas locais.
- **Arquivos escolhidos / compartilhamento:** acesso apenas aos itens explicitamente selecionados pelo seletor do Android ou enviados ao BioVision via menu Compartilhar, sem permissão ampla de leitura de toda a galeria.

Você pode negar ou revogar permissões a qualquer momento nas configurações do Android. A função correspondente pode ficar limitada; sem localização, o registro é salvo sem lugar associado. Aceitar estes termos não concede permissões do sistema nem autoriza usos não descritos aqui.

### Armazenamento, segurança e exclusão
O aplicativo utiliza o armazenamento privado disponibilizado pelo Android sob a hierarquia local `biovision/` (`files/`, `models/` e `catalogo/`), protegendo configurações, descobertas, histórico, notificações e metadados de mídias em repouso com criptografia autenticada AES-256-GCM via Android Keystore. Isso reforça a privacidade local, mas não constitui garantia absoluta contra perdas, falhas de hardware ou acesso em aparelho comprometido.

Os registros permanecem no dispositivo até serem excluídos; arquivos temporários e caches podem ser removidos pelo aplicativo ou pelo sistema operacional. Você pode alterar seu nome em Configurações, exportar ou importar pacotes offline `.bvbackup` (com checksum SHA-256 e proteção opcional por senha) e apagar mídias salvas e itens de histórico nas telas correspondentes. Apagar uma notificação não remove uma mídia salva separadamente nem desfaz uma descoberta. Para remover todos os dados locais, utilize a limpeza de dados nas Configurações do aplicativo ou do Android.

Não há backup em nuvem nem restauração por conta. Limpar os dados, desinstalar o aplicativo ou perder o aparelho pode causar perda definitiva dos registros caso você não mantenha um backup `.bvbackup`. Arquivos exportados ou compartilhados fora do aplicativo passam a ser administrados separadamente por você e mídias exportadas diretamente podem conter metadados, inclusive coordenadas de localização. A equipe não consegue recuperar nem apagar remotamente arquivos armazenados apenas no seu aparelho.

### Contribuições e relatos voluntários de imagens (opcional)
Em **Configurações**, quando o servidor de recebimento estiver configurado na compilação, o usuário pode voluntariamente utilizar **Adicionar imagem** (enviando uma fotografia própria ou autorizada para revisão com nome/pseudônimo do autor, fonte/perfil opcional, título opcional, licença explicitamente escolhida e declaração de autoria) ou **Reportar imagem** (vinculando um relato à espécie e à imagem existente). Antes do envio de uma imagem contribuída, o aplicativo remove automaticamente metadados EXIF e GPS. Nenhum envio é publicado ou associado automaticamente ao catálogo sem revisão e aprovação manual da equipe, e o envio não presume licença CC0 nem transfere automaticamente direitos autorais.

## 3. Serviços Externos e Dependências de Infraestrutura
Embora a inferência e o armazenamento dos registros sejam locais, "local" não significa ausência total de comunicação de rede quando o usuário baixa recursos ou consulta referências remotas:

- **Cloudflare Workers e Cloudflare R2:** usados para entregar imagens de referência do catálogo de espécies (`workers.dev`), para download sob demanda dos modelos de imagem e vídeo (`r2.dev`) e, quando o endpoint opcional de contribuições estiver implantado e configurado, para receber envios/relatos voluntários de imagens iniciados pelo usuário em Configurações e sincronizar o manifesto de imagens aprovadas pela equipe. As conexões revelam ao provedor dados técnicos necessários de rede, como endereço IP e recurso solicitado, sujeitos à política da [Cloudflare](https://www.cloudflare.com/privacypolicy/). O catálogo textual Room/SQLite embarcado, o modelo BirdNET e o modelo BioVision AIR funcionam offline após a instalação; modelos opcionais não baixados e imagens ainda não armazenadas em cache exigem conexão com a internet.
- **Serviços de localização do aparelho e Geocoder (incluindo Google Play Services Location):** quando a permissão de localização é concedida e há conectividade, o dispositivo e a conversão de coordenadas em nomes de lugares podem consultar provedores externos do sistema, incluindo serviços Google quando presentes, regidos pela política do [Google](https://policies.google.com/privacy).
- **Fontes de dados, modelos e links externos:** o catálogo local reúne dados taxonômicos em Room/SQLite e referências documentais associadas a projetos e acervos como **BioTrove**, **iNaturalist** e **WikiAves** (apenas como fontes referenciais inventariadas, sem envio de dados ou capturas do usuário para essas plataformas). O aplicativo utiliza modelos e runtimes de terceiros, incluindo **BirdNET** (Cornell Lab of Ornithology e Chemnitz University of Technology), **Ultralytics YOLO**, ONNX Runtime, LiteRT (API TensorFlow Lite), Media3, CameraX, Coil, Markwon e JTransforms. Links externos abertos pelo usuário, como repositórios no **GitHub**, são regidos pela [declaração de privacidade do GitHub](https://docs.github.com/en/site-policy/privacy-policies/github-general-privacy-statement).

Downloads e análises locais consomem armazenamento, franquia de dados, bateria e processamento. Tarefas em segundo plano estão sujeitas às políticas de economia de energia e restrições do Android.

## 4. Aviso sobre Limitações da Identificação por IA
As identificações e contagens produzidas pelo aplicativo têm **caráter estritamente informativo e educacional**. Os resultados são estimativas probabilísticas geradas por modelos locais de inteligência artificial e **não constituem confirmação científica, laudo técnico nem substituem a avaliação de um biólogo, médico, veterinário ou outro especialista qualificado**. Confiança alta não garante acerto.

- **Identificação por Imagem:** o classificador local analisa a fotografia inteira entre as espécies presentes nos rótulos do modelo. Iluminação inadequada, foco, ângulo, distância, recorte, fotos de telas e espécies fora do catálogo podem causar erros ou falsos positivos.
- **Identificação por Vídeo:** o fluxo analisa quadros selecionados em pipeline de detecção e classificação local (até o limite de duração suportado). Movimentos rápidos, oclusões, baixa resolução ou passagem breve do animal podem impedir a detecção ou provocar identificações imprecisas.
- **Identificação por Áudio (BirdNET):** o modelo acústico analisa janelas sonoras gravadas pelo microfone ou importadas por compartilhamento. Ruído ambiental, vento, sobreposição de cantos, distância da fonte sonora, variações regionais e limitações de microfone ou codec afetam a precisão do resultado.
- **BioVision AIR (Contagem de Espécimes):** realiza contagem local estimada de **Humanos**, **Bovinos** ou **Equinos** (uma categoria por análise) em fotos e vídeos com o modelo YOLO11n COCO incluído no APK, sem uso de drone e sem envio a servidor. Em vídeos, a contagem por rastreamento está sujeita a erros por oclusões, saídas e reentradas de quadro, movimento brusco e objetos pequenos; não realiza reidentificação biométrica, não garante contagem exata de indivíduos únicos e não constitui identificação científica de espécies.

**Uso responsável:** Não utilize os resultados da IA como única base para manejo ambiental, contato com fauna silvestre, consumo/alimentação, diagnósticos ou decisões de segurança. Não perturbe animais, ninhos ou habitats. Evite registrar pessoas sem base adequada ou divulgar localizações sensíveis de espécies ameaçadas; o aplicativo não oculta automaticamente coordenadas em arquivos exportados. Filtros por local utilizam apenas os lugares das suas próprias descobertas salvas, não sendo previsão de ocorrência de fauna próxima.

## 5. Política de Imagens, Licenças e Créditos
### Separação entre código-fonte próprio e materiais de terceiros
Copyright (C) 2026 Equipe BioVision. O **código-fonte original da equipe e suas contribuições originais** sobre as quais detém direitos são licenciados sob a **GNU General Public License, versão 3, somente essa versão (`GPL-3.0-only`)**. Cópias, modificações, forks e redistribuição, inclusive para fins comerciais, são permitidos nos termos da [GPLv3](https://www.gnu.org/licenses/gpl-3.0.html), desde que preservados os avisos de autoria, identificadas as modificações e disponibilizado o código correspondente. Colaborar por pull request no repositório oficial é recomendado, mas não obrigatório. O software é fornecido sem garantia.

A escolha da licença `GPL-3.0-only` aplica-se **exclusivamente ao código e contribuições originais da Equipe BioVision** e **não relicencia nem converte em GPL** imagens do catálogo, diagramas, textos de terceiros, modelos de IA ou bibliotecas externas. A equipe declara `GPL-3.0-only` apenas para suas contribuições originais nos modelos BioVision; a proveniência e os direitos sobre pesos e dados de treinamento permanecem sujeitos a verificação documental.

### Modelos de IA e bibliotecas de terceiros
- **BirdNET:** desenvolvido pelo Cornell Lab of Ornithology e pela Chemnitz University of Technology. Os pesos do modelo possuem licença **CC BY-NC-SA 4.0** (uso não comercial e compartilhamento pela mesma licença), distinta da licença MIT do código do Analyzer.
- **Ultralytics YOLO:** os modelos YOLO11x e YOLO11n possuem condições **AGPL** (`AGPL-3.0`) ou licença comercial alternativa do fornecedor; a conversão para formato ONNX não remove essas obrigações. A combinação com componentes GPLv3 está sujeita às regras da seção 13 das licenças GPLv3/AGPLv3, sem eliminar as exigências AGPL aplicáveis. A compatibilidade integral da distribuição requer revisão antes de publicação ampla; **não se afirma que o APK inteiro seja exclusivamente GPL**.
- **Bibliotecas e runtimes:** ONNX Runtime utiliza licença MIT; LiteRT (API TensorFlow Lite), Media3, CameraX, Coil, Markwon e diversas bibliotecas Android utilizam Apache 2.0; JTransforms utiliza BSD-2-Clause. Os textos completos e avisos disponíveis podem ser consultados offline no aplicativo em **Configurações > Licenças e créditos**.

Fontes de referência: [BirdNET](https://github.com/birdnet-team/BirdNET-Analyzer#license), [Ultralytics](https://www.ultralytics.com/license) e [CC BY-NC-SA 4.0](https://creativecommons.org/licenses/by-nc-sa/4.0/).

### Imagens do catálogo, licenças e créditos
As fotografias, ilustrações e diagramas exibidos no catálogo conservam integralmente os direitos e licenças de seus respectivos titulares. A finalidade educacional ou não comercial do aplicativo, a existência de link público ou a entrega via Cloudflare **não constituem autorização de cópia ou redistribuição**.

No inventário e na curadoria do catálogo, as mídias são diferenciadas segundo sua natureza jurídica:
- **Fotos e mídias próprias:** obras criadas pela equipe ou por colaboradores identificados, utilizadas mediante autoria comprovada ou autorização expressa do titular.
- **CC0 (Dedicação ao Domínio Público):** obras dedicadas sem restrições autorais pelo titular; exige identificação da dedicação na fonte e preservação de eventuais direitos conexos ou de imagem não abrangidos pela CC0.
- **Domínio Público:** obras cujos direitos patrimoniais expiraram ou são legalmente livres de restrições autorais, mantendo-se, sempre que possível, a referência de origem e autoria.
- **CC BY (Atribuição):** obras cujo uso e redistribuição exigem crédito adequado ao autor/titular, indicação da fonte, link da licença aplicável e registro de eventuais alterações (observando-se ainda restrições adicionais quando houver variantes como CC BY-NC ou CC BY-NC-SA).

**Crédito não substitui autorização:** exibir o nome de um fotógrafo, mencionar **BioTrove** (que é uma fonte agregadora de pesquisa, não a autora de todas as imagens que indexa), citar **iNaturalist** ou **WikiAves** ou apresentar uma referência bibliográfica não equivale à licença válida nem supre a falta de autorização do titular. Quando houver exigência de atribuição, prevalecem as condições reais da obra original. Este documento não concede direitos sobre material de terceiros nem declara que todas as fotografias do catálogo já estão juridicamente regularizadas; o estado de verificação de cada imagem pode ser consultado diretamente no aplicativo.

## 6. Política de Remoção de Conteúdo (Notice & Takedown) e Contato
### Canal de contato
Responsável apresentado pelo aplicativo: **Equipe BioVision**. Canal provisório indicado para contato: **biovision.iffar@gmail.com** (sujeito à confirmação ou atualização pela equipe antes da publicação oficial). Não envie senhas, mídias pessoais ou coordenadas sensíveis em canais públicos.

### Procedimento de Remoção e Correção (Notice & Takedown)
Caso você seja titular de direitos autorais, fotógrafo, pesquisador, representante institucional ou pessoa retratada e identifique no aplicativo ou no catálogo qualquer fotografia, diagrama, texto, crédito ou outro material sem autorização adequada, com licença incorreta, atribuição incompleta ou que viole direitos de privacidade, envie uma solicitação para **biovision.iffar@gmail.com**.

Para agilizar a análise, inclua na solicitação:
- **Identificação do solicitante:** nome completo, e-mail para resposta e, quando aplicável, vínculo com o titular dos direitos ou autorização de representação;
- **Identificação exata do material:** URL da imagem, nome científico da espécie, tela do aplicativo ou arquivo específico objeto da solicitação;
- **Fundamento do pedido:** comprovação ou declaração de titularidade, indicação da licença correta aplicável ou descrição da violação alegada;
- **Providência solicitada:** pedido expresso de **remoção do conteúdo**, **bloqueio de exibição**, **correção/inclusão de crédito** ou **atualização de licença**.

### Fluxo de atendimento
Ao receber uma notificação válida, a equipe realiza a triagem e registra o pedido, confere o item no inventário do catálogo e no armazenamento de mídia (como o bucket/Workers de imagens), executa a remoção, desativação ou retificação de crédito/licença quando cabível e responde ao solicitante pelo canal informado informando a providência adotada.
<!-- public:pt:end -->

# Diretrizes consolidadas da equipe

Este anexo organiza a politica do projeto e as evidencias. Nao e exibido na tela de aceite. Estado: **preparacao para publicacao**, nao certificacao de conformidade. A equipe pediu que o contato seja provisoriamente presente e substituivel; confirmar seu funcionamento antes de publicar. Em 2026-10-03, a equipe escolheu GPL-3.0-only para seu codigo e contribuicoes originais, no limite dos seus direitos. Terceiros nao foram relicenciados.

## A. Escopo e fonte unica

O projeto Android esta em `mobile/android`. Gradle extrai somente os blocos publicos desta pagina para `legal/terms_pt.md`, `terms_en.md` e `terms_es.md` no diretorio de assets gerados. Todos os idiomas entram no hash de revisao. A interface existente, dados salvos, modelos e SQLite nao sao substituidos por esta organizacao.

O portal Flask e tratado em `../Site/POLITICA.md`. A antiga API PHP foi arquivada em `tmp/pre-publicacao/historico/server/`, fora do conjunto de publicacao; nao e uma integracao do app atual. Documentos antigos e a auditoria anterior estao preservados no arquivo historico, nao devem ser citados como politica vigente.

## B. Fotos e catalogo

Inventario de 2026-10-02: 876 especies, sendo 711 aves e 165 mamiferos; 4.537 referencias a imagens, 1.752 URLs distintas, 869 fotos principais, 868 de morfologia e 15 diagramas distintos. Android e dump do site possuem o mesmo conteudo. Ha 28 citacoes WikiAves com autor/ID, uma entrada generica "Akodon" e 1.724 imagens sem referencia autoral identificavel. Nao foi comprovada permissao individual nos campos existentes.

A equipe informa que a maioria das imagens vem do BioTrove. Isso fica registrado como **origem informada pela equipe, ainda nao comprovada por arquivo**. Nao substituimos referencias WikiAves conhecidas nem atribuímos autoria ao BioTrove. A pesquisa da plataforma e o inventario do catalogo sao questoes distintas do inventario das fotos de treino.

### Regra de entrada de uma foto

1. Identificar o arquivo, sua fonte original, titular e licenca aplicavel. URL, nome de especie e codigo de plataforma isolados nao provam correspondencia com a foto.
2. Preservar autor, fonte, titulo quando exigido/disponivel, versao e link da licenca, avisos originais e alteracoes. Registrar comprovante e data de verificacao ligados a um hash do arquivo.
3. Classificar como `pendente`, `fonte_localizada` ou `direitos_verificados`. Foto sem origem nao se torna licenciada por suposicao.
4. Distribuir apenas quando os direitos do uso pretendido estiverem verificados; se nao for possivel, substituir por material proprio ou autorizado. Nao removemos fotos automaticamente nesta etapa.

### Regras por licenca

| Licenca | Condicoes essenciais para avaliar o uso |
| --- | --- |
| Propria / autorizacao | Conferir escopo: hospedagem, redistribuicao no app/GitHub, transformacoes e demais restricoes. |
| CC0 | Identificar a dedicacao e o arquivo; recomendavel manter origem/autoria. Outros direitos podem continuar relevantes. |
| Dominio Publico | Confirmar expiracao dos direitos patrimoniais ou liberacao legal aplicavel na fonte; manter referencia de origem/autoria quando disponivel. |
| CC BY | Atribuicao adequada, fonte, link da licenca, avisos requeridos e alteracoes; permite usos comerciais conforme seus termos. |
| CC BY-NC | Mesma logica de atribuicao, com limite de finalidade nao comercial. Nao tratar app gratuito como prova automatica de NC. |
| CC BY-SA / BY-NC-SA | Observar tambem as condicoes de compartilhamento de adaptacoes. Nao aplicar essa licenca ao codigo inteiro por causa de uma foto. |
| Todos os direitos reservados / desconhecida | Nao presumir autorizacao. Solicitar permissao ou utilizar alternativa autorizada. |

BioTrove agrega metadados e URLs de imagens derivadas de fontes como iNaturalist. A pagina atual apresenta rotulos de licenca de metadados/codigo; isso nao substitui a licenca individual da fotografia. Preserve o `photo_id`/URL original e recupere a atribuicao e o codigo da licenca na fonte. Nao baixar um dataset inteiro apenas para justificar o catalogo. A frase antiga sobre autorizacao ampla pelo artigo 46 foi retirada: o inciso VI trata de teatro/musica em situacoes especificas, nao de uma liberacao geral de fotos educacionais.

Fontes: [BioTrove dataset](https://huggingface.co/datasets/BGLab/BioTrove), [repositorio dos autores](https://github.com/baskargroup/BioTrove), [iNaturalist: licencas de conteudo](https://help.inaturalist.org/en/support/solutions/articles/151000175695), [CC BY](https://creativecommons.org/licenses/by/4.0/), [CC BY-NC](https://creativecommons.org/licenses/by-nc/4.0/), [WikiAves](https://www.wikiaves.com.br/wiki/wikiaves:termo_de_uso), [Lei 9.610](https://www.planalto.gov.br/ccivil_03/leis/l9610.htm).

`Fotos/inventario.csv` e a lista de trabalho por URL. `Fotos/referencias.csv` liga os usos e especies. `Fotos/fontes_wikiaves.csv` registra as 28 paginas consultadas; nao e uma autorizacao. `Fotos/assets.csv` trata logos e imagens de interface. Comprovantes devem ser adicionados em `Fotos/Comprovantes/` com dados pessoais desnecessarios removidos. Autorizacoes privadas ficam fora do GitHub publico; publique uma evidencia redigida quando cabivel.

A foto de abertura tem credito exibido a Bonnie Kittle. A fonte candidata corrigida e [pwb4kpKJv0k](https://unsplash.com/photos/a-colorful-toucan-bird-perches-on-a-cage-pwb4kpKJv0k), sob [Unsplash License](https://unsplash.com/license). A identificacao exata do arquivo ainda precisa ser confirmada. Nao marcar liberada somente por correspondencia de titulo.

Textos, diagramas e logos tambem exigem origem. Nomes cientificos/dados taxonomicos nao sao equivalentes a copiar paragrafos, figuras ou composicoes protegidas. Padroes comuns de interface nao autorizam copiar assets ou expressao grafica de Zoomanji/Merlin. Registrar referencias de design sem afirmar ausencia de copia juridicamente certificada.

## C. Tecnologias externas e licenca do projeto

O texto integral da GPLv3 esta em `../../LICENSE`; o aviso de autoria e escopo esta em `BioVision-AVISO.txt`. Ambos sao incluidos no APK e podem ser consultados offline em Licencas e creditos. A escolha e da versao 3 somente, sem clausula de versoes posteriores. O README da raiz registra o fluxo de contribuicoes: issues, forks, testes, pull requests e revisao pela equipe. Nao se exige trabalhar apenas no repositorio oficial, nao se proibe copia/uso comercial do codigo GPL e nao se presume cessao de copyright por uma contribuicao.

O inventario estruturado e `Tecnologias Externas/tecnologias.json`. As declaracoes Gradle e os componentes runtime resolvidos sao registrados separadamente: uma declaracao androidTest/test nao deve ser apresentada como recurso da versao de producao. Excecao verificada: JLargeArrays 1.7 depende transitivamente de JUnit 4.13.2 em runtime; seus avisos tambem precisam ser preservados.

A resolucao de `releaseRuntimeClasspath` de 2026-10-02 identificou 147 componentes, incluindo artefatos de plataforma e transitivos; isso nao significa 147 bibliotecas independentes. `runtime-licencas.json` guarda as declaracoes dos POMs. Foram preservados 15 avisos encontrados nos artefatos binarios e textos de licenca obtidos das fontes oficiais, com fontes, hashes e eventuais falhas de consulta em `licencas/fontes.json`; a coleta nao comprova completude. Arquivos de fontes/javadoc e classes chamadas Copyright nao sao tratados como licencas de distribuicao. Configuracoes permite consultar os textos completos offline.

| Grupo | Tecnologia | Condicao ou pendencia |
| --- | --- | --- |
| Interface/navegacao | Kotlin, Jetpack Compose/Material3, Navigation, Activity, Lifecycle | Predominantemente Apache 2.0; preservar avisos dos artefatos exatos. |
| Texto legal | Markwon 4.6.2, commonmark-java | Apache 2.0 e BSD-2-Clause. |
| Armazenamento/tarefas | Room/SQLite, WorkManager, Gson, Coroutines | Licencas distintas; SQLite dominio publico, demais predominantemente Apache 2.0. |
| Imagens/metadados | Coil, ExifInterface, CameraX | Apache 2.0 e componentes auxiliares, como libyuv BSD. |
| Audio | BirdNET 2.4, LiteRT 1.4.2 (API TensorFlow Lite), JTransforms 3.2, JLargeArrays 1.7 | Pesos BirdNET CC BY-NC-SA; runtime Apache; FFT e auxiliares conforme avisos. |
| Fotos | Classificador BioVision ONNX, ONNX Runtime 1.23.2 | Runtime MIT; documentar pesos, conversao, pretreino e subconjunto de treinamento. |
| Video | YOLO11x ONNX + classificador BioVision | Condicoes Ultralytics e condicoes dos pesos classificadores sao independentes. |
| Localizacao | Play Services Location 21.3.0, Geocoder/servico do aparelho | Termos SDK Google e privacidade dos provedores; nao presumir tudo Apache. |
| Distribuicao | Cloudflare Workers/R2; GitHub externo | Contratos/privacidade de servicos; nao fornecem licenca sobre as fotos hospedadas. |
| AIR local no Android | YOLO11n COCO ONNX incluido e Media3 Transformer/Effect 1.5.1 | Contagem estimada de Humanos, Bovinos ou Equinos; midia e resultados locais. Pesos YOLO conservam condicoes do fornecedor, Media3 conserva Apache-2.0. |
| Robótica/site historicos | Flask, PyTorch/timm, detector de bovinos, Mission Planner e hardware | Nao sao usados pelo fluxo AIR local do Android. |

BirdNET: preservar atribuicao aos titulares, licenca dos pesos e condicoes sobre adaptacoes. Publicacao sem cobranca nao e uma dispensa das demais obrigacoes. YOLO: AGPL ou alternativa do fornecedor; escolher e cumprir a via aplicavel antes de distribuir. A GPLv3 propria nao relicencia YOLO como GPL. A secao 13 permite combinar GPLv3 e AGPLv3 preservando as exigencias AGPL aplicaveis a combinacao; verificar o escopo juridico concreto da integracao. **Nao declaramos que o APK inteiro ja pode ser publicado exclusivamente como GPL, nem que sua distribuicao esteja regularizada.** Disponibilizar o site nao demonstra disponibilizacao do codigo correspondente do Android. Conversao para ONNX nao remove direitos dos pesos.

Licencas de fotos/modelos nao devem ser misturadas numa licenca unica do projeto. Nao criar uma clausula NC adicional ao software GPL/AGPL. A equipe declara GPL-3.0-only para suas contribuicoes originais nos modelos proprios; a proveniencia dos pesos exatos, pretreino e dados continua pendente, sem transferir direitos de terceiros. A viabilidade de combinar/distribuir pesos BirdNET NC e as integracoes AGPL precisa ser examinada concretamente. Licencas e fontes em `Tecnologias Externas/licencas/` continuam sendo de terceiros, nao o texto GPL proprio.

Nao afirmar 98,7% de acuracia, 3.000 fotos por especie ou autorizacao de todo o treinamento sem relatorio de avaliacao e manifestos reproduziveis. Preserve IDs, licencas, origem, splits e scripts do treino; dados pessoais/desnecessarios nao devem ser publicados. A arquitetura timm nao comprova os direitos dos pesos ou do corpus. Runtimes e CameraX foram atualizados para compatibilidade nativa; os pesos existentes, o catalogo e a logica de reconhecimento foram preservados.

## D. GitHub e Play Store

`Publicacao/prontidao.json` registra os bloqueios. Referencias verificadas em 2026-10-02:

- **GitHub:** GPL-3.0-only escolhida para material proprio; preservar direitos dos titulares, separar terceiros e resolver a compatibilidade da distribuicao. Incluir avisos/fontes e instrucoes de build. Revisar segredos, chaves, dumps de usuarios, midias privadas e historicos locais. O repo publico informado e do site; o Android precisa de fonte correspondente propria. Nao publicar `historico-local.zip`, keystores ou autorizacoes privadas. A preparacao local nao cria repositorios, issues ou releases remotos.
- **Play Store:** publicar uma URL estavel e acessivel da politica, alem do texto no app; confirmar contato e identidade da equipe na ficha. Preencher Seguranca dos dados conforme comportamento e SDKs, sem confundir dados locais com transferencias externas. Sem conta no app, nao inventar login ou fluxo de exclusao de conta.
- **Permissoes:** usar seletor do sistema para arquivos; declarar corretamente camera, microfone, localizacao, notificacoes e foreground services. Validar negacao/revogacao e analises em segundo plano no dispositivo.
- **Build:** compile/target API 36, minSdk 24, AGP 8.11.1 e wrapper Gradle 8.13 com checksum. O AAB release de validacao foi gerado sem assinatura; fornecer a chave de upload pelos parametros de ambiente documentados em `mobile/android/README.md`, guardando-a fora do repo. APK debug nao e pacote de producao. Novas submissoes de smartphones exigem API 36 desde 31/08/2026, salvo excecao formal aplicavel; nenhuma extensao foi comprovada.
- **Bibliotecas nativas:** verificar ELF, empacotamento e execucao em aparelhos de 16 KB para TFLite/ONNX e demais `.so`. A ferramenta de inventario registra alinhamentos; ela nao substitui testes em aparelho/emulador nem verificacao da politica vigente no Play Console.
- **Conta e loja:** verificar tipo de conta, identidade e testes exigidos. Para novas contas pessoais abrangidas pela regra, o teste fechado requer ao menos 12 participantes por 14 dias consecutivos. Preparar classificacao etaria, publico-alvo, descricao e capturas reais, declaracao de anuncios e contato de suporte sem promessas cientificas infundadas.

Fontes: [GitHub licensing](https://docs.github.com/en/repositories/managing-your-repositorys-settings-and-features/customizing-your-repository/licensing-a-repository), [privacidade Google Play](https://support.google.com/googleplay/android-developer/answer/10144311?hl=pt-BR), [Seguranca dos dados](https://support.google.com/googleplay/android-developer/answer/10787469?hl=en), [target API](https://support.google.com/googleplay/android-developer/answer/11926878), [16 KB](https://developer.android.com/guide/practices/page-sizes), [testes de contas pessoais](https://support.google.com/googleplay/android-developer/answer/14151465), [AAB](https://support.google.com/googleplay/android-developer/answer/9859152), [permissoes de fotos/videos](https://support.google.com/googleplay/android-developer/answer/14115180).

O APK atualizado tem 10 bibliotecas nativas de 64 bits, todas aprovadas nas verificacoes estaticas ELF/ZIP para 16 KB. O AAB passou na verificacao ELF e declara `PAGE_ALIGNMENT_16K` no BundleConfig; nao se aplica ao ZIP interno do AAB o teste de offset exigido do APK final. LiteRT 1.4.2, ONNX Runtime 1.23.2 e CameraX 1.4.2 substituem as versoes com os seis problemas de alinhamento encontrados anteriormente. Consulte `Publicacao/bibliotecas_nativas.csv`, `bibliotecas_nativas_aab.csv`, `configuracao-aab.json` e `auditoria_runtime.json` para evidencias; a verificacao nao certifica todos os aparelhos nem a acuracia dos modelos.

As paginas publicas em portugues, ingles e espanhol sao exportadas para `Publicacao/politica-publica/` a partir dos mesmos blocos exibidos no app. Estao prontas para hospedagem, mas nao foram publicadas nem recebem automaticamente uma URL de producao. `Publicacao/seguranca-dos-dados.csv` e um rascunho para revisao da equipe, nao uma declaracao submetida ao Play Console.

## E. Creditos institucionais e cientificos preservados

Equipe informada nos documentos anteriores: Luiz Fernando Schwanz; Gabriel Renato de Souza Silveira; Pedro Henrique Toazza; Emanuel Ziegler Martins; Luis Eduardo Albarello de Jesus; Luiz Fernando Ues. Orientacao informada: Carla Deonisia Hendges e Igor Yepes. Confirmar nomes/papeis com a equipe antes da publicacao; a lista nao demonstra cessao de direitos.

Referencias anteriormente informadas: XVII MEPT; artigo "BioVision: sistema de visao computacional para identificacao de especies por imagem e audio integrado a robotica"; ODS 4 e 15. Bibliografia de trabalho: Jacobs/Fenalti, Guia de Identificacao: Aves do Rio Grande do Sul (2021); Weber/Roman/Caceres, Mamiferos do Rio Grande do Sul (2024); Van Horn et al., The iNaturalist species classification and detection dataset (2018); Szeliski, Computer Vision (2022); Reis, tese sobre identificacao de madeiras (2024); Neto et al., Native Bee Scan (2023). Dados bibliograficos completos permanecem no historico para validacao; nao comprovam permissao para reproduzir imagens/textos dessas obras.

Para BioTrove, citar os autores do proprio dataset (Yang et al., NeurIPS 2024), nao usar a referencia Van Horn como se fosse o artigo BioTrove. BirdNET: Kahl, Wood, Eibl e Klinck (2021), Ecological Informatics 61, 101236. Cite tambem as versoes das ferramentas e preserve os creditos individuais do acervo.

## F. Limites da verificacao

A auditoria de 2026-10-02 inventariou todos os campos de imagem e comparou o SQLite com o dump web; nao examinou visualmente todos os arquivos do bucket, contratos privados ou todo o corpus de treino. As 28 fontes WikiAves foram consultadas. O site em producao nao foi confirmado. Metadados de dependencias nao certificam todas as licencas de componentes binarios. Reescrever esta politica nao regulariza automaticamente obras sem autorizacao.

As compilacoes e testes da revisao sao registrados em `Publicacao/validacao.json`. O ensaio usa `notifications-build.init.gradle` somente para isolar os outputs. Na preparacao local, o antigo `ProfileUpdateTest.kt`, que dependia de classes de login removidas, foi arquivado e o script que o excluia foi retirado. Os testes atuais podem rodar sem exclusoes especiais. Os testes instrumentados no emulador de 16 KB verificam o carregamento nativo da camera, inferencias dos modelos BirdNET, imagem e YOLO e a consulta de licencas. Entradas sinteticas verificam execucao e integridade, nao desempenho em fauna real, todas as permissoes, sensores fisicos ou todos os aparelhos. Nenhum dado do celular pessoal foi alterado. Os hashes do SQLite e do BirdNET permaneceram identicos aos da auditoria anterior. O arquivo historico preserva 21 arquivos com SHA-256 conferido.

As imagens de especies possuem uma consulta de creditos que mostra as referencias registradas, distingue fontes/autores candidatos e informa as pendencias. Isso nao transforma as 1.752 URLs inventariadas em fotos autorizadas. Para confirmar direitos ainda sao necessarios os metadados originais, a correspondencia exata com cada arquivo e a licenca ou autorizacao do titular.

# Traducoes do documento publico

<!-- public:en:start -->
# Privacy Policy and Terms of Use
**BioVision Android | BioVision Team | Updated: October 3, 2026**

## 1. Team, purpose and Terms of Use
BioVision is an educational biodiversity identification application. The BioVision Team develops the project in the educational context of IFFar, Frederico Westphalen Campus, to contribute to science, education and conservation.

These Terms of Use and Privacy Policy apply solely to the local Android application. They do not cover the website or previous account services. This version has no login, public profile, feed or synchronization of your records with an online database.

By using the application, you agree to use it lawfully and responsibly, using only media you have the right to use and respecting third-party privacy and wildlife protection. You retain all rights you hold in your own captures and recordings; this document does not authorize the BioVision Team to collect or reuse your media for training or external research.

The team's original source code and original contributions over which it holds rights are made available under the **GNU GPL version 3 only (`GPL-3.0-only`)**, without warranty, as described in section 5 below and in the license file bundled with the application.

Changes to these terms or policy are distributed through application updates and the corresponding public web page. When content changes, new local acceptance is requested on the device. New purposes or future online features require separate assessment and notice; this acceptance does not authorize future changes of purpose.

## 2. Privacy Policy: data, permissions and local storage
### Data used and on-device processing
The name entered at startup personalizes the application. Preferences, language, acceptance of these terms, discoveries, dates, AI results, notification history and tasks remain stored locally on your device.

Photos, videos and audio captured by the camera/microphone or imported via the Android file picker or share menu may be copied to private app storage for analysis and saving. Records may include available location and media metadata (EXIF), such as manufacturer, camera, exposure and date. Discoveries may enter local history automatically after recognition, even without saving the media. Background video analyses and counts keep a local copy and task result on the device.

Recognition models run entirely on the device. In this version, the application does not publish, sell or send your recognition records or personal media to team or research servers.

### Permissions and user control
- **Camera:** capture photos and videos inside app tools.
- **Microphone:** record and identify sounds while using the audio tool.
- **Location:** optional place association for records and discovery organization. It may be queried during use before tapping Save; the app does not request continuous background location permission.
- **Notifications:** download progress, background analysis completion and local alerts.
- **Selected files / sharing:** access solely to items explicitly chosen via the Android system picker or shared to BioVision, with no broad permission to read your entire gallery.

You can deny or revoke permissions at any time in Android settings. Affected features may be limited; without location, records are saved without a place. Accepting these terms does not grant system permissions or authorize undisclosed purposes.

### Storage, security and deletion
The application uses Android private storage under the local `biovision/` hierarchy (`files/`, `models/` and `catalogo/`), protecting settings, discoveries, history, notifications and media metadata at rest with authenticated AES-256-GCM encryption via Android Keystore. This strengthens local privacy, but does not constitute an absolute guarantee against data loss, hardware failure or access on a compromised device.

Records remain on the device until deleted; temporary files and caches may be removed by the app or operating system. You can edit your name in Settings, export or import offline `.bvbackup` packages (with SHA-256 checksum and optional password protection) and delete saved media and history items on their respective screens. Deleting a notification does not remove separately saved media or undo a discovery. To remove all local data, use data clearing in app or Android settings.

There is no cloud backup or account-based restoration. Clearing data, uninstalling the app or losing the device may permanently erase records unless you keep a `.bvbackup` file. Exported or externally shared files must be managed separately by you and directly exported media may contain metadata, including location coordinates. The team cannot remotely recover or erase files stored only on your device.

### Voluntary image contributions and reports (optional)
In **Settings**, when the submission server is configured in the build, users may voluntarily use **Add image** (submitting an original or authorized photograph for review with author name/pseudonym, optional source/profile, optional title, explicitly chosen license and authorship declaration) or **Report image** (linking a report to the species and existing image). Before uploading a contributed image, the app automatically strips EXIF and GPS metadata. No submission is automatically published or associated with the catalog without manual team review and approval, and submitting does not assume CC0 or automatically transfer copyright.

## 3. External Services and Infrastructure Dependencies
Although inference and record storage are local, "local" does not mean zero network communication when downloading assets or fetching remote references:

- **Cloudflare Workers and Cloudflare R2:** used to serve catalog species reference images (`workers.dev`), on-demand downloads of image and video models (`r2.dev`), and—when the optional contributions endpoint is deployed and configured—to receive user-initiated image contributions/reports from Settings and sync the team-approved image manifest. Connections disclose necessary technical network data, such as IP address and requested resource, subject to [Cloudflare](https://www.cloudflare.com/privacypolicy/) policies. The bundled Room/SQLite text catalog, BirdNET model and BioVision AIR model work offline after installation; uncached images or optional un-downloaded models may require an internet connection.
- **Device location services and Geocoder (including Google Play Services Location):** when location permission is granted and connectivity is available, the device and coordinate-to-place conversion may query system external providers, including Google services where present, governed by [Google](https://policies.google.com/privacy) policies.
- **Referenced data sources, models and external links:** the local catalog compiles taxonomic entries in Room/SQLite and documentary references linked to research datasets and repositories such as **BioTrove**, **iNaturalist** and **WikiAves** (strictly as inventoried reference sources, without sending user data or captures to those platforms). The app relies on third-party models and runtimes, including **BirdNET** (Cornell Lab of Ornithology and Chemnitz University of Technology), **Ultralytics YOLO**, ONNX Runtime, LiteRT (TensorFlow Lite API), Media3, CameraX, Coil, Markwon and JTransforms. External links opened by the user, such as **GitHub** repositories, are governed by the [GitHub Privacy Statement](https://docs.github.com/en/site-policy/privacy-policies/github-general-privacy-statement).

Downloads and local analyses consume storage, mobile/network data, battery and processing resources. Background tasks are subject to Android battery and execution restrictions.

## 4. AI Identification Limitations Notice
Identifications and counts produced by the application are **strictly informational and educational**. Results are probabilistic estimates generated by local artificial intelligence models and **do not constitute scientific confirmation or a technical report, nor do they replace evaluation by a biologist, physician, veterinarian or other qualified specialist**. High confidence does not guarantee accuracy.

- **Image Identification:** the local classifier evaluates the whole photograph across the species in the model's trained labels. Poor lighting, focus, angle, framing, photographs of screens and species outside the catalog may cause errors or false positives.
- **Video Identification:** the pipeline inspects selected frames using local detection and classification (within supported duration limits). Fast movement, occlusions, low resolution or brief appearances may prevent detection or cause inaccurate classifications.
- **Audio Identification (BirdNET):** the acoustic model analyzes audio windows recorded via microphone or imported via sharing. Ambient noise, wind, overlapping vocalizations, distance from the sound source, regional variation and microphone or codec limits affect accuracy.
- **BioVision AIR (Specimen Counting):** performs local estimated counting of **Humans**, **Cattle** or **Horses** (one category per analysis) in photos and videos using the YOLO11n COCO model bundled in the APK, without drones or remote servers. In videos, tracking-based counting is prone to errors from occlusions, frame exits/re-entries, sudden motion and small objects; it performs no biometric re-identification, does not guarantee exact unique individual counts and is not scientific species identification.

**Responsible use:** Do not rely on AI results as the sole basis for environmental management, wildlife handling or contact, consumption/feeding, medical decisions or safety choices. Do not disturb animals, nests or habitats. Avoid recording people without an appropriate basis or disclosing sensitive locations of threatened species; the app does not automatically strip coordinates from exported files. Place filters use only locations from your own saved discoveries, not predictions of nearby wildlife.

## 5. Image, License and Credit Policy
### Separation between own source code and third-party materials
Copyright (C) 2026 BioVision Team. The **team's original source code and original contributions** over which it holds rights are licensed under the **GNU General Public License, version 3 only (`GPL-3.0-only`)**. Copying, modification, forks and redistribution, including for commercial purposes, are permitted under [GPLv3](https://www.gnu.org/licenses/gpl-3.0.html), provided authorship notices are preserved, modifications are identified and corresponding source code is made available. Contributing pull requests to the official repository is encouraged, not mandatory. The software is provided without warranty.

Choosing `GPL-3.0-only` applies **exclusively to the BioVision Team's original code and contributions** and **does not relicense or convert into GPL** catalog images, diagrams, third-party texts, AI models or external libraries. The team declares `GPL-3.0-only` only for its original contributions to BioVision models; provenance and rights over weights and training data remain subject to documentary verification.

### AI models and third-party libraries
- **BirdNET:** developed by the Cornell Lab of Ornithology and Chemnitz University of Technology. Model weights are licensed under **CC BY-NC-SA 4.0** (noncommercial use and share-alike), distinct from the Analyzer code's MIT license.
- **Ultralytics YOLO:** YOLO11x and YOLO11n carry **AGPL** (`AGPL-3.0`) conditions or an alternative vendor commercial license; converting to ONNX does not remove these obligations. Combination with GPLv3 components is governed by section 13 of GPLv3/AGPLv3, without eliminating applicable AGPL obligations. Complete distribution compatibility requires review prior to broad release; **the entire APK is not claimed to be exclusively GPL**.
- **Libraries and runtimes:** ONNX Runtime uses MIT; LiteRT (TensorFlow Lite API), Media3, CameraX, Coil, Markwon and various Android libraries use Apache 2.0; JTransforms uses BSD-2-Clause. Available full texts and notices can be inspected offline in the app under **Settings > Licenses and credits**.

Reference sources: [BirdNET](https://github.com/birdnet-team/BirdNET-Analyzer#license), [Ultralytics](https://www.ultralytics.com/license) and [CC BY-NC-SA 4.0](https://creativecommons.org/licenses/by-nc-sa/4.0/).

### Catalog images, licenses and credits
Photographs, illustrations and diagrams displayed in the catalog retain all rights and licenses of their respective holders. The educational or noncommercial purpose of the app, a public URL or Cloudflare delivery **do not authorize copying or redistribution**.

In catalog curation and inventory, media items are distinguished by legal status:
- **Own photos and media:** works created by the team or identified contributors, used based on verified authorship or explicit holder authorization.
- **CC0 (Public Domain Dedication):** works dedicated without copyright restrictions by their holder; requires identifying the dedication at the source and respecting any related or personality rights not waived by CC0.
- **Public Domain:** works whose economic copyrights have expired or that are legally free of copyright restrictions, preserving source and author references whenever available.
- **CC BY (Attribution):** works whose use and redistribution require proper credit to the author/holder, source indication, applicable license link and indication of any changes (while also observing further restrictions where variants such as CC BY-NC or CC BY-NC-SA apply).

**Credit does not replace authorization:** displaying a photographer's name, mentioning **BioTrove** (a research data aggregator, not the author of all photographs it indexes), citing **iNaturalist** or **WikiAves**, or providing a bibliographic reference does not equal a valid license or cure missing holder permission. Where attribution is required, the actual conditions of the original work prevail. This document grants no rights over third-party works and does not state that every catalog photograph is legally cleared; the verification status of each image can be inspected inside the app.

## 6. Content Removal Policy (Notice & Takedown) and Contact
### Contact channel
Application representative: **BioVision Team**. Provisional contact channel: **biovision.iffar@gmail.com** (subject to confirmation or update by the team prior to official release). Do not send passwords, personal media or sensitive coordinates in public channels.

### Content Removal and Correction Procedure (Notice & Takedown)
If you are a copyright holder, photographer, researcher, institutional representative or depicted person and identify in the app or catalog any photograph, diagram, text, credit or other material lacking proper authorization, carrying an incorrect license, missing attribution or infringing privacy rights, please send a request to **biovision.iffar@gmail.com**.

To facilitate prompt review, please include:
- **Requester details:** full name, reply email address and, where applicable, relationship to the rights holder or authorization to act on their behalf;
- **Exact identification of the material:** image URL, species scientific name, app screen or specific file at issue;
- **Basis for the request:** proof or statement of ownership, applicable correct license or description of the alleged infringement;
- **Requested action:** clear request for **content removal**, **display blocking**, **authorship/credit correction** or **license update**.

### Handling workflow
Upon receiving a valid notice, the team logs and triages the request, checks the item in the catalog inventory and media storage (such as the image bucket/Workers), executes removal, disabling or credit/license rectification where warranted and replies to the requester via the provided channel confirming the action taken.
<!-- public:en:end -->

<!-- public:es:start -->
# Política de Privacidad y Términos de Uso
**BioVision Android | Equipo BioVision | Actualización: 3 de octubre de 2026**

## 1. Equipo, finalidad y Términos de Uso
BioVision es una aplicación educativa de identificación de biodiversidad. El Equipo BioVision desarrolla el proyecto en el contexto educativo del IFFar, Campus Frederico Westphalen, para contribuir a la ciencia, la educación y la conservación.

Estos Términos de Uso y Política de Privacidad se aplican exclusivamente a la aplicación Android local. No cubren el sitio web ni los antiguos servicios de cuentas. Esta versión no tiene inicio de sesión, perfil público, feed ni sincronización de registros con una base de datos online.

Al utilizar la aplicación, acepta usarla de forma lícita y responsable, empleando únicamente medios sobre los que tenga derechos de uso y respetando la privacidad de terceros y la protección de la fauna. Usted conserva todos los derechos sobre sus propias capturas y grabaciones; este documento no autoriza al Equipo BioVision a recopilar o reutilizar sus medios en entrenamientos ni investigaciones externas.

El código fuente original del equipo y sus contribuciones originales sobre los que posee derechos se ofrecen bajo la licencia **GNU GPL versión 3 solamente (`GPL-3.0-only`)**, sin garantía, conforme a la sección 5 siguiente y al archivo de licencia incluido en la aplicación.

Los cambios a estos términos o política se distribuyen mediante actualizaciones de la aplicación y de la página pública correspondiente. Cuando el contenido cambie, se solicitará una nueva aceptación local en el dispositivo. Nuevas finalidades o futuras funciones online requieren evaluación y aviso propios; esta aceptación no autoriza cambios futuros de finalidad.

## 2. Política de Privacidad: datos, permisos y almacenamiento local
### Datos utilizados y procesamiento en el dispositivo
El nombre ingresado al inicio personaliza la aplicación. Preferencias, idioma, registro de aceptación, descubrimientos, fechas, resultados de IA, historial de notificaciones y tareas permanecen almacenados localmente en el dispositivo.

Fotos, vídeos y audios capturados por cámara/micrófono o importados mediante el selector de archivos o el menú Compartir de Android pueden copiarse al almacenamiento privado de la app para análisis y guardado. Los registros pueden incluir ubicación disponible y metadatos (EXIF), como fabricante, cámara, exposición y fecha. Los descubrimientos pueden registrarse automáticamente en el historial local tras un reconocimiento, incluso sin guardar el medio. Los análisis de vídeo y conteos en segundo plano mantienen una copia local y el resultado de la tarea en el dispositivo.

Los modelos de reconocimiento se ejecutan íntegramente en el dispositivo. En esta versión, la aplicación no publica, no vende ni envía sus registros o medios personales a servidores del equipo o de investigación.

### Permisos y control del usuario
- **Cámara:** captura de fotos y vídeos en las herramientas de la aplicación.
- **Micrófono:** grabación e identificación sonora durante el uso de la herramienta de audio.
- **Ubicación:** asociación opcional de lugar a registros y organización de descubrimientos. Puede consultarse durante el uso antes de tocar Guardar; no se solicita ubicación continua en segundo plano.
- **Notificaciones:** progreso de descargas, finalización de análisis en segundo plano y avisos locales.
- **Archivos elegidos / compartir:** acceso únicamente a los elementos seleccionados mediante el selector de Android o compartidos con BioVision, sin permiso general sobre toda la galería.

Puede negar o revocar permisos en cualquier momento en los ajustes de Android. Las funciones correspondientes pueden limitarse; sin ubicación, el registro se guarda sin lugar asociado. Aceptar estos términos no concede permisos del sistema ni autoriza finalidades no descritas.

### Almacenamiento, seguridad y eliminación
La aplicación usa almacenamiento privado de Android bajo la jerarquía local `biovision/` (`files/`, `models/` y `catalogo/`), protegiendo configuraciones, descubrimientos, historial, notificaciones y metadatos de medios en reposo con cifrado autenticado AES-256-GCM mediante Android Keystore. Esto refuerza la privacidad local, pero no garantiza evitar pérdidas, fallos o accesos en dispositivos comprometidos.

Los registros permanecen hasta ser eliminados; el sistema o la app pueden retirar archivos temporales y cachés. Puede editar el nombre en Configuración, exportar o importar paquetes offline `.bvbackup` (con checksum SHA-256 y protección opcional por contraseña) y eliminar medios guardados e historial en las pantallas correspondientes. Eliminar una notificación no elimina un medio guardado por separado ni deshace un descubrimiento. Para borrar todos los datos locales, use la limpieza de datos en la configuración de la app o de Android.

No hay copia en la nube ni restauración por cuenta. Limpiar datos, desinstalar o perder el dispositivo puede causar la pérdida definitiva de registros salvo que conserve una copia `.bvbackup`. Los archivos exportados o compartidos fuera de la app deben administrarse por separado y los medios exportados directamente pueden contener metadatos, incluida la ubicación. El equipo no puede recuperar ni borrar remotamente archivos almacenados únicamente en su dispositivo.

### Contribuciones y reportes voluntarios de imágenes (opcional)
En **Configuración**, cuando el servidor de recepción esté configurado en la compilación, el usuario puede utilizar voluntariamente **Agregar imagen** (enviando una fotografía propia o autorizada para revisión con nombre/seudónimo del autor, fuente/perfil opcional, título opcional, licencia elegida explícitamente y declaración de autoría) o **Reportar imagen** (vinculando el reporte a la especie y a la imagen existente). Antes de enviar una imagen contribuida, la aplicación elimina automáticamente los metadatos EXIF y GPS. Ningún envío se publica ni asocia automáticamente al catálogo sin revisión y aprobación manual del equipo, y el envío no presume licencia CC0 ni transfiere automáticamente derechos de autor.

## 3. Servicios Externos y Dependencias de Infraestructura
Aunque la inferencia y el almacenamiento de registros son locales, "local" no significa ausencia total de comunicación de red al descargar recursos o consultar referencias remotas:

- **Cloudflare Workers y Cloudflare R2:** utilizados para servir imágenes de referencia del catálogo de especies (`workers.dev`), para la descarga bajo demanda de modelos de imagen y vídeo (`r2.dev`) y, cuando el endpoint opcional de contribuciones esté desplegado y configurado, para recibir envíos/reportes voluntarios de imágenes desde Configuración y sincronizar el manifiesto de imágenes aprobadas por el equipo. Las conexiones revelan al proveedor datos técnicos necesarios de red, como dirección IP y recurso solicitado, sujetos a la política de [Cloudflare](https://www.cloudflare.com/privacypolicy/). El catálogo textual Room/SQLite incluido, el modelo BirdNET y el modelo BioVision AIR funcionan offline tras la instalación; las imágenes no almacenadas en caché o modelos opcionales pendientes requieren conexión a internet.
- **Servicios de ubicación del dispositivo y Geocoder (incluidos Google Play Services Location):** cuando se concede el permiso de ubicación y hay conectividad, el dispositivo y la conversión de coordenadas a nombres de lugares pueden consultar proveedores externos del sistema, incluidos servicios Google cuando estén presentes, regidos por la política de [Google](https://policies.google.com/privacy).
- **Fuentes de datos, modelos y enlaces externos:** el catálogo local reúne datos taxonómicos en Room/SQLite y referencias documentales vinculadas a fuentes como **BioTrove**, **iNaturalist** y **WikiAves** (únicamente como fuentes inventariadas de referencia, sin envío de datos ni capturas del usuario a dichas plataformas). La app utiliza modelos y runtimes de terceros, incluidos **BirdNET** (Cornell Lab of Ornithology y Chemnitz University of Technology), **Ultralytics YOLO**, ONNX Runtime, LiteRT (API TensorFlow Lite), Media3, CameraX, Coil, Markwon y JTransforms. Los enlaces externos abiertos por el usuario, como repositorios en **GitHub**, se rigen por la [declaración de privacidad de GitHub](https://docs.github.com/en/site-policy/privacy-policies/github-general-privacy-statement).

Las descargas y análisis locales consumen almacenamiento, datos, batería y procesamiento. Las tareas en segundo plano dependen de las restricciones de energía de Android.

## 4. Aviso sobre Limitaciones de la Identificación por IA
Las identificaciones y conteos producidos por la aplicación tienen **carácter estrictamente informativo y educativo**. Los resultados son estimaciones probabilísticas generadas por modelos locales de inteligencia artificial y **no constituyen confirmación científica ni dictamen técnico, ni sustituyen la evaluación de un biólogo, médico, veterinario u otro especialista calificado**. Una confianza alta no garantiza acierto.

- **Identificación por Imagen:** el clasificador local evalúa la fotografía completa entre las especies incluidas en las etiquetas del modelo. Iluminación deficiente, enfoque, ángulo, distancia, encuadre, fotos de pantallas y especies fuera del catálogo pueden provocar errores o falsos positivos.
- **Identificación por Vídeo:** el flujo analiza cuadros seleccionados mediante detección y clasificación local (dentro del límite de duración admitido). Movimientos rápidos, oclusiones, baja resolución o apariciones breves pueden impedir la detección o causar clasificaciones imprecisas.
- **Identificación por Audio (BirdNET):** el modelo acústico analiza ventanas sonoras grabadas con el micrófono o importadas mediante compartir. Ruido ambiental, viento, superposición de cantos, distancia a la fuente sonora, variaciones regionales y limitaciones de micrófono o códec afectan la precisión.
- **BioVision AIR (Conteo de Especímenes):** realiza un conteo local estimado de **Humanos**, **Bovinos** o **Equinos** (una categoría por análisis) en fotos y vídeos mediante el modelo YOLO11n COCO incluido en el APK, sin drones ni servidores remotos. En vídeos, el conteo por seguimiento está sujeto a errores por oclusiones, salidas y reentradas de cuadro, movimiento brusco y objetos pequeños; no realiza reidentificación biométrica, no garantiza un conteo exacto de individuos únicos ni constituye identificación científica de especies.

**Uso responsable:** No utilice la IA como única base para manejo ambiental, contacto con fauna silvestre, alimentación, salud o decisiones de seguridad. No perturbe animales, nidos ni hábitats. Evite grabar personas sin base adecuada o divulgar ubicaciones sensibles de especies amenazadas; la app no oculta automáticamente coordenadas en archivos exportados. Los filtros por lugar usan únicamente ubicaciones de sus propios descubrimientos guardados, no predicciones de fauna cercana.

## 5. Política de Imágenes, Licencias y Créditos
### Separación entre código fuente propio y materiales de terceros
Copyright (C) 2026 Equipo BioVision. El **código fuente original y las contribuciones originales del equipo** sobre los que posee derechos se licencian bajo **GNU General Public License, versión 3 solamente (`GPL-3.0-only`)**. Se permiten copias, modificaciones, forks y redistribución, incluido el uso comercial, conforme a [GPLv3](https://www.gnu.org/licenses/gpl-3.0.html), preservando avisos de autoría, identificando modificaciones y proporcionando el código correspondiente. Se recomienda contribuir mediante pull requests al repositorio oficial, sin ser obligatorio. El software se proporciona sin garantía.

La elección de `GPL-3.0-only` se aplica **exclusivamente al código y contribuciones originales del Equipo BioVision** y **no relicencia ni convierte en GPL** imágenes del catálogo, diagramas, textos de terceros, modelos de IA ni bibliotecas externas. El equipo declara `GPL-3.0-only` únicamente para sus contribuciones originales en los modelos BioVision; la procedencia y los derechos de pesos y datos de entrenamiento siguen sujetos a verificación documental.

### Modelos de IA y bibliotecas de terceros
- **BirdNET:** desarrollado por Cornell Lab of Ornithology y Chemnitz University of Technology. Los pesos del modelo tienen licencia **CC BY-NC-SA 4.0** (uso no comercial y compartir igual), distinta de la licencia MIT del código Analyzer.
- **Ultralytics YOLO:** los modelos YOLO11x y YOLO11n tienen condiciones **AGPL** (`AGPL-3.0`) o licencia comercial alternativa del proveedor; la conversión a ONNX no elimina esas obligaciones. La combinación con componentes GPLv3 está sujeta a la sección 13 de GPLv3/AGPLv3, sin eliminar las obligaciones AGPL aplicables. La compatibilidad integral de la distribución requiere revisión antes de una publicación amplia; **no se afirma que todo el APK sea exclusivamente GPL**.
- **Bibliotecas y runtimes:** ONNX Runtime usa MIT; LiteRT (API TensorFlow Lite), Media3, CameraX, Coil, Markwon y numerosas bibliotecas Android usan Apache 2.0; JTransforms usa BSD-2-Clause. Los textos y avisos disponibles se consultan offline en **Configuración > Licencias y créditos**.

Fuentes de referencia: [BirdNET](https://github.com/birdnet-team/BirdNET-Analyzer#license), [Ultralytics](https://www.ultralytics.com/license) y [CC BY-NC-SA 4.0](https://creativecommons.org/licenses/by-nc-sa/4.0/).

### Imágenes del catálogo, licencias y créditos
Las fotografías, ilustraciones y diagramas del catálogo conservan íntegramente los derechos y licencias de sus titulares. La finalidad educativa o no comercial, una URL pública o el alojamiento en Cloudflare **no autorizan copiar ni redistribuir obras**.

En la curaduría e inventario del catálogo, los medios se distinguen según su régimen jurídico:
- **Fotos y medios propios:** obras creadas por el equipo o colaboradores identificados, utilizadas mediante autoría comprobada o autorización expresa del titular.
- **CC0 (Dedicación al Dominio Público):** obras dedicadas sin restricciones autorales por su titular; requiere identificar la dedicación en la fuente y respetar derechos conexos o de imagen no abarcados por CC0.
- **Dominio Público:** obras cuyos derechos patrimoniales expiraron o que están legalmente libres de restricciones autorales, conservando referencia de origen y autoría cuando esté disponible.
- **CC BY (Atribución):** obras cuyo uso y redistribución exigen crédito adecuado al autor/titular, indicación de la fuente, enlace de la licencia aplicable y registro de cambios (observando además restricciones adicionales en variantes como CC BY-NC o CC BY-NC-SA).

**El crédito no sustituye la autorización:** mostrar el nombre de un fotógrafo, mencionar a **BioTrove** (fuente agregadora de investigación, no autora de todas las fotos que indexa), citar **iNaturalist** o **WikiAves** o incluir una referencia bibliográfica no equivale a una licencia válida ni suple la falta de permiso del titular. Cuando exista exigencia de atribución, prevalecen las condiciones reales de la obra original. Este documento no concede derechos de terceros ni afirma que todas las fotografías del catálogo estén regularizadas; el estado de verificación de cada imagen puede consultarse en la aplicación.

## 6. Política de Eliminación de Contenido (Notice & Takedown) y Contacto
### Canal de contacto
Responsable presentado: **Equipo BioVision**. Canal provisional indicado: **biovision.iffar@gmail.com** (sujeto a confirmación o actualización por el equipo antes de la publicación oficial). No envíe contraseñas, capturas personales ni coordenadas sensibles en canales públicos.

### Procedimiento de Eliminación y Corrección (Notice & Takedown)
Si usted es titular de derechos de autor, fotógrafo, investigador, representante institucional o persona retratada e identifica en la app o el catálogo alguna fotografía, diagrama, texto, crédito u otro material sin autorización adecuada, con licencia incorrecta, atribución incompleta o que vulnere derechos de privacidad, envíe una solicitud a **biovision.iffar@gmail.com**.

Para agilizar el análisis, incluya en su solicitud:
- **Identificación del solicitante:** nombre completo, correo de respuesta y, cuando corresponda, relación con el titular de derechos o autorización de representación;
- **Identificación exacta del material:** URL de la imagen, nombre científico de la especie, pantalla de la aplicación o archivo específico cuestionado;
- **Fundamento de la solicitud:** comprobación o declaración de titularidad, indicación de la licencia correcta aplicable o descripción de la infracción alegada;
- **Medida solicitada:** petición expresa de **eliminación del contenido**, **bloqueo de visualización**, **corrección/inclusión de crédito** o **actualización de licencia**.

### Flujo de atención
Al recibir una notificación válida, el equipo registra y clasifica la solicitud, verifica el elemento en el inventario del catálogo y en el almacenamiento de medios (como el bucket/Workers de imágenes), ejecuta la eliminación, desactivación o rectificación de crédito/licencia cuando corresponda y responde al solicitante por el canal indicado confirmando la medida adoptada.
<!-- public:es:end -->
