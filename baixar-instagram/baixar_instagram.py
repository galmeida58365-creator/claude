"""Baixar Instagram

Cole o link de um Reel ou post do Instagram e ele é baixado sozinho, na melhor
qualidade disponível: vídeo, foto ou carrossel (todas as fotos e vídeos do
post). Também dá para só copiar o link (Compartilhar > Copiar link) que o
programa percebe e baixa.

Usa o yt-dlp (https://github.com/yt-dlp/yt-dlp) para falar com o Instagram e
o ffmpeg do pacote imageio-ffmpeg para juntar vídeo e som, que na melhor
qualidade o Instagram manda separados.
"""

import json
import os
import queue
import re
import shutil
import subprocess
import sys
import threading
import tkinter as tk
from pathlib import Path
from tkinter import filedialog, messagebox, ttk

try:
    import yt_dlp
except ImportError:  # avisado na tela ao abrir
    yt_dlp = None

try:
    import imageio_ffmpeg
except ImportError:  # sem ele o Instagram baixa a versão "pronta", de qualidade menor
    imageio_ffmpeg = None


ARQUIVO_CONFIG = Path.home() / ".baixar_instagram.json"
PASTA_PADRAO = Path.home() / "Downloads" / "Instagram"

# Qualquer endereço do Instagram dentro de um texto.
LINK_QUALQUER = re.compile(
    r"https?://(?:[\w-]+\.)*(?:instagram\.com|instagr\.am)/[^\s\"'<>]+",
    re.IGNORECASE,
)

# Instagram: Reels e posts (/reel/, /reels/, /p/, /tv/), com ou sem o nome
# do perfil antes (instagram.com/fulano/reel/...), e o encurtador instagr.am.
# Perfis, stories e páginas de áudio ficam de fora. O grupo "codigo" é o
# código do post, o mesmo em todos os jeitos de compartilhar o link.
LINK_INSTAGRAM = re.compile(
    r"""https?://(?:
        (?:www\.|m\.)?instagram\.com/(?:[\w.]+/)?(?:reels?|p|tv)/(?!audio/)
      | (?:www\.)?instagr\.am/(?:reels?|p|tv)/
    )(?P<codigo>[\w-]+)""",
    re.IGNORECASE | re.VERBOSE,
)

# Na melhor qualidade o vídeo e o som vêm separados (DASH) e o ffmpeg junta
# os dois num .mp4. Sem ffmpeg, fica com o melhor arquivo pronto. Na mesma
# resolução, prefere H.264 e AAC, que abrem em qualquer player do Windows.
FORMATO = "bv*+ba/b"
FORMATO_SEM_FFMPEG = "b"
ORDEM_FORMATOS = ["res", "vcodec:h264", "acodec:aac", "br"]
# O "title" é só "Video by fulano"; a legenda fica em "description". Num
# carrossel, cada item ganha a posição depois do código: "[código] 2.jpg".
NOME_ARQUIVO = "%(channel,uploader_id|instagram)s - %(description,title).70B [%(id)s]%(item& {}|)s.%(ext)s"
EXTENSOES_FOTO = {"image/jpeg": "jpg", "image/jpg": "jpg", "image/png": "png",
                  "image/webp": "webp", "image/heic": "heic", "image/heif": "heif"}

LOGIN_OPCOES = {"nenhum": "Nenhum", "firefox": "Firefox"}


def caminho_ffmpeg():
    """O ffmpeg que vem no pacote imageio-ffmpeg, ou None se não tiver."""
    if imageio_ffmpeg is None:
        return None
    try:
        return imageio_ffmpeg.get_ffmpeg_exe()
    except Exception:
        return None


def achar_links(texto):
    """Links do Instagram no texto, na ordem, sem repetir."""
    links = []
    for link in LINK_QUALQUER.findall(texto or ""):
        link = link.rstrip(".,;:!?)]}")
        if link not in links:
            links.append(link)
    return links


def eh_link_de_video(link):
    return LINK_INSTAGRAM.match(link) is not None


def chave_do_link(link):
    """Mesmo vídeo com ?igsh=... etc. conta uma vez só.

    Vale só o código do post: /reel/X, /p/X e /fulano/reel/X são o mesmo
    vídeo. O código diferencia maiúsculas de minúsculas.
    """
    achou = LINK_INSTAGRAM.match(link)
    if achou:
        return achou.group("codigo")
    return link.split("?", 1)[0].split("#", 1)[0].rstrip("/")


