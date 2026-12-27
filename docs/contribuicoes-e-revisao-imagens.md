# Contribuições e Revisão de Imagens do BioVision

Este documento descreve a infraestrutura, os controles de segurança e privacidade, o passo a passo de implantação e o fluxo operacional das funcionalidades **Adicionar Imagem** e **Reportar Imagem** do BioVision.

---

## 1. Arquitetura e Princípios

A infraestrutura é composta por três camadas independentes:

1. **Backend HTTP em Cloudflare Workers + R2** (`cloudflare/contributions-worker/src/index.mjs`):
   - ESM puro, sem dependências npm externas.
   - Recebe contribuições (`POST /v1/contributions`) e relatos (`POST /v1/reports`) do aplicativo Android.
   - Separa estritamente os dados no bucket R2 em quatro prefixos:
     - `pending/media/`, `pending/contributions/`, `pending/reports/`: fila privada de triagem (nunca servida publicamente).
     - `reviewed/contributions/`, `reviewed/reports/`: histórico auditável de decisões administrativas.
     - `approved/media/` e `approved/manifest.json`: **única área pública**, gerada exclusivamente por aprovação manual autenticada.
     - `ratelimit/`: contadores transitórios por janela de 1 hora para proteção contra abuso.
2. **CLI Administrativa de Revisão** (`scripts/contributions_admin/review_cli.py`):
   - Permite à equipe de curadoria listar pendências, baixar o binário para inspeção com checagem de integridade SHA-256, aprovar/rejeitar contribuições e resolver/rejeitar relatos.
   - Lê `BIOVISION_CONTRIBUTIONS_API_URL` e `BIOVISION_ADMIN_TOKEN` exclusivamente de variáveis de ambiente.
3. **Sincronização do Inventário de Créditos** (`scripts/contributions_admin/sync_approved_inventory.py`):
   - Lê `approved-manifest.json` (arquivo local ou URL HTTPS) e atualiza `politicas/app/Fotos/inventario.csv` e `politicas/app/Fotos/creditos-runtime.json`, preservando 100% dos registros existentes.

### Garantias de Licenciamento e Curadoria

- **Nenhuma imagem enviada por usuários é publicada automaticamente.** Toda contribuição entra como `pending_review` e permanece invisível em `/v1/approved-manifest.json` e `/v1/approved-media/:key` até aprovação administrativa explícita.
- **Nunca se presume `CC0`.** O backend rejeita com HTTP `400` qualquer contribuição sem `licenseId` válido (`CC-BY-4.0`, `CC-BY-SA-4.0`, `CC0-1.0` ou `BIOVISION-PERMISSION`) ou sem declaração de autoria aceita (`authorDeclarationAccepted === true` e `declarationText` preenchido).
- O script de sincronização também valida estritamente `licenseId` e recusa itens sem licença válida, preservando integralmente a licença escolhida pelo autor.

---

## 2. Proteção contra Abuso e Minimização de Dados

