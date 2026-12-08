# Appdroid Auto

App Android que toca vídeos salvos no celular na tela da central multimídia pelo Android Auto (cabo ou sem fio). O som sai pelos alto-falantes do carro. Por padrão o vídeo pausa quando o carro começa a andar. No app do celular há a opção "Tocar vídeo com o carro em movimento" para quem tem a tela fora da visão do motorista.

## Baixar o APK

Cada push na branch `main` gera o APK pelo GitHub Actions. Ele fica em **Releases** (arquivo `AppdroidAuto.apk`) e também como artefato do build na aba **Actions**.

## Atualização automática

Ao abrir, o app consulta a última Release deste repositório. Se houver uma versão mais nova, ele pergunta se quer atualizar, baixa o APK e abre a tela de instalação. Na primeira vez o Android pede para permitir que o Appdroid Auto instale apps. A versão do app é o número do build do GitHub Actions (build-5 = versão 5).

### Chave de assinatura

Para o Android aceitar uma versão nova por cima da antiga, todos os APKs precisam ser assinados com a mesma chave. Ela fica nos secrets do repositório (Settings > Secrets and variables > Actions):

- `SIGNING_KEYSTORE_B64`: o arquivo `.jks` em base64
- `SIGNING_PASSWORD`: a senha da chave (alias `appdroid`)

Sem esses secrets o build usa uma chave de debug que muda a cada build. O APK funciona, mas cada atualização exige desinstalar a versão anterior (o app avisa quando isso acontece).

## Por que o app precisa ser "ativado"

Desde a versão 17 o Android Auto esconde apps de carro cuja origem registrada no celular é "arquivo", mesmo com "Fontes desconhecidas" ligado. Ao abrir, o app oferece reinstalar a si mesmo pedindo ao instalador do Android que registre a Play Store como origem (o mesmo método do KingInstaller). As atualizações automáticas usam o mesmo caminho, para o app não sumir do Android Auto depois de atualizar.

## Instalar e usar

1. Instale o `AppdroidAuto.apk` no celular (permita instalar de fontes desconhecidas quando o Android pedir).
2. Abra o app no celular, toque em **Ativar no Android Auto** e confirme a instalação. Depois toque em **Permitir acesso aos vídeos**.
3. No app **Android Auto** do celular: Configurações, toque 10 vezes em **Versão** para liberar o modo desenvolvedor. No menu de três pontos, abra **Configurações do desenvolvedor** e ative **Fontes desconhecidas**.
4. Conecte no carro. O Appdroid Auto aparece na lista de apps da central. Escolha um vídeo e ele toca na tela.

## YouTube (espelhamento)

1. No app do celular, toque em **Espelhar tela do celular** e permita a captura da tela inteira.
2. Abra o YouTube no celular e deite o aparelho para o vídeo ficar em tela cheia.
3. No carro, escolha **Espelhar tela do celular** no topo da lista.

O som vai para os alto-falantes do carro pelo próprio Android Auto.

**Toque ligado sozinho (opcional):** com o celular no computador, rode uma vez `adb shell pm grant com.appdroid.auto android.permission.WRITE_SECURE_SETTINGS`. A partir daí o app liga o "toque pela central" sozinho, inclusive depois de atualizar.

**Controlar o celular pela central:** no app do celular, toque em **Ativar toque pela central** e ligue o serviço "Appdroid Auto: toque pela central" em Acessibilidade. Toques na tela espelhada viram toques no celular. Para rolar listas, toque no botão de mover (cruz) da central e arraste. Os botões de voltar e início da central acionam os do celular. Se o Android mostrar "configuração restrita", vá em Configurações > Apps > Appdroid Auto > três pontos > "Permitir configurações restritas". Apps com proteção contra cópia (Netflix, Prime, Disney+) aparecem com a tela preta. Para parar, use o botão do app ou "Parar" na notificação.

## Como funciona

Os templates do Android Auto não exibem vídeo. O app se registra como **app de navegação**, que recebe uma área de desenho livre na tela do carro (a mesma que Waze e Google Maps usam para o mapa). O vídeo é desenhado nessa área com o ExoPlayer (Media3), através de uma tela virtual.

- Tela inicial no carro: lista dos vídeos do celular (`VideoListScreen`).
- Tela do player: voltar, -10 s, play/pause, +10 s (`PlayerScreen`).
- Se o carro informar a velocidade e ela passar de ~5 km/h, o vídeo pausa e não volta a tocar até o carro parar. Essa trava é desligada pela opção "Tocar vídeo com o carro em movimento" no app do celular.

## Limitações

- Funciona só com apps instalados por fora da Play Store e com "Fontes desconhecidas" ativado. Uma atualização do Android Auto pode bloquear essa técnica.
- Vídeos com proteção contra cópia (Netflix, Prime etc.) não funcionam. O app toca apenas arquivos salvos no celular.
- Pode haver um pequeno atraso na imagem, principalmente no Android Auto sem fio.

## Build local

```
./gradlew assembleRelease
```

Requer JDK 17 e Android SDK 35.