class ErroAmigavel(Exception):
    """Erro com uma mensagem pronta para mostrar na tela."""


def traduzir_erro(erro, com_login=False):
    texto = str(erro)
    minusculo = texto.lower()
    if "firefox" in minusculo and ("could not find" in minusculo or "cookies database" in minusculo):
        return ("Não achei o Firefox neste computador. Instale o Firefox e entre no "
                "Instagram nele, ou escolha \"Login do Instagram: Nenhum\".")
    if "private" in minusculo:
        return "Vídeo privado: só o dono (e quem ele aprovou) consegue ver."
    if "there is no video" in minusculo or "no video formats" in minusculo:
        return "Não achei foto nem vídeo nesse post."
    if ("login" in minusculo or "log in" in minusculo or "logged-in" in minusculo
            or "cookies" in minusculo or "18 years" in minusculo):
        if not com_login:
            return ("O Instagram pediu login para este vídeo. Entre no Instagram pelo "
                    "Firefox e escolha \"Login do Instagram: Firefox\" aqui embaixo.")
        return ("O Instagram pediu login mesmo com o Firefox. Abra o instagram.com no "
                "Firefox, confira se você está logado e se o vídeo abre lá, e tente de novo.")
    if "not available" in minusculo or "404" in minusculo or "removed" in minusculo:
        return "Vídeo não encontrado: pode ter sido apagado ou o link está incompleto."
    if "unable to extract" in minusculo or "unsupported url" in minusculo:
        return ("O Instagram mudou alguma coisa. Feche o programa e abra de novo pelo "
                "arquivo Abrir-Baixar-Instagram.bat: ele atualiza o yt-dlp, que costuma resolver.")
    if "429" in minusculo or "rate-limit" in minusculo or "too many requests" in minusculo:
        return "O Instagram pediu uma pausa (muitos pedidos seguidos). Espere alguns minutos."
    if any(p in minusculo for p in ("timed out", "connection", "network", "getaddrinfo", "resolve")):
        return "Sem conexão com o Instagram. Confira a internet e tente de novo."
    texto = re.sub(r"^ERROR:\s*", "", texto)
    texto = re.sub(r"^\[[^\]]+\]\s*[\w-]+:\s*", "", texto)
    return texto[:300]


class LogSilencioso:
    """Engole as mensagens do yt-dlp; os erros chegam como exceção."""

    def debug(self, msg):
        pass

    def info(self, msg):
        pass

    def warning(self, msg):
        pass

    def error(self, msg):
        pass


def opcoes_de_formato(login):
    """Formato (com ou sem ffmpeg) e login."""
    opcoes = {"format_sort": ORDEM_FORMATOS}
    ffmpeg = caminho_ffmpeg()
    if ffmpeg:
        opcoes["format"] = FORMATO
        opcoes["ffmpeg_location"] = ffmpeg
        opcoes["merge_output_format"] = "mp4"
    else:
        opcoes["format"] = FORMATO_SEM_FFMPEG
    if login == "firefox":
        opcoes["cookiesfrombrowser"] = ("firefox",)
    return opcoes


def melhor_foto(item):
    """A maior versão da foto (o yt-dlp põe as fotos do post em "thumbnails")."""
    fotos = [t for t in item.get("thumbnails") or [] if t.get("url")]
    if not fotos:
        return None
    return max(fotos, key=lambda t: (t.get("width") or 0) * (t.get("height") or 0))


def eh_video(item):
    return any(f.get("vcodec") != "none" for f in item.get("formats") or [])


def baixar_foto(ydl, item):
    """Baixa a foto de um item e devolve o caminho do arquivo."""
    foto = melhor_foto(item)
    if not foto:
        raise ErroAmigavel("Não achei a foto nesse post.")
    for ext in sorted(set(EXTENSOES_FOTO.values())):  # já baixada antes?
        existente = Path(ydl.prepare_filename({**item, "ext": ext}))
        if existente.exists():
            return existente
    pedido = yt_dlp.networking.Request(foto["url"], headers={
        "Referer": "https://www.instagram.com/", "Accept": "image/jpeg,image/*;q=0.8"})
    with ydl.urlopen(pedido) as resposta:
        tipo = (resposta.headers.get("Content-Type") or "").split(";")[0].strip().lower()
        ext = EXTENSOES_FOTO.get(tipo) or yt_dlp.utils.determine_ext(foto["url"], "jpg")
        if ext not in EXTENSOES_FOTO.values():
            ext = "jpg"
        caminho = Path(ydl.prepare_filename({**item, "ext": ext}))
        parcial = caminho.with_name(caminho.name + ".part")
        with open(parcial, "wb") as arquivo:
            shutil.copyfileobj(resposta, arquivo)
    parcial.replace(caminho)
    return caminho


