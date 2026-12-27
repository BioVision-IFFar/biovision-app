# Pipeline Automatizado CC0 — BioVision (`scripts/cc0_pipeline`)

Pipeline Python resiliente para substituir imagens sem licença comprovada do catálogo BioVision (876 espécies / 1.752 URLs no inventário) por mídia **CC0 / Domínio Público** proveniente de APIs oficiais (**iNaturalist API v1**, **Wikimedia Commons API** e **GBIF Occurrence/Media API**), gerando artefatos de **staging** auditáveis sem alterar arquivos de produção do app.

## Princípios de Segurança e Integridade

- **Somente leitura na origem**: lê `politicas/app/Fotos/inventario.csv` e `mobile/android/app/src/main/assets/databases/biovision_species.db` sem jamais sobrescrevê-los.
- **Filtro estrito de licença**: por padrão aceita apenas `CC0-1.0` e `PDM-1.0` (Domínio Público verificado). Rejeita qualquer `CC-BY*`, `NC`, `ND`, `SA`, `GFDL`, `Copyrighted` ou licença ausente/ambígua. Fallback para `CC-BY` puro (sem `NC`/`ND`/`SA`) só existe via flag explícita `--allow-cc-by`.
- **Preservação automática**: qualquer item já com `status=direitos_verificados` + `file_identity_confirmed=true`, origem própria (`own_photo`, `biovision_own`, `equipe_biovision`) ou listado em `--preserve-list` é preservado intacto (`preserved_verified`).
- **Separação de escopo**:
  - `--scope species` (padrão): 1.737 imagens 1:1 por espécie (`imagem` e `im_morfologia`), garantindo duas fotos distintas (URLs e SHA-256 diferentes) por espécie.
  - `--scope taxonomic`: 15 imagens 1:N compartilhadas (`im_reino`, `im_filo`, `im_classe`, `im_ordem`).
  - `--fill-missing`: opt-in para preencher os 15 slots hoje vazios no banco (7 `imagem` + 8 `im_morfologia`).
  - Os 28 itens `fonte_localizada` (WikiAves sem licença verificada) entram na substituição CC0 por padrão (use `--skip-fonte-localizada` para preservá-los).
- **Validação de mídia**: checagem Pillow (`verify()` + `load()`), resolução mínima (`>= 400x300`, lado maior `>= 500`), proporção (`0.33..3.0`), rejeição de placeholders monocromáticos e deduplicação global por **SHA-256**.
- **Compatibilidade total com Room e `PhotoCreditButton.kt`**: o banco clonado em `staging/biovision_species.staging.db` preserva exatamente o DDL de `especie`, `PRAGMA user_version = 1` e `room_master_table` (`b272546df124d77068d08520d05639bc`), e `staging/credits_inventory.json` usa as chaves exatas esperadas por `SpeciesMedia.imageUrl(path)`.

## Requisitos

Python 3.10+ com:
- `requests>=2.31.0`
- `Pillow>=10.0.0`

```powershell
pip install -r scripts/cc0_pipeline/requirements.txt
```

## Comandos Operacionais

Execute todos os comandos a partir da raiz do repositório (`c:\work\biovision-app`).

### 1. Rodar a suíte de testes unitários (offline)

```powershell
python -m unittest discover -s scripts/cc0_pipeline/tests -v
```

### 2. Simulação sem gravação (`--dry-run`)

```powershell
python -m scripts.cc0_pipeline.fetch_cc0_media --scope species --species-limit 5 --dry-run
```

### 3. Executar lote piloto (10 espécies = até 20 fotos)

```powershell
python -m scripts.cc0_pipeline.fetch_cc0_media --scope species --species-limit 10 --resume
```

### 4. Compilar artefatos de staging (padrão `r2-staging`)

```powershell
python -m scripts.cc0_pipeline.compile_staging --url-mode r2-staging
```

Para gerar URLs diretas das fontes oficiais CC0 em vez de caminhos preparados para Cloudflare R2:

```powershell
python -m scripts.cc0_pipeline.compile_staging --url-mode direct-source
```

### 5. Rodar os próximos lotes incrementais até zerar as pendências

Repita o par de comandos abaixo ajustando `--species-limit` (ex.: 50 ou 100 espécies por execução). O checkpoint em `staging/checkpoint.jsonl` permite interromper com `Ctrl+C` e retomar sem perda de progresso:

```powershell
python -m scripts.cc0_pipeline.fetch_cc0_media --scope species --species-limit 50 --resume
python -m scripts.cc0_pipeline.compile_staging --url-mode r2-staging
```

### 6. Processar a fila separada de imagens taxonômicas compartilhadas (15 itens)

```powershell
python -m scripts.cc0_pipeline.fetch_cc0_media --scope taxonomic --resume
python -m scripts.cc0_pipeline.compile_staging --url-mode r2-staging
```

### 7. Reprocessar itens em `manual_review_needed`

```powershell
# Nova tentativa estrita CC0/PD:
python -m scripts.cc0_pipeline.fetch_cc0_media --scope species --retry-manual-review --resume

# Opcional (somente se aprovado pela equipe): fallback para CC-BY com atribuição completa:
python -m scripts.cc0_pipeline.fetch_cc0_media --scope species --retry-manual-review --allow-cc-by --resume
```

## Artefatos Gerados em `scripts/cc0_pipeline/staging/`

| Arquivo | Descrição |
| --- | --- |
| `media/` (ignorado no Git) | Imagens baixadas e validadas (`species/` e `taxonomic/`). |
| `checkpoint.jsonl` | Log incremental append-only de cada slot processado. |
| `manifest.json` | Snapshot consolidado com metadados completos de auditoria. |
| `credits_inventory.json` | Mapa URL → créditos compatível com `creditos-runtime.json` + bloco `audit`. |
| `biovision_species.staging.db` | Clone Room/SQLite atualizado e validado (`ROOM_IDENTITY_HASH` preservado). |
| `species_catalog.staging.json.gz` | Snapshot portátil gzipado das 876 espécies para QA/diff. |
| `inventario.staging.csv` | Espelho atualizado no formato de `politicas/app/Fotos/inventario.csv`. |
| `r2_upload_manifest.json` | Lista de arquivos locais + chaves R2 + SHA-256 para upload ao bucket. |
| `staging_report.json` | Relatório consolidado de cobertura, validações e pendências de revisão manual. |
