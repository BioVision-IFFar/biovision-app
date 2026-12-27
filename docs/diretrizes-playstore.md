# Diretrizes de Conformidade e Publicação na Google Play Store
**Documento Oficial de Auditoria e Recomendações de Políticas**  
**Projeto:** BioVision Android (IFFar)  
**Papel do Auditor:** Analista Sênior de Políticas e Revisão da Google Play Store  
**Data da Avaliação:** 03 de outubro de 2026  
**Status Geral de Prontidão:** ⚠️ **Aprovável com Ajustes Críticos Obrigatórios**

---

## 1. Visão Geral Executiva (O Veredito da Loja)

Como analista de políticas da Google Play Store, analisei a totalidade do ecossistema do **BioVision Android**: código-fonte, manifesto, serviços em primeiro plano, banco de dados Room/SQLite, telas legais, modelos de IA embutidos, tratamento de dados locais e a documentação em `politicas/app/`.

### O que o app faz com excelência (Pontos Fortes):
1. **Arquitetura Offline-First:** O app não possui login remoto, não cria perfis públicos na nuvem e processa as inferências no próprio dispositivo. Isso elimina 90% das dores de cabeça regulatórias relacionadas a vazamento de credenciais e invasão de contas.
2. **Uso de Seletor de Arquivos (Photo Picker):** O app **não** solicita permissões abusivas de galeria como `READ_MEDIA_IMAGES` ou `READ_EXTERNAL_STORAGE`. Ele utiliza os seletores nativos do sistema Android, cumprindo com perfeição a restritiva política de permissões de mídia da Google.
3. **Alinhamento Técnico 2026:** O app já está configurado com `targetSdk = 36` e possui suporte nativo comprovado a páginas de memória de 16 KB (`PAGE_ALIGNMENT_16K`) para suas bibliotecas C++ (ONNX Runtime e TFLite).
4. **Transparência de IA:** O app deixa explícito nos Termos e na interface que as identificações são estimativas educacionais e não laudos biológicos infalíveis, atendendo às novas diretrizes de IA da Google Play.

### O que causará REPROVAÇÃO IMEDIATA se enviado hoje (Red Flags):
1. 🚨 **Falta de URL Pública da Política de Privacidade:** O HTML da política existe apenas localmente (`politicas/app/Publicacao/politica-publica/pt.html`), mas **não está hospedado em uma URL ativa e pública na internet**. Sem esse link no Google Play Console, o app é reprovado instantaneamente.
2. 🚨 **Declaração de Foreground Service (`FOREGROUND_SERVICE_DATA_SYNC`):** O Google Play restringe rigorosamente o tipo `dataSync`. A equipe precisa justificar ou migrar o download para `WorkManager` padrão, sob pena de bloqueio da submissão.
3. 🚨 **Risco de Direitos Autorais nas Fotos do Catálogo:** Existem mais de 1.700 imagens no catálogo local cuja origem documental individual ainda não foi comprovada. Na Play Store, qualquer denúncia de DMCA acarreta remoção sumária e *strike* na conta de desenvolvedor.

---

## 2. Matriz de Conformidade por Política da Google Play

| Política da Google Play | Status Atual | Nível de Risco | Ação Necessária |
| :--- | :---: | :---: | :--- |
| **Política de Privacidade (URL Pública)** | ❌ Não hospedada | 🔴 **Crítico** | Publicar `pt.html`, `en.html` e `es.html` no GitHub Pages ou Cloudflare Pages imediatamente. |
| **Contato do Desenvolvedor** | ⚠️ Provisório | 🟡 **Médio** | Confirmar e ativar a caixa postal `biovision.iffar@gmail.com` como canal público de suporte. |
| **Formulário de Segurança dos Dados** | 🟡 Rascunho | 🟡 **Médio** | Declarar ausência de coleta de dados pessoais, mas reportar tráfego para Cloudflare (CDN) e Google Play Services. |
| **Exclusão de Conta (Account Deletion)** | ✅ Conforme | 🟢 **Zero** | Marcar "Não" para criação de contas no Console. A opção "Limpar dados locais" cobre a LGPD. |
| **Serviços em Primeiro Plano (FGS)** | ⚠️ Declarado | 🔴 **Crítico** | Preencher formulário de justificativa com vídeo para `mediaProcessing` e revisar `dataSync`. |
| **Permissões de Localização** | ⚠️ Em uso | 🟡 **Médio** | Adicionar tela de Divulgação Destacada (*Prominent Disclosure*) antes de invocar a permissão do sistema. |
| **Permissões de Mídia/Galeria** | ✅ Conforme | 🟢 **Zero** | Uso exclusivo do Seletor do Sistema (SAF / Intent.ACTION_SEND). |
| **Propriedade Intelectual (DMCA)** | ⚠️ Vulnerável | 🔴 **Crítico** | Inserir mecanismo de denúncia amigável de direitos autorais no app para evitar strikes no Console. |
| **Diretrizes de Inteligência Artificial** | ✅ Conforme | 🟢 **Zero** | Avisos de isenção de precisão científica já integrados nas telas e termos. |
| **Target SDK e 16 KB** | ✅ Conforme | 🟢 **Zero** | `targetSdk = 36` e bibliotecas compiladas com alinhamento de 16 KB. |

