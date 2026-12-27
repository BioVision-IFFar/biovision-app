# Conversao do modelo de imagens

Este diretorio reproduz o classificador de especies usado pelo servidor e
gera um artefato movel separado. O checkpoint PyTorch bruto fica em `source/`
e nunca deve ser copiado para `mobile/android/app/src/main/assets/`.

O modelo recebe RGB normalizado de `384 x 384` e retorna 876 logits na ordem
de `source/class_index_corrigido.json`.

```powershell
.\.venv\Scripts\python.exe .\export_species_onnx.py `
  --checkpoint .\source\biovision_species.ckpt `
  --class-index .\source\class_index_corrigido.json `
  --output .\artifacts\biovision_species.onnx
```

Todo modelo gerado deve ser comparado com o checkpoint antes de distribuir.
Como o aplicativo sempre envia uma imagem de dimensao fixa, o grafo e
primeiro simplificado para a entrada de 1 x 3 x 384 x 384 antes da conversao
para FP16.
Execute simplify_species_onnx.py primeiro e gere
artifacts\biovision_species.static.onnx.

A quantizacao INT8 abaixo e apenas um experimento para CPU. Ela nao e usada
no APK porque nem todos os operadores resultantes sao compativeis com Android:

```powershell
.\.venv\Scripts\python.exe .\quantize_species_onnx.py `
  --input .\artifacts\biovision_species.onnx `
  --output .\artifacts\biovision_species.int8.onnx
```

O experimento FP16 usa o grafo simplificado, mantendo entrada e saida em FP32:

```powershell
.\.venv\Scripts\python.exe .\convert_species_onnx_fp16.py `
  --input .\artifacts\biovision_species.static.onnx `
  --output .\artifacts\biovision_species.static.fp16.onnx
```

O aplicativo atual baixa `biovision_species.onnx` em `filesDir/models/` pelo
Cloudflare; nao copie o experimento FP16 para os assets como modelo atual.
O indice usado pelo app fica em
`mobile/android/app/src/main/assets/models/species/class_index_corrigido.json`.
O arquivo FP16 antigo e apenas um fallback de legado. Checkpoints, arquivos de
treino e artefatos experimentais permanecem locais e fora da publicacao.
