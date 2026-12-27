# Armazenamento Centralizado (`biovision/`), Criptografia Local e Backup Offline

Este documento descreve a arquitetura de persistência local do aplicativo Android **BioVision** (`mobile/android/`), projetada para operação 100% offline, alinhamento de páginas de **16 KB**, compatibilidade com `minSdk 24`–`targetSdk 36` e licença `GPL-3.0-only` (zero novas dependências externas ou binários nativos `.so`).

---

## 1. Hierarquia de Diretórios (`biovision/`)

Todos os arquivos gerenciados pelo aplicativo sob o armazenamento privado interno (`context.filesDir`) seguem a estrutura centralizada definida em `StorageLayout`:

```text
<context.filesDir>/biovision/
├── files/                           # Mídias salvas pelo usuário
│   ├── photo_records/yyyy/MM/       # .jpg/.png + sidecar criptografado .meta.enc
│   ├── video_records/yyyy/MM/       # .mp4 + _thumb.jpg + sidecar criptografado .meta.enc
│   └── audio_records/yyyy/MM/       # .wav + sidecar criptografado .meta.enc
├── models/                          # Modelos de IA baixados sob demanda
│   ├── biovision_species.onnx       # Classificador de espécies em imagem
│   └── yolo11x.onnx                 # Detector de fauna em vídeo
└── catalogo/                        # Dados estruturados, configurações e backups
    ├── user_settings.enc            # Nome, idioma, termos, tutorial AIR, flags (AES-256-GCM)
    ├── user_species_discoveries.enc # Espécies descobertas, fontes e locais (AES-256-GCM)
    ├── recognition_history.enc      # Histórico recente de reconhecimentos (AES-256-GCM)
    ├── notifications.enc            # Histórico de notificações e resultados AIR (AES-256-GCM)
    ├── notification_jobs/<uuid>/    # Arquivos temporários de tarefas do WorkManager
    ├── storage_state.json           # Metadado técnico não-sensível de versão/migração
    └── backups/                     # Área de staging/rollback para pacotes .bvbackup
```

- **Catálogo enciclopédico (`biovision_species.db`)**: permanece gerenciado pelo Room em modo somente leitura a partir de `assets/databases/biovision_species.db` (não armazena dados pessoais).
- **Modelos embutidos (`assets/models/`)**: BirdNET (`acoustic_model_v2.4_fp32.tflite`) e BioVision AIR (`yolo11n.onnx`) permanecem nos `assets` sem compressão para evitar duplicação em disco.
- **Caches efêmeros**: capturas temporárias e arquivos intermediários de importação continuam em `context.cacheDir`.

---

## 2. Migração Automática Segura e Idempotente (`StorageMigrator`)

Executada automaticamente via `BioVisionStorage.ensureInitialized(context)` em `BioVisionApplication.onCreate()` e sob lock sincronizado em acessos lazy:

1. **`PREPARE_DIRS`**: garante toda a árvore `biovision/{files,models,catalogo,catalogo/backups,catalogo/notification_jobs}`.
2. **`MIGRATE_MODELS`**: migra modelos completos de `files/models/` para `biovision/models/` (ignorando `*.downloading`).
3. **`MIGRATE_MEDIA`**: consolida `photo_records`, `video_records` e `audio_records` de `files/accounts/*` e da raiz legada em `biovision/files/`, convertendo sidecars `.json` em `.meta.enc` criptografados.
4. **`MIGRATE_CATALOG`**: mescla `user_species_discoveries.json`, `recognition_history.json`, `notifications.json` e `notification_jobs/`, **reescrevendo caminhos absolutos** de `mediaPath` e `StoredAirResult` para a nova árvore antes de gravar os arquivos `.enc`.
5. **`MIGRATE_SETTINGS`**: importa `SharedPreferences` legados (`biovision_local_user`, `notification_permission`, `biovision_session`) para `biovision/catalogo/user_settings.enc`.
6. **`CLEANUP_LEGACY`**: executado somente após todas as fases anteriores serem verificadas e registradas em `storage_state.json`; remove diretórios/JSONs legados e limpa os `SharedPreferences` em texto plano.

Se o processo for interrompido no meio da migração, as origens permanecem preservadas e a próxima execução retoma de forma idempotente sem perda de dados.

---

## 3. Criptografia em Repouso (`data/local/security/`)

- **Chave Mestra**: chave AES-256 gerada no `AndroidKeyStore` (`biovision_local_master_key_v1`, `BLOCK_MODE_GCM`, `ENCRYPTION_PADDING_NONE`, IV aleatório obrigatório por operação).
- **Envelope `BVE1` (`AesGcmEnvelope`)**:
  - `[4B "BVE1"][1B version=1][1B ivLen=12][12B IV][ciphertext + 16B tag GCM]`.
  - Cada arquivo vincula seu identificador lógico como **AAD** (ex.: `catalogo/user_settings`, `files/photo_records/<id>`), bloqueando ataques de substituição entre arquivos.
- **Escrita Atômica (`EncryptedFileStore`)**: criptografa em memória, grava em arquivo temporário irmão, executa `fd.sync()` e substitui atomicamente o destino.
- **Testabilidade JVM**: interface `LocalCrypto` com `AndroidKeyStoreCrypto` em produção e `SoftwareAesGcmCrypto` nos testes JVM (exercitando exatamente o mesmo código `AesGcmEnvelope`).

---

## 4. Exportação e Importação Offline (`.bvbackup`)

Acessível em **Configurações → Armazenamento** via Storage Access Framework (SAF) com staging em `biovision/catalogo/backups/`.

### Estrutura do Pacote `.bvbackup` (ZIP)
```text
biovision-catalogo-YYYYMMDD-HHmm.bvbackup
├── manifest.json          # Versão de formato/schema, contagens, KDF e SHA-256 de cada entrada
├── catalog.json | .enc    # Configurações, descobertas, histórico e índice de mídias
└── media/...(.enc)        # Opcional: fotos, vídeos, miniaturas e áudios
```

- **Proteção opcional por senha**:
  - KDF **PBKDF2-HMAC-SHA256** (210.000 iterações, salt aleatório de 16 bytes, chave de 256 bits) com fallback puro RFC 2898 sobre `Mac("HmacSHA256")` para API 24–25 (`Pbkdf2Sha256`).
  - `catalog.enc` cifrado com `BVE1` (AES-256-GCM) e mídias cifradas em streaming por blocos de 64 KB (`ChunkedAesGcmStream` / `BVC1`, memória constante O(64 KB), autenticando índice do bloco e marcador de fim de fluxo).
- **Validação na importação**:
  - Proteção contra **Zip Slip** (bloqueia `..`, barras invertidas e caminhos absolutos) e **Zip Bomb** (limites de tamanho por entrada).
  - Validação de `format`, `formatVersion`, `schemaVersion` e verificação integral de **SHA-256** de todas as entradas antes da descriptografia.
- **Restauração Transacional (`CatalogBackupManager`)**:
  - Cria snapshot de rollback dos arquivos `.enc` atuais (e de `biovision/files/` em substituição com mídia) antes do commit; qualquer erro restaura integralmente o estado anterior.
  - **Mesclar (`MERGE`)**: une descobertas (menor data, união de fontes e locais), une histórico, preserva configurações atuais preenchidas e adiciona apenas mídias inexistentes.
  - **Substituir (`REPLACE`)**: substitui registros, configurações (preservando aceite de termos vigente) e, quando o pacote inclui mídias, substitui `biovision/files/`.
