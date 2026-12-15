# Aumentar Volume

App Android que deixa o som do celular mais alto que o máximo: de 100% até 300%, no YouTube Music, Spotify, vídeos e nos outros apps.

- **Botão giratório** de amplificador: arraste em volta para escolher de 100% a 300% (de 5 em 5). O arco vai do amarelo ao vermelho e brilha mais quanto mais alto, com luzinhas que acendem até o valor.
- **Barrinhas de som** animadas embaixo do botão enquanto o reforço está ligado e algo toca (é uma animação, não lê a música).
- **Ajuda e ajustes**: passo a passo, modo, som de teste, bateria e diagnóstico ficam escondidos num botão, para a tela principal ficar limpa.
- **Atalhos**: 110%, 120%, 130%, 150%, 175%, 200%, 250% e 300%.
- **Automático** (o padrão): quando um player avisa o Android que abriu uma música (a "sessão de áudio"), o reforço vai direto nela. Enquanto nenhum avisou, fica na mistura geral do celular. Há também o modo **Mistura geral**, que fica sempre nela.
- **Equalizador do YouTube Music**: em Configurações > Reprodução e restrições > Equalizador, escolha Aumentar Volume. O YouTube Music manda junto o número da música e o reforço vai direto nela.
- **Passo a passo** na tela: forçar parada do EZ Booster e do YouTube Music, ligar o reforço e abrir o YouTube Music de novo (é quando ele avisa o Android).
- **Sempre ligado**: volta sozinho quando o celular reinicia ou o app é atualizado; botões para liberar a bateria e, no Xiaomi, o Início automático.
- **Copiar diagnóstico**: mede o som da mistura geral e da música por 2 segundos e copia um texto com o celular, o Android, onde o reforço está, o que está tocando, os efeitos de som do celular e o registro do que aconteceu.
- **Som de teste** para ouvir na hora se o reforço está funcionando.
- **Volume do celular** na mesma tela, com o botão "Pôr no máximo" (o reforço soma por cima dele).
- Continua ligado com a tela apagada; uma notificação mostra o volume, onde o reforço está e tem o botão **Desligar**.

Por dentro, segue o que o EZ Booster faz (o único app testado que aumentou o YouTube Music num Xiaomi), com código próprio. No Android 9 ou mais novo usa o `DynamicsProcessing` em prioridade máxima: ganho na entrada de 0 a +15 dB (100% a 300%), compressor de 10 faixas (razão 5,5, limiar -12 dB), equalizadores de 10 faixas em espera e um limitador por canal com até +6 dB depois dele. Ele vai na sessão do último player que mandou `ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION` (até 8 guardadas; voz é ignorada), na sessão que chegou pelo `ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL`, ou na sessão 0. Se uma sessão recusar o efeito, passa para a próxima e por fim para a sessão 0. No Android 14 (API 34), na sessão 0, o efeito só fica ativo enquanto algo toca: 0,6 s depois que o som começa ele é criado de novo, já ativo, e quando o som para ele entra em espera. No Android 7 e 8 usa o `LoudnessEnhancer`. A permissão de microfone só é pedida para o diagnóstico medir o som com o `Visualizer`; nada é gravado.

## Instalar

Baixe `dist/AumentarVolume.apk` no celular e abra (é preciso permitir a instalação de apps de fora da Play Store). Android 7 ou mais novo.

## Gerar o APK de novo

```sh
volume/build.sh
```

Usa as mesmas ferramentas do `android/build.sh` (ficam em `android/.ferramentas`). Na primeira vez cria a chave `volume/aumentar-volume.p12`, que não vai para o repositório; guarde-a para as próximas versões instalarem por cima.