def resumo(fotos, videos, info_video=None):
    """"Foto", "Vídeo · 1080p", "3 fotos e 2 vídeos"..."""
    if fotos + videos == 1:
        if fotos:
            return "Foto"
        q = qualidade(info_video or {})
        return f"Vídeo · {q}" if q else "Vídeo"
    partes = []
    if fotos:
        partes.append("1 foto" if fotos == 1 else f"{fotos} fotos")
    if videos:
        partes.append("1 vídeo" if videos == 1 else f"{videos} vídeos")
    return " e ".join(partes)


def baixar_post(link, pasta, avisar, login="nenhum"):
    """Baixa tudo do post: o vídeo, a foto, ou cada item do carrossel.

    Devolve (arquivos, info, resumo). avisar(texto) recebe o andamento
    ("Baixando 2 de 5 · 42%"...). Roda fora da tela, numa thread própria.
    login: "nenhum" ou "firefox".
    """
    formato = opcoes_de_formato(login)
    com_login = "cookiesfrombrowser" in formato
    parte = [""]  # "2 de 5 · " enquanto baixa um carrossel

    def andamento(d):
        if d.get("status") == "downloading":
            total = d.get("total_bytes") or d.get("total_bytes_estimate")
            feito = d.get("downloaded_bytes") or 0
            if total:
                avisar(f"Baixando {parte[0]}{min(feito * 100 // total, 99)}%")
            else:
                avisar(f"Baixando {parte[0]}{feito / 1_048_576:.1f} MB")
        elif d.get("status") == "finished":
            avisar(f"Finalizando {parte[0]}".rstrip(" ·") + "...")

    opcoes = {
        **formato,
        "outtmpl": {"default": str(Path(pasta) / NOME_ARQUIVO)},
        "windowsfilenames": True,
        "noplaylist": True,
        "overwrites": False,
        "ignore_no_formats_error": True,  # post de foto: sem vídeo não é erro
        "retries": 5,
        "fragment_retries": 5,
        "socket_timeout": 30,
        "quiet": True,
        "no_warnings": True,
        "noprogress": True,
        "logger": LogSilencioso(),
        "progress_hooks": [andamento],
    }

    achou = LINK_INSTAGRAM.match(link)
    codigo = achou.group("codigo") if achou else None
    Path(pasta).mkdir(parents=True, exist_ok=True)
    with yt_dlp.YoutubeDL(opcoes) as ydl:
        avisar("Procurando o post...")
        try:
            info = ydl.extract_info(link, download=False)
        except yt_dlp.utils.DownloadError as erro:
            raise ErroAmigavel(traduzir_erro(erro, com_login)) from erro

        entradas = list(info.get("entries") or []) if "entries" in info else [info]
        entradas = [e for e in entradas if e]
        if not entradas:
            raise ErroAmigavel("Não achei foto nem vídeo nesse post.")

        arquivos, falhas = [], []
        fotos = videos = 0
        info_video = None
        for n, entrada in enumerate(entradas, 1):
            item = dict(entrada)
            item["id"] = codigo or item.get("id") or info.get("id")
            if len(entradas) > 1:
                item["item"] = n
                parte[0] = f"{n} de {len(entradas)} · "
            try:
                if eh_video(item):
                    avisar(f"Baixando {parte[0]}".rstrip(" ·") + "...")
                    feito = ydl.process_ie_result(item, download=True)
                    baixados = feito.get("requested_downloads") or [{}]
                    arquivos.append(Path(baixados[-1].get("filepath") or ydl.prepare_filename(feito)))
                    videos += 1
                    info_video = feito
                elif melhor_foto(item):
                    avisar(f"Baixando {parte[0]}foto".strip() + "...")
                    arquivos.append(baixar_foto(ydl, item))
                    fotos += 1
                else:
                    falhas.append("Não achei foto nem vídeo nesse post.")
            except ErroAmigavel as erro:
                falhas.append(str(erro))
            except yt_dlp.utils.DownloadError as erro:
                falhas.append(traduzir_erro(erro, com_login))
            except Exception as erro:  # um item ruim não perde os outros
                falhas.append(traduzir_erro(erro, com_login))

        if not arquivos:
            raise ErroAmigavel(falhas[0] if falhas else "Não consegui baixar nada desse post.")
        texto = resumo(fotos, videos, info_video)
        if falhas:
            texto += f" · faltou {len(falhas)}: {falhas[0]}"
        return arquivos, info, texto