---

## 3. Detalhamento dos Pontos de Ajuste Obrigatórios

### 3.1. Hospedagem da Política de Privacidade (Bloqueio Imediato)
* **Exigência da Loja:** A Google Play exige um link web permanente (HTTP/HTTPS), publicamente indexável, sem exigir login, que apresente a Política de Privacidade do aplicativo antes mesmo da primeira instalação.
* **O que fazer:**
  1. Pegar os arquivos gerados em `politicas/app/Publicacao/politica-publica/` (`pt.html`, `en.html`, `es.html`);
  2. Publicar em um domínio gratuito ou institucional, como:
     - `https://iffar-biovision.github.io/politica-privacidade/` (GitHub Pages) ou
     - `https://biovision.iffar.edu.br/politica` (Portal do Campus);
  3. Inserir esse link exato no campo **"Política de Privacidade"** da seção **Conteúdo do App** no Google Play Console.

### 3.2. Declaração de Foreground Services (FGS no Android 14/15/16)
O arquivo `AndroidManifest.xml` declara:
```xml
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_DATA_SYNC" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_MEDIA_PROCESSING" />
```
* **Diagnóstico da Google Play:**
  - `mediaProcessing`: **Perfeitamente justificável.** A Google aceita quando o app realiza processamento de vídeo ou áudio longo no dispositivo que o usuário iniciou e deseja acompanhar. O Play Console exigirá um link de vídeo (YouTube não listado) de 30 segundos mostrando o usuário gravando o vídeo, a notificação com progresso na barra de status e a entrega do resultado.
  - `dataSync`: **Risco de rejeição.** A Google Play costuma negar `dataSync` para downloads de modelos, alegando que o download pode ocorrer via `WorkManager` comum em segundo plano sem serviço em primeiro plano permanente.
* **Recomendação:**
  - No formulário do Console para `mediaProcessing`, detalhar: *"O BioVision executa análise local de visão computacional (inferência ONNX em dezenas de quadros de vídeo) que requer alta demanda computacional contínua para entregar o catálogo de fauna ao usuário"*.
  - Para downloads, se a Google questionar `dataSync`, garantir que o WorkManager funcione como tarefa regular em segundo plano caso o FGS não seja concedido.

### 3.3. Divulgação Destacada de Localização (*Prominent Disclosure*)
* **Exigência da Loja:** O Google Play rejeita aplicativos que pedem `ACCESS_FINE_LOCATION` ou `ACCESS_COARSE_LOCATION` sem antes exibir uma tela própria do app explicando:
  1. Quais dados são acessados;
  2. Como eles são usados;
  3. Que o dado não é compartilhado com terceiros para publicidade.
* **Recomendação de Interface:**
  Antes de disparar o pop-up nativo do Android pedindo permissão de localização, exibir um `AlertDialog` ou BottomSheet simples no Compose:
  > **Uso da Localização no BioVision**  
  > *"O BioVision utiliza sua localização geográfica apenas para registrar a cidade e o bioma onde o animal foi avistado nas suas descobertas locais. Seus dados de localização nunca são vendidos, rastreados em segundo plano ou compartilhados com terceiros."*  
  > `[Entendi e Continuar]`

### 3.4. Blindagem de Direitos Autorais (Imagens e Catálogo)
* **Diagnóstico de Risco:** O inventário registra 1.752 URLs de fotos e 876 espécies, com centenas de imagens sem comprovação formal de cessão.
* **Ação de Mitigação Obrigatória:**
  1. A Google remove aplicativos mediante notificações DMCA enviadas por titulares.
  2. Para evitar que o titular denuncie direto à Google, crie um **canal de resolução amigável** dentro do app:
     - Na tela de **Configurações $\rightarrow$ Licenças e Créditos**, adicione uma seção:
       > **Notificação de Direitos Autorais e Créditos**  
       > *"O BioVision é um projeto educacional e científico sem fins lucrativos. Caso você seja o titular dos direitos de alguma fotografia de referência exibida no catálogo e deseje a atualização dos créditos ou a remoção imediata da obra, envie uma mensagem para `biovision.iffar@gmail.com`. Atenderemos sua solicitação em até 48 horas."*
  3. Isso canaliza qualquer insatisfação de fotógrafos diretamente para a equipe, evitando denúncias formais na Play Store.

