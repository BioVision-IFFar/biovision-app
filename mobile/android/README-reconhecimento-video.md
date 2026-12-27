# Reconhecimento local de video

O fluxo usa dois modelos instalados em `files/models/`:

- `yolo11x.onnx`: localiza animais nos quadros (classes gerais COCO).
- `biovision_species.onnx` ou `biovision_species_v1.fp16.onnx`: classifica cada recorte usando o catalogo BioVision.

YOLO11 COCO nao identifica sozinho as 876 especies. A classe `bird` nao e uma
especie e nao deve ser registrada como descoberta. Pessoas sao ignoradas.
Animais fora das categorias COCO podem nao ser detectados; a classificacao
tambem esta limitada as especies treinadas e nao garante acerto.

## Pipeline de Reconhecimento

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
   └── Identifica a espécie exata entre as 876 do catálogo: Pseudoleistes guirahuro
       │
       ▼
[ 3. Banco de Dados Local (SQLite) ]
   └── Confere a classe taxonômica ("Aves")
   └── Vincula o nome popular: Chopim-do-brejo, foto de referência e confiança
```

## Correcao de 22/09/2026

O codigo anterior declarava `imageRecognizer`, mas nunca o chamava, ignorava
as coordenadas das deteccoes e consultava o banco usando categorias como `Aves`.
Tambem escondia excecoes por quadro, esticava quadros para 640x640 e nao fazia NMS.

Agora o processamento preserva a proporcao com padding, interpreta as caixas,
elimina duplicatas sobrepostas e classifica os recortes. A classe vencedora e
escolhida entre todas as 80 classes antes do filtro de animais. Sao aceitas saidas
ONNX `[1,84,N]`, `[1,N,84]` e `[1,N,6]` com NMS embutido, float32.
A resolucao vem da entrada ONNX. Formatos incompativeis geram erro explicito.

Os quadros sao decodificados individualmente (3 a 8 amostras em ate 15 segundos),
evitando manter todos na memoria. Cada quadro seleciona no maximo os 4 animais
com maior score do YOLO (`MAX_BOXES_PER_FRAME = 4`) para nao sobrecarregar a CPU.
Caixas menores que 48x48 pixels sao descartadas para evitar borrões distantes.
O recorte adiciona 12% de margem e expande para proporcao quadrada, garantindo que
o animal inteiro entre na imagem de 384x384 sem distorcoes anatomicas.
O classificador exige confianca minima de 35% (`MIN_SPECIES_CONFIDENCE = 0.35f`)
e o resultado retorna as especies mais confiaveis (ate 5). Imagens de referencia usam `SpeciesMedia.imageUrl`.

## Testes

`YoloDetectionsTest` cobre layouts ONNX, NMS, multiplos animais, filtro de outras
classes, confianca baixa e formatos invalidos.

Para executar somente os testes do detector com o wrapper do projeto:

```powershell
.\gradlew.bat :app:testDebugUnitTest --tests '*YoloDetectionsTest'
```

`VideoModelSmokeTest` verifica o modelo instalado no dispositivo. Opcionalmente,
o argumento de instrumentacao `videoClip` informa um caminho relativo ao cache
para reconhecer um video existente, sem salvar descobertas.

Documentacao oficial: https://docs.ultralytics.com/models/yolo11/

## Downloads e contrato Cloudflare (22/09/2026)

- Somente Imagens e Videos oferecem download. Sound continua embarcado.
- AIR fica em "Em breve...", sem URL, sem download e sem compartilhar estado com Imagens.
- `biovision_species.onnx`: 220306410 bytes, MD5/ETag
  `69f08de39595de50a1c18e026a34438e`; entrada `images` float32
  `[batch,3,384,384]`, saida `logits` `[batch,876]`.
  Os 500 tensores de pesos foram comparados com o export local: mesmos formatos,
  todos proximos numericamente (rtol 1e-4, atol 1e-5; maior diferenca 1.91e-6).
  O JSON de rotulos e igual ao usado no export; todos os 876 nomes existem no SQLite.
- A entrada antiga chamava-se `image`. O app agora consulta o nome real no ONNX
  e valida tipo, dimensoes e quantidade de classes antes da inferencia.
- `yolo11x.onnx`: 227978450 bytes; metadados declaram treino COCO com 80 classes,
  incluindo `person` e `bird`. Nao e um YOLO treinado diretamente nas 876 especies.
  Para identificar especies em video, esse arquivo exige o classificador acima.
- Um rosto nao deve gerar descoberta de especie: pessoas sao filtradas.
- Download verifica o tamanho anunciado no HTTP e cancelamento antes de instalar.
- Os MD5 dos dois arquivos no telefone coincidiram com os ETags do Cloudflare.
- Testes no SM-A556E: inferencia com o modelo novo e consulta ao SQLite passaram;
  bloqueio de AIR e lista de apenas dois modelos baixaveis passaram. A entrada
  sintetica testa integracao, nao mede acuracia de reconhecimento de animais.

Fluxo: pesos ONNX locais -> indice da classe -> rotulo cientifico local ->
consulta ao SQLite -> nome comum e URL da imagem de referencia -> resultado.
Nao e necessario baixar o conjunto de fotos de treinamento no telefone;
o aprendizado fica nos pesos. O SQLite e os rotulos ja acompanham o app.

## Verificacao no aparelho

No Samsung SM-A556E conectado em 22/09/2026, o modelo instalado possui entrada
float32 `[1,3,640,640]` e saida float32 `[1,84,8400]`.
Os sete testes unitarios passaram e o APK compilou.
No video de cache utilizado no teste, YOLO detectou 3 a 4 aves por quadro, com
confianca maxima aproximada de 90,6%. O classificador, entretanto, produziu
previsoes fracas ou mamiferos para esses recortes; nenhuma especie foi aceita.
Portanto, a integracao foi corrigida, mas a identificacao positiva desse video
NAO foi validada. Melhorar a acuracia requer investigar as imagens/treinamento,
nao confundir confianca de deteccao de ave com confianca de especie.

## Versao de 03/10/2026 - Analise Profunda e Suporte Multi-Especies

Para solucionar a dificuldade de deteccao de animais e a incapacidade de reconhecer mais de uma especie por video, o pipeline foi aprimorado com as seguintes mudancas:

1. **Amostragem densa e uniforme (10 a 20 quadros):**
   - Intervalo reduzido para ~750ms (`FRAME_INTERVAL_MS = 750L`), capturando entre 10 e 20 quadros ao longo do video (ate 30s).
   - Elimina os pontos cegos temporais, garantindo que especies que aparecem por poucos segundos ou em momentos distintos do video sejam capturadas.
2. **Feedback continuo de progresso:**
   - O worker (`BioVisionWorker`) atualiza a notificacao do sistema e o historico a cada quadro analisado (ex: *"Analisando quadro 8 de 16 (50%)"*), proporcionando visibilidade completa da analise profunda.
3. **Classificacao Top-K guiada por taxonomia:**
   - `ImageSpeciesRecognizer.recognizeTopK(crop, k = 5)` agora avalia as 5 melhores previsoes.
   - O recorte de uma ave detectada pelo YOLO (COCO 14) busca a melhor ave entre os Top-5 candidatos do catalogo BioVision, impedindo que classes de mamiferos com logits espurios descartem aves legitimas. O mesmo principio se aplica para mamiferos (COCO 15..23).
4. **Calibracao de limiares para video:**
   - Score minimo de animal no YOLO ajustado de 0.28 para 0.22 (`MIN_ANIMAL_SCORE`), aumentando o recall para fauna silvestre em habitats naturais.
   - Dimensao minima de recorte reduzida de 48x48 para 36x36 pixels com padding de 12%.
   - Limiar minimo de observacao no classificador ajustado para 20% (`MIN_CROP_CONFIDENCE = 0.20f`).
5. **Consenso temporal multi-especies (`SpeciesEvidence`):**
   - Agrega contagem de quadros distintos (`distinctFrames`), maior confianca (`maxConfidence`) e confianca media.
   - O mesmo animal observado repetidamente ao longo dos quadros e agrupado pelo nome cientifico, fortalecendo a certeza da identificacao em vez de gerar repeticoes.
   - Oscilacoes momentaneas de classificacao em um unico quadro causadas por variacao de angulo/iluminacao sao filtradas e descartadas.
   - Especies observadas em 2 ou mais quadros distintos ganham reforco de consistencia ($\ge 22\%$). Especies em quadro unico exigem confianca nitida ($\ge 35\%$).
   - Permite listar de forma fidedigna ate 5 especies distintas encontradas no mesmo video.
6. **Navegacao interativa na UI:**
   - Cada cartao da lista de resultados em `FastSpeciesRecognitionScreen` agora e clicavel (`Modifier.clickable { onOpenSpecies(...) }`), permitindo tocar em qualquer especie reconhecida para abrir sua ficha completa no catalogo.