def titulo_do_post(info, caminho):
    """O que mostrar na lista: a legenda (o "title" é só "Video by fulano")."""
    legenda = (info.get("description") or "").strip().split("\n", 1)[0].strip()
    dono = info.get("channel") or info.get("uploader_id") or ""
    if legenda:
        return f"{dono} - {legenda[:90]}" if dono else legenda[:90]
    return (info.get("title") or "").strip() or caminho.name


def qualidade(info):
    """'1080p' para um vídeo 1080x1920 (o lado menor, como se costuma falar)."""
    lados = [n for n in (info.get("width"), info.get("height")) if n]
    return f"{min(lados)}p" if lados else ""


def abrir_no_sistema(caminho):
    caminho = str(caminho)
    if sys.platform.startswith("win"):
        os.startfile(caminho)  # noqa: S606 - abre a pasta/vídeo do próprio usuário
    elif sys.platform == "darwin":
        subprocess.Popen(["open", caminho])
    else:
        subprocess.Popen(["xdg-open", caminho])


class App:
    def __init__(self, raiz):
        self.raiz = raiz
        self.config = self.ler_config()
        self.pasta = tk.StringVar(value=self.config.get("pasta") or str(PASTA_PADRAO))
        self.vigiar = tk.BooleanVar(value=self.config.get("vigiar", True))
        login = self.config.get("login_instagram", "nenhum")
        self.login = tk.StringVar(value=LOGIN_OPCOES.get(login, LOGIN_OPCOES["nenhum"]))
        self.link = tk.StringVar()

        self.fila = queue.Queue()            # links esperando para baixar
        self.recados = queue.Queue()         # recados da thread de download para a tela
        self.ja_pedidos = set()              # chaves dos links já colocados na fila
        self.arquivos = {}                   # linha da lista -> arquivo baixado
        self.ultima_area = self.ler_area_de_transferencia()  # o que já estava copiado não baixa

        self.montar_tela()
        threading.Thread(target=self.trabalhar, daemon=True).start()
        self.raiz.after(100, self.ler_recados)
        self.raiz.after(800, self.olhar_area_de_transferencia)
        self.raiz.protocol("WM_DELETE_WINDOW", self.fechar)

        if yt_dlp is None:
            messagebox.showerror(
                "Falta o yt-dlp",
                "O programa precisa do yt-dlp para baixar os vídeos.\n\n"
                "Abra pelo arquivo Abrir-Baixar-Instagram.bat (ele instala sozinho) "
                "ou rode no terminal:\n\npython -m pip install -U yt-dlp",
            )

    # ---------- tela ----------

    def montar_tela(self):
        r = self.raiz
        r.title("Baixar Instagram")
        r.geometry("720x480")
        r.minsize(520, 360)

        estilo = ttk.Style()
        if "vista" in estilo.theme_names():
            estilo.theme_use("vista")
        elif "clam" in estilo.theme_names():
            estilo.theme_use("clam")
        estilo.configure("Grande.TButton", padding=(14, 6))
        estilo.configure("Treeview", rowheight=26)

        corpo = ttk.Frame(r, padding=14)
        corpo.pack(fill="both", expand=True)

        ttk.Label(corpo, text="Cole o link do Reel ou do post do Instagram (vídeo, foto ou carrossel):",
                  font=("Segoe UI", 11)).pack(anchor="w")

        linha = ttk.Frame(corpo)
        linha.pack(fill="x", pady=(6, 4))
        self.campo = ttk.Entry(linha, textvariable=self.link, font=("Segoe UI", 11))
        self.campo.pack(side="left", fill="x", expand=True, ipady=4)
        self.campo.bind("<<Paste>>", lambda e: self.raiz.after(50, self.pegar_do_campo))
        self.campo.bind("<Return>", lambda e: self.pegar_do_campo(avisar_se_vazio=True))
        ttk.Button(linha, text="Colar e baixar", style="Grande.TButton",
                   command=self.colar_e_baixar).pack(side="left", padx=(8, 0))

        ttk.Checkbutton(
            corpo, variable=self.vigiar, command=self.salvar_config,
            text="Baixar sozinho quando eu copiar um link do Instagram (Compartilhar > Copiar link)",
        ).pack(anchor="w", pady=(2, 4))

        linha_login = ttk.Frame(corpo)
        linha_login.pack(fill="x", pady=(0, 10))
        ttk.Label(linha_login, text="Login do Instagram:").pack(side="left")
        escolha = ttk.Combobox(linha_login, textvariable=self.login, state="readonly", width=10,
                               values=list(LOGIN_OPCOES.values()))
        escolha.pack(side="left", padx=6)
        escolha.bind("<<ComboboxSelected>>", lambda e: self.salvar_config())
        ttk.Label(linha_login, foreground="#777",
                  text="Firefox: usa a conta em que você já entrou no Instagram pelo Firefox.").pack(side="left")

        caixa = ttk.Frame(corpo)
        caixa.pack(fill="both", expand=True)
        colunas = ("video", "situacao")
        self.lista = ttk.Treeview(caixa, columns=colunas, show="headings", selectmode="browse", height=6)
        self.lista.heading("video", text="Post")
        self.lista.heading("situacao", text="Situação")
        self.lista.column("video", width=430, anchor="w")
        self.lista.column("situacao", width=220, anchor="w")
        self.lista.tag_configure("ok", foreground="#1a7f37")
        self.lista.tag_configure("erro", foreground="#c62828")
        self.lista.bind("<Double-1>", self.abrir_item)
        rolagem = ttk.Scrollbar(caixa, orient="vertical", command=self.lista.yview)
        self.lista.configure(yscrollcommand=rolagem.set)
        rolagem.pack(side="right", fill="y")
        self.lista.pack(side="left", fill="both", expand=True)

        rodape = ttk.Frame(corpo)
        rodape.pack(fill="x", pady=(10, 0))
        ttk.Label(rodape, text="Salvar em:").pack(side="left")
        ttk.Label(rodape, textvariable=self.pasta, foreground="#555").pack(side="left", padx=6)
        ttk.Button(rodape, text="Abrir pasta", command=self.abrir_pasta).pack(side="right")
        ttk.Button(rodape, text="Trocar pasta", command=self.trocar_pasta).pack(side="right", padx=6)

        ttk.Label(corpo, text="Dica: clique duas vezes num item baixado para abrir (no carrossel, abre o primeiro).",
                  foreground="#777").pack(anchor="w", pady=(6, 0))
        self.campo.focus_set()

    # ---------- receber links ----------

    def colar_e_baixar(self):
        texto = self.ler_area_de_transferencia()
        if not achar_links(texto):
            messagebox.showinfo("Nenhum link", "Não achei um link do Instagram copiado.\n\n"
                                "No Instagram, toque em Compartilhar > Copiar link e tente de novo.")
            return
        self.ultima_area = texto
        self.receber_texto(texto)

    def pegar_do_campo(self, avisar_se_vazio=False):
        texto = self.link.get()
        if achar_links(texto):
            self.link.set("")
            self.receber_texto(texto)
        elif avisar_se_vazio and texto.strip():
            messagebox.showinfo("Link não reconhecido", "Isso não parece um link do Instagram.")

    def olhar_area_de_transferencia(self):
        if self.vigiar.get():
            texto = self.ler_area_de_transferencia()
            if texto != self.ultima_area:
                self.ultima_area = texto
                links = [l for l in achar_links(texto) if eh_link_de_video(l)]
                if links:
                    self.receber_texto(texto, so_videos=True)
        self.raiz.after(800, self.olhar_area_de_transferencia)

    def receber_texto(self, texto, so_videos=False):
        for link in achar_links(texto):
            if not eh_link_de_video(link):
                if not so_videos:
                    self.lista.insert("", 0, values=(link, "Não é link de Reel/post (perfil ou stories?)"),
                                      tags=("erro",))
                continue
            chave = chave_do_link(link)
            if chave in self.ja_pedidos:
                continue
            self.ja_pedidos.add(chave)
            item = self.lista.insert("", 0, values=(link, "Na fila"))
            self.fila.put((item, link, chave))

    def ler_area_de_transferencia(self):
        try:
            return self.raiz.clipboard_get()
        except tk.TclError:  # área vazia ou com imagem
            return ""

    # ---------- baixar (thread) ----------

    def trabalhar(self):
        while True:
            item, link, chave = self.fila.get()
            if yt_dlp is None:
                self.recados.put(("erro", item, "Falta instalar o yt-dlp", chave))
                continue
            try:
                arquivos, info, texto = baixar_post(
                    link, self.pasta.get(),
                    lambda texto, item=item: self.recados.put(("andamento", item, texto, None)),
                    login=self.login_escolhido(),
                )
                titulo = titulo_do_post(info, arquivos[0])
                self.recados.put(("ok", item, (titulo, arquivos[0], texto), chave))
            except ErroAmigavel as erro:
                self.recados.put(("erro", item, str(erro), chave))
            except Exception as erro:  # nunca deixar a fila parar
                self.recados.put(("erro", item, traduzir_erro(erro), chave))

    def ler_recados(self):
        try:
            while True:
                tipo, item, dado, chave = self.recados.get_nowait()
                if not self.lista.exists(item):
                    continue
                video = self.lista.set(item, "video")
                if tipo == "andamento":
                    self.lista.item(item, values=(video, dado))
                elif tipo == "ok":
                    titulo, caminho, texto = dado
                    self.arquivos[item] = caminho
                    situacao = f"Baixado ✓ ({texto})" if texto else "Baixado ✓"
                    self.lista.item(item, values=(titulo, situacao), tags=("ok",))
                else:
                    self.ja_pedidos.discard(chave)  # deixa tentar de novo
                    self.lista.item(item, values=(video, "Erro: " + dado), tags=("erro",))
        except queue.Empty:
            pass
        self.raiz.after(100, self.ler_recados)

    # ---------- botões ----------

    def abrir_item(self, _evento):
        item = self.lista.focus()
        if item in self.arquivos and self.arquivos[item].exists():
            abrir_no_sistema(self.arquivos[item])
        elif item:
            situacao = self.lista.set(item, "situacao")
            if situacao.startswith("Erro"):
                messagebox.showinfo("Detalhes", situacao)

    def abrir_pasta(self):
        pasta = Path(self.pasta.get())
        pasta.mkdir(parents=True, exist_ok=True)
        abrir_no_sistema(pasta)

    def trocar_pasta(self):
        nova = filedialog.askdirectory(initialdir=self.pasta.get(), title="Onde salvar os vídeos?")
        if nova:
            self.pasta.set(nova)
            self.salvar_config()

    # ---------- configuração ----------

    def ler_config(self):
        try:
            return json.loads(ARQUIVO_CONFIG.read_text(encoding="utf-8"))
        except (OSError, ValueError):
            return {}

    def login_escolhido(self):
        """"nenhum" ou "firefox", a partir do que aparece na caixa de escolha."""
        texto = self.login.get()
        return next((chave for chave, nome in LOGIN_OPCOES.items() if nome == texto), "nenhum")

    def salvar_config(self):
        try:
            ARQUIVO_CONFIG.write_text(
                json.dumps({"pasta": self.pasta.get(), "vigiar": self.vigiar.get(),
                            "login_instagram": self.login_escolhido()}),
                encoding="utf-8",
            )
        except OSError:
            pass

    def fechar(self):
        baixando = any(
            self.lista.set(i, "situacao").startswith(("Na fila", "Procurando", "Baixando", "Finalizando"))
            for i in self.lista.get_children()
        )
        if baixando and not messagebox.askyesno("Fechar?", "Ainda tem vídeo baixando. Fechar mesmo assim?"):
            return
        self.salvar_config()
        self.raiz.destroy()


def main():
    if sys.platform.startswith("win"):
        try:  # letras nítidas em telas com zoom
            import ctypes
            ctypes.windll.shcore.SetProcessDpiAwareness(1)
        except Exception:
            pass
    raiz = tk.Tk()
    App(raiz)
    raiz.mainloop()


if __name__ == "__main__":
    main()
