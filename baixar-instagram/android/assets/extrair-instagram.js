// Roda dentro da página do Reel/post do Instagram, aberta no WebView do app.
// Devolve um destes:
//   {id, titulo, autor, capa, itens: [{tipo, urls, largura, altura}], diag}   achou o post
//   {erro: 'login', diag}                                                      pediu login
//   {diag}                                                                     ainda não achou
// Cada item é um vídeo (tipo "video") ou uma foto (tipo "foto"), com os
// endereços do melhor para o pior. Post comum: 1 item; carrossel: um por
// foto/vídeo, na ordem do post.
// O "diag" diz o que o script viu na página (sem senha nem cookies). Ele vai
// para o "Copiar detalhes do erro" do app.
//
// Ordem: 1) os dados JSON que a página traz embutidos, em qualquer
// profundidade: video_versions (vídeo já com som; pega o de maior largura),
// video_url (formato antigo), image_versions2 / display_resources (fotos);
// 2) o <video> tocando, se o endereço for https (blob: não serve). O plano C
// (endereços .mp4 que a página baixou) fica no Java, que é quem vê a rede.

var CHAVES_DIAG = ['video_versions', 'video_url', 'carousel_media', 'edge_sidecar_to_children',
  'image_versions2', 'display_url', 'display_resources',
  'xdt_api__v1__media__shortcode__web_info', 'shortcode_media', 'xdt_shortcode_media'];

function ehHttps(u) {
  return typeof u === 'string' && /^https:\/\//.test(u);
}

function codigoDoEndereco(caminho) {
  var m = /\/(?:reels?|p|tv)\/([\w-]+)/.exec(caminho || '');
  return m ? m[1] : '';
}

function codigoDaMidia(o) {
  var c = o.code || o.shortcode;
  return typeof c === 'string' ? c : '';
}

function temVideo(o) {
  return (Array.isArray(o.video_versions) && o.video_versions.length > 0) || ehHttps(o.video_url);
}

// Os filhos de um carrossel: carousel_media (formato atual) ou
// edge_sidecar_to_children (formato antigo).
function filhosDe(o) {
  if (Array.isArray(o.carousel_media)) return o.carousel_media;
  var arestas = o.edge_sidecar_to_children && o.edge_sidecar_to_children.edges;
  if (Array.isArray(arestas)) return arestas.map(function (a) { return a && a.node; });
  return null;
}

// Só é foto quando o próprio Instagram diz (uma cópia incompleta de um vídeo
// também tem a capa em image_versions2).
function ehFoto(o) {
  return o.media_type === 1 || o.is_video === false || o.__typename === 'GraphImage'
    || o.__typename === 'XDTGraphImage';
}

function pareceMidia(o) {
  if (temVideo(o) || filhosDe(o)) return true;
  return !!codigoDaMidia(o) && (o.media_type !== undefined || !!o.image_versions2
    || !!o.display_url || o.is_video !== undefined);
}

// Percorre um JSON inteiro (sem recursão, para não estourar a pilha) e
// guarda os objetos que parecem um post.
function acharMidias(raiz, midias, diag) {
  var pilha = [raiz];
  var passos = 0;
  while (pilha.length && passos < 500000) {
    var o = pilha.pop();
    passos++;
    if (!o || typeof o !== 'object') continue;
    if (Array.isArray(o)) {
      for (var i = 0; i < o.length; i++) if (o[i] && typeof o[i] === 'object') pilha.push(o[i]);
      continue;
    }
    if (pareceMidia(o)) midias.push(o);
    for (var k in o) {
      if (!Object.prototype.hasOwnProperty.call(o, k)) continue;
      if (CHAVES_DIAG.indexOf(k) >= 0) diag.chaves[k] = (diag.chaves[k] || 0) + 1;
      var v = o[k];
      if (v && typeof v === 'object') pilha.push(v);
    }
  }
}

function semRepetir(lista) {
  var vistos = {};
  return lista.filter(function (v) { return vistos[v.url] ? false : (vistos[v.url] = true); });
}