### 3.5. Preenchimento do Formulário "Segurança dos Dados" (Data Safety)
No Google Play Console, preencher com base no comportamento real do aplicativo:

* **O seu app coleta ou compartilha algum tipo de dado de usuário?**  
  $\rightarrow$ **Sim** *(Mesmo sendo local, bibliotecas fazem chamadas de rede externas para CDN e serviços Google)*.
* **Quais dados são tratados?**
  1. **Localização Aproximada / Precisa:**
     - Coletada? **Sim** (se o usuário conceder permissão).
     - Compartilhada? **Não**.
     - Processada de forma efêmera / no aparelho? **Sim**.
     - Obrigatória para o app funcionar? **Não** (opcional, o app funciona sem localização).
  2. **Fotos e Vídeos / Gravações de Áudio:**
     - Coletada fora do aparelho? **Não**. Tratada exclusivamente no dispositivo.
  3. **Identificadores do Dispositivo / Dados Técnicos (Endereço IP):**
     - Coletada pela rede? **Sim** (durante o download de modelos via Cloudflare e carregamento de imagens de referência).
     - Finalidade: Funcionamento do app e transferência de arquivos.
* **Criptografia em trânsito:** Marcar **Sim** (todas as conexões usam HTTPS/TLS).
* **Exclusão de dados:** Marcar que o usuário pode excluir todos os dados diretamente no app (botão *"Limpar dados locais"* nas Configurações).

---

## 4. Requisitos de Conta do Desenvolvedor (Regra dos 20/12 Testadores)

Um dos maiores motivos de atraso no lançamento de novos apps na Google Play é a exigência de testes:

1. **Conta de Desenvolvedor Pessoal (criada após nov/2023):**
   - É **obrigatório** rodar uma faixa de **Teste Fechado (Closed Testing)** com pelo menos **12 ou 20 participantes inscritos continuamente por 14 dias seguidos**.
   - Só depois de cumpridos os 14 dias de teste e preenchido o questionário de feedback é que o botão para solicitar acesso à Produção é liberado pela Google.
2. **Conta de Desenvolvedor de Organização (PJ / IFFar):**
   - Se a conta no Play Console estiver registrada em nome do Instituto Federal Farroupilha (Pessoa Jurídica com número D-U-N-S verificado), **a exigência dos 14 dias de teste não se aplica**, podendo publicar direto em Produção ou Teste Aberto.

> 💡 **Recomendação:** Verifique com a coordenação do IFFar se o app será publicado sob uma conta institucional da instituição ou sob conta pessoal de um integrante da equipe.

---

## 5. Checklist Final de Prontidão para Envio (Go / No-Go)

Antes de clicar em "Enviar para revisão" no Google Play Console, certifique-se de que cada item abaixo está marcado:

- [ ] **URL Pública no Ar:** A Política de Privacidade HTML está hospedada em link HTTPS público e inserida no Console.
- [ ] **E-mail de Suporte Ativo:** `biovision.iffar@gmail.com` está funcionando e sendo monitorado diariamente.
- [ ] **Formulário de Segurança dos Dados:** Preenchido conforme a seção 3.5 deste documento.
- [ ] **Declaração de Foreground Service:** Preenchida com justificativa de análise local de mídia e vídeo demonstrativo enviado.
- [ ] **Divulgação Destacada de Localização:** Implementada no app antes do diálogo do Android.
- [ ] **Canal de DMCA / Notificação no App:** Inserido na tela de Licenças e Créditos.
- [ ] **Pacote AAB Assinado:** Gerado via `bundleRelease` com chave de upload protegida (`keystore`) e Play App Signing ativo.
- [ ] **Classificação de Conteúdo (IARC):** Questionário respondido no Console (Classificação indicativa Livre / Educacional).
- [ ] **Capturas de Tela Reais:** Pelo menos 4 capturas de tela em alta resolução de aparelhos modernos (sem molduras falsas com marcas de terceiros).
- [ ] **Sem Promessas Falsas na Descrição:** A descrição na loja não utiliza termos como "Identificação 100% perfeita" ou "Certificação científica oficial".
