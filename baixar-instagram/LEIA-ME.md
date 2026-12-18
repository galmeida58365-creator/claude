# Baixar Instagram

Baixa do Instagram **Reels, vídeos, fotos e carrosséis** (todas as fotos e vídeos do post). Tem versão para **celular Android** e para **Windows**.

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

- **Pelo Instagram:** no Reel ou post, toque em **Compartilhar** (o aviãozinho). Na lista de apps (às vezes em **Mais**), escolha **Baixar Instagram**. O app abre e o download começa sozinho.
- **Copiando o link:** toque em **Compartilhar → Copiar link** e abra o Baixar Instagram. Ele percebe o link copiado e baixa.
- **Colando:** cole o link no campo ou toque no botão redondo.

Tudo vai para a **galeria**: vídeos na pasta **Movies/Instagram** e fotos em **Pictures/Instagram**. Na lista **Downloads** do app, cada post é uma linha: um carrossel aparece como *"3 fotos e 2 vídeos"*, e os arquivos se chamam `[código] 1.jpg`, `[código] 2.mp4`... na ordem do post. Toque no post para abrir (no carrossel, abre o primeiro item; os outros estão na galeria). No **⋮** (ou segurando o dedo) dá para **compartilhar** (o carrossel inteiro de uma vez), **apagar do celular** ou **copiar o link**. Se algum item do carrossel não baixar, o ⋮ tem **Tentar de novo**: ele baixa só o que faltou.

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

Tudo vai para `Downloads\Instagram` (troque em **Trocar pasta**). Carrossel: cada foto e vídeo vira um arquivo, numerado na ordem do post (`[código] 1.jpg`, `[código] 2.mp4`...). Clique duas vezes num item da lista para abrir.

## Login pelo Firefox

Se o programa disser que o Instagram pediu login:

1. Abra o **Firefox** e entre no instagram.com com a sua conta.
2. No programa, em **Login do Instagram**, escolha **Firefox**.
3. Tente de novo. O programa usa o login que já está no Firefox; você não digita senha nele.

Tem que ser o **Firefox**: o Chrome e o Edge guardam o login de um jeito que o programa não consegue usar.

## O que ele aceita

- `instagram.com/reel/...`, `instagram.com/reels/...`, `instagram.com/p/...`, `instagram.com/tv/...` e `instagr.am/...`.
- Vídeos, fotos e carrosséis (fotos e vídeos misturados).
- **Não baixa** perfis inteiros nem stories.

## Qualidade

- **Fotos:** a maior versão que o Instagram oferece (normalmente 1080 ou 1440 pixels de largura), em `.jpg`.
- **Vídeos no computador:** na melhor qualidade, o Instagram manda o vídeo e o som separados. O programa baixa os dois e junta num `.mp4` só, com o ffmpeg que o `.bat` instala.
- **Vídeos no celular:** o app baixa a versão com som junto que o Instagram oferece (normalmente 720p ou 1080p).

Nenhum dos dois melhora o que foi postado em baixa resolução.

## Se der erro no computador

- **"O Instagram mudou alguma coisa"**: feche o programa e abra de novo pelo `.bat`, que atualiza o yt-dlp. Se continuar, espere um ou dois dias: o yt-dlp costuma ser corrigido rápido.
- **"O Instagram pediu login"**: veja *Login pelo Firefox*, acima.
- **"Vídeo privado"**: só o dono (e quem ele aprovou) consegue ver.
- **"Sem conexão"**: confira a internet.

## Uso responsável

Baixe posts públicos ou seus, para ver offline ou guardar. Para repostar o post de outra pessoa, peça autorização e dê o crédito: fotos e vídeos têm direitos autorais de quem criou.

## Gerar o APK de novo

```sh
baixar-instagram/android/build.sh
```

Mesmo esquema do Baixar TikTok: baixa as ferramentas, compila e assina. Ele assina com **a mesma chave do Baixar TikTok**, `baixar-tiktok/android/baixar-tiktok.p12`, que não vai para o repositório: a cópia está no backup do Google Drive (pasta `claude/Baixar TikTok`, arquivo `baixar-tiktok-backup-2026-11-28.zip`). Sem a chave, o `build.sh` para e avisa, em vez de criar outra. Não mude o pacote `br.baixarinstagram.app` no `AndroidManifest.xml`. Aumente `VERSAO_CODIGO` no `build.sh` a cada versão.

---

O programa do computador funciona também em Mac e Linux: `python3 -m pip install -U yt-dlp imageio-ffmpeg` e depois `python3 baixar_instagram.py`.
Usa o [yt-dlp](https://github.com/yt-dlp/yt-dlp) por baixo.
