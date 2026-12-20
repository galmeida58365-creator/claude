# Controle Remoto (LG, Samsung e HTV)

Um app só, sem anúncios, para as TVs LG e Samsung (infravermelho) e para o HTV 8 (Wi‑Fi ou infravermelho).
Junta o "Controle Remoto 1.1" (LG/Samsung, branch `ccr-3edd6dee-oemvqr`) com o "Controle HTV 1.0".

**Instalar:** copie `dist/Controle.apk` para o celular e abra. Ele instala **por cima do Controle HTV** (mesma assinatura).
O app antigo "Controle Remoto" (só LG/Samsung) pode ser desinstalado: está tudo neste.

## Abas
- **Casa:** os três aparelhos com Liga/desliga, Mudo e Volume na mão. Tocar no nome abre o controle completo.
- **LG** e **Samsung:** infravermelho (precisa de celular com emissor IR, como Xiaomi/Redmi/POCO). Setas, OK, Voltar, Menu, Sair, Volume, Canal, Fonte, Info, Canal anterior e números.
- **HTV:** chave **Wi‑Fi / Infra** no topo.
  - Wi‑Fi: tudo do Controle HTV 1.0 (conecta sozinho, teclado que digita na TV, mídia).
  - Infra: aponta o celular para o HTV. Serve quando o Wi‑Fi não está ajudando e também **liga o HTV** quando ele está desligado.

Em todas as abas: modo Deslizar, segurar para repetir, vibração e os botões de volume do celular controlando o aparelho aberto.

## Códigos infravermelho (em `app/index.html`, objeto `TVS`)
| Aparelho | Protocolo | Endereço | Liga/desliga |
|---|---|---|---|
| LG | NEC | `04 FB` | `08` (= `20DF10EF`) |
| Samsung | Samsung32 | `07 07` | `02` (= `E0E040BF`) |
| HTV | NEC estendido | `80 FF` | `0A` |

Todos a 38 kHz. Os do HTV vêm do banco público Flipper-IRDB (`Cable_Boxes/Starcom/Starcom_9947_HD.ir`). Na HTV 8 o Liga/desliga
funciona; o Voltar é o `1C` (o `40` liga o modo mouse). O Menu desse controle (`1A`) fazia "voltar" e o volume não funcionava: Menu, volume e Início ficaram sem código.

**Botão sem código no modo Infra vai pelo Wi‑Fi** (se o HTV estiver conectado). Para achar o código certo:
⚙ Ajustes › **Ajustar botões do HTV (Infra)** → escolha o botão → "Testar o próximo" até o HTV responder → Salvar.
O código de desligar (0x0A) é pulado na busca. Os códigos salvos ficam no celular.

## HTV pelo Wi‑Fi (protocolo tirado do APK original `com.mobile.hcontrol` 1.0.3)
UDP. O celular escuta na porta **5555** e manda para o HTV na **6666**. Pacotes de 1024 bytes, inteiros big-endian:
`[0] [IP do celular, invertido] [comando] [tecla] [meta]`

| Comando | O que faz | Resposta do HTV |
|---|---|---|
| 100 | procurar (broadcast) | 104 |
| 101 | "você está aí?" | 105 |
| 102 | apertar tecla (código `KeyEvent` do Android; meta 1048576 = maiúscula) | — |

## Gerar o APK de novo
```
controle/android/build.sh
```
A tela fica em `app/index.html`; o Wi‑Fi em `android/src/br/controlehtv/app/Conexao.java`; o infravermelho e a ponte em `MainActivity.java`.
A chave `android/controle-htv.p12` não vai para o repositório: sem ela, a próxima versão não instala por cima (precisa desinstalar antes).
