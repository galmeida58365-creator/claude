# Aumentar Volume

App Android que deixa o som do celular mais alto que o máximo: de 100% até 300%, em todos os apps (Spotify, YouTube, rádio, vídeos).

- **Botão giratório** grande: arraste em volta para escolher de 100% a 300% (de 5 em 5).
- **Atalhos**: 110%, 120%, 130%, 150%, 175%, 200%, 250% e 300%.
- **Dois modos**: *Todos os apps* (um reforço só, na mistura de som do celular) e *Por app* (um reforço em cada música que o player avisa que começou, como o Spotify). O modo Todos os apps se reconecta sozinho quando uma música começa a tocar (o Android liga o reforço na saída de som ativa, e players de música usam uma saída própria). O YouTube Music não avisa quando toca, então só funciona com ele no modo Todos os apps.
- **Som de teste** para ouvir na hora se o reforço está funcionando.
- **Volume do celular** na mesma tela, com o botão "Pôr no máximo" (o reforço soma por cima dele).
- Continua ligado com a tela apagada; uma notificação mostra o volume e tem o botão **Desligar**.

Por dentro, usa o `LoudnessEnhancer` do Android na mistura de áudio do sistema (sessão 0), o mesmo recurso dos apps de "volume booster". 150% = +3,5 dB, 200% = +6 dB, 300% = +9,5 dB. Ele tem um limitador embutido, mas acima de 200% o som pode chiar em alto-falantes pequenos.

## Instalar

Baixe `dist/AumentarVolume.apk` no celular e abra (é preciso permitir a instalação de apps de fora da Play Store). Android 7 ou mais novo.

## Gerar o APK de novo

```sh
volume/build.sh
```

Usa as mesmas ferramentas do `android/build.sh` (ficam em `android/.ferramentas`). Na primeira vez cria a chave `volume/aumentar-volume.p12`, que não vai para o repositório; guarde-a para as próximas versões instalarem por cima.
