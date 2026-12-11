# Aumentar Volume

App Android que deixa o som do celular mais alto que o máximo: de 100% até 300%, em todos os apps (Spotify, YouTube, rádio, vídeos).

- **Botão giratório** grande: arraste em volta para escolher de 100% a 300% (de 5 em 5).
- **Atalhos**: 110%, 120%, 130%, 150%, 175%, 200%, 250% e 300%.
- **Dois modos**: *Todos os apps* (um reforço só, na mistura de som do celular) e *Por app* (um reforço em cada música que o player avisa que começou, como o Spotify). O modo Todos os apps se reconecta sozinho quando uma música começa a tocar (o Android liga o reforço na saída de som ativa, e players de música usam uma saída própria). O YouTube Music não avisa quando toca, então só funciona com ele no modo Todos os apps.
- **Som de teste** para ouvir na hora se o reforço está funcionando.
- **Volume do celular** na mesma tela, com o botão "Pôr no máximo" (o reforço soma por cima dele).
- Continua ligado com a tela apagada; uma notificação mostra o volume e tem o botão **Desligar**.

Por dentro, no Android 9 ou mais novo, usa o `DynamicsProcessing` na mistura de áudio do sistema (sessão 0), em prioridade máxima: ganho na entrada de 0 a +15 dB (100% a 300%), compressor de 10 faixas (razão 5,5, limiar -12 dB), equalizadores neutros e um limitador por canal com até +6 dB depois dele. Junto liga um `Visualizer` na saída geral (por isso pede a permissão de microfone; nada é gravado). Tudo é recriado quando uma música começa ou o fone muda. No Android 7 e 8, usa o `LoudnessEnhancer`. Esses ajustes vieram de estudar quais recursos do Android o EZ Booster usa, o único app testado que aumentou o YouTube Music num Xiaomi.

## Instalar

Baixe `dist/AumentarVolume.apk` no celular e abra (é preciso permitir a instalação de apps de fora da Play Store). Android 7 ou mais novo.

## Gerar o APK de novo

```sh
volume/build.sh
```

Usa as mesmas ferramentas do `android/build.sh` (ficam em `android/.ferramentas`). Na primeira vez cria a chave `volume/aumentar-volume.p12`, que não vai para o repositório; guarde-a para as próximas versões instalarem por cima.