### Proteção contra Abuso
- **Limite de taxa (rate-limiting)**: configurável via `RATE_LIMIT_MAX_PER_HOUR` (padrão: `15` envios/relatos por hora por origem). Ao exceder o limite, o Worker retorna `429 Too Many Requests` com cabeçalho `Retry-After`.
- **Validação binária real (magic bytes)**: o Worker não confia apenas em extensão ou `Content-Type`; inspeciona os bytes iniciais do arquivo e aceita somente `JPEG` (`FF D8 FF`), `PNG` (`89 50 4E 47 0D 0A 1A 0A`) e `WEBP` (`RIFF....WEBP`). Arquivos inválidos retornam `415`.
- **Limite de tamanho**: máximo de `10 MiB` (`10_485_760` bytes) para imagens e `64 KiB` para payloads JSON; excessos retornam `413`.
- **Sanitização e bloqueio de URLs inseguras**: `authorSource` rejeita `http://` (aceitando `https://` ou texto/handle simples); `licenseUrl` e `imageUrl` exigem `https://`.
- **Proteção contra path traversal**: `/v1/approved-media/:key` aceita somente chaves no padrão `^[a-z0-9][a-z0-9._-]{0,180}\.(jpg|png|webp)$`, bloqueando `..`, `/`, `\` e caracteres codificados (`%`).
- **Autenticação administrativa robusta**: rotas `/v1/admin/*` exigem `Authorization: Bearer <ADMIN_TOKEN>` comparado em tempo constante (via SHA-256 + XOR de tamanho fixo). Se `ADMIN_TOKEN` não estiver configurado no ambiente do Worker, a rota responde `503` sem expor detalhes internos; token ausente ou incorreto responde `401`.
- **Cabeçalhos de segurança**: todas as respostas incluem `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY` e `Referrer-Policy: no-referrer`; rotas privadas/admin e de status incluem `Cache-Control: no-store`.

### Minimização de Dados
- **IP em texto plano nunca é gravado.** O rate-limiting usa apenas os 16 primeiros caracteres hexadecimais de `SHA-256(RATE_LIMIT_SALT + ":" + ip)`.
- **Exclusão imediata na rejeição:** ao rejeitar uma contribuição (`POST /v1/admin/contributions/:id/reject`), o arquivo binário em `pending/media/` é removido permanentemente do bucket R2.
- **Consulta de status enxuta:** `GET /v1/submissions/:id/status` retorna apenas `id`, `kind`, `status`, `updatedAt` e `reviewNote`, sem expor metadados privados ou identificadores internos de revisores.

---

## 3. Resumo do Contrato da API HTTP (`v1`)

| Método e Rota | Acesso | Descrição |
| --- | --- | --- |
| `GET /v1/health` | Público | Retorna `{ "status": "ok", "service": "biovision-contributions", "version": 1 }`. |
| `POST /v1/contributions` | Público (rate-limited) | `multipart/form-data` com partes `metadata` (JSON) e `image` (binário). Retorna `201` com `submissionId`, `status: "pending_review"`, `receivedAt` e `imageSha256`. |
| `POST /v1/reports` | Público (rate-limited) | `application/json` com dados do relato de imagem. Retorna `201` com `reportId` e `status: "pending_review"`. |
| `GET /v1/submissions/:id/status` | Público | Consulta o status de `contrib_*` ou `report_*` (`pending_review`, `approved`, `rejected`, `resolved`). |
| `GET /v1/approved-manifest.json` | Público | Manifesto JSON com apenas as contribuições aprovadas pela curadoria. |
| `GET /v1/approved-media/:key` | Público | Serve exclusivamente mídia de `approved/media/<key>`. Nunca serve `pending/`. |
| `GET /v1/admin/contributions?status=...` | Admin Bearer | Lista contribuições por status (`pending_review`, `approved`, `rejected`). |
| `GET /v1/admin/contributions/:id/media` | Admin Bearer | Baixa o binário da contribuição para conferência (com cabeçalho `X-BioVision-SHA256`). |
| `POST /v1/admin/contributions/:id/approve` | Admin Bearer | Move mídia para `approved/media/<species_slug>_<slot>_<id>.<ext>`, grava `reviewed/contributions/<id>.json` e reconstrói `approved/manifest.json`. |
| `POST /v1/admin/contributions/:id/reject` | Admin Bearer | Remove binário de `pending/media/` e grava decisão em `reviewed/contributions/<id>.json`. |
| `GET /v1/admin/reports?status=...` | Admin Bearer | Lista relatos por status (`pending_review`, `resolved`, `rejected`). |
| `POST /v1/admin/reports/:id/resolve` | Admin Bearer | Marca relato como `resolved`. |
| `POST /v1/admin/reports/:id/reject` | Admin Bearer | Marca relato como `rejected`. |

---

## 4. Deploy do Cloudflare Worker + R2 + `ADMIN_TOKEN`

### Pré-requisitos
- Conta Cloudflare com **Workers** e **R2** habilitados.
- Node.js `>= 20` e Wrangler CLI (`npx wrangler --version`).

### Passo a passo

1. Acesse o diretório do Worker e crie seu arquivo local `wrangler.toml` a partir do modelo:
   ```powershell
   cd cloudflare/contributions-worker
   Copy-Item wrangler.toml.example wrangler.toml
   ```
   > **Importante:** nunca escreva tokens ou segredos dentro de `wrangler.toml`.

2. Autentique o Wrangler na sua conta Cloudflare:
   ```powershell
   npx wrangler login
   ```

3. Crie os buckets R2 (produção e preview):
   ```powershell
   npx wrangler r2 bucket create biovision-contributions
   npx wrangler r2 bucket create biovision-contributions-preview
   ```

4. Gere segredos aleatórios fortes localmente (exemplo com Node.js) e registre-os como **Secrets** do Worker:
   ```powershell
   # Gera dois segredos hex de 48 bytes (copie o valor e cole quando o Wrangler solicitar)
   node -e "console.log(require('crypto').randomBytes(48).toString('hex'))"
   npx wrangler secret put ADMIN_TOKEN

   node -e "console.log(require('crypto').randomBytes(32).toString('hex'))"
   npx wrangler secret put RATE_LIMIT_SALT
   ```

5. *(Opcional)* Se você configurar um domínio próprio para servir a mídia aprovada, preencha `PUBLIC_MEDIA_BASE_URL` em `wrangler.toml` (por exemplo: `https://<seu-dominio-real>/v1/approved-media`). Se deixado vazio, o Worker usará automaticamente `<origin>/v1/approved-media/<arquivo>`.

6. Publique o Worker:
   ```powershell
   npx wrangler deploy
   ```

7. Valide a publicação (substitua `<URL_DO_WORKER>` pela URL real exibida pelo Wrangler):
   ```powershell
   Invoke-RestMethod "https://<URL_DO_WORKER>/v1/health"
   Invoke-RestMethod "https://<URL_DO_WORKER>/v1/approved-manifest.json"
   ```

8. *(Recomendado)* No painel da Cloudflare → **R2** → bucket `biovision-contributions` → **Settings → Object lifecycle rules**, adicione uma regra para expirar automaticamente objetos com prefixo `ratelimit/` após `1` ou `2` dias, evitando acúmulo de contadores antigos.

---

## 5. Como Compilar o App Android com `BIOVISION_CONTRIBUTIONS_API_URL`

Para que o aplicativo Android envie contribuições e relatos ao Worker implantado, forneça a URL HTTPS real por meio da variável de ambiente `BIOVISION_CONTRIBUTIONS_API_URL` antes de executar o Gradle:

### Windows (PowerShell)
```powershell
$env:BIOVISION_CONTRIBUTIONS_API_URL = "https://<URL_DO_WORKER_IMPLANTADO>"
cd mobile/android
.\gradlew.bat :app:assembleRelease
```

### Linux / macOS (bash/zsh)
```bash
export BIOVISION_CONTRIBUTIONS_API_URL="https://<URL_DO_WORKER_IMPLANTADO>"
cd mobile/android
./gradlew :app:assembleRelease
```

> Não inclua barra final desnecessária e nunca utilize `http://` em builds de produção.

---

## 6. Como Revisar, Aprovar e Rejeitar Contribuições e Relatos

A CLI `scripts/contributions_admin/review_cli.py` exige Python 3.10+ com `requests` instalado e lê a configuração exclusivamente das variáveis de ambiente abaixo:

```powershell
$env:BIOVISION_CONTRIBUTIONS_API_URL = "https://<URL_DO_WORKER_IMPLANTADO>"
$env:BIOVISION_ADMIN_TOKEN = "<SEU_ADMIN_TOKEN>"
```

### Fluxo de revisão de contribuições

1. **Listar contribuições pendentes:**
   ```powershell
   python scripts/contributions_admin/review_cli.py list-contributions --status pending_review
   ```

2. **Baixar a imagem pendente para inspeção visual** (verifica automaticamente o hash `SHA-256` contra o cabeçalho `X-BioVision-SHA256`):
   ```powershell
   python scripts/contributions_admin/review_cli.py download-media contrib_<uuid> --output tmp/revisao/contrib_<uuid>.jpg
   ```

3. **Conferir antes da decisão:**
   - Identidade taxonômica da espécie (`speciesScientificName`) e adequação ao slot (`imagem`, `im_morfologia`, `im_habitat`, `im_conservacao`).
   - Qualidade técnica, ausência de marcas d'água incompatíveis e coerência entre autor, fonte e licença escolhida.
   - Ausência de conteúdo sensível ou impróprio.

4. **Aprovar contribuição** (move a imagem para `approved/media/` e atualiza `approved/manifest.json`):
   ```powershell
   python scripts/contributions_admin/review_cli.py approve-contribution contrib_<uuid> `
     --reviewed-by "Nome do Curador" `
     --note "Espécie, autoria e licença verificadas."
   ```

5. **Ou rejeitar contribuição** (apaga imediatamente o binário de `pending/media/`):
   ```powershell
   python scripts/contributions_admin/review_cli.py reject-contribution contrib_<uuid> `
     --reviewed-by "Nome do Curador" `
     --note "Espécie não corresponde à imagem enviada."
   ```

### Fluxo de revisão de relatos de imagem

1. **Listar relatos pendentes:**
   ```powershell
   python scripts/contributions_admin/review_cli.py list-reports --status pending_review
   ```

2. **Resolver relato após corrigir crédito/imagem ou atender pedido de remoção:**
   ```powershell
   python scripts/contributions_admin/review_cli.py resolve-report report_<uuid> `
     --reviewed-by "Nome do Curador" `
     --note "Crédito corrigido no inventário e imagem atualizada."
   ```

3. **Ou rejeitar relato improcedente:**
   ```powershell
   python scripts/contributions_admin/review_cli.py reject-report report_<uuid> `
     --reviewed-by "Nome do Curador" `
     --note "Licença e autoria conferidas na fonte original."
   ```

> Adicione `--json` antes do subcomando (ex.: `review_cli.py --json list-contributions`) quando precisar consumir a saída em scripts.

---

## 7. Sincronização das Contribuições Aprovadas no Inventário de Créditos

Após aprovar uma ou mais contribuições, use `scripts/contributions_admin/sync_approved_inventory.py` para integrá-las ao formato oficial de `politicas/app/Fotos/inventario.csv` e `politicas/app/Fotos/creditos-runtime.json`.

### 1. Teste primeiro em staging seguro (`--output-dir`)

```powershell
python scripts/contributions_admin/sync_approved_inventory.py `
  --manifest "https://<URL_DO_WORKER_IMPLANTADO>/v1/approved-manifest.json" `
  --output-dir tmp/staging-creditos
```

Também é possível informar um arquivo local (`--manifest caminho/para/approved-manifest.json`).

Inspecione os arquivos gerados em `tmp/staging-creditos/inventario.csv` e `tmp/staging-creditos/creditos-runtime.json`:
- 100% dos registros existentes são preservados.
- Cada item aprovado recebe:
  - `status=direitos_verificados`
  - `file_author_confirmed=true` e `file_identity_confirmed=true` (`identityConfirmed: true` no JSON)
  - A **licença exata escolhida pelo autor** (`CC-BY-4.0`, `CC-BY-SA-4.0`, `CC0-1.0` ou `BIOVISION-PERMISSION`)
  - `author` / `author_from_source_page`, `source` / `source_url_candidate`, `file_sha256`
  - `permission_evidence` referenciando a declaração do autor e a aprovação administrativa (`declaracao_autor+aprovacao_admin:<submissionId>@<approvedAt>`).

### 2. Aplicar nos arquivos oficiais (`--in-place`)

Somente após conferir o staging, aplique explicitamente em produção local e revise o `git diff`:

```powershell
python scripts/contributions_admin/sync_approved_inventory.py `
  --manifest "https://<URL_DO_WORKER_IMPLANTADO>/v1/approved-manifest.json" `
  --in-place
```

A sincronização é idempotente: executar novamente com o mesmo manifesto atualiza entradas existentes pela `public_url` sem duplicar linhas.

---

## 8. Testes Automatizados

### Cloudflare Worker (Node.js)
```powershell
cd cloudflare/contributions-worker
node --test
```

### CLIs Administrativas (Python, offline)
```powershell
python -m unittest discover -s scripts/contributions_admin/tests -v
```

---

## 9. O Que Ainda Falta Configurar / Implantar Externamente

O código, os testes e o modelo de configuração estão prontos no repositório, mas os passos abaixo dependem da infraestrutura externa da equipe e **não** foram executados automaticamente:

1. **Provisionamento na Cloudflare**: criar os buckets R2 reais (`biovision-contributions` e `biovision-contributions-preview`) na conta institucional/da equipe.
2. **Criação do `wrangler.toml` local / CI**: copiar `cloudflare/contributions-worker/wrangler.toml.example` para `wrangler.toml` com os nomes reais dos buckets (e, se aplicável, `PUBLIC_MEDIA_BASE_URL`).
3. **Configuração dos segredos no Worker**: definir `ADMIN_TOKEN` e `RATE_LIMIT_SALT` via `wrangler secret put` (e armazenar o `ADMIN_TOKEN` em cofre seguro da equipe de curadoria, nunca no Git).
4. **Deploy efetivo (`wrangler deploy`)** e eventual associação de domínio próprio HTTPS.
5. **Regra de ciclo de vida no R2**: configurar expiração automática (1–2 dias) para o prefixo `ratelimit/`.
6. **Configuração do build/release do Android**: informar a URL real implantada na variável `BIOVISION_CONTRIBUTIONS_API_URL` durante a compilação do APK/AAB.
7. **Fluxo periódico de curadoria**: definir responsáveis pela revisão da fila (`review_cli.py`) e pela sincronização periódica do inventário de créditos (`sync_approved_inventory.py`) + publicação de atualizações no catálogo/app.
