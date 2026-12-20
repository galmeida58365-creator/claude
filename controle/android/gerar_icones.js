// Desenha os ícones do app (res/mipmap-*) com o Chromium do Playwright.
// Uso: node gerar_icones.js   (precisa do pacote playwright)
const { chromium } = require(process.env.PLAYWRIGHT || "playwright");
const fs = require("fs");
const path = require("path");

const DENSIDADES = { mdpi: 1, hdpi: 1.5, xhdpi: 2, xxhdpi: 3, xxxhdpi: 4 };

// Um direcional azul com o OK no meio, num quadrado de 108 unidades.
function desenho(fundo) {
  return `
    <defs>
      <linearGradient id="g" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#5A97FF"/><stop offset="1" stop-color="#2F6BEA"/></linearGradient>
      <linearGradient id="a" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#2B3240"/><stop offset="1" stop-color="#1B2029"/></linearGradient>
    </defs>
    ${fundo ? '<rect x="14" y="14" width="80" height="80" rx="18" fill="#141922"/>' : ""}
    <circle cx="54" cy="54" r="27" fill="url(#a)" stroke="#39414F" stroke-width="1"/>
    <path d="M49.5 36.5l4.5-4.5 4.5 4.5z M49.5 71.5l4.5 4.5 4.5-4.5z M36.5 49.5l-4.5 4.5 4.5 4.5z M71.5 49.5l4.5 4.5-4.5 4.5z" fill="#C9D1DF"/>
    <circle cx="54" cy="54" r="12.5" fill="url(#g)"/>`;
}

(async () => {
  const b = await chromium.launch();
  const p = await b.newPage();
  for (const [nome, f] of Object.entries(DENSIDADES)) {
    const dir = path.join(__dirname, "res", `mipmap-${nome}`);
    fs.mkdirSync(dir, { recursive: true });
    for (const [arquivo, dp, fundo, viewBox] of [
      ["ic_launcher.png", 48, true, "14 14 80 80"],
      ["ic_launcher_frente.png", 108, false, "0 0 108 108"],
    ]) {
      const px = Math.round(dp * f);
      await p.setViewportSize({ width: px, height: px });
      await p.setContent(`<html><body style="margin:0;background:transparent">
        <svg xmlns="http://www.w3.org/2000/svg" width="${px}" height="${px}" viewBox="${viewBox}">${desenho(fundo)}</svg></body></html>`);
      await p.screenshot({ path: path.join(dir, arquivo), omitBackground: true });
    }
  }
  await b.close();
  console.log("Ícones gerados em res/mipmap-*");
})();
