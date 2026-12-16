# Plano: baixar vídeos do Instagram no Baixar TikTok

Este arquivo serve para duas coisas:

1. Explicar para você o que dá para fazer e o que esperar.
2. Ser lido pelo Claude na conversa nova. No fim tem um **texto pronto para colar** e começar.

---

## 1. Onde está o projeto

| O quê | Onde |
|---|---|
| Código | Repositório `galmeida58365-creator/claude`, branch `ccr-efb63353-ps8gf8`, pasta `baixar-tiktok/` |
| Programa do PC | `baixar-tiktok/baixar_tiktok.py` + `Abrir-Baixar-TikTok.bat` (usa o yt-dlp) |
| App do celular | `baixar-tiktok/android/` (Java puro, sem Android Studio). Gera com `baixar-tiktok/android/build.sh` |
| Como o app acha o vídeo | `baixar-tiktok/android/assets/extrair.js` roda dentro da página aberta num WebView |
| APK atual | `baixar-tiktok/dist/BaixarTikTok.apk` (versão 1.3, `VERSAO_CODIGO=4`) |
| **Chave de assinatura** | **Não está no GitHub.** Está só no backup do Drive: pasta `claude/Baixar TikTok`, arquivo `baixar-tiktok-backup-2026-11-28.zip`, dentro dele `baixar-tiktok/android/baixar-tiktok.p12` |

### ⚠️ Antes de gerar qualquer APK novo

Pegue o `baixar-tiktok.p12` do zip do Drive e coloque em `baixar-tiktok/android/baixar-tiktok.p12`.

Se o `build.sh` não achar a chave, ele **cria uma nova**. O APK sai assinado com outra chave e **não instala por cima** do app que já está no seu celular. Aí você teria que desinstalar e perderia a lista (os vídeos continuam na galeria).

Também **não mude o nome do pacote** (`br.baixartiktok.app` no `AndroidManifest.xml`). Pode mudar o nome que aparece na tela (`android:label`), mas não o pacote.

---

## 2. O que esperar do Instagram

O Instagram é mais difícil que o TikTok, por três motivos:

1. **Pede login.** Reels e posts muitas vezes só abrem com uma conta logada, ainda mais fora do app oficial.
2. **O vídeo vem em pedaços.** Na melhor qualidade, o Instagram manda **vídeo e som separados** (formato DASH). Para ter um arquivo só com som, é preciso juntar os dois.
3. **Ele muda com frequência** e bloqueia acesso automático. Nada disso dá para testar num servidor na nuvem. O teste precisa ser no seu PC e no seu celular.

Resumindo: no **PC** é bem provável que funcione rápido, porque o yt-dlp já sabe baixar do Instagram. No **celular** é uma tentativa: pode precisar de algumas idas e voltas.

**Uso responsável:** baixe só vídeos públicos ou seus, para ver depois. Não reposte vídeo dos outros sem autorização.

---

## 3. Fase 1: programa do PC (fazer primeiro)

Arquivo: `baixar-tiktok/baixar_tiktok.py`.

1. **Aceitar links do Instagram.** Hoje `LINK_TIKTOK` e `LINK_VIDEO` só aceitam `tiktok.com`. Acrescentar:
   - `instagram.com/reel/<código>`, `instagram.com/reels/<código>`, `instagram.com/p/<código>`, `instagram.com/tv/<código>`
   - `instagr.am/...`
   - Recusar perfis (`instagram.com/<usuário>`) e stories, como hoje se recusa perfil do TikTok.
2. **Juntar vídeo e som (ffmpeg).** Sem ffmpeg, o yt-dlp só consegue a versão "pronta", que costuma ter qualidade menor.
   - No `.bat`, instalar junto: `pip install --upgrade yt-dlp imageio-ffmpeg`.
   - No Python: `import imageio_ffmpeg` e passar `"ffmpeg_location": imageio_ffmpeg.get_ffmpeg_exe()` nas opções do yt-dlp.
   - Para o Instagram, usar o formato `"bv*+ba/b"` (melhor vídeo + melhor som, ou o melhor arquivo pronto). Manter o formato atual para o TikTok.
   - `"merge_output_format": "mp4"`.
3. **Login.** Usar os cookies do navegador onde você já está logado no Instagram: opção `"cookiesfrombrowser": ("firefox",)`.
   - **Use o Firefox.** O Chrome (e provavelmente o Edge) no Windows protege os cookies de um jeito que o yt-dlp não consegue ler.
   - Na janela, colocar uma escolha simples: "Login do Instagram: Nenhum / Firefox". Guardar no `~/.baixar_tiktok.json`, como a pasta.
4. **Mensagens de erro em português** para "precisa de login" e "vídeo privado", no `traduzir_erro`.
5. Salvar em `Downloads\Instagram` (ou manter a mesma pasta, como preferir).
6. Mudar o título da janela para algo como **"Baixar Vídeos"**.

**Teste:** você, no seu PC, com um Reel público. Primeiro sem login, depois com o Firefox logado.

---

## 4. Fase 2: app do celular

### 4.1 Organizar o código por "site"

Hoje tudo em `MainActivity.java` assume TikTok. Separar em duas partes:

- **Reconhecer o link:** cada site com o seu padrão (TikTok e Instagram).
- **Achar o vídeo:** um script por site. `assets/extrair.js` continua sendo o do TikTok; criar `assets/extrair-instagram.js`.

O resto (fila, lista, miniatura, menu ⋮, salvar na galeria) serve para os dois.