// Endereços do vídeo, da maior para a menor largura.
function enderecosDe(midia) {
  var versoes = (midia.video_versions || []).filter(function (v) { return v && ehHttps(v.url); });
  versoes.sort(function (a, b) {
    return ((b.width || 0) - (a.width || 0)) || ((b.height || 0) - (a.height || 0));
  });
  var lista = versoes.map(function (v) { return { url: v.url, largura: v.width || 0, altura: v.height || 0 }; });
  if (ehHttps(midia.video_url)) {
    var d = midia.dimensions || {};
    lista.push({ url: midia.video_url, largura: d.width || midia.original_width || 0,
                 altura: d.height || midia.original_height || 0 });
  }
  return semRepetir(lista);
}

// Endereços da foto, da maior para a menor.
function fotosDe(midia) {
  var lista = [];
  var cand = (midia.image_versions2 && midia.image_versions2.candidates) || [];
  var recursos = midia.display_resources || [];
  cand.concat(recursos).forEach(function (c) {
    if (c && ehHttps(c.url || c.src)) {
      lista.push({ url: c.url || c.src, largura: c.width || c.config_width || 0,
                   altura: c.height || c.config_height || 0 });
    }
  });
  lista.sort(function (a, b) { return (b.largura - a.largura) || (b.altura - a.altura); });
  if (ehHttps(midia.display_url)) {
    var d = midia.dimensions || {};
    lista.push({ url: midia.display_url, largura: d.width || midia.original_width || 0,
                 altura: d.height || midia.original_height || 0 });
  }
  return semRepetir(lista);
}

function item(tipo, enderecos) {
  return { tipo: tipo, urls: enderecos.map(function (v) { return v.url; }),
           largura: enderecos[0].largura, altura: enderecos[0].altura };
}

// Um filho de carrossel (ou um post simples) vira um item, ou null se ainda
// não dá para saber o que é.
function itemDe(m) {
  if (!m || typeof m !== 'object') return null;
  if (temVideo(m)) {
    var v = enderecosDe(m);
    if (v.length) return item('video', v);
  }
  if (ehFoto(m)) {
    var f = fotosDe(m);
    if (f.length) return item('foto', f);
  }
  return null;
}

function legendaDe(midia) {
  var c = midia.caption;
  if (c && typeof c.text === 'string') return c.text;
  var arestas = midia.edge_media_to_caption && midia.edge_media_to_caption.edges;
  if (arestas && arestas[0] && arestas[0].node) return arestas[0].node.text || '';
  return '';
}

function usuarioDe(midia) {
  var u = midia.user || midia.owner || {};
  return u.username || '';
}

function capaDe(midia) {
  var c = midia.image_versions2 && midia.image_versions2.candidates;
  if (c && c[0] && ehHttps(c[0].url)) return c[0].url;
  return ehHttps(midia.display_url) ? midia.display_url : '';
}

function lerDadosDaPagina(doc, diag) {
  var midias = [];
  var tags = doc.querySelectorAll('script[type="application/json"]');
  diag.jsonTags = tags.length;
  for (var i = 0; i < tags.length; i++) {
    var texto = tags[i].textContent || '';
    // Só abre os que podem ter um post: poupa tempo nas páginas grandes.
    if (!/video_versions|video_url|carousel_media|image_versions2|display_url|shortcode|"code"/.test(texto)) continue;
    try {
      acharMidias(JSON.parse(texto), midias, diag);
    } catch (e) {
      diag.jsonErros++;
    }
  }
  return midias;
}

// O mesmo post costuma aparecer várias vezes (às vezes incompleto). Junta as
// cópias do post certo, ou, se não der para saber o código, as de um post só.
function escolherPost(midias, alvo, diag) {
  var codigos = [];
  midias.forEach(function (m) {
    var c = codigoDaMidia(m);
    if (c && codigos.indexOf(c) < 0) codigos.push(c);
  });
  diag.codigos = codigos.slice(0, 8);
  diag.midias = midias.length;
  var doAlvo = midias.filter(function (m) { return alvo && codigoDaMidia(m) === alvo; });
  diag.achouAlvo = doAlvo.length > 0;
  if (doAlvo.length) return doAlvo;
  var comVideo = midias.filter(temVideo);
  var codigosComVideo = [];
  comVideo.forEach(function (m) {
    var c = codigoDaMidia(m);
    if (codigosComVideo.indexOf(c) < 0) codigosComVideo.push(c);
  });
  // Sem o código certo na página, só aceita se houver um único vídeo (para não
  // baixar um Reel sugerido no lugar do que a pessoa pediu).
  return codigosComVideo.length === 1 ? comVideo : [];
}

