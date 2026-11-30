# Controle Remoto (infravermelho)

App Android sem anúncios e sem internet que controla as TVs LG e Samsung (inclusive as que não são Smart) pelo emissor infravermelho do celular. Precisa de um celular com emissor IR (ex.: Xiaomi, Redmi, POCO).

## Instalar

1. Copie `dist/ControleRemoto.apk` para o celular e abra o arquivo.
2. Se pedir, permita "Instalar apps desconhecidos" para o app que abriu o arquivo (Arquivos, Chrome etc.).
3. Abra o **Controle Remoto**, escolha **TV LG** ou **TV Samsung** no topo e aponte a parte de cima do celular para a TV.

Volume, canal e setas repetem enquanto o dedo fica em cima.

## Gerar o APK de novo

```sh
controle-remoto/build.sh
```

Usa as mesmas ferramentas do app Caixa do Mês (baixadas em `android/.ferramentas`). A chave `controle-remoto/controle-remoto.p12` é criada na primeira vez e não vai para o repositório. Guarde a chave para poder instalar versões novas por cima.

## Códigos

Os códigos ficam em `assets/index.html` (objeto `TVS`):

- **LG**: protocolo NEC, endereço `0x04`. Liga/desliga = `20DF10EF`.
- **Samsung**: protocolo Samsung32, endereço `0x07`. Liga/desliga = `E0E040BF`.

Os dois usam portadora de 38 kHz.
