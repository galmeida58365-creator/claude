# Baixar Vídeos (TikTok e Instagram)

Baixa vídeos do **TikTok** (na melhor qualidade disponível e sem marca d'água) e **Reels e posts de vídeo do Instagram**. Tem versão para **celular Android** e para **Windows**.

O app se chamava *Baixar TikTok*. Desde a versão 1.4 o nome na tela é **Baixar Vídeos**, mas é o mesmo app: instala por cima e mantém a lista.

# No celular (Android 10 ou mais novo)

## Instalar

1. Baixe o arquivo **`dist/BaixarTikTok.apk`** no celular e toque nele.
2. Se o celular avisar que não pode instalar apps de fora da Play Store, toque em **Configurações** e ligue **Permitir desta fonte**. Volte e toque em **Instalar**.
3. Se aparecer o aviso do Play Protect, toque em **Mais detalhes → Instalar mesmo assim**. O aviso aparece porque o app não veio da Play Store.

## Usar

- **Pelo TikTok ou pelo Instagram:** no vídeo, toque em **Compartilhar**. Na lista de apps (às vezes em **Mais** ou **Outros**), escolha **Baixar Vídeos**. O app abre e o vídeo baixa sozinho.
- **Copiando o link:** toque em **Compartilhar → Copiar link** e abra o Baixar Vídeos. Ele percebe o link copiado e baixa.
- **Colando:** cole o link no campo ou toque no botão redondo.

Os vídeos ficam na **galeria**, nas pastas **Movies/TikTok** e **Movies/Instagram**, e aparecem na lista **Downloads** do app (também depois de fechar e abrir). Toque num vídeo para assistir. No **⋮** do vídeo (ou segurando o dedo nele) dá para **compartilhar**, **apagar do celular** ou **copiar o link**. Se um download der erro, o ⋮ tem **Tentar de novo** e **Copiar detalhes do erro**.

Para achar o vídeo, o app abre a página dele por dentro, como um navegador. Se o site mostrar uma verificação ou um botão, a página aparece no app: é só resolver que o download continua.

## Instagram: entrar na conta

Muitos Reels só abrem com uma conta logada. Para isso:

1. Toque no **⋮ do topo** da tela (ao lado do botão redondo) → **Entrar no Instagram**.
2. Abre a **página oficial de login do Instagram**. Entre com a sua conta. A senha vai direto para o Instagram, não para o app. No primeiro acesso o Instagram pode pedir uma confirmação de segurança: é normal.
3. A janela fecha sozinha quando o login dá certo. O app guarda o login e usa nos próximos downloads.

Para sair: **⋮ do topo → Sair do Instagram**. Os vídeos já baixados continuam na galeria.

Posts com vários vídeos/fotos (carrossel) ainda não são baixados; posts só de fotos também não.

## Se der erro no celular

Toque no **⋮ do vídeo com erro → Copiar detalhes do erro** e cole na conversa com o Claude. O texto diz onde a página parou e o que o app achou nela. Não vai senha nem cookies.

# No computador (Windows)

## Instalar (só na primeira vez)

1. Instale o Python: https://www.python.org/downloads/ → botão amarelo **Download Python**.
   Na primeira tela do instalador, **marque "Add python.exe to PATH"** e clique em **Install Now**.
2. Baixe esta pasta `baixar-tiktok` para o computador (por exemplo, na Área de Trabalho).

## Usar no computador

1. Dê dois cliques em **`Abrir-Baixar-TikTok.bat`**. Ele atualiza o que precisa (o yt-dlp e o ffmpeg) e abre o programa **Baixar Vídeos**.
2. No TikTok ou no Instagram (site ou app), toque em **Compartilhar → Copiar link**.
3. Pronto: com a opção *"Baixar sozinho quando eu copiar um link de vídeo"* ligada, o vídeo começa a baixar na hora. Também dá para colar o link no campo (Ctrl+V) ou clicar em **Colar e baixar**.

Os vídeos vão para `Downloads\TikTok` (troque em **Trocar pasta**); os do Instagram vão para a mesma pasta. Clique duas vezes num vídeo da lista para assistir.

Dá para copiar vários links seguidos: eles entram numa fila e baixam um de cada vez. O mesmo vídeo não é baixado duas vezes.

## Instagram no computador: login pelo Firefox

Se o programa disser que o Instagram pediu login:

1. Abra o **Firefox** e entre no instagram.com com a sua conta.
2. No programa, em **Login do Instagram**, escolha **Firefox**.
3. Tente de novo. O programa usa o login que já está no Firefox; você não digita senha nele.

Tem que ser o **Firefox**: o Chrome e o Edge guardam o login de um jeito que o programa não consegue usar.

## O que ele aceita

- TikTok: `tiktok.com/@perfil/video/...`, links curtos `vm.tiktok.com/...`, `vt.tiktok.com/...` e `tiktok.com/t/...`.
- Instagram: `instagram.com/reel/...`, `instagram.com/reels/...`, `instagram.com/p/...`, `instagram.com/tv/...` e `instagr.am/...`.
- **Não baixa** perfis inteiros, stories, hashtags, músicas nem posts de fotos (de propósito: só vídeos).

## Qualidade

- **TikTok:** pega a maior resolução que o TikTok oferece para o vídeo (normalmente 1080p) e descarta a versão com marca d'água. Na mesma resolução, prefere o formato H.264, que abre em qualquer player do Windows.
- **Instagram:** na melhor qualidade, o Instagram manda o vídeo e o som separados. O programa baixa os dois e junta num `.mp4` só, com o ffmpeg que o `.bat` instala. No celular, o app baixa a versão com som junto que o Instagram oferece (até 720p ou 1080p).

A qualidade final depende de como o vídeo foi postado: nenhum dos dois melhora um vídeo enviado em baixa resolução.

## Se der erro no computador

- **"O TikTok/Instagram mudou alguma coisa"**: feche o programa e abra de novo pelo `.bat`, que atualiza o yt-dlp. Se continuar, espere um ou dois dias: o yt-dlp costuma ser corrigido rápido.
- **"O Instagram pediu login"**: veja *Instagram no computador: login pelo Firefox*, acima.
- **"Vídeo privado"**: só o dono (e quem ele aprovou) consegue ver.
- **"Sem conexão"**: confira a internet.

## Uso responsável

Baixe vídeos públicos ou seus, para assistir offline ou guardar. Para repostar o vídeo de outra pessoa, peça autorização e dê o crédito: os vídeos têm direitos autorais de quem criou.

## Gerar o APK de novo

```sh
baixar-tiktok/android/build.sh
```

Mesmo esquema do app Caixa do Mês: baixa as ferramentas, compila e assina com a chave `baixar-tiktok/android/baixar-tiktok.p12`. **A chave não vai para o repositório**: a cópia está no backup do Google Drive (pasta `claude/Baixar TikTok`, arquivo `baixar-tiktok-backup-2026-11-28.zip`). Coloque-a em `baixar-tiktok/android/` antes de gerar. Sem ela, o `build.sh` cria uma nova, e um APK assinado com outra chave não instala por cima do antigo. Não mude o pacote `br.baixartiktok.app` no `AndroidManifest.xml`. Aumente `VERSAO_CODIGO` no `build.sh` a cada versão.

---

O programa do computador funciona também em Mac e Linux: `python3 -m pip install -U yt-dlp imageio-ffmpeg` e depois `python3 baixar_tiktok.py`.
Usa o [yt-dlp](https://github.com/yt-dlp/yt-dlp) por baixo.
