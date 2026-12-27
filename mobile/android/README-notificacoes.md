# Notificacoes e tarefas locais

- O botao "Consultar notificacoes" da tela inicial abre o historico.
- Uma especie cientifica nova gera um aviso; reencontrar a mesma especie por
  outro meio nao duplica a notificacao de descoberta.
- Downloads de Imagens e Videos usam WorkManager com servico em primeiro plano,
  progresso e aviso de conclusao/erro. AIR continua indisponivel e Sound embarcado.
- Videos sao copiados do cache para armazenamento privado antes de agendar a
  analise. "Continuar em segundo plano" fecha apenas a tela, nao cancela a tarefa.
- A notificacao de video abre a mesma tela de resultado, com reproducao e Salvar.
  O resultado tambem pode ser aberto pelo historico apos reiniciar o aplicativo.
- Apagar uma tarefa ativa cancela o trabalho. Apagar um resultado remove sua copia
  de trabalho, mas nao uma gravacao que tenha sido salva separadamente.
- Toda a persistencia e local. Nao usa Firebase, login ou banco remoto.

## Armazenamento

Dentro de `files/accounts/<chave-local>/`:

- `notifications.json`: escrita atomica de eventos, progresso e resultados.
- `notification_jobs/<uuid>/video.mp4`: copia de trabalho retida ate exclusao.
- Gravacoes salvas explicitamente continuam em `video_records/`.

O WorkManager persiste a fila no banco privado dele. Downloads parciais usam
arquivos distintos por tarefa e sao reiniciados quando uma execucao e retomada;
nao se anuncia suporte a download HTTP parcial/resumivel.

## Android

No Android 13+, o usuario precisa permitir notificacoes. Se negar, as tarefas e
o historico continuam funcionando; o painel oferece acesso as configuracoes do
sistema. Servicos usam os tipos `dataSync` e, no Android 15+, `mediaProcessing`.
O Android pode adiar tarefas por bateria/rede. "Forcar parada" impede execucoes
ate reabrir o app; desinstalar/limpar dados remove o historico local.

## Verificacao

`NotificationHistoryTest` cobre persistencia de resultados e progresso,
exclusao sem recriacao tardia e notificacao com link e progresso.
`BackgroundTasksTest` exercita um video invalido na fila real do WorkManager,
erro persistido e exclusao da copia de trabalho sem mexer em gravacoes do usuario.

Compilacao isolada quando o Android Studio estiver compilando simultaneamente:

```powershell
.\gradlew.bat --project-cache-dir .gradle-notifications -I notifications-build.init.gradle :app:assembleDebug :app:assembleDebugAndroidTest
```

Referencia: https://developer.android.com/develop/background-work/background-tasks/persistent/how-to/long-running