function resultado(post, alvo, diag) {
  var itens = null;
  var base = null;

  // Carrossel: pega a cópia com mais filhos que deu para entender.
  post.forEach(function (m) {
    var filhos = filhosDe(m);
    if (!filhos || !filhos.length) return;
    var lidos = filhos.map(itemDe);
    if (lidos.some(function (x) { return x === null; })) return; // cópia incompleta
    if (!itens || lidos.length > itens.length) { itens = lidos; base = m; }
  });
  if (!itens) {
    for (var i = 0; i < post.length && !itens; i++) {
      var unico = temVideo(post[i]) ? itemDe(post[i]) : null;
      if (unico) { itens = [unico]; base = post[i]; }
    }
  }
  if (!itens) {
    for (var j = 0; j < post.length && !itens; j++) {
      var foto = itemDe(post[j]);
      if (foto) { itens = [foto]; base = post[j]; }
    }
  }
  if (!itens) return null;

  var info = post.filter(function (m) { return legendaDe(m) || usuarioDe(m); })[0] || base;
  diag.itens = itens.map(function (x) { return x.tipo; }).join(',');
  diag.urls = itens.reduce(function (n, x) { return n + x.urls.length; }, 0);
  return {
    id: codigoDaMidia(base) || codigoDaMidia(info) || alvo,
    titulo: legendaDe(info) || legendaDe(base),
    autor: usuarioDe(info) || usuarioDe(base),
    capa: capaDe(base) || capaDe(info) || (itens[0].tipo === 'foto' ? itens[0].urls[0] : ''),
    itens: itens,
    diag: diag,
  };
}

function videoTocando(doc, diag) {
  var tags = doc.querySelectorAll('video');
  diag.videoTags = [];
  for (var i = 0; i < tags.length; i++) {
    var t = tags[i];
    var src = t.currentSrc || t.src || (t.querySelector('source') || {}).src || '';
    diag.videoTags.push(/^blob:/.test(src) ? 'blob' : ehHttps(src) ? 'https' : src ? 'outro' : 'vazio');
    if (ehHttps(src)) return { url: src, largura: t.videoWidth || 0, altura: t.videoHeight || 0 };
  }
  return null;
}

function extrair(doc, loc, alvo) {
  loc = loc || { pathname: '', href: '' };
  var caminho = loc.pathname || '';
  alvo = alvo || codigoDoEndereco(caminho);
  var diag = {
    pagina: String(loc.href || '').split('?')[0], alvo: alvo, jsonTags: 0, jsonErros: 0,
    chaves: {}, midias: 0, codigos: [], achouAlvo: false, itens: '', urls: 0, videoTags: [],
    pedeLogin: false, indisponivel: false,
  };

  if (/^\/(?:accounts\/login|challenge|two_factor)/.test(caminho)) {
    diag.pedeLogin = true;
    return { erro: 'login', diag: diag };
  }
  diag.pedeLogin = !!doc.querySelector('input[name="password"]');

  var post = escolherPost(lerDadosDaPagina(doc, diag), alvo, diag);
  if (post.length) {
    var r = resultado(post, alvo, diag);
    if (r) return r;
  }

  var v = videoTocando(doc, diag);
  if (v) {
    return { id: alvo, titulo: '', autor: '', capa: '', diag: diag,
             itens: [{ tipo: 'video', urls: [v.url], largura: v.largura, altura: v.altura }] };
  }
  var corpo = (doc.body && doc.body.innerText) || '';
  diag.indisponivel = /isn.t available|não está disponível|no está disponible/i.test(corpo.slice(0, 3000));
  return { diag: diag };
}

// No app, o Java põe este arquivo dentro de uma função e chama
// JSON.stringify(extrair(document, location, 'código')). Nos testes (Node), exporta as funções.
if (typeof module !== 'undefined' && module.exports) {
  module.exports = { extrair: extrair, enderecosDe: enderecosDe, fotosDe: fotosDe, codigoDoEndereco: codigoDoEndereco };
}