### 4.2 Login no Instagram dentro do app

- No topo (ou num menu ⋮ da tela), opção **"Entrar no Instagram"**. Ela abre o WebView do app, já existente, em tela grande, em `https://www.instagram.com/accounts/login/`.
- Você entra na sua conta ali. É a página oficial do Instagram, então a senha vai para o Instagram, não para o app. Os cookies ficam guardados no WebView e valem para os próximos downloads.
- Opção **"Sair do Instagram"**, que apaga os cookies do instagram.com (`CookieManager`).
- Se um link do Instagram falhar por falta de login, mostrar: "Entre no Instagram pelo menu para baixar este vídeo".
- O Instagram pode pedir confirmação de segurança no primeiro login. Isso é normal.

### 4.3 Achar o vídeo (`extrair-instagram.js`), em ordem

1. **Dados embutidos na página.** O Instagram coloca JSON em várias tags `<script type="application/json">`. Procurar dentro delas, em qualquer profundidade:
   - `video_versions`: lista de `{url, width, height}`. Pegar a de **maior largura**. Essas versões já vêm **com som**.
   - `video_url`, que aparece em formatos mais antigos.
   - Também pegar: o código do post, a legenda (`caption.text`), o usuário (`user.username`) e a capa (`image_versions2.candidates[0].url`).
2. **O `<video>` tocando**, se o `src` for `https://` (se for `blob:`, não serve).
3. **Plano C: observar o que a página baixa.** Em `WebViewClient.shouldInterceptRequest`, anotar endereços de `*.cdninstagram.com` ou `*.fbcdn.net` que terminem em `.mp4`. Eles costumam ter `bytestart` e `byteend` no endereço. **Tirando esses dois parâmetros**, o endereço baixa o arquivo inteiro. Atenção: no DASH, um desses é só vídeo e outro só som.

### 4.4 Qualidade no celular

- A versão de `video_versions` (vídeo e som juntos) costuma ir até 720p ou 1080p. **Começar por ela**: é a mais simples e quase sempre boa.
- A melhor qualidade de verdade vem no DASH (vídeo e som separados). Para juntar no Android, existe o `MediaMuxer` (com `MediaExtractor`), sem precisar de bibliotecas. É mais trabalhoso e fica para uma segunda versão, se a primeira funcionar.

### 4.5 Detalhes

- O link do Instagram vem com `?igsh=...`. A "chave" para não baixar duas vezes deve usar só o código do post.
- Pasta na galeria: `Movies/Instagram`. A lista do app deve carregar `Movies/TikTok` **e** `Movies/Instagram`.
- Nome do arquivo: `usuario - legenda [codigo].mp4`, no mesmo padrão do TikTok, para a lista conseguir ler de volta.
- O "Compartilhar" do Instagram manda o link como texto. O app já recebe texto, então só precisa reconhecer o link.
- Nome do app na tela: pode virar **"Baixar Vídeos"** (`android:label`). O pacote continua o mesmo.
- Aumentar `VERSAO_CODIGO` (para 5) e `VERSAO_NOME` (para 1.4) no `build.sh`.

### 4.6 Botão para mandar o erro (importante)

Como o Claude não consegue testar o Instagram, criar no menu ⋮ de um download que deu erro a opção **"Copiar detalhes do erro"**. Ela copia um texto curto com:

- O link e o endereço em que a página parou.
- O que o script achou: quais chaves de JSON existiam, quantas URLs, se o `<video>` era `blob:`.
- O código de resposta do download.

Sem senha e sem cookies. Assim você cola esse texto na conversa e o Claude sabe exatamente o que ajustar.

---

## 5. Como testar (você)

1. **PC:** abrir pelo `.bat`, colar o link de um Reel público. Se pedir login, logar no Instagram no Firefox e escolher "Firefox" no programa.
2. **Celular:** instalar o APK novo por cima. Testar primeiro um vídeo do **TikTok**, para garantir que nada quebrou. Depois, menu → "Entrar no Instagram", logar, e compartilhar um Reel para o app.
3. Se der erro, usar "Copiar detalhes do erro" e colar na conversa.

---

## 6. Texto pronto para colar na conversa nova

> Quero que o meu app Baixar TikTok também baixe vídeos do Instagram. O projeto está no repositório `galmeida58365-creator/claude`, branch `ccr-efb63353-ps8gf8`, pasta `baixar-tiktok/`. Leia primeiro `baixar-tiktok/PLANO-INSTAGRAM.md`, que tem o plano e os cuidados, e o `baixar-tiktok/LEIA-ME.md`.
>
> Faça primeiro a Fase 1 (programa do PC) e depois a Fase 2 (app Android), seguindo o plano. Não mude o nome do pacote do Android. A chave de assinatura `baixar-tiktok.p12` não está no repositório: vou te mandar o arquivo (ou o zip de backup do meu Google Drive, pasta `claude/Baixar TikTok`) e você coloca em `baixar-tiktok/android/` antes de gerar o APK. Se não tiver a chave, não gere o APK sem me avisar.
>
> Você provavelmente não vai conseguir testar o Instagram daí, então inclua a opção "Copiar detalhes do erro" do plano. Me diga com clareza o que testou e o que não testou. No fim, me mande o APK novo e o programa do PC atualizados.

Antes de colar, anexe o **`baixar-tiktok.p12`** na conversa. Para isso, baixe o zip do Drive, abra e pegue o arquivo em `baixar-tiktok/android/`. Ou peça para o Claude buscar o zip no seu Drive.
