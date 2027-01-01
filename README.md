# Baixador de Vídeos

Aplicativo Android livre e de código aberto para baixar vídeos a partir de um
link. Cole o link de um vídeo ou de uma página com vários vídeos, veja a
prévia e o nome, escolha a qualidade e baixe para
`Downloads/Baixador de Vídeos`.

- **Versão atual:** 1.5.0 (versionCode 11)
- **Pacote:** `br.lucas.baixador`
- **Android:** 10 ou mais novo (minSdk 29, targetSdk 34)
- **Licença:** GPL-3.0-or-later (veja [LICENSE](LICENSE))
- **Sem anúncios, sem rastreio, sem dependências proprietárias** — só Java e
  as APIs do Android.

## Recursos

- Baixar um vídeo ou **todos os vídeos da página** colada (listagem/canal),
  com prévia, nome e marcação individual, em fila em segundo plano com
  notificação de progresso e cancelar.
- Arquivos diretos (MP4/WebM) e transmissões HLS (`.m3u8`), com validação do
  conteúdo antes de guardar — nada de playlist salva como se fosse vídeo.
- Qualidade à escolha: melhor disponível, até 720p, até 480p ou menor.
- **Histórico de baixados** com envio/compartilhamento em lotes de até 10;
  os enviados saem do histórico até zerar (o arquivo continua em Downloads).
- Submenu inferior de vidro transparente: Início, Histórico e Configurações.
- Português, English e Español (ou seguir o sistema); temas claro/escuro e
  cores dinâmicas do aparelho.
- Aviso de responsabilidade na instalação e nas Configurações.

## Limites honestos

Vídeos que exigem login, têm proteção DRM ou ficam escondidos atrás de
JavaScript pesado podem não baixar. Baixe somente conteúdo que você tem
autorização para baixar e respeite as regras de cada site — os direitos
autorais pertencem aos donos do conteúdo.

## Compilar

Requer JDK 17 e o Android SDK (build-tools e platform `android-34`).
Não usa Gradle: o script chama `aapt2`, `javac` e `d8` direto.

```sh
export ANDROID_SDK_ROOT=/caminho/do/android-sdk
./compilar.sh
```

Sem chave de assinatura, o resultado é `build/sem-assinatura.apk`.
Para gerar o APK assinado com a sua chave:

```sh
export KEYSTORE=/caminho/da/sua-chave.keystore
export KEYSTORE_PASS='sua-senha'
./compilar.sh
```

A chave de assinatura das versões oficiais **não** faz parte deste
repositório (veja o `.gitignore`).

## Estrutura

- `app/src/main/java/br/lucas/baixador/` — código-fonte Java
- `app/src/main/res/` — textos em português, inglês e espanhol e ícone
- `fastlane/metadata/android/` — título, descrições, ícone, capturas de tela
  e changelog (pt-BR e en-US), no formato usado pelo F-Droid
- `compilar.sh` — compilação sem Gradle
