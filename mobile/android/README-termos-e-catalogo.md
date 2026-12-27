# Termos, tutorial e filtros do catálogo

## Conteúdo editável
- Fonte única: ../../politicas/app/POLITICA.md.
- Os blocos public:pt, public:en e public:es geram os termos dos três idiomas no build.
- Edite esse Markdown, atualize a data e os três idiomas e distribua o novo APK.
- generateLegalDocuments gera legal/terms_*.md e copia os avisos disponíveis de terceiros.
- Os anexos da equipe não aparecem na tela de aceite. Não edite os assets gerados.
- Markwon core 4.6.2 renderiza títulos, parágrafos, listas, ênfase e links. Não há WebView,
  JavaScript ou carregamento remoto do documento. Preserve os avisos da licença Apache-2.0
  do Markwon e BSD-2-Clause do commonmark-java ao distribuir.
- Textos jurídicos não ficam mais em OnboardingStrings. Ali ficam apenas os rótulos e tutorial.

## Aceite
TermsDocuments gera SHA-256 do conteúdo dos três idiomas. LocalUserSettings guarda
a revisão aceita e a data. Qualquer mudança no conteúdo solicita novo aceite na próxima
abertura após atualização. O aceite booleano antigo não é suficiente para a nova política.
Nome, descobertas e mídias não são apagados. Falha ao ler o documento bloqueia o aceite
e oferece nova tentativa. O checkbox é uma confirmação explícita; rolar a tela não é
tratado como prova de leitura ou como consentimento.
Configurações oferece consulta aos termos (somente leitura) e repetição do tutorial.

## Todas as espécies
A busca combina nome científico/popular, ignorando acentos, com:
- Local da descoberta: lugares efetivamente presentes no histórico local.
- Chips de Ordem alfabética (padrão) e Descobertas recentes, com seleção verde.
- Somente o botão de localização abre os lugares; não há atalhos de cidades na barra.
- O painel lista todos os lugares registrados, em ordem alfabética, com cidade/estado/país
  conforme o histórico. Áudio e imagem da mesma espécie não duplicam a contagem do lugar.
- Sem filtro de localização remove a seleção e mantém a ordenação escolhida.
- A seleção de lugar filtra a lista e pode ser combinada com a ordenação escolhida.
Descobertas recentes usa a data da primeira descoberta, da mais nova para a mais antiga;
espécies nunca encontradas ficam no fim. A grade volta ao topo ao trocar ordem, busca ou lugar.
O histórico conserva o primeiro registro por espécie/fonte e todos os novos lugares de
reconhecimento. Repetir a mesma fonte no mesmo lugar não regrava nem notifica novamente.
Registros antigos continuam legíveis; lugares que nunca foram registrados não são inventados.
Não há filtro de distribuição ecológica nem alegação de espécies prováveis próximas.
Não se pede GPS só para abrir esta tela. Nenhuma tabela de catálogo/modelo foi alterada.

## Revisão
Consulte politicas/README.md e politicas/app/POLITICA.md na raiz do projeto.
A revisão técnica não substitui revisão jurídica nem comprova autorização sobre o acervo.

## Testes
SpeciesFiltersTest cobre busca, todos os lugares de áudio/câmera, limpeza do filtro,
ordenação e catálogo sem descobertas. DiscoveryModelsTest cobre compatibilidade do histórico,
novos lugares e fontes sem duplicação. TermsDocumentsTest cobre mudança de revisão,
presença dos três Markdown e parsing CommonMark.
