# Politicas do Projeto BioVision

Fonte atual da documentacao de uso, privacidade, autoria e publicacao. Revisao: 3 de outubro de 2026.

A **Equipe BioVision** tem como objetivo contribuir para a ciencia e a educacao. A finalidade nao comercial nao substitui licencas, autorizacoes ou regras de privacidade. A equipe escolheu **GPL-3.0-only para seu codigo-fonte e contribuicoes originais**, sem relicenciar imagens, modelos de IA ou bibliotecas de terceiros. O texto integral esta em [LICENSE](../LICENSE) e as orientacoes de contribuicao estao no [README da raiz](../README.md).

## Organizacao

```text
politicas/
  README.md                          Este indice e as decisoes comuns
  historico-local.zip                Documentos anteriores; nao publicar
  app/
    POLITICA.md                      Documento unico: termos, privacidade e diretrizes
    Fotos/                           Inventario, creditos e provas por imagem
    Tecnologias Externas/
      tecnologias.json               Modelos, bibliotecas, servicos e condicoes
      dependencias_android.csv       Declaracoes da compilacao auditada
      runtime-componentes.json       Dependencias de producao resolvidas pelo Gradle
      runtime-licencas.json           Licencas declaradas nos POMs; nao certificacao
      licencas/                      Textos originais de terceiros
      Ferramentas/                   Inventario, verificacao e migracao
    Publicacao/                      Pendencias GitHub/Play Store e evidencias
  Site/
    POLITICA.md                      Escopo e pendencias proprias do site
    Fotos/                           Inventario do catalogo web
    Tecnologias Externas/            Dependencias Python e evidencias do site
```

Nao existe mais uma colecao de pareceres antigos ativos. As versoes antigas, seus inventarios e ferramentas foram preservados num unico arquivo historico local. Ele pode conter conclusoes ultrapassadas: **nao e uma politica vigente nem deve ser enviado ao GitHub ou Play Store**.

## Fonte unica do aplicativo

Edite [app/POLITICA.md](app/POLITICA.md). Os blocos marcados `public:pt`, `public:en` e `public:es` sao os textos que entram no APK e cobrem seis eixos publicos: Politica de Privacidade, Termos de Uso, Politica de Imagens/Licencas/Creditos (diferenciando fotos proprias, CC0, Dominio Publico e CC BY), Politica de Remocao de Conteudo (Notice & Takedown via `biovision.iffar@gmail.com`), Limitacoes da Identificacao por IA (imagem, video, audio e BioVision AIR) e Lista de Servicos Externos/Infraestrutura (Cloudflare R2/Workers, localizacao/Geocoder e fontes referenciais). Os anexos internos sao documentacao da equipe e nao aparecem ao usuario. Mantenha os tres idiomas equivalentes.

O Gradle gera os arquivos `legal/terms_*.md` durante a compilacao. Nao edite arquivos gerados. O app preserva o leitor Material Design 3 e solicita novo aceite quando o documento muda. Sem backend ou atualizacao remota dos termos, a mudanca chega ao usuario com uma atualizacao do app.

Para atualizar o inventario de tecnologias, execute a tarefa Gradle `:app:exportPolicyRuntimeDependencies` e depois [auditar_publicacao.py](app/Tecnologias%20Externas/Ferramentas/auditar_publicacao.py) (`--fetch-licenses`), informando `--build-dir` se usar outro diretorio de build. Compile novamente para incluir os avisos coletados no APK. A ferramenta resolve `releaseRuntimeClasspath`, evita confundir fontes/javadoc com avisos do binario, e registra verificacoes limitadas do APK debug; nao substitui revisao juridica nem testes do AAB release.

Depois de editar o inventario de fotos ou o texto publico, rode [exportar_documentos.py](app/Tecnologias%20Externas/Ferramentas/exportar_documentos.py). Ele usa `markdown-it-py` somente como ferramenta de documentacao no computador, nao dentro do APK, para gerar as paginas HTML publicas ([pt.html](app/Publicacao/politica-publica/pt.html), [en.html](app/Publicacao/politica-publica/en.html), [es.html](app/Publicacao/politica-publica/es.html)) e [Fotos/creditos-runtime.json](app/Fotos/creditos-runtime.json). Caso esteja atualizando apenas o texto da politica publica, preserve `Fotos/creditos-runtime.json` sem alteracoes indevidas se o inventario nao mudou. O app consulta esse inventario nas imagens; referencias candidatas continuam marcadas como nao verificadas. As paginas ainda precisam de hospedagem e contato confirmado; consulte tambem [Site/POLITICA.md](Site/POLITICA.md) e [app/Publicacao/prontidao.json](app/Publicacao/prontidao.json).

## Decisoes comuns

- Responsavel apresentado: **Equipe BioVision**. Vinculacao educacional informada: IFFar, Campus Frederico Westphalen; nao pressupomos cessao de direitos a instituicao.
- Contato provisoriamente mantido: `biovision.iffar@gmail.com`. A equipe pediu para poder troca-lo depois; confirmar o canal antes da publicacao. Nao tratamos esse endereco como comprovadamente ativo.
- Codigo proprio e contribuicoes originais da equipe: **GPL-3.0-only**, escolhida em 2026-10-03, no limite dos direitos da equipe. O codigo e fornecido sem garantia conforme a GPL. Nao se afirma que todo APK/site, todos os pesos ou o catalogo sejam exclusivamente GPL.
- Contribuicao: fork e pull request para o repositorio oficial sao o fluxo recomendado. Copias, forks e usos comerciais do codigo GPL nao sao proibidos; distribuir exige cumprir a GPL e as condicoes aplicaveis dos componentes. Autores conservam seus direitos.
- Modelos BioVision: GPL-3.0-only declarada pela equipe para suas contribuicoes originais; verificar proveniencia dos pesos, pretreino e dados antes de redistribuir. BirdNET, YOLO e outros modelos nao recebem essa licenca por esta decisao.
- Combinacao GPL/AGPL: conferir secao 13 das duas licencas e escopo real da integracao. A GPL propria nao elimina obrigacoes AGPL do YOLO nem restricoes NC dos pesos BirdNET. Compatibilidade/distribuicao continuam pendentes.
- Modelos, bibliotecas, fotos, textos e logos: manter as condicoes dos respectivos titulares. Uma licenca de software nao libera uma fotografia.
- Classificacao por arquivo: `pendente`, `fonte_localizada` ou `direitos_verificados`. Uma fonte ou autor identificado nao equivale a autorizacao comprovada.
- Publicacao: ainda possui bloqueios documentados em `app/Publicacao/prontidao.json`. Nao ha garantia de aprovacao de loja ou de conformidade juridica integral.

## Referencias principais

[BioTrove](https://huggingface.co/datasets/BGLab/BioTrove), [iNaturalist](https://help.inaturalist.org/en/support/solutions/articles/151000175695), [CC BY](https://creativecommons.org/licenses/by/4.0/), [BirdNET](https://github.com/birdnet-team/BirdNET-Analyzer#license), [Ultralytics](https://www.ultralytics.com/license), [Google Play](https://support.google.com/googleplay/android-developer/answer/10144311?hl=pt-BR), [licenciar um repositorio GitHub](https://docs.github.com/en/repositories/managing-your-repositorys-settings-and-features/customizing-your-repository/licensing-a-repository).
