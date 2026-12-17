# Controle HTV

Controle remoto para o HTV 8 (e outros HTV que usam o app "Controle HTV" original), feito do zero e sem anúncios.

**Instalar:** copie `dist/ControleHTV.apk` para o celular e abra o arquivo (o Android pede para permitir "instalar apps desconhecidos" na primeira vez).

## O que tem de melhor que o app original
- **Não fica pedindo conexão.** O app antigo se dava por desconectado com 5 s sem resposta e travava os botões. Este continua mandando as teclas, mostra "Reconectando…" e, se o HTV trocar de IP, acha ele de novo sozinho.
- **Já sabe o IP do seu HTV** (192.168.100.10) e conecta na hora. Se não achar, procura por broadcast e, se o roteador bloquear, pergunta IP por IP da rede.
- **Modo Deslizar:** arraste o dedo para mover e toque para OK.
- **Digitar na TV:** escreva no teclado do celular e cada letra aparece na TV na hora.
- **Botões de volume do celular** mudam o volume da TV (dá para desligar nos Ajustes).
- Segurar setas ou volume repete a tecla; vibração leve a cada toque; tema escuro.
- Botões de mídia (play/pause, avançar, voltar) e "sem som", que o app antigo não tinha. Eles dependem do app que estiver aberto no HTV.
- 108 KB, sem anúncios, sem rastreamento (o original tinha Umeng/Alibaba e propaganda).

## Como funciona (protocolo, tirado do APK original `com.mobile.hcontrol` 1.0.3)
UDP. O celular escuta na porta **5555** e manda para o HTV na porta **6666**. Pacotes de 1024 bytes com inteiros big-endian:
`[0] [IP do celular, invertido] [comando] [tecla] [meta]`

| Comando | O que faz | Resposta do HTV |
|---|---|---|
| 100 | procurar (broadcast) | 104 |
| 101 | "você está aí?" | 105 |
| 102 | apertar tecla (código `KeyEvent` do Android; meta 1048576 = maiúscula) | — |

O HTV responde para o IP escrito no pacote (não para quem enviou), por isso o app descobre o IP do celular na rede.

## Gerar o APK de novo
```
controle-htv/android/build.sh
```
A tela fica em `app/index.html`; a parte de rede em `android/src/br/controlehtv/app/Conexao.java`.
