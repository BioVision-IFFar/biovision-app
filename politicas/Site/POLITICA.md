# Politica consolidada do Site BioVision

Responsavel apresentado: **Equipe BioVision**, com finalidade de contribuicao cientifica e educacional. Contato provisoriamente indicado: `biovision.iffar@gmail.com`; confirmar/substituir antes de publicacao. Em 2026-10-03, a equipe escolheu **GPL-3.0-only para seu codigo e contribuicoes originais**, no limite dos seus direitos. Essa decisao nao relicencia materiais de terceiros nem muda automaticamente o repositorio remoto do site.

Estado: documentacao de escopo e regularizacao, nao politica de um servidor cuja implantacao foi certificada. O foco desta etapa e o app. Nao foram alterados o portal ou o servidor remoto.

## Escopo verificado

Repositorio: [PedroToazza/biovision-iffar](https://github.com/PedroToazza/biovision-iffar), commit `0779534361c203801983533b62dc1d9a63be5c80`, conferido em 2026-10-02. Contem Flask, frontend web, catalogo MySQL, pesos BirdNET/YOLO/classificador e BioVision AIR. Nao e o codigo Android nem a antiga API PHP de contas.

## Dados e privacidade

O codigo recebe fotos, videos e audios enviados pelo visitante para processamento no servidor. Arquivos temporarios sao removidos ao terminar tarefas no fluxo normal. Resultados de tarefas ficam em memoria, e a limpeza de expirados ocorre em chamadas de criacao/consulta; nao prometer remocao exata em uma hora sem corrigir e verificar a operacao. Falhas abruptas podem interromper a limpeza de temporarios.

O frontend usa recursos externos, incluindo Google Fonts e imagens hospedadas externamente. A contagem pode permanecer no navegador. Logs, backups, acesso administrativo e prazos da hospedagem real ainda precisam ser confirmados. AIR pode detectar pessoas; isso requer transparencia e cuidados com imagens de terceiros.

Nao foram encontradas paginas/rotas de termos/privacidade correspondentes no codigo publicado. A politica Android nao se aplica automaticamente: ela descreve inferencia local, enquanto este portal recebe uploads. Criar politica web especifica depois de confirmar hospedagem, dados, finalidades, bases aplicaveis, prazos, provedores, seguranca, exercicio de direitos e contato. Nao declarar que o site nao recebe midias.

## Fotos, textos e modelos

O catalogo web e igual ao Android auditado: 876 especies e 1.752 URLs de imagens distintas, com lacunas de autoria/licenca. A politica de admissao de material esta em `../app/POLITICA.md`, anexo B. `Fotos/` preserva o inventario web. Isso nao comprova autorizacao nem a origem BioTrove de todos os arquivos.

BirdNET conserva CC BY-NC-SA para os pesos e MIT para codigo do Analyzer. Ultralytics conserva as condicoes AGPL/alternativa, inclusive no pacote headless. Classificador proprio precisa de documentacao do treinamento. O detector de bovinos AIR tem fonte e aviso CC BY 4.0 especificos; a dependência YOLO nao desaparece por causa desse aviso.

O portal auditado nao tinha `LICENSE` geral na raiz publicada. A escolha da equipe agora esta registrada nesta documentacao e no `LICENSE` da raiz do projeto local; incluir o texto/escopo no repositorio do site quando suas fontes forem preparadas. Nenhuma alteracao do repositorio remoto ou da implantacao foi feita. A frase de `SECURITY.md` que proibe publicar qualquer modelo/dump contradiz a arvore existente: distinguir arquivos publicos autorizados de dados privados/segredos. Corrigir isso quando trabalhar no site.

Nao declarar o site inteiro exclusivamente GPL: a secao 13 da GPLv3/AGPLv3 disciplina combinacoes, preservando as exigencias AGPL aplicaveis do YOLO. O uso pela rede tem implicacoes AGPL que a GPL propria nao elimina. Manter BirdNET e demais modelos/midias sob suas condicoes e revisar compatibilidade antes de distribuir ou hospedar. A equipe declara GPL para suas contribuicoes originais nos modelos proprios, sem presumir direitos sobre pesos de terceiros ou dados do treino. O fluxo recomendado e fork e pull request para o repo oficial; nao se exige exclusividade do repo nem se proibe copia/uso comercial do codigo GPL.

## Tecnologias e publicacao

`Tecnologias Externas/dependencias_site.csv` registra 16 requisitos Python, com condicoes de Flask/Werkzeug/Waitress, Gunicorn, dotenv, MySQL Connector, PyTorch/torchvision/timm, NumPy/Pillow, PyAV/FFmpeg, LiteRT/OpenCV, Ultralytics e lap. Requisitos nao fixados e binarios exigem verificacao da versao instalada. MySQL Connector possui GPL/excecao FOSS; PyAV nao determina sozinho a licenca dos codecs FFmpeg. Google Fonts e Cloudflare tambem exigem documentacao de servico/proveniencia.

Antes de publicar: confirmar direitos de todo material, aplicar a GPL propria no escopo devido e resolver compatibilidade com terceiros, fornecer fontes/avisos aplicaveis, revisar segredos e dados pessoais, documentar funcionamento de uploads, publicar politica acessivel e testar exclusao/restricoes de acesso. A implantacao em `biovision.alwaysdata.net` nao foi verificada; nao presumir que esta pagina descreve integralmente aquele servidor.

Fontes: [BirdNET](https://github.com/birdnet-team/BirdNET-Analyzer#license), [Ultralytics](https://www.ultralytics.com/license), [modelo de bovinos](https://huggingface.co/Arvin26/Cattle-detection-model), [excecao Oracle](https://oss.oracle.com/licenses/universal-foss-exception/), [licencas GitHub](https://docs.github.com/en/repositories/managing-your-repositorys-settings-and-features/customizing-your-repository/licensing-a-repository).
