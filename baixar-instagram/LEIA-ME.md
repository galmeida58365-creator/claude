# Baixar Instagram

Baixa **Reels e posts de vídeo do Instagram**. Tem versão para **celular Android** e para **Windows**.

É um app **separado** do Baixar TikTok: cada um tem o seu ícone, a sua lista e a sua pasta. Os dois podem ficar instalados juntos.

# No celular (Android 10 ou mais novo)

## Instalar

1. Baixe o arquivo **`dist/BaixarInstagram.apk`** no celular e toque nele.
2. Se o celular avisar que não pode instalar apps de fora da Play Store, toque em **Configurações** e ligue **Permitir desta fonte**. Volte e toque em **Instalar**.
3. Se aparecer o aviso do Play Protect, toque em **Mais detalhes → Instalar mesmo assim**. O aviso aparece porque o app não veio da Play Store.

## Entrar na conta (recomendado)

Muitos Reels só abrem com uma conta logada. Faça isto uma vez:

1. Toque no **⋮ do topo** da tela (ao lado do botão redondo) → **Entrar no Instagram**.
2. Abre a **página oficial de login do Instagram**. Entre com a sua conta. A senha vai direto para o Instagram, não para o app. No primeiro acesso o Instagram pode pedir uma confirmação de segurança: é normal.
3. A janela fecha sozinha quando o login dá certo. O app guarda o login e usa nos próximos downloads.

Para sair: **⋮ do topo → Sair do Instagram**. Os vídeos já baixados continuam na galeria.

## Usar

- **Pelo Instagram:** no Reel, toque em **Compartilhar** (o aviãozinho). Na lista de apps (às vezes em **Mais**), escolha **Baixar Instagram**. O app abre e o vídeo baixa sozinho.
- **Copiando o link:** toque em **Compartilhar → Copiar link** e abra o Baixar Instagram. Ele percebe o link copiado e baixa.
- **Colando:** cole o link no campo ou toque no botão redondo.

Os vídeos ficam na **galeria**, na pasta **Movies/Instagram**, e aparecem na lista **Downloads** do app. Toque num vídeo para assistir. No **⋮** do vídeo (ou segurando o dedo nele) dá para **compartilhar**, **apagar do celular** ou **copiar o link**.

Posts com vários vídeos/fotos (carrossel) ainda não são baixados; posts só de fotos também não.

## Se der erro no celular

Toque no **⋮ do vídeo com erro → Copiar detalhes do erro** e cole na conversa com o Claude. O texto diz onde a página parou e o que o app achou nela. Não vai senha nem cookies. Também tem **Tentar de novo**.

# No computador (Windows)

## Instalar (só na primeira vez)

1. Instale o Python: https://www.python.org/downloads/ → botão amarelo **Download Python**.
   Na primeira tela do instalador, **marque "Add python.exe to PATH"** e clique em **Install Now**.
2. Baixe esta pasta `baixar-instagram` para o computador (por exemplo, na Área de Trabalho).

## Usar no computador

1. Dê dois cliques em **`Abrir-Baixar-Instagram.bat`**. Ele atualiza o que precisa (o yt-dlp e o ffmpeg) e abre o programa.
2. No Instagram (site ou app), toque em **Compartilhar → Copiar link**.
3. Pronto: com a opção *"Baixar sozinho quando eu copiar um link do Instagram"* ligada, o vídeo começa a baixar na hora. Também dá para colar o link no campo (Ctrl+V) ou clicar em **Colar e baixar**.

Os vídeos vão para `Downloads\Instagram` (troque em **Trocar pasta**). Clique duas vezes num vídeo da lista para assistir.

## Login pelo Firefox

Se o programa disser que o Instagram pediu login:

1. Abra o **Firefox** e entre no instagram.com com a sua conta.
2. No programa, em **Login do Instagram**, escolha **Firefox**.
3. Tente de novo. O programa usa o login que já está no Firefox; você não digita senha nele.

Tem que ser o **Firefox**: o Chrome e o Edge guardam o login de um jeito que o programa não consegue usar.

## O que ele aceita

- `instagram.com/reel/...`, `instagram.com/reels/...`, `instagram.com/p/...`, `instagram.com/tv/...` e `instagr.am/...`.
- **Não baixa** perfis, stories nem posts de fotos (de propósito: só vídeos).

## Qualidade

- **Computador:** na melhor qualidade, o Instagram manda o vídeo e o som separados. O programa baixa os dois e junta num `.mp4` só, com o ffmpeg que o `.bat` instala.
- **Celular:** o app baixa a versão com som junto que o Instagram oferece (normalmente 720p ou 1080p).

Nenhum dos dois melhora um vídeo que foi postado em baixa resolução.

## Se der erro no computador

- **"O Instagram mudou alguma coisa"**: feche o programa e abra de novo pelo `.bat`, que atualiza o yt-dlp. Se continuar, espere um ou dois dias: o yt-dlp costuma ser corrigido rápido.
- **"O Instagram pediu login"**: veja *Login pelo Firefox*, acima.
- **"Vídeo privado"**: só o dono (e quem ele aprovou) consegue ver.
- **"Sem conexão"**: confira a internet.

## Uso responsável

Baixe vídeos públicos ou seus, para assistir offline ou guardar. Para repostar o vídeo de outra pessoa, peça autorização e dê o crédito: os vídeos têm direitos autorais de quem criou.

## Gerar o APK de novo

```sh
baixar-instagram/android/build.sh
```

Mesmo esquema do Baixar TikTok: baixa as ferramentas, compila e assina. Ele assina com **a mesma chave do Baixar TikTok**, `baixar-tiktok/android/baixar-tiktok.p12`, que não vai para o repositório: a cópia está no backup do Google Drive (pasta `claude/Baixar TikTok`, arquivo `baixar-tiktok-backup-2026-11-28.zip`). Sem a chave, o `build.sh` para e avisa, em vez de criar outra. Não mude o pacote `br.baixarinstagram.app` no `AndroidManifest.xml`. Aumente `VERSAO_CODIGO` no `build.sh` a cada versão.

---

O programa do computador funciona também em Mac e Linux: `python3 -m pip install -U yt-dlp imageio-ffmpeg` e depois `python3 baixar_instagram.py`.
Usa o [yt-dlp](https://github.com/yt-dlp/yt-dlp) por baixo.
