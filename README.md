# Baixador de Vídeos

Aplicativo Android em português brasileiro: cola o link, busca, escolhe a qualidade e baixa.

Feito para o Lucas dos Santos Soares ([@lucasdssoaresrs no TikTok](https://www.tiktok.com/@lucasdssoaresrs) e [no Instagram](https://www.instagram.com/lucasdssoaresrs)).

## O que ele faz

- Tela de boas-vindas em português e permissão de notificações ao abrir.
- Colar link copiado, limpar e receber link compartilhado de outro aplicativo.
- Buscar o arquivo do vídeo na página (como celular e como computador).
- Mostrar prévia com miniatura e nome do vídeo antes de baixar.
- Listar as qualidades encontradas, sem duplicadas, com tamanho quando o site mostra.
- Baixar MP4/WebM direto e transmissão HLS, com progresso, velocidade e cancelar.
- Salvar em **Downloads** já com o nome do vídeo (e a qualidade quando conhecida).
- Assistir, compartilhar o arquivo e enviar para o Muse: se o aplicativo Muse estiver instalado, o vídeo vai direto para ele; se não estiver, aparece o convite para baixar o Muse na loja do aparelho.
- Ícones do TikTok e do Instagram em destaque, abrindo direto os perfis do Lucas.
- Botão **Procurar atualizações**, que confere a versão mais recente publicada neste repositório.
- Mensagem detalhada do que mudou ao atualizar.
- Botão de **feedback ao desenvolvedor**, com consentimento claro sobre as informações do aparelho enviadas (versão do aplicativo, fabricante/modelo, Android, idioma, tela, memória e espaço livre — sem nome, conta, localização nem dado pessoal).
- Instância única: compartilhar um link com o aplicativo já aberto reaproveita a mesma tela.

## Limites honestos

- Vídeo com login ou proteção DRM pode não baixar.
- Site que esconde o arquivo atrás de JavaScript pesado pode não entregar opção de download nem miniatura.
- Nada é publicado ou enviado sem confirmação da pessoa que usa.

## Versão

1.2.0 (versionCode 3), pacote `br.lucas.baixador`, Android 10 (API 29) ou mais novo, targetSdk 34.

Baixe o APK na página de [releases](https://github.com/leaozinho01/baixador-de-videos/releases).

## Compilar

Requer JDK 17 e Android SDK (build-tools e plataforma android-34). Ajuste os caminhos em `compilar.sh` e rode:

```bash
./compilar.sh
```

A assinatura usa a sua própria chave: defina `BAIXADOR_KEYSTORE`, `BAIXADOR_KS_PASS` e `BAIXADOR_KEY_PASS` no ambiente. Nenhuma chave faz parte deste repositório.

## Licença

GPL-3.0-or-later. Veja o arquivo [LICENSE](LICENSE).
