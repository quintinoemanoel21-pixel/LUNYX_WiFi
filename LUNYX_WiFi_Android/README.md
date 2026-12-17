# LUNYX WiFi Android — v1.1.0

Aplicativo Android nativo em Kotlin + Jetpack Compose, com interface preta e azul.

## Funcionalidades incluídas
- Cadastro e login local no aparelho.
- Senhas de conta derivadas com PBKDF2-HMAC-SHA256 e salt aleatório.
- Sessão somente durante a execução (não mantém login automático).
- Busca de redes Wi-Fi próximas usando APIs oficiais do Android.
- Exibe SSID, intensidade do sinal e tipo de segurança anunciado.
- Diagnóstico visual básico e orientações de privacidade.

## Limitações importantes
- As contas são locais e ficam apenas neste aparelho. Não existe servidor, recuperação de senha, painel administrativo remoto ou sincronização.
- A busca de redes depende das permissões do Android, Wi-Fi ligado, serviços de localização conforme a versão do Android e das limitações de varredura do sistema.
- O aplicativo não lê, recupera, adivinha ou quebra senhas Wi-Fi. O Android não disponibiliza credenciais salvas para aplicativos comuns.
- Não é um APK compilado. É o projeto-fonte para abrir no Android Studio.

## Como compilar
1. Instale Android Studio atualizado e JDK 17.
2. Abra esta pasta no Android Studio.
3. Aguarde o Gradle Sync (requer internet para baixar dependências).
4. Execute em aparelho Android ou emulador.
5. Para gerar APK: Build > Build Bundle(s) / APK(s) > Build APK(s).

## Requisitos
- Android Studio compatível com Android Gradle Plugin 8.7.3
- JDK 17
- Android SDK 35
- Min SDK 26 (Android 8.0)

## Antes de uma publicação
Faça testes em diferentes aparelhos e versões do Android, revise a política de privacidade, configure assinatura de release e faça revisão de segurança. Para contas reais multiaparelho, será necessário integrar um backend de autenticação e banco de dados.


## Leitura de QR Code Wi-Fi (v1.2.0)

Na tela principal, use **Importar QR Code** e selecione uma imagem do QR Code
gerado pelo recurso de compartilhamento de Wi-Fi do Android. O app lê o formato
`WIFI:` e mostra o SSID, o tipo de segurança e a senha que estiver codificada
na própria imagem. A senha pode ser copiada.

O app não extrai senhas do sistema, não descobre senhas de redes próximas e não
tenta autenticar-se em redes. Não é necessária permissão de câmera: a imagem é
selecionada pelo seletor de arquivos/fotos do Android.
